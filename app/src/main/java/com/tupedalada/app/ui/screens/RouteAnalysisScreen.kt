package com.tupedalada.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tupedalada.app.data.db.AppDatabase
import com.tupedalada.app.importer.track.TrackStats
import com.tupedalada.app.ui.components.BackBar
import com.tupedalada.app.ui.components.EmptyState
import com.tupedalada.app.ui.components.Label
import com.tupedalada.app.ui.components.ProgressBar
import com.tupedalada.app.ui.components.Stat
import com.tupedalada.app.ui.components.TPCard
import com.tupedalada.app.ui.int
import com.tupedalada.app.ui.km
import com.tupedalada.app.ui.theme.Condensed
import com.tupedalada.app.ui.theme.TP
import com.tupedalada.app.ui.track.TrackSeries
import com.tupedalada.app.ui.track.TrackVar
import kotlin.math.roundToInt

/** Pantalla 18: dificultad, pendientes y tramos exigentes de la ruta de una actividad. */
@Composable
fun RouteAnalysisScreen(db: AppDatabase, activityId: Long, onBack: () -> Unit) {
    val act by remember(activityId) { db.activityDao().observe(activityId) }.collectAsStateWithLifecycle(initialValue = null)
    val samples by remember(activityId) { db.miscDao().samples(activityId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val gps by remember(activityId) { db.miscDao().gps(activityId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val same by remember(activityId, act?.routeName) { db.activityDao().sameRoute(act?.sport ?: com.tupedalada.app.data.db.Sport.BIKE, act?.routeName ?: "") }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    Column(Modifier.fillMaxSize().background(TP.Bg)) {
        BackBar("Análisis de ruta", onBack)
        val a = act ?: return@Column
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val ts = remember(samples.size, gps.size) { if (samples.isEmpty() && gps.size < 2) null else TrackSeries(samples, gps) }
            val alts = ts?.values(TrackVar.ALT)
            val hasAlt = ts != null && ts.available(TrackVar.ALT)
            val grades = if (hasAlt) TrackStats.grades(ts!!.distKm.map { it * 1000 }.toDoubleArray(), alts!!.map { it ?: Double.NaN }.toDoubleArray(), 100.0)
                .filter { !it.second.isNaN() } else emptyList()
            val maxGrade = grades.maxOfOrNull { it.second } ?: 0.0
            val kmTotal = a.distanceKm ?: ts?.distKm?.lastOrNull() ?: 0.0
            val diff = TrackStats.difficulty(kmTotal, a.ascentM ?: 0, maxGrade)
            val diffColor = when { diff >= 7 -> Color(0xFFE5484D); diff >= 5 -> TP.Run; diff >= 3 -> TP.Warn; else -> TP.Walk }
            TPCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(72.dp).border(6.dp, diffColor, CircleShape), contentAlignment = Alignment.Center) {
                        Text(km(diff), fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = diffColor)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(a.routeName.ifBlank { TP.sportName(a.sport) }, fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                        Text(when { diff >= 7 -> "Dificultad alta"; diff >= 5 -> "Dificultad media-alta"; diff >= 3 -> "Dificultad media"; else -> "Dificultad baja" }, color = diffColor, fontWeight = FontWeight.SemiBold)
                        Text("Índice 0–10 · desnivel, distancia y pendiente máxima" + if (!hasAlt) " (sin perfil: pendiente no incluida)" else "", color = TP.Muted, fontSize = 12.sp)
                    }
                }
            }
            TPCard {
                Row {
                    Stat("Distancia", km(kmTotal), "km", Modifier.weight(1f))
                    Stat("Desnivel +", int(a.ascentM), "m", Modifier.weight(1f))
                    Stat("Desnivel −", int(a.descentM), "m", Modifier.weight(1f))
                }
                Row(Modifier.padding(top = 8.dp)) {
                    Stat("Pend. media", if (kmTotal > 0 && a.ascentM != null) km(a.ascentM / (kmTotal * 10)) else "—", "%", Modifier.weight(1f))
                    Stat("Pend. máx.", if (grades.isNotEmpty()) km(maxGrade) else "—", "%", Modifier.weight(1f), if (grades.isNotEmpty()) 'C' else null)
                    Stat("Recorridos", "${same.size.coerceAtLeast(1)}", modifier = Modifier.weight(1f))
                }
            }
            if (grades.isEmpty()) {
                EmptyState("Sin perfil de altitud", "Las pendientes se calculan con el recorrido GPS y la altitud. Descarga el recorrido de Garmin o importa su archivo FIT.")
            } else {
                val bands = listOf("> 10 %" to { g: Double -> g > 10 }, "6–10 %" to { g: Double -> g > 6 && g <= 10 }, "3–6 %" to { g: Double -> g > 3 && g <= 6 },
                    "0–3 %" to { g: Double -> g >= 0 && g <= 3 }, "Bajada" to { g: Double -> g < 0 })
                val colors = listOf(Color(0xFFE5484D), TP.Run, TP.Warn, TP.Walk, TP.Bike)
                val kmBy = bands.map { (_, f) -> grades.filter { f(it.second) }.sumOf { it.first } / 1000.0 }
                val maxKm = kmBy.maxOrNull()?.takeIf { it > 0 } ?: 1.0
                TPCard {
                    Label("Distribución de pendientes")
                    bands.forEachIndexed { i, (name, _) ->
                        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(name, Modifier.width(64.dp), color = TP.Muted, fontSize = 13.sp)
                            Box(Modifier.weight(1f)) { ProgressBar((kmBy[i] / maxKm).toFloat(), colors[i]) }
                            Text("${km(kmBy[i])} km", Modifier.width(64.dp).padding(start = 8.dp), fontSize = 13.sp)
                        }
                    }
                }
                // Tramos exigentes: subidas continuas de al menos 500 m con pendiente media > 4 %
                val climbs = remember(ts) { findClimbs(ts!!.distKm, alts!!) }
                TPCard {
                    Label("Tramos más exigentes")
                    if (climbs.isEmpty()) Text("No hay subidas de más de 500 m con más del 4 %.", color = TP.Muted, fontSize = 14.sp)
                    climbs.take(5).forEach { c ->
                        Row(Modifier.padding(top = 8.dp)) {
                            Text("${km(c.gradePct)} %", Modifier.width(64.dp), fontWeight = FontWeight.SemiBold, color = if (c.gradePct > 8) Color(0xFFE5484D) else if (c.gradePct > 6) TP.Run else TP.Warn)
                            Text("Km ${km(c.fromKm)}–${km(c.toKm)}", Modifier.weight(1f), fontSize = 14.sp)
                            Text("+${c.gainM.roundToInt()} m", color = TP.Muted, fontSize = 14.sp)
                        }
                    }
                }
            }
            TPCard {
                Label("Tipo de terreno")
                Text("No disponible: requiere datos de superficie de OpenStreetMap por tramo, que la app no descarga. No se estima para no inventar información.", color = TP.Muted, fontSize = 14.sp)
            }
            Text("Fórmula del índice en docs/FORMULAS.md.", color = TP.Muted, fontSize = 11.sp)
            Spacer(Modifier.padding(8.dp))
        }
    }
}

