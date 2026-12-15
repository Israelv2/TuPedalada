package com.tupedalada.app.importer.track

import com.tupedalada.app.data.db.Sport

/**
 * Decodificador del formato FIT de Garmin (Flexible and Interoperable Data Transfer), escrito sin
 * dependencias siguiendo la especificación pública del protocolo FIT. Lee los mensajes que usa la app:
 *
 * - file_id (0): fabricante y producto del dispositivo.
 * - session (18): resumen medido por el dispositivo.
 * - record (20): muestras por segundo (posición, altitud, FC, cadencia, distancia, velocidad, potencia, temperatura).
 * - sport (12): modalidad.
 *
 * Soporta cabeceras de 12 y 14 bytes, definiciones en little/big endian, campos de desarrollador
 * (se saltan), cabeceras de marca de tiempo comprimida y archivos encadenados.
 */
object FitDecoder {
    /** Segundos entre el 1/1/1970 y el origen FIT (31/12/1989 00:00 UTC). */
    private const val FIT_EPOCH_S = 631_065_600L
    private const val SEMICIRCLE_TO_DEG = 180.0 / 2147483648.0

    private class FieldDef(val num: Int, val size: Int, val baseType: Int)
    private class MsgDef(val global: Int, val bigEndian: Boolean, val fields: List<FieldDef>, val devBytes: Int)

    class FitException(msg: String) : Exception(msg)

    fun decode(bytes: ByteArray): TrackFile {
        if (bytes.size < 12) throw FitException("Archivo FIT demasiado corto")
        val points = ArrayList<TrackPoint>(4096)
        var summary: TrackSummary? = null
        var sportCode: Int? = null
        var subSportCode: Int? = null
        var manufacturer: Int? = null
        var product: Int? = null
        var offset = 0
        var parsedAnyFile = false

        while (offset + 12 <= bytes.size) {
            val headerSize = bytes[offset].toInt() and 0xFF
            if (headerSize != 12 && headerSize != 14) break
            if (bytes[offset + 8] != '.'.code.toByte() || bytes[offset + 9] != 'F'.code.toByte() ||
                bytes[offset + 10] != 'I'.code.toByte() || bytes[offset + 11] != 'T'.code.toByte()) {
                if (!parsedAnyFile) throw FitException("No es un archivo FIT (falta la firma .FIT)")
                break
            }
            val dataSize = u32le(bytes, offset + 4).toInt()
            var p = offset + headerSize
            val end = minOf(p + dataSize, bytes.size)
            val defs = arrayOfNulls<MsgDef>(16)
            var lastTs = 0L

            while (p < end) {
                val h = bytes[p].toInt() and 0xFF
                p++
                if (h and 0x80 != 0) {
                    // Cabecera de marca de tiempo comprimida: siempre es un mensaje de datos.
                    val local = (h shr 5) and 0x03
                    val tOffset = (h and 0x1F).toLong()
                    val def = defs[local] ?: throw FitException("Mensaje sin definición (tipo local $local)")
                    lastTs = if (lastTs == 0L) tOffset else lastTs + ((tOffset - (lastTs and 0x1F)) and 0x1F)
                    val values = readData(bytes, p, def)
                    p += def.fields.sumOf { it.size } + def.devBytes
                    if (def.global == 20) points += record(values, lastTs)
                    continue
                }
                val local = h and 0x0F
                if (h and 0x40 != 0) {
                    // Mensaje de definición.
                    val hasDev = h and 0x20 != 0
                    val bigEndian = (bytes[p + 1].toInt() and 0xFF) == 1
                    val global = if (bigEndian) u16be(bytes, p + 2) else u16le(bytes, p + 2)
                    val n = bytes[p + 4].toInt() and 0xFF
                    p += 5
                    val fields = ArrayList<FieldDef>(n)
                    repeat(n) {
                        fields += FieldDef(bytes[p].toInt() and 0xFF, bytes[p + 1].toInt() and 0xFF, bytes[p + 2].toInt() and 0xFF)
                        p += 3
                    }
                    var devBytes = 0
                    if (hasDev) {
                        val nd = bytes[p].toInt() and 0xFF
                        p++
                        repeat(nd) { devBytes += bytes[p + 1].toInt() and 0xFF; p += 3 }
                    }
                    defs[local] = MsgDef(global, bigEndian, fields, devBytes)
                } else {
                    val def = defs[local] ?: throw FitException("Mensaje sin definición (tipo local $local)")
                    val values = readData(bytes, p, def)
                    p += def.fields.sumOf { it.size } + def.devBytes
                    values[253]?.let { lastTs = it }
                    when (def.global) {
                        20 -> points += record(values, values[253] ?: lastTs)
                        18 -> if (summary == null) {
                            summary = session(values)
                            values[5]?.let { sportCode = it.toInt() }
                            values[6]?.let { subSportCode = it.toInt() }
                        }
                        12 -> if (sportCode == null) values[0]?.let { sportCode = it.toInt(); subSportCode = values[1]?.toInt() }
                        0 -> { if (manufacturer == null) { manufacturer = values[1]?.toInt(); product = values[2]?.toInt() } }
                    }
                }
            }
            parsedAnyFile = true
            offset = end + 2 // CRC de 2 bytes al final de cada archivo
        }
        if (!parsedAnyFile) throw FitException("Archivo FIT no válido")
        val (sport, label) = sportOf(sportCode, subSportCode)
        return TrackFile("FIT", sport, label, null, deviceName(manufacturer, product), summary, points)
    }

