package com.tupedalada.app.ui.screens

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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tupedalada.app.data.db.ActivityEntity
import com.tupedalada.app.data.db.AppDatabase
import com.tupedalada.app.data.db.EquipmentEntity
import com.tupedalada.app.data.db.Sport
import com.tupedalada.app.ui.ES
import com.tupedalada.app.ui.components.BackBar
import com.tupedalada.app.ui.components.DonutChart
import com.tupedalada.app.ui.components.GroupedBarChart
import com.tupedalada.app.ui.components.Label
import com.tupedalada.app.ui.components.Legend
import com.tupedalada.app.ui.components.ProgressBar
import com.tupedalada.app.ui.components.Slice
import com.tupedalada.app.ui.components.SlicePalette
import com.tupedalada.app.ui.components.StackedBarChart
import com.tupedalada.app.ui.components.TPCard
import com.tupedalada.app.ui.dateOf
import com.tupedalada.app.ui.hours
import com.tupedalada.app.ui.int
import com.tupedalada.app.ui.km
import com.tupedalada.app.ui.theme.Condensed
import com.tupedalada.app.ui.theme.TP
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle

private enum class Scope { MONTH, YEAR, ALL }

/** Totales de un conjunto de actividades. */
private data class Totals(val km: Double, val count: Int, val sec: Long, val ascent: Int)

private fun List<ActivityEntity>.totals() = Totals(
    sumOf { it.distanceKm ?: 0.0 }, size, sumOf { (it.movingSec ?: it.elapsedSec ?: 0).toLong() }, sumOf { it.ascentM ?: 0 },
)

/**
 * Pantalla 22: kilometraje con gráficos circulares (por modalidad y por equipo), comparativa con el
 * periodo anterior y con el mismo periodo del año anterior, barras por mes o por año y uso de equipos.
 */
