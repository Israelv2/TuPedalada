package com.tupedalada.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tupedalada.app.data.db.ActivityEntity
import com.tupedalada.app.data.db.AppDatabase
import com.tupedalada.app.importer.excel.Formulas
import com.tupedalada.app.ui.components.BackBar
import com.tupedalada.app.ui.components.EmptyState
import com.tupedalada.app.ui.components.Label
import com.tupedalada.app.ui.components.Legend
import com.tupedalada.app.ui.components.LineChart
import com.tupedalada.app.ui.components.Series
import com.tupedalada.app.ui.components.TPCard
import com.tupedalada.app.ui.components.smooth
import com.tupedalada.app.ui.dayLabel
import com.tupedalada.app.ui.km
import com.tupedalada.app.ui.theme.TP
import com.tupedalada.app.ui.track.TrackSeries
import com.tupedalada.app.ui.track.TrackVar

/** Reparte una variable sobre una malla de [n] puntos de distancia (0 → distancia total). */
fun resampleByDistance(ts: TrackSeries, v: TrackVar, n: Int = 120): List<Double?> {
    val total = ts.distKm.lastOrNull() ?: return emptyList()
    if (total <= 0 || ts.n < 2) return emptyList()
    val vals = ts.values(v)
    var j = 0
    return (0 until n).map { k ->
        val d = total * k / (n - 1)
        while (j < ts.n - 1 && ts.distKm[j + 1] < d) j++
        vals[j]
    }
}

/** Pantalla 12: dos variables a la vez y comparación de rutas repetidas. */
@Composable
fun CompareScreen(db: AppDatabase, activityId: Long, smoothing: Boolean, onBack: () -> Unit, onActivity: (Long) -> Unit) {
    val act by remember(activityId) { db.activityDao().observe(activityId) }.collectAsStateWithLifecycle(initialValue = null)
    val samples by remember(activityId) { db.miscDao().samples(activityId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val gps by remember(activityId) { db.miscDao().gps(activityId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    Column(Modifier.fillMaxSize().background(TP.Bg)) {
        BackBar("Comparativos", onBack)
        val a = act ?: return@Column
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (samples.size < 10) {
                EmptyState("Sin muestras para comparar variables", "Descarga el recorrido de Garmin o importa el archivo FIT de esta actividad para ver sus variables segundo a segundo.")
            } else {
                val ts = remember(samples.size, gps.size) { TrackSeries(samples, gps) }
                val vars = remember(ts) { TrackVar.entries.filter { ts.available(it) } }
                var va by remember(ts) { mutableStateOf(vars.firstOrNull { it == TrackVar.SPEED } ?: vars.firstOrNull()) }
                var vb by remember(ts) { mutableStateOf(vars.firstOrNull { it == TrackVar.HR } ?: vars.getOrNull(1)) }
                Label("Variable 1")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    vars.forEach { x -> FilterChip(va == x, { va = x }, { Text(x.label) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = TP.Bike, selectedLabelColor = TP.Bg)) }
                }
                Label("Variable 2")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    vars.forEach { x -> FilterChip(vb == x, { vb = x }, { Text(x.label) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = TP.Run, selectedLabelColor = TP.Bg)) }
                }
                TPCard {
                    val w = if (smoothing) 9 else 1
                    val sA = va?.let { Series(smooth(resampleByDistance(ts, it, 200), w), TP.Bike) }
                    val sB = vb?.let { Series(smooth(resampleByDistance(ts, it, 200), w), TP.Run, dashed = true) }
                    Legend(listOfNotNull(va?.let { "${it.label} ${it.unit}" to TP.Bike }, vb?.let { "${it.label} ${it.unit}" to TP.Run }))
                    LineChart(listOfNotNull(sA, sB), height = 180.dp, description = "Comparación de ${va?.label} y ${vb?.label} a lo largo del recorrido")
                    Row { Text("0 km", color = TP.Muted, fontSize = 11.sp); Spacer(Modifier.weight(1f)); Text("${km(ts.distKm.lastOrNull())} km", color = TP.Muted, fontSize = 11.sp) }
                    Text("Cada variable con su propia escala.", color = TP.Muted, fontSize = 11.sp)
                }
            }
            RepeatedRoute(db, a, smoothing, onActivity)
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun RepeatedRoute(db: AppDatabase, a: ActivityEntity, smoothing: Boolean, onActivity: (Long) -> Unit) {
    val same by remember(a.id) { db.activityDao().sameRoute(a.sport, a.routeName) }.collectAsStateWithLifecycle(initialValue = emptyList())
    TPCard {
        Label("Ruta repetida")
        if (a.routeName.isBlank() || same.size < 2) {
            Text("No hay otras actividades con el nombre «${a.routeName.ifBlank { "sin nombre" }}». Las rutas se agrupan por nombre (puedes corregirlo en el detalle).", color = TP.Muted, fontSize = 14.sp)
            return@TPCard
        }
        Text(a.routeName, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        Text("${same.size} recorridos", color = TP.Muted, fontSize = 13.sp)
        val best = same.filter { it.movingSec != null }.minByOrNull { it.movingSec!! }
        same.take(30).forEach { r ->
            Row(Modifier.fillMaxWidth().clickable { onActivity(r.id) }.padding(vertical = 8.dp)) {
                Text(dayLabel(r.startEpochMs), Modifier.weight(1.3f), fontSize = 13.sp, fontWeight = if (r.id == a.id) FontWeight.Bold else FontWeight.Normal)
                Text(Formulas.formatDuration(r.movingSec), Modifier.weight(0.8f), fontSize = 13.sp, color = if (r.id == best?.id) TP.Walk else TP.Text)
                Text(km(r.avgSpeedKmh) + " km/h", Modifier.weight(0.9f), fontSize = 13.sp)
                Text(r.avgHr?.let { "$it ppm" } ?: "—", Modifier.weight(0.7f), fontSize = 13.sp)
            }
        }
        // Superposición con otro recorrido de la misma ruta (velocidad por distancia)
        val others = same.filter { it.id != a.id }
        var other by remember(a.id) { mutableStateOf(others.firstOrNull()?.id) }
        val mine by remember(a.id) { db.miscDao().samples(a.id) }.collectAsStateWithLifecycle(initialValue = emptyList())
        var theirs by remember { mutableStateOf<List<com.tupedalada.app.data.db.ActivitySampleEntity>>(emptyList()) }
        LaunchedEffect(other) { theirs = other?.let { db.miscDao().samplesOnce(it) } ?: emptyList() }
        if (mine.size > 10 && others.isNotEmpty()) {
            Label("Velocidad a lo largo de la ruta")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                others.take(10).forEach { o -> FilterChip(other == o.id, { other = o.id }, { Text(dayLabel(o.startEpochMs)) }) }
            }
            if (theirs.size > 10) {
                val w = if (smoothing) 9 else 1
                val s1 = smooth(resampleByDistance(TrackSeries(mine, emptyList()), TrackVar.SPEED, 150), w)
                val s2 = smooth(resampleByDistance(TrackSeries(theirs, emptyList()), TrackVar.SPEED, 150), w)
                Legend(listOf("Esta actividad" to TP.sport(a.sport), "Seleccionada" to TP.Muted))
                LineChart(listOf(Series(s1, TP.sport(a.sport)), Series(s2, TP.Muted, dashed = true)), height = 150.dp,
                    description = "Velocidad de las dos actividades en la misma ruta", independentScales = false)
            } else Text("La actividad seleccionada no tiene muestras.", color = TP.Muted, fontSize = 13.sp)
        }
    }
}
