package com.tupedalada.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.withTransaction
import com.tupedalada.app.data.db.ActivityEntity
import com.tupedalada.app.data.db.AppDatabase
import com.tupedalada.app.data.db.ImportedFileEntity
import com.tupedalada.app.data.db.Sport
import com.tupedalada.app.data.db.SyncHistoryEntity
import com.tupedalada.app.garmin.GarminClient
import com.tupedalada.app.importer.excel.TablaImporter
import com.tupedalada.app.importer.track.FitDecoder
import com.tupedalada.app.importer.track.TrackFile
import com.tupedalada.app.importer.track.TrackStats
import com.tupedalada.app.importer.track.TrackXmlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.zip.ZipInputStream

/**
 * Recorridos GPS y muestras: importación de archivos FIT/GPX/TCX y descarga del FIT original desde
 * Garmin Connect. Si el recorrido corresponde a una actividad que ya existe (misma modalidad, día,
 * hora:minuto y distancia), se le añade el recorrido en lugar de duplicarla.
 */
class TrackRepository(private val context: Context, private val db: AppDatabase) {

    sealed interface Result {
        data class Created(val activityId: Long, val points: Int) : Result
        data class Attached(val activityId: Long, val points: Int) : Result
        data class Failed(val message: String) : Result
    }

    /** Detecta el formato por contenido: FIT (firma .FIT), ZIP (FIT dentro), GPX o TCX (XML). */
    fun parse(bytes: ByteArray): TrackFile {
        if (bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    val n = e.name.lowercase()
                    if (n.endsWith(".fit") || n.endsWith(".gpx") || n.endsWith(".tcx")) return parse(zip.readBytes())
                }
            }
            throw IllegalArgumentException("El ZIP no contiene ningún archivo FIT, GPX o TCX")
        }
        if (bytes.size >= 12 && bytes[8] == '.'.code.toByte() && bytes[9] == 'F'.code.toByte() &&
            bytes[10] == 'I'.code.toByte() && bytes[11] == 'T'.code.toByte()) return FitDecoder.decode(bytes)
        return TrackXmlParser.parse(ByteArrayInputStream(bytes))
    }

    /** Importa un archivo elegido por el usuario. [sportOverride] si el archivo no trae la modalidad. */
    suspend fun importUri(uri: Uri, sportOverride: Sport? = null): Result = withContext(Dispatchers.IO) {
        try {
            val name = displayName(uri) ?: "actividad"
            val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
            val sha = sha256(bytes)
            val track = parse(bytes)
            val sport = sportOverride ?: track.sport
                ?: return@withContext Result.Failed("El archivo es de «${track.sportLabel}». Solo se admiten bici, carrera y caminata.")
            if (track.points.none { it.epochMs != null }) return@withContext Result.Failed("El archivo no tiene puntos con hora.")
            val copy = File(File(context.filesDir, "originales").apply { mkdirs() }, "$sha.${track.format.lowercase()}")
            if (!copy.exists()) copy.writeBytes(bytes)
            val built = TrackStats.build(track, sport, "$name (${track.format})", "${track.format}|$sha")
            val r = saveOrAttach(built, newIsPending = true)
            db.importDao().insertFile(ImportedFileEntity(fileName = name, format = track.format, sha256 = sha, sizeBytes = bytes.size.toLong(),
                storedCopyPath = copy.absolutePath, importedAt = System.currentTimeMillis(),
                rowsImported = 1, rowsDuplicated = if (r is Result.Attached) 1 else 0, rowsWithErrors = 0))
            db.importDao().insertSync(SyncHistoryEntity(epochMs = System.currentTimeMillis(), source = track.format,
                newActivities = if (r is Result.Created) 1 else 0, duplicates = if (r is Result.Attached) 1 else 0, errors = 0,
                message = name + if (r is Result.Attached) " · recorrido añadido a una actividad existente" else ""))
            r
        } catch (e: Exception) {
            Result.Failed("No se pudo leer el archivo: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** Descarga de Garmin el FIT original de una actividad y le añade el recorrido. */
    suspend fun downloadGarminTrack(client: GarminClient, activityId: Long): Result = withContext(Dispatchers.IO) {
        val a = db.activityDao().get(activityId) ?: return@withContext Result.Failed("La actividad no existe.")
        val gid = a.garminActivityId ?: return@withContext Result.Failed("La actividad no viene de Garmin Connect.")
        try {
            val track = parse(client.downloadActivityFile(gid))
            val built = TrackStats.build(track, a.sport, a.sourceRef, a.dedupeKey)
            attach(a, built)
            Result.Attached(a.id, built.gps.size)
        } catch (e: GarminClient.GarminException) {
            Result.Failed(e.userMessage)
        } catch (e: Exception) {
            Result.Failed("No se pudo descargar el recorrido: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /**
     * Para actividades del Excel o del CSV: busca en Garmin la del mismo día con la misma hora y distancia,
     * y si la encuentra, descarga su recorrido.
     */
    suspend fun findInGarmin(client: GarminClient, activityId: Long): Result = withContext(Dispatchers.IO) {
        val a = db.activityDao().get(activityId) ?: return@withContext Result.Failed("La actividad no existe.")
        val zone = ZoneId.systemDefault()
        val day = Instant.ofEpochMilli(a.startEpochMs).atZone(zone).toLocalDate()
        try {
            val arr = client.searchActivities(day, day, 0, 50)
            var best: Pair<Long, Double>? = null
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val km = o.optDouble("distance", Double.NaN) / 1000.0
                val diff = if (a.distanceKm != null && !km.isNaN()) kotlin.math.abs(km - a.distanceKm) else 99.0
                if (diff < 0.3 && (best == null || diff < best.second)) best = o.optLong("activityId") to diff
            }
            val gid = best?.first ?: return@withContext Result.Failed("No hay en Garmin una actividad de ese día con la misma distancia.")
            db.activityDao().update(a.copy(garminActivityId = gid))
            downloadGarminTrack(client, a.id)
        } catch (e: GarminClient.GarminException) {
            Result.Failed(e.userMessage)
        } catch (e: Exception) {
            Result.Failed("No se pudo buscar en Garmin: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private suspend fun saveOrAttach(built: TrackStats.Built, newIsPending: Boolean): Result {
        val zone = ZoneId.systemDefault()
        val a = built.activity
        val lk = TablaImporter.looseKey(a.sport, a.startEpochMs, true, a.distanceKm, zone)
        val existing = db.activityDao().allLooseRefsWithId().firstOrNull {
            TablaImporter.looseKey(it.sport, it.startEpochMs, it.startTimeKnown, it.distanceKm, zone) == lk
        }
        if (lk != null && existing != null) {
            val e = db.activityDao().get(existing.id)!!
            attach(e, built)
            return Result.Attached(e.id, built.gps.size)
        }
        if (a.dedupeKey in db.activityDao().allDedupeKeys()) return Result.Failed("Este archivo ya estaba importado.")
        val eqName = db.activityDao().lastEquipmentFor(a.sport)
        val eqId = eqName?.let { db.equipmentDao().byName(it)?.id }
        var id = 0L
        db.withTransaction {
            id = db.activityDao().insert(a.copy(pendingConfirm = newIsPending, equipmentName = eqName, equipmentId = eqId))
            db.miscDao().insertSamples(built.samples.map { it.copy(activityId = id) })
            db.miscDao().insertGps(built.gps.map { it.copy(activityId = id) })
        }
        return Result.Created(id, built.gps.size)
    }

    /**
     * Añade muestras y GPS a una actividad existente. Los totales que ya tenía se respetan; solo se
     * rellenan los que faltaban (nunca se sobrescribe un dato del usuario).
     */
    private suspend fun attach(e: ActivityEntity, built: TrackStats.Built) {
        val n = built.activity
        val merged = e.copy(
            endEpochMs = e.endEpochMs ?: n.endEpochMs,
            distanceKm = e.distanceKm ?: n.distanceKm,
            calories = e.calories ?: n.calories,
            avgHr = e.avgHr ?: n.avgHr, maxHr = e.maxHr ?: n.maxHr,
            avgSpeedKmh = e.avgSpeedKmh ?: n.avgSpeedKmh, maxSpeedKmh = e.maxSpeedKmh ?: n.maxSpeedKmh,
            tempMinC = e.tempMinC ?: n.tempMinC, tempMaxC = e.tempMaxC ?: n.tempMaxC,
            movingSec = e.movingSec ?: n.movingSec, elapsedSec = e.elapsedSec ?: n.elapsedSec,
            altMinM = e.altMinM ?: n.altMinM, altMaxM = e.altMaxM ?: n.altMaxM,
            ascentM = e.ascentM ?: n.ascentM, descentM = e.descentM ?: n.descentM,
            avgCadence = e.avgCadence ?: n.avgCadence, avgPowerW = e.avgPowerW ?: n.avgPowerW,
            qualityFlags = mergeFlags(e.qualityFlags, n.qualityFlags),
        )
        db.withTransaction {
            db.miscDao().deleteSamples(e.id)
            db.miscDao().deleteGps(e.id)
            db.activityDao().update(merged)
            db.miscDao().insertSamples(built.samples.map { it.copy(activityId = e.id) })
            db.miscDao().insertGps(built.gps.map { it.copy(activityId = e.id) })
        }
    }

    private fun mergeFlags(old: String, new: String): String {
        val m = LinkedHashMap<String, String>()
        new.split(';').filter { '=' in it }.forEach { m[it.substringBefore('=')] = it.substringAfter('=') }
        old.split(';').filter { '=' in it }.forEach { m[it.substringBefore('=')] = it.substringAfter('=') }
        return m.entries.joinToString(";") { "${it.key}=${it.value}" }
    }

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private fun displayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
}
