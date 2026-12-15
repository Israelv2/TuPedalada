package com.tupedalada.app.ui.screens

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tupedalada.app.TuPedaladaApp
import com.tupedalada.app.data.TrackRepository
import com.tupedalada.app.ui.components.BackBar
import com.tupedalada.app.ui.components.Banner
import com.tupedalada.app.ui.components.EmptyState
import com.tupedalada.app.ui.components.Label
import com.tupedalada.app.ui.components.LineChart
import com.tupedalada.app.ui.components.Series
import com.tupedalada.app.ui.components.TPCard
import com.tupedalada.app.ui.km
import com.tupedalada.app.ui.theme.TP
import com.tupedalada.app.ui.track.RouteCanvas
import com.tupedalada.app.ui.track.RouteMap
import com.tupedalada.app.ui.track.RouteSegment
import com.tupedalada.app.ui.track.TrackSeries
import com.tupedalada.app.ui.track.TrackVar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Construye los tramos de color del recorrido según una variable (10 niveles de color). */
fun buildSegments(ts: TrackSeries, v: TrackVar?, fallback: androidx.compose.ui.graphics.Color, maxPoints: Int = 1500): List<RouteSegment> {
    val idx = ts.sampleIndices(maxPoints, onlyGps = true)
    if (idx.size < 2) return emptyList()
    val vals = v?.let { ts.values(it) }
    val b = vals?.let { TrackSeries.bounds(it) }
    val out = ArrayList<RouteSegment>()
    var cur = ArrayList<Pair<Double, Double>>()
    var curLevel = -1
    for (k in idx.indices) {
        val i = idx[k]
        val p = ts.lat[i]!! to ts.lon[i]!!
        val raw = vals?.get(i)
        val level = if (b == null || raw == null) -1 else (((raw - b.first) / (b.second - b.first)).coerceIn(0.0, 1.0) * 9).roundToInt()
        if (cur.isEmpty()) { cur.add(p); curLevel = level; continue }
        cur.add(p)
        if (level != curLevel || k == idx.lastIndex) {
            val color = if (curLevel < 0) fallback else TrackSeries.ramp(curLevel / 9.0)
            out += RouteSegment(cur, color)
            cur = arrayListOf(p); curLevel = level
        }
    }
    return out
}

fun isOnline(context: android.content.Context): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
    return cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}

