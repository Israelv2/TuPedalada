package com.tupedalada.app.ui.screens

import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tupedalada.app.data.db.ActivityEntity
import com.tupedalada.app.data.db.AppDatabase
import com.tupedalada.app.data.db.Sport
import com.tupedalada.app.importer.excel.Formulas
import com.tupedalada.app.ui.ES
import com.tupedalada.app.ui.components.BackBar
import com.tupedalada.app.ui.components.BarChart
import com.tupedalada.app.ui.components.Banner
import com.tupedalada.app.ui.components.BigNumber
import com.tupedalada.app.ui.components.EmptyState
import com.tupedalada.app.ui.components.Label
import com.tupedalada.app.ui.components.LineChart
import com.tupedalada.app.ui.components.Series
import com.tupedalada.app.ui.components.Stat
import com.tupedalada.app.ui.components.TPCard
import com.tupedalada.app.ui.dateOf
import com.tupedalada.app.ui.hours
import com.tupedalada.app.ui.int
import com.tupedalada.app.ui.km
import com.tupedalada.app.ui.theme.TP
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private enum class Metric(val label: String, val unit: String) {
    WEIGHT("Peso", "kg"), BMI("IMC", ""), DISTANCE("Distancia", "km/mes"), TIME("Tiempo", "h/mes"),
    SPEED("Velocidad", "km/h"), PACE("Ritmo", "min/km"), HR("FC media", "ppm"), ASCENT("Desnivel", "m/mes"), CUMULATIVE("Acumulado", "km"),
}