@Composable
fun StatsScreen(db: AppDatabase, onBack: () -> Unit) {
    val all by remember { db.activityDao().allFlow() }.collectAsStateWithLifecycle(initialValue = null)
    val equipment by remember { db.equipmentDao().all() }.collectAsStateWithLifecycle(initialValue = emptyList())
    var scope by rememberSaveable { mutableStateOf(Scope.MONTH) }
    var anchor by rememberSaveable { mutableStateOf(LocalDate.now().withDayOfMonth(1).toEpochDay()) }
    var sport by rememberSaveable { mutableStateOf<Sport?>(null) }
    val start = LocalDate.ofEpochDay(anchor)

    Column(Modifier.fillMaxSize().background(TP.Bg)) {
        BackBar("Estadísticas", onBack)
        val acts = all ?: run { Text("Cargando…", color = TP.Muted, modifier = Modifier.padding(16.dp)); return@Column }
        val bySport = if (sport == null) acts else acts.filter { it.sport == sport }
        fun inRange(from: LocalDate, to: LocalDate) = bySport.filter { val d = dateOf(it.startEpochMs); !d.isBefore(from) && d.isBefore(to) }
        val (from, to) = when (scope) {
            Scope.MONTH -> start to start.plusMonths(1)
            Scope.YEAR -> start.withDayOfYear(1) to start.withDayOfYear(1).plusYears(1)
            Scope.ALL -> LocalDate.of(1970, 1, 1) to LocalDate.now().plusDays(1)
        }
        val cur = inRange(from, to)
        val prev = when (scope) {
            Scope.MONTH -> inRange(from.minusMonths(1), from)
            Scope.YEAR -> inRange(from.minusYears(1), from)
            Scope.ALL -> null
        }
        val lastYear = if (scope == Scope.MONTH) inRange(from.minusYears(1), to.minusYears(1)) else null
        val label = when (scope) {
            Scope.MONTH -> start.format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", ES)).replaceFirstChar { it.uppercase() }
            Scope.YEAR -> start.year.toString()
            Scope.ALL -> "Todo el histórico"
        }

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(scope == Scope.MONTH, { scope = Scope.MONTH }, { Text("Mes") })
                FilterChip(scope == Scope.YEAR, { scope = Scope.YEAR }, { Text("Año") })
                FilterChip(scope == Scope.ALL, { scope = Scope.ALL }, { Text("Todo") })
            }
            if (scope != Scope.ALL) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = { anchor = (if (scope == Scope.MONTH) start.minusMonths(1) else start.minusYears(1)).toEpochDay() }) { Text("◀") }
                Text(label, Modifier.weight(1f), textAlign = TextAlign.Center, fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                val next = if (scope == Scope.MONTH) start.plusMonths(1) else start.plusYears(1).withDayOfYear(1)
                FilledTonalButton(onClick = { anchor = next.toEpochDay() }, enabled = !next.isAfter(LocalDate.now())) { Text("▶") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(sport == null, { sport = null }, { Text("Todas") })
                Sport.entries.forEach { s -> FilterChip(sport == s, { sport = s }, { Text(TP.sportName(s)) }) }
            }

            SummaryCard(cur.totals(), prev?.totals(), lastYear?.totals(), scope)

            if (sport == null) TPCard {
                Label("Kilómetros por modalidad")
                Spacer(Modifier.height(10.dp))
                val t = cur.totals()
                DonutChart(
                    Sport.entries.map { s -> Slice(TP.sportName(s), cur.filter { it.sport == s }.sumOf { it.distanceKm ?: 0.0 }, TP.sport(s)) }.filter { it.value > 0 },
                    km(t.km, 0), "km", "Kilómetros por modalidad en $label",
                )
                Spacer(Modifier.height(12.dp))
                Label("Tiempo por modalidad")
                Spacer(Modifier.height(10.dp))
                DonutChart(
                    Sport.entries.map { s -> Slice(TP.sportName(s), cur.filter { it.sport == s }.sumOf { (it.movingSec ?: it.elapsedSec ?: 0).toDouble() } / 3600.0, TP.sport(s)) }.filter { it.value > 0 },
                    hours(t.sec), "h:min", "Horas por modalidad en $label", unit = "h", size = 120.dp,
                )
            }

            TPCard {
                Label("Kilómetros por equipo")
                Spacer(Modifier.height(10.dp))
                val byEq = cur.groupBy { it.equipmentName ?: "Sin equipo" }.mapValues { e -> e.value.sumOf { it.distanceKm ?: 0.0 } }
                    .entries.sortedByDescending { it.value }
                DonutChart(
                    byEq.mapIndexed { i, e -> Slice(e.key, e.value, if (e.key == "Sin equipo") TP.Border else SlicePalette[i % SlicePalette.size]) }.filter { it.value > 0 },
                    byEq.size.toString(), if (byEq.size == 1) "equipo" else "equipos", "Kilómetros por equipo en $label",
                )
            }

            ChartsByPeriod(bySport, cur, scope, from)

            TPCard {
                Label("Uso de equipos")
                Text("Km en el periodo · total acumulado (incluye km previos) · vida útil", color = TP.Muted, fontSize = 11.sp)
                val relevant = equipment.filter { sport == null || it.sport == sport }
                    .map { e -> e to (cur.filter { it.equipmentName == e.name }.sumOf { it.distanceKm ?: 0.0 }) }
                    .filter { (e, k) -> k > 0 || e.status != "RETIRED" }
                    .sortedByDescending { it.second }
                if (relevant.isEmpty()) Text("Sin equipos registrados.", color = TP.Muted)
                relevant.forEach { (e, k) -> EquipmentUseRow(e, k, acts) }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SummaryCard(t: Totals, prev: Totals?, lastYear: Totals?, scope: Scope) {
    TPCard {
        Row {
            Column(Modifier.weight(1f)) { Text(km(t.km, 0), fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 34.sp); Text("km", color = TP.Muted, fontSize = 12.sp) }
            Column(Modifier.weight(1f)) { Text(int(t.count), fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 26.sp); Text("actividades", color = TP.Muted, fontSize = 12.sp) }
            Column(Modifier.weight(1f)) { Text(hours(t.sec), fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 26.sp); Text("h:min", color = TP.Muted, fontSize = 12.sp) }
            Column(Modifier.weight(1f)) { Text(int(t.ascent), fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 26.sp); Text("m desnivel", color = TP.Muted, fontSize = 12.sp) }
        }
        if (prev != null || lastYear != null) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth()) {
                Text("", Modifier.weight(1.4f))
                listOf("km", "act.", "tiempo", "desnivel").forEach { Text(it, Modifier.weight(1f), color = TP.Muted, fontSize = 11.sp, textAlign = TextAlign.End) }
            }
            prev?.let { CompareRow(if (scope == Scope.MONTH) "vs. mes anterior" else "vs. año anterior", t, it) }
            lastYear?.let { CompareRow("vs. mismo mes del año pasado", t, it) }
        }
    }
}

@Composable
private fun CompareRow(label: String, t: Totals, o: Totals) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Text(label, Modifier.weight(1.4f), fontSize = 12.sp)
        listOf(t.km to o.km, t.count.toDouble() to o.count.toDouble(), t.sec.toDouble() to o.sec.toDouble(), t.ascent.toDouble() to o.ascent.toDouble()).forEach { (a, b) ->
            Text(pct(a, b), Modifier.weight(1f), fontSize = 12.sp, textAlign = TextAlign.End,
                color = when { b <= 0 -> TP.Muted; a >= b -> TP.Walk; else -> TP.Error }, fontWeight = FontWeight.SemiBold)
        }
    }
}

private fun pct(a: Double, b: Double): String {
    if (b <= 0) return if (a > 0) "nuevo" else "—"
    val p = ((a - b) / b * 100).toInt()
    return (if (p >= 0) "+" else "−") + kotlin.math.abs(p) + " %"
}

