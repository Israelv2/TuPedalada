package com.tupedalada.app.ui.track

import androidx.compose.ui.graphics.Color
import com.tupedalada.app.data.db.ActivitySampleEntity
import com.tupedalada.app.data.db.GpsPointEntity
import kotlin.math.roundToInt

/** Variables con las que se puede colorear el recorrido o comparar. */
enum class TrackVar(val label: String, val unit: String) {
    SPEED("Velocidad", "km/h"), PACE("Ritmo", "min/km"), HR("FC", "ppm"), ALT("Altitud", "m"),
    GRADE("Pendiente", "%"), CADENCE("Cadencia", ""), POWER("Potencia", "W"), TEMP("Temperatura", "°C"),
}

/**
 * Serie temporal de una actividad, con un valor por muestra para cada variable. Se usa en el mapa,
 * el perfil, los comparativos y el análisis de ruta. Las variables sin datos quedan vacías.
 */
class TrackSeries(samples: List<ActivitySampleEntity>, gps: List<GpsPointEntity>) {
    val n: Int
    val timeMs: LongArray
    val distKm: DoubleArray
    val lat: Array<Double?>
    val lon: Array<Double?>
    private val values = HashMap<TrackVar, List<Double?>>()

    init {
        // Si no hay muestras (p. ej. un GPX sin hora), se usan los puntos GPS.
        val gpsByTime = gps.filter { it.epochMs != null }.associateBy { it.epochMs!! }
        if (samples.isNotEmpty()) {
            n = samples.size
            timeMs = LongArray(n) { samples[it].epochMs }
            distKm = DoubleArray(n) { (samples[it].distanceM ?: 0.0) / 1000.0 }
            lat = Array(n) { gpsByTime[samples[it].epochMs]?.lat }
            lon = Array(n) { gpsByTime[samples[it].epochMs]?.lon }
            val alt = samples.map { it.altitudeM }
            values[TrackVar.ALT] = alt
            values[TrackVar.HR] = samples.map { it.hr?.toDouble() }
            values[TrackVar.CADENCE] = samples.map { it.cadence?.toDouble() }
            values[TrackVar.POWER] = samples.map { it.powerW?.toDouble() }
            values[TrackVar.TEMP] = samples.map { it.temperatureC }
            val speed = samples.indices.map { i ->
                samples[i].speedMs?.let { it * 3.6 } ?: if (i == 0) null else {
                    val dt = (timeMs[i] - timeMs[i - 1]) / 3_600_000.0
                    if (dt <= 0 || dt > 30.0 / 3600) null else (distKm[i] - distKm[i - 1]) / dt
                }
            }
            values[TrackVar.SPEED] = speed
        } else {
            n = gps.size
            timeMs = LongArray(n) { gps[it].epochMs ?: 0L }
            lat = Array(n) { gps[it].lat }
            lon = Array(n) { gps[it].lon }
            var acc = 0.0
            distKm = DoubleArray(n) { i ->
                if (i > 0) acc += com.tupedalada.app.importer.track.TrackStats.haversineM(gps[i - 1].lat, gps[i - 1].lon, gps[i].lat, gps[i].lon) / 1000.0
                acc
            }
            values[TrackVar.ALT] = gps.map { it.altitudeM }
        }
        values[TrackVar.PACE] = (values[TrackVar.SPEED] ?: emptyList()).map { s -> s?.takeIf { it > 1.0 }?.let { 60.0 / it } }
        values[TrackVar.GRADE] = gradeSeries()
    }

    val hasGps: Boolean get() = lat.any { it != null }

    fun values(v: TrackVar): List<Double?> = values[v] ?: List(n) { null }
    fun available(v: TrackVar): Boolean = values(v).count { it != null } > n / 10

    /** Pendiente (%) suavizada en tramos de 50 m hacia atrás y adelante. */
    private fun gradeSeries(): List<Double?> {
        val alt = values[TrackVar.ALT] ?: return List(n) { null }
        if (alt.count { it != null } < 2) return List(n) { null }
        return (0 until n).map { i ->
            val a = alt[i] ?: return@map null
            var j0 = i; while (j0 > 0 && distKm[i] - distKm[j0] < 0.05) j0--
            var j1 = i; while (j1 < n - 1 && distKm[j1] - distKm[i] < 0.05) j1++
            val a0 = alt[j0] ?: a; val a1 = alt[j1] ?: a
            val d = (distKm[j1] - distKm[j0]) * 1000
            if (d < 20) null else ((a1 - a0) / d * 100).coerceIn(-40.0, 40.0)
        }
    }

    /** Índices para reducir a como mucho [max] puntos (para dibujar con fluidez). */
    fun sampleIndices(max: Int, onlyGps: Boolean): List<Int> {
        val idx = (0 until n).filter { !onlyGps || (lat[it] != null && lon[it] != null) }
        if (idx.size <= max) return idx
        val step = idx.size.toDouble() / max
        return (0 until max).map { idx[(it * step).toInt()] } + idx.last()
    }

    companion object {
        private val RAMP = listOf(Color(0xFF4EA3F0), Color(0xFF6CC59A), Color(0xFFF5C26B), Color(0xFFF2994A), Color(0xFFE5484D))

        /** Color de una escala azul→verde→amarillo→naranja→rojo para t en 0–1. */
        fun ramp(t: Double): Color {
            val x = t.coerceIn(0.0, 1.0) * (RAMP.size - 1)
            val i = x.toInt().coerceAtMost(RAMP.size - 2)
            val f = (x - i).toFloat()
            val a = RAMP[i]; val b = RAMP[i + 1]
            return Color(a.red + (b.red - a.red) * f, a.green + (b.green - a.green) * f, a.blue + (b.blue - a.blue) * f)
        }

        /** Límites de la escala: percentiles 5 y 95, para que un pico aislado no la aplane. */
        fun bounds(vs: List<Double?>): Pair<Double, Double>? {
            val s = vs.filterNotNull().sorted()
            if (s.size < 2) return null
            val lo = s[(s.size * 0.05).roundToInt().coerceIn(0, s.size - 1)]
            val hi = s[(s.size * 0.95).roundToInt().coerceIn(0, s.size - 1)]
            return if (hi - lo < 1e-9) lo to lo + 1 else lo to hi
        }

        fun hex(c: Color): String = "#%02X%02X%02X".format((c.red * 255).roundToInt(), (c.green * 255).roundToInt(), (c.blue * 255).roundToInt())
    }
}