    private fun record(v: Map<Int, Long>, ts: Long): TrackPoint {
        val lat = v[0]?.let { it.toInt() * SEMICIRCLE_TO_DEG }
        val lon = v[1]?.let { it.toInt() * SEMICIRCLE_TO_DEG }
        val alt = (v[78] ?: v[2])?.let { it / 5.0 - 500.0 }
        val speed = (v[73] ?: v[6])?.let { it / 1000.0 }
        return TrackPoint(
            epochMs = if (ts > 0) (ts + FIT_EPOCH_S) * 1000 else null,
            lat = lat?.takeIf { it in -90.0..90.0 },
            lon = lon?.takeIf { it in -180.0..180.0 },
            altitudeM = alt,
            hr = v[3]?.toInt(),
            cadence = v[4]?.toInt(),
            distanceM = v[5]?.let { it / 100.0 },
            speedMs = speed,
            powerW = v[7]?.toInt(),
            temperatureC = v[13]?.toDouble(),
        )
    }

    private fun session(v: Map<Int, Long>) = TrackSummary(
        startMs = v[2]?.let { (it + FIT_EPOCH_S) * 1000 },
        elapsedSec = v[7]?.let { (it / 1000).toInt() },
        timerSec = v[8]?.let { (it / 1000).toInt() },
        distanceM = v[9]?.let { it / 100.0 },
        calories = v[11]?.toInt(),
        avgSpeedMs = (v[124] ?: v[14])?.let { it / 1000.0 },
        maxSpeedMs = (v[125] ?: v[15])?.let { it / 1000.0 },
        avgHr = v[16]?.toInt(),
        maxHr = v[17]?.toInt(),
        avgCadence = v[18]?.toInt(),
        avgPowerW = v[20]?.toInt(),
        ascentM = v[22]?.toInt(),
        descentM = v[23]?.toInt(),
    )

    /** Lee los campos de un mensaje de datos. Los valores «no válidos» del protocolo se omiten. */
    private fun readData(b: ByteArray, start: Int, def: MsgDef): HashMap<Int, Long> {
        val out = HashMap<Int, Long>(def.fields.size)
        var p = start
        for (f in def.fields) {
            if (p + f.size > b.size) throw FitException("Archivo FIT truncado")
            readValue(b, p, f, def.bigEndian)?.let { out[f.num] = it }
            p += f.size
        }
        return out
    }