@Composable
private fun ChartsByPeriod(bySport: List<ActivityEntity>, cur: List<ActivityEntity>, scope: Scope, from: LocalDate) {
    TPCard {
        when (scope) {
            Scope.MONTH -> {
                Label("Kilómetros por día")
                Spacer(Modifier.height(8.dp))
                val days = (1..from.lengthOfMonth()).map { from.withDayOfMonth(it) }
                StackedBarChart(
                    days.map { d -> Sport.entries.map { s -> cur.filter { it.sport == s && dateOf(it.startEpochMs) == d }.sumOf { it.distanceKm ?: 0.0 } to TP.sport(s) } },
                    days.map { if (it.dayOfMonth == 1 || it.dayOfMonth % 5 == 0) it.dayOfMonth.toString() else "" },
                    "Kilómetros por día del mes",
                )
            }
            Scope.YEAR -> {
                val y = from.year
                fun monthKm(year: Int, m: Int) = bySport.filter { val d = dateOf(it.startEpochMs); d.year == year && d.monthValue == m }.sumOf { it.distanceKm ?: 0.0 }
                val cy = (1..12).map { monthKm(y, it) }
                val py = (1..12).map { monthKm(y - 1, it) }
                Label("Kilómetros por mes: $y frente a ${y - 1}")
                Spacer(Modifier.height(8.dp))
                GroupedBarChart((0..11).map { listOf(py[it], cy[it]) }, listOf(TP.Muted, TP.Bike),
                    (1..12).map { Month.of(it).getDisplayName(TextStyle.NARROW, ES).uppercase() }, "Kilómetros por mes comparados con el año anterior")
                Spacer(Modifier.height(6.dp))
                Legend(listOf("${y - 1}" to TP.Muted, "$y" to TP.Bike))
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text("Mes", Modifier.weight(1f), color = TP.Muted, fontSize = 11.sp)
                    Text("${y - 1}", Modifier.weight(1f), color = TP.Muted, fontSize = 11.sp, textAlign = TextAlign.End)
                    Text("$y", Modifier.weight(1f), color = TP.Muted, fontSize = 11.sp, textAlign = TextAlign.End)
                    Text("Dif.", Modifier.weight(1f), color = TP.Muted, fontSize = 11.sp, textAlign = TextAlign.End)
                }
                (0..11).forEach { i ->
                    if (cy[i] > 0 || py[i] > 0) Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Text(Month.of(i + 1).getDisplayName(TextStyle.SHORT, ES).replaceFirstChar { it.uppercase() }, Modifier.weight(1f), fontSize = 13.sp)
                        Text(km(py[i], 0), Modifier.weight(1f), fontSize = 13.sp, textAlign = TextAlign.End, color = TP.Muted)
                        Text(km(cy[i], 0), Modifier.weight(1f), fontSize = 13.sp, textAlign = TextAlign.End, fontWeight = FontWeight.SemiBold)
                        Text(pct(cy[i], py[i]), Modifier.weight(1f), fontSize = 12.sp, textAlign = TextAlign.End,
                            color = when { py[i] <= 0 -> TP.Muted; cy[i] >= py[i] -> TP.Walk; else -> TP.Error })
                    }
                }
            }
            Scope.ALL -> {
                val years = bySport.map { dateOf(it.startEpochMs).year }.distinct().sorted()
                Label("Kilómetros por año")
                Spacer(Modifier.height(8.dp))
                StackedBarChart(
                    years.map { y -> Sport.entries.map { s -> bySport.filter { it.sport == s && dateOf(it.startEpochMs).year == y }.sumOf { it.distanceKm ?: 0.0 } to TP.sport(s) } },
                    years.map { "'" + (it % 100).toString().padStart(2, '0') }, "Kilómetros por año y modalidad",
                )
                Spacer(Modifier.height(6.dp))
                Legend(Sport.entries.map { TP.sportName(it) to TP.sport(it) })
                Spacer(Modifier.height(10.dp))
                years.reversed().forEach { y ->
                    val l = bySport.filter { dateOf(it.startEpochMs).year == y }
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Text("$y", Modifier.weight(1f), fontSize = 13.sp)
                        Text("${l.size} act.", Modifier.weight(1f), fontSize = 13.sp, color = TP.Muted, textAlign = TextAlign.End)
                        Text("${km(l.sumOf { it.distanceKm ?: 0.0 }, 0)} km", Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
                    }
                }
            }
        }
    }
}

@Composable
private fun EquipmentUseRow(e: EquipmentEntity, periodKm: Double, all: List<ActivityEntity>) {
    val total = e.initialKm + all.filter { it.equipmentName == e.name }.sumOf { it.distanceKm ?: 0.0 }
    Column(Modifier.padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(e.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = if (e.status == "RETIRED") TP.Muted else TP.Text)
            Text("${km(periodKm, 0)} km", fontSize = 13.sp)
            Text("  ·  ${km(total, 0)} km", fontSize = 13.sp, color = TP.Muted)
        }
        e.lifeKm?.takeIf { it > 0 }?.let { life ->
            val f = (total / life).toFloat()
            Spacer(Modifier.height(4.dp))
            ProgressBar(f.coerceAtMost(1f), when { f >= 1f -> TP.Error; f >= 0.8f -> TP.Warn; else -> TP.sport(e.sport) })
            Text("${(f * 100).toInt()} % de ${km(life, 0)} km de vida útil", color = TP.Muted, fontSize = 11.sp)
        }
    }
}