data class Climb(val fromKm: Double, val toKm: Double, val gainM: Double, val gradePct: Double)

/** Detecta subidas: tramos donde la altitud sube de forma sostenida (≥ 500 m de longitud y > 4 %). */
fun findClimbs(distKm: DoubleArray, alt: List<Double?>): List<Climb> {
    val out = ArrayList<Climb>()
    var start = -1; var low = 0.0; var lastHigh = -1
    for (i in alt.indices) {
        val a = alt[i] ?: continue
        if (start < 0) { start = i; low = a; lastHigh = i; continue }
        val hi = alt[lastHigh] ?: a
        if (a >= hi) lastHigh = i
        else if (hi - a > 15) { // bajada de más de 15 m: termina la subida
            add(out, distKm, start, lastHigh, low, hi)
            start = i; low = a; lastHigh = i
        }
        if (a < low && lastHigh == start) { start = i; low = a; lastHigh = i }
    }
    if (start >= 0 && lastHigh > start) add(out, distKm, start, lastHigh, low, alt[lastHigh] ?: low)
    return out.sortedByDescending { it.gradePct }
}

private fun add(out: MutableList<Climb>, d: DoubleArray, s: Int, e: Int, low: Double, high: Double) {
    val len = (d[e] - d[s]) * 1000
    if (len < 500) return
    val g = (high - low) / len * 100
    if (g > 4) out += Climb(d[s], d[e], high - low, g)
}