    private fun readValue(b: ByteArray, p: Int, f: FieldDef, be: Boolean): Long? {
        val base = f.baseType and 0x1F
        val elem = when (base) { 0x00, 0x01, 0x02, 0x0A, 0x0D, 0x07 -> 1; 0x03, 0x04, 0x0B -> 2; 0x05, 0x06, 0x08, 0x0C -> 4; 0x09, 0x0E, 0x0F, 0x10 -> 8; else -> 1 }
        if (f.size < elem || base == 0x07 || base == 0x0D) return null // cadenas y bytes: no se usan
        fun raw(n: Int): Long {
            var v = 0L
            for (i in 0 until n) {
                val byte = (b[p + if (be) i else n - 1 - i].toLong() and 0xFF)
                v = (v shl 8) or byte
            }
            return v
        }
        return when (base) {
            0x00, 0x02 -> raw(1).takeIf { it != 0xFFL }
            0x0A -> raw(1).takeIf { it != 0L }
            0x01 -> raw(1).takeIf { it != 0x7FL }?.let { it.toByte().toLong() }
            0x04 -> raw(2).takeIf { it != 0xFFFFL }
            0x0B -> raw(2).takeIf { it != 0L }
            0x03 -> raw(2).takeIf { it != 0x7FFFL }?.let { it.toShort().toLong() }
            0x06 -> raw(4).takeIf { it != 0xFFFFFFFFL }
            0x0C -> raw(4).takeIf { it != 0L }
            0x05 -> raw(4).takeIf { it != 0x7FFFFFFFL }?.let { it.toInt().toLong() }
            0x08 -> java.lang.Float.intBitsToFloat(raw(4).toInt()).takeIf { !it.isNaN() }?.toLong()
            0x09 -> java.lang.Double.longBitsToDouble(raw(8)).takeIf { !it.isNaN() }?.toLong()
            0x0E -> raw(8).takeIf { it != Long.MAX_VALUE }
            0x0F -> raw(8).takeIf { it != -1L }
            0x10 -> raw(8).takeIf { it != 0L }
            else -> null
        }
    }

    /** Modalidad FIT → modalidad de la app. sport: 1 carrera, 2 ciclismo, 11 caminar, 17 senderismo. */
    fun sportOf(sport: Int?, subSport: Int?): Pair<Sport?, String> = when (sport) {
        1 -> Sport.RUN to (if (subSport == 3) "Trail running" else "Carrera")
        2 -> Sport.BIKE to when (subSport) { 8 -> "Ciclismo de montaña"; 7 -> "Ciclismo en ruta"; 6 -> "Ciclismo en interior"; 46 -> "Gravel"; else -> "Ciclismo" }
        11 -> Sport.WALK to "Caminata"
        17 -> Sport.WALK to "Senderismo"
        null -> null to "Desconocida"
        else -> null to "Modalidad FIT $sport"
    }

    /** Nombre del dispositivo (solo se nombra el modelo cuando el código es seguro; si no, genérico). */
    fun deviceName(manufacturer: Int?, product: Int?): String? = when {
        manufacturer == 1 && product == 3122 -> "Garmin Edge 830"
        manufacturer == 1 -> "Garmin" + (product?.let { " (producto $it)" } ?: "")
        manufacturer != null -> "Fabricante FIT $manufacturer"
        else -> null
    }

    private fun u16le(b: ByteArray, p: Int) = (b[p].toInt() and 0xFF) or ((b[p + 1].toInt() and 0xFF) shl 8)
    private fun u16be(b: ByteArray, p: Int) = ((b[p].toInt() and 0xFF) shl 8) or (b[p + 1].toInt() and 0xFF)
    private fun u32le(b: ByteArray, p: Int): Long =
        (b[p].toLong() and 0xFF) or ((b[p + 1].toLong() and 0xFF) shl 8) or ((b[p + 2].toLong() and 0xFF) shl 16) or ((b[p + 3].toLong() and 0xFF) shl 24)
}