/** Pantalla 16: evolución deportiva e informe anual. */
@Composable
fun EvolutionScreen(db: AppDatabase, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val weights by db.weightDao().all().collectAsStateWithLifecycle(initialValue = emptyList())
    val profile by db.profileDao().observe().collectAsStateWithLifecycle(initialValue = null)
    val count by db.activityDao().count().collectAsStateWithLifecycle(initialValue = 0)
    var acts by remember { mutableStateOf<List<ActivityEntity>?>(null) }
    LaunchedEffect(count) { acts = withContext(Dispatchers.IO) { db.activityDao().allOnce() } }
    var metric by remember { mutableStateOf(Metric.DISTANCE) }
    var sport by remember { mutableStateOf<Sport?>(null) }
    var months by remember { mutableIntStateOf(12) }
    var reportYear by remember { mutableIntStateOf(LocalDate.now().year) }
    var reportMsg by remember { mutableStateOf<String?>(null) }
    val createPdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        val list = acts
        if (uri != null && list != null) scope.launch {
            reportMsg = runCatching { withContext(Dispatchers.IO) { writeAnnualReport(context, uri, reportYear, list) } }
                .fold({ "Informe ${reportYear} guardado." }, { "No se pudo crear el informe: ${it.message}" })
        }
    }

    Column(Modifier.fillMaxSize().background(TP.Bg)) {
        BackBar("Evolución deportiva", onBack)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Metric.entries.forEach { m -> FilterChip(metric == m, { metric = m }, { Text(m.label) }) }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(sport == null, { sport = null }, { Text("Todas") })
            Sport.entries.forEach { s -> FilterChip(sport == s, { sport = s }, { Text(TP.sportName(s)) }) }
        }
        val list = acts
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(6 to "6 meses", 12 to "12 meses", 36 to "3 años", 120 to "10 años").forEach { (n, l) -> FilterChip(months == n, { months = n }, { Text(l) }) }
            }
            if (list == null) { Text("Calculando…", color = TP.Muted); return@Column }
            val now = YearMonth.now()
            val yms = (months - 1 downTo 0).map { now.minusMonths(it.toLong()) }
            val filtered = list.filter { sport == null || it.sport == sport }
            val byMonth = filtered.groupBy { YearMonth.from(dateOf(it.startEpochMs)) }
            val color = sport?.let { TP.sport(it) } ?: TP.Text
            val values: List<Double?> = when (metric) {
                Metric.WEIGHT, Metric.BMI -> {
                    val h = profile?.heightCm
                    yms.map { ym ->
                        val ws = weights.filter { YearMonth.from(LocalDate.ofEpochDay(it.epochDay)) == ym }.map { it.kg }
                        if (ws.isEmpty()) null else if (metric == Metric.WEIGHT) ws.average() else h?.let { Formulas.bmi(ws.average(), it) }
                    }
                }
                Metric.DISTANCE -> yms.map { ym -> byMonth[ym]?.sumOf { it.distanceKm ?: 0.0 } ?: 0.0 }
                Metric.TIME -> yms.map { ym -> (byMonth[ym]?.sumOf { (it.movingSec ?: 0).toLong() } ?: 0L) / 3600.0 }
                Metric.ASCENT -> yms.map { ym -> byMonth[ym]?.sumOf { (it.ascentM ?: 0).toDouble() } ?: 0.0 }
                Metric.SPEED -> yms.map { ym -> byMonth[ym]?.let { l -> val d = l.filter { it.movingSec != null }.sumOf { it.distanceKm ?: 0.0 }; val t = l.sumOf { (it.movingSec ?: 0).toLong() }; if (t > 0) d / (t / 3600.0) else null } }
                Metric.PACE -> yms.map { ym -> byMonth[ym]?.let { l -> val d = l.filter { it.movingSec != null }.sumOf { it.distanceKm ?: 0.0 }; val t = l.sumOf { (it.movingSec ?: 0).toLong() }; if (d > 0) t / d / 60.0 else null } }
                Metric.HR -> yms.map { ym -> byMonth[ym]?.mapNotNull { it.avgHr }?.takeIf { it.isNotEmpty() }?.average() }
                Metric.CUMULATIVE -> { var acc = filtered.filter { YearMonth.from(dateOf(it.startEpochMs)) < yms.first() }.sumOf { it.distanceKm ?: 0.0 }; yms.map { ym -> acc += byMonth[ym]?.sumOf { it.distanceKm ?: 0.0 } ?: 0.0; acc } }
            }
            val fmtLabel = DateTimeFormatter.ofPattern(if (months > 24) "MM/yy" else "MMM", ES)
            if (values.all { it == null || it == 0.0 }) {
                EmptyState("Sin datos para «${metric.label}»", if (metric == Metric.WEIGHT || metric == Metric.BMI) "Registra tu peso al final del día (y la altura en el perfil para el IMC)." else "No hay actividades en este periodo.")
            } else TPCard {
                val last = values.lastOrNull { it != null }
                Label("${metric.label} · ${months} meses")
                Row(verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
                    BigNumber(last?.let { formatMetric(it, metric) } ?: "—", metric.unit, size = 40)
                }
                if (metric in listOf(Metric.DISTANCE, Metric.TIME, Metric.ASCENT)) {
                    val step = (yms.size / 12).coerceAtLeast(1)
                    BarChart(values.map { it ?: 0.0 }, listOf(color), yms.mapIndexed { i, ym -> if (i % step == 0) ym.format(fmtLabel) else "" },
                        description = "${metric.label} por mes", height = 140.dp)
                } else {
                    LineChart(listOf(Series(values, color, fill = metric == Metric.CUMULATIVE)), height = 150.dp, description = "${metric.label} por mes")
                    Row { Text(yms.first().format(fmtLabel), color = TP.Muted, fontSize = 11.sp); Spacer(Modifier.weight(1f)); Text(yms.last().format(fmtLabel), color = TP.Muted, fontSize = 11.sp) }
                }
                if (metric == Metric.BMI && profile?.heightCm == null) Text("Falta la altura en el perfil.", color = TP.Warn, fontSize = 12.sp)
                Text(if (metric in listOf(Metric.SPEED, Metric.PACE)) "Calculado: distancia / tiempo en movimiento del mes." else "Sumado de tus actividades.", color = TP.Muted, fontSize = 11.sp)
            }
            // Resumen por año
            val years = list.groupBy { dateOf(it.startEpochMs).year }.toSortedMap(compareByDescending { it })
            TPCard {
                Label("Informe anual")
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    years.keys.forEach { y -> FilterChip(reportYear == y, { reportYear = y }, { Text("$y") }) }
                }
                val yl = years[reportYear].orEmpty()
                Row(Modifier.padding(top = 8.dp)) {
                    Stat("Actividades", "${yl.size}", modifier = Modifier.weight(1f))
                    Stat("Distancia", km(yl.sumOf { it.distanceKm ?: 0.0 }, 0), "km", Modifier.weight(1f))
                    Stat("Tiempo", hours(yl.sumOf { (it.movingSec ?: 0).toLong() }), "h", Modifier.weight(1f))
                }
                Sport.entries.forEach { s ->
                    val l = yl.filter { it.sport == s }
                    if (l.isNotEmpty()) Text("${TP.sportName(s)}: ${l.size} · ${km(l.sumOf { it.distanceKm ?: 0.0 }, 0)} km · +${int(l.mapNotNull { it.ascentM }.sum())} m",
                        fontSize = 14.sp, color = TP.sport(s), modifier = Modifier.padding(top = 4.dp))
                }
                reportMsg?.let { Banner(it, if (it.startsWith("No")) TP.Error else TP.Walk) }
                Button(onClick = { createPdf.launch("TuPedalada_informe_$reportYear.pdf") }, enabled = yl.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Guardar informe $reportYear en PDF") }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

private fun formatMetric(v: Double, m: Metric): String = when (m) {
    Metric.PACE -> Formulas.formatPace((v * 60).toInt())
    Metric.TIME -> km(v)
    Metric.HR, Metric.ASCENT -> int(v.toInt())
    Metric.DISTANCE, Metric.CUMULATIVE -> km(v, 0)
    else -> km(v)
}

/** Genera el informe anual en PDF (A4) con totales por modalidad, récords y kilómetros por mes. */
fun writeAnnualReport(context: Context, uri: Uri, year: Int, all: List<ActivityEntity>) {
    val list = all.filter { dateOf(it.startEpochMs).year == year }
    val doc = PdfDocument()
    val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
    val c = page.canvas
    val title = Paint().apply { textSize = 22f; isFakeBoldText = true; isAntiAlias = true }
    val h2 = Paint().apply { textSize = 14f; isFakeBoldText = true; isAntiAlias = true }
    val body = Paint().apply { textSize = 11f; isAntiAlias = true }
    val muted = Paint().apply { textSize = 9f; color = android.graphics.Color.GRAY; isAntiAlias = true }
    var y = 56f
    c.drawText("Tu Pedalada · Informe $year", 40f, y, title); y += 20
    c.drawText("Generado el ${LocalDate.now()} · ${list.size} actividades", 40f, y, muted); y += 28
    fun line(t: String, p: Paint = body) { c.drawText(t, 40f, y, p); y += p.textSize + 6 }
    line("Totales", h2)
    line("Distancia: ${km(list.sumOf { it.distanceKm ?: 0.0 })} km · Tiempo en movimiento: ${hours(list.sumOf { (it.movingSec ?: 0).toLong() })} h · Desnivel: +${int(list.mapNotNull { it.ascentM }.sum())} m")
    y += 8
    Sport.entries.forEach { s ->
        val l = list.filter { it.sport == s }
        if (l.isEmpty()) return@forEach
        line(TP.sportName(s), h2)
        line("${l.size} actividades · ${km(l.sumOf { it.distanceKm ?: 0.0 })} km · ${hours(l.sumOf { (it.movingSec ?: 0).toLong() })} h · +${int(l.mapNotNull { it.ascentM }.sum())} m")
        l.maxByOrNull { it.distanceKm ?: 0.0 }?.let { line("Más larga: ${km(it.distanceKm, 2)} km · ${it.routeName} (${dateOf(it.startEpochMs)})") }
        l.maxByOrNull { it.ascentM ?: 0 }?.takeIf { (it.ascentM ?: 0) > 0 }?.let { line("Más desnivel: +${it.ascentM} m · ${it.routeName} (${dateOf(it.startEpochMs)})") }
        if (s == Sport.BIKE) l.filter { (it.distanceKm ?: 0.0) >= 20 }.maxByOrNull { it.avgSpeedKmh ?: 0.0 }?.let { line("Más rápida (≥ 20 km): ${km(it.avgSpeedKmh)} km/h (${dateOf(it.startEpochMs)})") }
        val eq = l.groupBy { it.equipmentName ?: "Sin equipo" }.mapValues { e -> e.value.sumOf { it.distanceKm ?: 0.0 } }
        line("Por equipo: " + eq.entries.sortedByDescending { it.value }.joinToString(" · ") { "${it.key} ${km(it.value, 0)} km" })
        y += 6
    }
    line("Kilómetros por mes", h2)
    val maxKm = (1..12).maxOf { m -> list.filter { dateOf(it.startEpochMs).monthValue == m }.sumOf { it.distanceKm ?: 0.0 } }.coerceAtLeast(1.0)
    val barPaint = Paint().apply { color = android.graphics.Color.rgb(78, 163, 240) }
    (1..12).forEach { m ->
        val v = list.filter { dateOf(it.startEpochMs).monthValue == m }.sumOf { it.distanceKm ?: 0.0 }
        c.drawText(java.time.Month.of(m).getDisplayName(java.time.format.TextStyle.SHORT, ES), 40f, y + 9, body)
        c.drawRect(90f, y, 90f + (380 * v / maxKm).toFloat(), y + 11, barPaint)
        c.drawText("${km(v, 0)} km", 480f, y + 9, body)
        y += 17
    }
    y += 10
    c.drawText("Datos medidos por tus dispositivos o importados; los calculados siguen docs/FORMULAS.md.", 40f, y, muted)
    doc.finishPage(page)
    context.contentResolver.openOutputStream(uri)!!.use { doc.writeTo(it) }
    doc.close()
}