/** Pantalla 11: mapa de la actividad. */
@Composable
fun MapScreen(app: TuPedaladaApp, activityId: Long, onBack: () -> Unit, onImport: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activity by remember(activityId) { app.db.activityDao().observe(activityId) }.collectAsStateWithLifecycle(initialValue = null)
    val samples by remember(activityId) { app.db.miscDao().samples(activityId) }.collectAsStateWithLifecycle(initialValue = null)
    val gps by remember(activityId) { app.db.miscDao().gps(activityId) }.collectAsStateWithLifecycle(initialValue = null)
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().background(TP.Bg)) {
        BackBar(activity?.routeName?.ifBlank { null } ?: "Mapa de la actividad", onBack)
        val a = activity
        val s = samples; val g = gps
        if (a == null || s == null || g == null) { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return@Column }
        if (g.size < 2) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                EmptyState("Esta actividad no tiene recorrido GPS",
                    if (a.garminActivityId != null) "Se puede descargar el archivo original de Garmin Connect."
                    else "Viene del Excel o del CSV, que solo tienen totales. Puedes buscarla en Garmin Connect o importar su archivo FIT, GPX o TCX.")
                message?.let { Banner(it, TP.Warn) }
                if (busy) Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(22.dp)); Text("  Descargando recorrido…") }
                else {
                    if (app.garmin.client.hasKey) Button(onClick = {
                        busy = true
                        scope.launch {
                            val r = if (a.garminActivityId != null) app.tracks.downloadGarminTrack(app.garmin.client, a.id) else app.tracks.findInGarmin(app.garmin.client, a.id)
                            message = (r as? TrackRepository.Result.Failed)?.message
                            busy = false
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text(if (a.garminActivityId != null) "Descargar recorrido de Garmin" else "Buscar en Garmin Connect") }
                    OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text("Importar archivo FIT, GPX o TCX") }
                }
            }
            return@Column
        }
        val ts = remember(s.size, g.size) { TrackSeries(s, g) }
        val vars = remember(ts) { listOf(TrackVar.SPEED, TrackVar.PACE, TrackVar.HR, TrackVar.ALT, TrackVar.GRADE, TrackVar.CADENCE, TrackVar.POWER).filter { ts.available(it) } }
        var v by remember(ts) { mutableStateOf(vars.firstOrNull()) }
        val segments = remember(ts, v, TP.sport(a.sport)) { buildSegments(ts, v, TP.sport(a.sport)) }
        val gpsIdx = remember(ts) { ts.sampleIndices(600, onlyGps = true) }
        var pos by remember(ts) { mutableIntStateOf(0) }
        var playing by remember { mutableStateOf(false) }
        var mapFailed by remember { mutableStateOf(false) }
        val online = remember { isOnline(context) }
        LaunchedEffect(playing) {
            while (playing) { delay(60); pos = if (pos >= gpsIdx.lastIndex) { playing = false; gpsIdx.lastIndex } else pos + 1 }
        }
        val cur = gpsIdx.getOrNull(pos) ?: 0
        val position = if (playing || pos > 0) ts.lat[cur]?.let { la -> ts.lon[cur]?.let { lo -> la to lo } } else null

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().height(380.dp).background(TP.Surface)) {
                if (online && !mapFailed) RouteMap(segments, position, app.settings.mapStyle, Modifier.fillMaxSize(), onStyleError = { mapFailed = true })
                else RouteCanvas(segments, position, Modifier.fillMaxSize())
                if (!online || mapFailed) Text("Sin conexión: recorrido sin mapa de fondo", color = TP.Muted, fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.BottomStart).padding(8.dp).background(TP.Bg.copy(alpha = 0.7f), RoundedCornerShape(4.dp)).padding(4.dp))
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (vars.isNotEmpty()) {
                    Label("Colorear por")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        vars.forEach { x -> FilterChip(v == x, { v = x }, { Text(x.label) }) }
                    }
                    val b = v?.let { TrackSeries.bounds(ts.values(it)) }
                    if (b != null && v != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(fmt(b.first, v!!), color = TP.Muted, fontSize = 12.sp)
                        Spacer(Modifier.size(8.dp))
                        Box(Modifier.weight(1f).height(8.dp).background(androidx.compose.ui.graphics.Brush.horizontalGradient((0..4).map { TrackSeries.ramp(it / 4.0) }), RoundedCornerShape(4.dp)))
                        Spacer(Modifier.size(8.dp))
                        Text(fmt(b.second, v!!) + " " + v!!.unit, color = TP.Muted, fontSize = 12.sp)
                    }
                }
                TPCard {
                    Row { Label("Perfil de elevación"); Spacer(Modifier.weight(1f)); Text("${km(ts.distKm[cur], 2)} km · " + (ts.values(TrackVar.ALT)[cur]?.let { "${it.roundToInt()} m" } ?: "—"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                    val total = ts.distKm.lastOrNull()?.takeIf { it > 0 } ?: 1.0
                    LineChart(listOf(Series(ts.values(TrackVar.ALT), TP.sport(a.sport), fill = true)), height = 100.dp,
                        description = "Perfil de elevación", cursor = (ts.distKm[cur] / total).toFloat())
                    v?.let { x -> Text("${x.label}: " + (ts.values(x)[cur]?.let { fmt(it, x) + " " + x.unit } ?: "—"), color = TP.Muted, fontSize = 13.sp) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledIconButton(onClick = { if (pos >= gpsIdx.lastIndex) pos = 0; playing = !playing }, modifier = Modifier.size(56.dp), shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = TP.sport(a.sport), contentColor = TP.Bg)) {
                        Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pausar" else "Reproducir")
                    }
                    Slider(value = pos.toFloat(), onValueChange = { pos = it.roundToInt(); playing = false },
                        valueRange = 0f..gpsIdx.lastIndex.coerceAtLeast(1).toFloat(), modifier = Modifier.weight(1f).padding(start = 12.dp))
                }
                Text("Mapa © OpenStreetMap · OpenFreeMap · MapLibre", color = TP.Muted, fontSize = 11.sp)
            }
        }
    }
}

fun fmt(value: Double, v: TrackVar): String = when (v) {
    TrackVar.PACE -> "%d:%02d".format((value).toInt(), ((value % 1) * 60).roundToInt().coerceAtMost(59))
    TrackVar.SPEED, TrackVar.TEMP, TrackVar.GRADE -> km(value)
    else -> value.roundToInt().toString()
}
