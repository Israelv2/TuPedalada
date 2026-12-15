package com.tupedalada.app.importer.track

import com.tupedalada.app.data.db.ActivityEntity
import com.tupedalada.app.data.db.ActivitySampleEntity
import com.tupedalada.app.data.db.DataQuality
import com.tupedalada.app.data.db.GpsPointEntity
import com.tupedalada.app.data.db.Sport
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Cálculos sobre un recorrido. Si el archivo trae el resumen del dispositivo (FIT session), se usa
 * ese dato como MEDIDO; si no, se calcula a partir de los puntos y se marca CALCULADO.
 */
object TrackStats {

    /** Distancia entre dos coordenadas (fórmula del haversine, radio terrestre medio 6 371 km). */
    fun haversineM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    /** Distancia acumulada en metros para cada punto (usa la del dispositivo si existe). */
    fun cumulativeDistance(points: List<TrackPoint>): DoubleArray {
        val out = DoubleArray(points.size)
        var acc = 0.0
        var lastLat: Double? = null; var lastLon: Double? = null
        for ((i, p) in points.withIndex()) {
            if (p.distanceM != null) acc = p.distanceM
            else if (p.lat != null && p.lon != null && lastLat != null && lastLon != null) acc += haversineM(lastLat, lastLon, p.lat, p.lon)
            if (p.lat != null && p.lon != null) { lastLat = p.lat; lastLon = p.lon }
            out[i] = acc
        }
        return out
    }

    /**
     * Desnivel positivo y negativo con histéresis de 3 m, para no sumar el ruido del barómetro/GPS.
     */
    fun ascentDescent(alts: List<Double>, threshold: Double = 3.0): Pair<Int, Int> {
        if (alts.isEmpty()) return 0 to 0
        var up = 0.0; var down = 0.0
        var ref = alts.first()
        for (a in alts) {
            val d = a - ref
            if (d >= threshold) { up += d; ref = a } else if (d <= -threshold) { down -= d; ref = a }
        }
        return up.roundToInt() to down.roundToInt()
    }

    /** Tiempo en movimiento: suma de intervalos ≤ 30 s en los que la velocidad supera 0,5 m/s (1,8 km/h). */
    fun movingSeconds(points: List<TrackPoint>, cum: DoubleArray): Int {
        var total = 0.0
        for (i in 1 until points.size) {
            val t0 = points[i - 1].epochMs ?: continue
            val t1 = points[i].epochMs ?: continue
            val dt = (t1 - t0) / 1000.0
            if (dt <= 0 || dt > 30) continue
            val v = points[i].speedMs ?: ((cum[i] - cum[i - 1]) / dt)
            if (v > 0.5) total += dt
        }
        return total.roundToInt()
    }

    data class Built(val activity: ActivityEntity, val samples: List<ActivitySampleEntity>, val gps: List<GpsPointEntity>)

