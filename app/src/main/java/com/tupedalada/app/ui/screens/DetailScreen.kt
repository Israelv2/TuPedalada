package com.tupedalada.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Edit
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.tupedalada.app.ui.components.LineChart
import com.tupedalada.app.ui.components.ProgressBar
import com.tupedalada.app.ui.components.Series
import com.tupedalada.app.ui.track.RouteCanvas
import com.tupedalada.app.ui.track.TrackSeries
import com.tupedalada.app.ui.track.TrackVar
import kotlinx.coroutines.launch
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tupedalada.app.data.db.AppDatabase
import com.tupedalada.app.data.db.Sport
import com.tupedalada.app.importer.excel.Formulas
import com.tupedalada.app.ui.components.BackBar
import com.tupedalada.app.ui.components.Label
import com.tupedalada.app.ui.components.QualityBadge
import com.tupedalada.app.ui.components.Stat
import com.tupedalada.app.ui.components.TPCard
import com.tupedalada.app.ui.dayLabel
import com.tupedalada.app.ui.int
import com.tupedalada.app.ui.km
import com.tupedalada.app.ui.theme.Condensed
import com.tupedalada.app.ui.theme.TP
import com.tupedalada.app.ui.timeLabel

/** Pantalla 10: detalle de actividad, con distintivo M/C/E por dato. */
@Composable
fun DetailScreen(
    db: AppDatabase,
    id: Long,
    onBack: () -> Unit,
    onAfterActivity: (Long) -> Unit,
    onMap: (Long) -> Unit,
    onCompare: (Long) -> Unit,
    onRoute: (Long) -> Unit,
    onDeleted: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val a by remember(id) { db.activityDao().observe(id) }.collectAsStateWithLifecycle(initialValue = null)
    var editing by remember { mutableStateOf(false) }
    if (editing) a?.let { ActivityEditDialog(db, listOf(it), onDismiss = { editing = false }) }
    Column(Modifier.fillMaxSize().background(TP.Bg)) {
        BackBar("Detalle de actividad", onBack) {
            androidx.compose.material3.IconButton(onClick = { editing = true }) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Default.Edit, "Editar actividad", tint = TP.Text)
            }
        }
        val act = a ?: run { Text("Cargando…", color = TP.Muted, modifier = Modifier.padding(16.dp)); return@Column }
        val q = act.qualityFlags.split(';').mapNotNull { p -> p.split('=').takeIf { it.size == 2 }?.let { it[0] to it[1].firstOrNull() } }.toMap()
        fun qual(field: String, present: Boolean): Char? = if (!present) null else q[field] ?: 'M'
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.background(TP.sport(act.sport), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp)) {
                    Text(TP.sportName(act.sport).uppercase(), color = TP.Bg, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Text(dayLabel(act.startEpochMs) + " · " + timeLabel(act.startEpochMs, act.startTimeKnown), color = TP.Muted, fontSize = 13.sp)
            }
            Text(act.routeName.ifBlank { TP.sportName(act.sport) }, fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 26.sp)
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(act.equipmentName?.let { "Equipo: $it" } ?: "Sin equipo asignado", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    if (act.sourceRef.isNotBlank()) Text(act.sourceRef, color = TP.Muted, fontSize = 12.sp)
                }
                OutlinedButton(onClick = { editing = true }) {
                    androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Default.Edit, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp)); Text("Editar")
                }
            }
            TPCard {
                val rows = buildList<Triple<String, Pair<String, String?>, Char?>> {
                    add(Triple("Distancia", km(act.distanceKm, 2) to "km", qual("distanceKm", act.distanceKm != null)))
                    add(Triple("En movimiento", Formulas.formatDuration(act.movingSec) to null, qual("movingSec", act.movingSec != null)))
                    add(Triple("Transcurrido", Formulas.formatDuration(act.elapsedSec) to null, qual("elapsedSec", act.elapsedSec != null)))
                    if (act.sport == Sport.BIKE) {
                        add(Triple("Vel. media", km(act.avgSpeedKmh) to "km/h", qual("avgSpeedKmh", act.avgSpeedKmh != null)))
                        add(Triple("Vel. máx.", km(act.maxSpeedKmh) to "km/h", qual("maxSpeedKmh", act.maxSpeedKmh != null)))
                    } else {
                        add(Triple("Ritmo medio", Formulas.formatPace(act.avgPaceSecPerKm) to "/km", qual("avgPaceSecPerKm", act.avgPaceSecPerKm != null)))
                        add(Triple("Pasos", int(act.steps) to null, qual("steps", act.steps != null)))
                    }
                    add(Triple("Calorías", int(act.calories) to "kcal", qual("calories", act.calories != null)))
                    add(Triple("FC media", int(act.avgHr) to "ppm", qual("avgHr", act.avgHr != null)))
                    add(Triple("FC máx.", int(act.maxHr) to "ppm", qual("maxHr", act.maxHr != null)))
                    add(Triple("Desnivel +", int(act.ascentM) to "m", qual("ascentM", act.ascentM != null)))
                    add(Triple("Altitud", "${int(act.altMinM)}–${int(act.altMaxM)}" to "m", qual("altMinM", act.altMinM != null)))
                    add(Triple("Temperatura", "${int(act.tempMinC)}–${int(act.tempMaxC)}" to "°C", qual("tempMinC", act.tempMinC != null)))
                    add(Triple("Potencia", int(act.avgPowerW) to "W", qual("avgPowerW", act.avgPowerW != null)))
                }
                rows.chunked(3).forEach { r ->
                    Row(Modifier.padding(vertical = 6.dp)) {
                        r.forEach { (label, v, quality) -> Stat(label, v.first, v.second?.takeIf { v.first != "—" }, Modifier.weight(1f), quality) }
                        repeat(3 - r.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { QualityBadge('M'); Text("medido", color = TP.Muted, fontSize = 11.sp) }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { QualityBadge('C'); Text("calculado", color = TP.Muted, fontSize = 11.sp) }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { QualityBadge('E'); Text("estimado", color = TP.Muted, fontSize = 11.sp) }
                }
                Text("«—» = el origen no tiene ese dato; no se rellena con estimaciones.", color = TP.Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            }
            if (!act.startTimeKnown) TPCard { Label("Aviso"); Text("El Excel no incluye la hora de inicio de esta actividad.", color = TP.Muted, fontSize = 14.sp) }
            DetailTrackSection(db, act, onMap = { onMap(act.id) })
            AfterActivitySummary(db, act.id)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onMap(act.id) }, modifier = Modifier.weight(1f)) { Text("Mapa") }
                OutlinedButton(onClick = { onCompare(act.id) }, modifier = Modifier.weight(1f)) { Text("Comparar") }
                OutlinedButton(onClick = { onRoute(act.id) }, modifier = Modifier.weight(1f)) { Text("Ruta") }
            }
            OutlinedButton(onClick = { onAfterActivity(act.id) }, modifier = Modifier.fillMaxWidth()) { Text("Hidratación, alimentación y recuperación") }
            var confirmDelete by remember { mutableStateOf(false) }
            if (!confirmDelete) TextButton(onClick = { confirmDelete = true }) { Text("Eliminar actividad", color = TP.Error) }
            else TPCard(borderColor = TP.Error) {
                Text("¿Eliminar esta actividad y su recorrido? No se puede deshacer (el archivo original importado se conserva).", fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedButton(onClick = { confirmDelete = false }) { Text("Cancelar") }
                    Button(onClick = { scope.launch { db.activityDao().delete(act.id); onDeleted() } },
                        colors = ButtonDefaults.buttonColors(containerColor = TP.Error, contentColor = TP.Bg)) { Text("Eliminar") }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** Miniatura del recorrido, perfil de elevación y zonas cardíacas (si hay muestras). */
@Composable
private fun DetailTrackSection(db: AppDatabase, act: com.tupedalada.app.data.db.ActivityEntity, onMap: () -> Unit) {
    val samples by remember(act.id) { db.miscDao().samples(act.id) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val gps by remember(act.id) { db.miscDao().gps(act.id) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val profile by db.profileDao().observe().collectAsStateWithLifecycle(initialValue = null)
    if (samples.isEmpty() && gps.size < 2) {
        TPCard(Modifier.clickable(onClick = onMap)) {
            Label("Recorrido y zonas cardíacas")
            Text("Esta actividad solo tiene totales. Toca para descargar su recorrido de Garmin o importar su archivo.", color = TP.Muted, fontSize = 14.sp)
        }
        return
    }
    val ts = remember(samples.size, gps.size) { TrackSeries(samples, gps) }
    if (ts.hasGps) {
        val segs = remember(ts) { buildSegments(ts, null, TP.sport(act.sport), 400) }
        Box(Modifier.fillMaxWidth().height(170.dp).background(TP.Surface, RoundedCornerShape(16.dp)).clickable(onClick = onMap)) {
            RouteCanvas(segs, null, Modifier.fillMaxSize())
            Text("Ver mapa", fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp).background(TP.Bg.copy(alpha = 0.85f), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 8.dp))
        }
    }
    if (ts.available(TrackVar.ALT)) TPCard {
        Label("Perfil de elevación")
        LineChart(listOf(Series(ts.values(TrackVar.ALT), TP.sport(act.sport), fill = true)), height = 90.dp, description = "Perfil de elevación")
        Row { Text("0 km", color = TP.Muted, fontSize = 11.sp); Spacer(Modifier.weight(1f)); Text("${km(ts.distKm.lastOrNull(), 1)} km", color = TP.Muted, fontSize = 11.sp) }
    }
    val hrs = samples.mapNotNull { it.hr }.filter { it in 25..250 }
    if (hrs.size > 30) {
        val maxHr = profile?.maxHr ?: hrs.maxOrNull()!!
        val zones = Formulas.hrZones(maxHr)
        val counts = IntArray(5)
        hrs.forEach { h -> val z = zones.indexOfLast { h >= it.first }; if (z >= 0) counts[z]++ }
        val total = hrs.size.toFloat()
        val zc = listOf(TP.Bike, TP.Walk, TP.Warn, TP.Run, androidx.compose.ui.graphics.Color(0xFFE5484D))
        TPCard {
            Row { Label("Zonas cardíacas"); Spacer(Modifier.weight(1f)); Text(if (profile?.maxHr != null) "FC máx. perfil: $maxHr" else "FC máx. de la actividad: $maxHr (E)", color = TP.Muted, fontSize = 12.sp) }
            (4 downTo 0).forEach { z ->
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Z${z + 1}", color = TP.Muted, fontSize = 13.sp, modifier = Modifier.width(28.dp))
                    Box(Modifier.weight(1f)) { ProgressBar(counts[z] / total, zc[z]) }
                    Text("${(counts[z] / total * 100).toInt()} %", fontSize = 13.sp, modifier = Modifier.width(48.dp).padding(start = 8.dp))
                }
            }
            Text("Zonas al 50-60-70-80-90 % de la FC máxima.", color = TP.Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** Resumen de lo registrado después de la actividad (pantalla 17). */
@Composable
private fun AfterActivitySummary(db: AppDatabase, activityId: Long) {
    val ml by remember(activityId) { db.afterActivityDao().hydrationMl(activityId) }.collectAsStateWithLifecycle(initialValue = 0)
    val rec by remember(activityId) { db.afterActivityDao().recovery(activityId) }.collectAsStateWithLifecycle(initialValue = null)
    if (ml == 0 && rec == null) return
    TPCard {
        Label("Después de la actividad")
        Row(Modifier.padding(top = 6.dp)) {
            Stat("Líquidos", int(ml), "ml", Modifier.weight(1f))
            Stat("Fatiga", rec?.fatigue1to5?.let { "$it/5" } ?: "—", modifier = Modifier.weight(1f))
            Stat("RPE", rec?.rpe1to10?.let { "$it/10" } ?: "—", modifier = Modifier.weight(1f))
        }
        rec?.let { Text("Recuperación: ${it.recovery.lowercase()}", color = TP.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
    }
}

/** Corregir modalidad, equipo y nombre de ruta. */