    /**
     * Construye la actividad, las muestras y los puntos GPS (con activityId = 0: se asigna al guardar).
     */
    fun build(file: TrackFile, sport: Sport, sourceRef: String, dedupeKey: String): Built {
        val pts = file.points.filter { it.epochMs != null }.sortedBy { it.epochMs }
        val s = file.summary
        val cum = cumulativeDistance(pts)
        val q = LinkedHashMap<String, DataQuality>()
        fun <T> pick(field: String, measured: T?, calculated: () -> T?): T? {
            if (measured != null) { q[field] = DataQuality.MEASURED; return measured }
            val c = calculated() ?: return null
            q[field] = DataQuality.CALCULATED
            return c
        }
        val start = s?.startMs ?: pts.firstOrNull()?.epochMs ?: throw IllegalArgumentException("El archivo no tiene marcas de tiempo")
        val end = pts.lastOrNull()?.epochMs
        val distM = pick("distanceKm", s?.distanceM) { cum.lastOrNull()?.takeIf { it > 0 } }
        val elapsed = pick("elapsedSec", s?.elapsedSec) { end?.let { ((it - start) / 1000).toInt() } }
        val moving = pick("movingSec", s?.timerSec) { movingSeconds(pts, cum).takeIf { it > 0 } }
        val hrs = pts.mapNotNull { it.hr }.filter { it in 25..250 }
        val alts = pts.mapNotNull { it.altitudeM }
        val (up, down) = ascentDescent(alts)
        val avgSpeedMs = pick("avgSpeedKmh", s?.avgSpeedMs) { if (distM != null && moving != null && moving > 0) distM / moving else null }
        val maxSpeedMs = pick("maxSpeedKmh", s?.maxSpeedMs) { pts.mapNotNull { it.speedMs }.maxOrNull() }
        val cads = pts.mapNotNull { it.cadence }.filter { it > 0 }
        val pows = pts.mapNotNull { it.powerW }.filter { it > 0 }
        val temps = pts.mapNotNull { it.temperatureC }
        val km = distM?.let { it / 1000.0 }
        val pace = if (sport != Sport.BIKE && km != null && km > 0 && moving != null) (moving / km).roundToInt().also { q["avgPaceSecPerKm"] = DataQuality.CALCULATED } else null

        val activity = ActivityEntity(
            sport = sport,
            startEpochMs = start,
            startTimeKnown = true,
            endEpochMs = end ?: elapsed?.let { start + it * 1000L },
            routeName = file.name ?: "",
            distanceKm = km,
            calories = s?.calories?.also { q["calories"] = DataQuality.MEASURED },
            avgHr = pick("avgHr", s?.avgHr) { if (hrs.isNotEmpty()) hrs.average().roundToInt() else null },
            maxHr = pick("maxHr", s?.maxHr) { hrs.maxOrNull() },
            avgSpeedKmh = avgSpeedMs?.let { it * 3.6 },
            maxSpeedKmh = maxSpeedMs?.let { it * 3.6 },
            tempMinC = temps.minOrNull()?.roundToInt(),
            tempMaxC = temps.maxOrNull()?.roundToInt(),
            movingSec = moving,
            elapsedSec = elapsed,
            altMinM = alts.minOrNull()?.roundToInt(),
            altMaxM = alts.maxOrNull()?.roundToInt(),
            ascentM = pick("ascentM", s?.ascentM) { if (alts.size > 1) up else null },
            descentM = pick("descentM", s?.descentM) { if (alts.size > 1) down else null },
            avgPaceSecPerKm = pace,
            avgCadence = pick("avgCadence", s?.avgCadence) { if (cads.isNotEmpty()) cads.average().roundToInt() else null },
            avgPowerW = pick("avgPowerW", s?.avgPowerW) { if (pows.isNotEmpty()) pows.average().roundToInt() else null },
            sourceRef = sourceRef,
            rawOriginal = "{\"format\":\"${file.format}\",\"points\":${pts.size},\"sport\":\"${file.sportLabel}\",\"device\":\"${file.device ?: ""}\"}",
            qualityFlags = q.entries.joinToString(";") { "${it.key}=${it.value.code}" },
            dedupeKey = dedupeKey,
        )
        val samples = pts.mapIndexed { i, p ->
            ActivitySampleEntity(activityId = 0, epochMs = p.epochMs!!, distanceM = cum[i], hr = p.hr, speedMs = p.speedMs,
                cadence = p.cadence, powerW = p.powerW, altitudeM = p.altitudeM, temperatureC = p.temperatureC)
        }
        var seq = 0
        val gps = pts.filter { it.hasPosition }.map { p ->
            GpsPointEntity(activityId = 0, seq = seq++, lat = p.lat!!, lon = p.lon!!, altitudeM = p.altitudeM, epochMs = p.epochMs)
        }
        return Built(activity, samples, gps)
    }

    /** Pendiente (%) entre dos muestras separadas al menos [minDist] m. */
    fun grades(distM: DoubleArray, alt: DoubleArray, minDist: Double = 100.0): List<Pair<Double, Double>> {
        val out = ArrayList<Pair<Double, Double>>()
        if (distM.size < 2) return out
        var i0 = 0
        for (i in 1 until distM.size) {
            val dd = distM[i] - distM[i0]
            if (dd >= minDist) {
                out += dd to (alt[i] - alt[i0]) / dd * 100.0
                i0 = i
            }
        }
        return out
    }

    /**
     * Índice de dificultad 0–10 (documentado en docs/FORMULAS.md):
     * 40 % desnivel por km (saturado en 40 m/km), 30 % distancia (saturada en 100 km),
     * 30 % pendiente máxima sostenida (saturada en 15 %).
     */
    fun difficulty(km: Double, ascentM: Int, maxGradePct: Double): Double {
        if (km <= 0) return 0.0
        val climb = (ascentM / km / 40.0).coerceIn(0.0, 1.0)
        val dist = (km / 100.0).coerceIn(0.0, 1.0)
        val grade = (abs(maxGradePct) / 15.0).coerceIn(0.0, 1.0)
        return ((0.4 * climb + 0.3 * dist + 0.3 * grade) * 10.0 * 10).roundToInt() / 10.0
    }
}
