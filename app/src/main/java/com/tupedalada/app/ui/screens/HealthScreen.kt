package com.tupedalada.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tupedalada.app.TuPedaladaApp
import com.tupedalada.app.data.db.ActivityEntity
import com.tupedalada.app.data.db.DailyHealthEntity
import com.tupedalada.app.data.db.Sport
import com.tupedalada.app.importer.excel.Formulas
import com.tupedalada.app.system.HealthConnectManager
import com.tupedalada.app.ui.components.BackBar
import com.tupedalada.app.ui.components.Banner
import com.tupedalada.app.ui.components.Label
import com.tupedalada.app.ui.components.LabeledLineChart
import com.tupedalada.app.ui.components.Legend
import com.tupedalada.app.ui.components.QualityBadge
import com.tupedalada.app.ui.components.Series
import com.tupedalada.app.ui.components.TPCard
import com.tupedalada.app.ui.dateOf
import com.tupedalada.app.ui.int
import com.tupedalada.app.ui.km
import com.tupedalada.app.ui.theme.Condensed
import com.tupedalada.app.ui.theme.TP
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Sentido de mejora de un indicador para colorear la tabla. */
private enum class Better { UP, DOWN, NEUTRAL }

private val HR = Color(0xFFE57373)
private val SLEEP = Color(0xFFB39DDB)
private val WATER = Color(0xFF4DD0E1)

/**
 * Pantalla 23 «Mi salud»: evolución personal de peso, FC en reposo, FC diaria, hidratación, pasos y
 * sueño (Health Connect, que recibe los datos del Garmin Enduro a través de Garmin Connect), tablas
 * de mejoría y rendimiento deportivo, y récords personales.
 */
@Composable
fun HealthScreen(app: TuPedaladaApp, onBack: () -> Unit, onActivity: (Long) -> Unit, onWeight: () -> Unit) {
    val db = app.db
    val health by remember { db.healthDao().all() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val weights by remember { db.weightDao().all() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val hydration by remember { db.afterActivityDao().allHydration() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val acts by remember { db.activityDao().allFlow() }.collectAsStateWithLifecycle(initialValue = emptyList())
    var days by rememberSaveable { mutableIntStateOf(90) }
    val today = LocalDate.now()
    val from = if (days > 0) today.minusDays(days.toLong() - 1) else
        listOfNotNull(health.firstOrNull()?.epochDay, weights.firstOrNull()?.epochDay).minOrNull()?.let(LocalDate::ofEpochDay) ?: today.minusDays(89)
    val axis = (from.toEpochDay()..today.toEpochDay()).toList()
    val hByDay = health.associateBy { it.epochDay }
    // Hidratación: la de Health Connect más la anotada en la app tras cada actividad.
    val appWater = hydration.groupBy { dateOf(it.epochMs).toEpochDay() }.mapValues { e -> e.value.sumOf { it.ml } }
    fun water(d: Long): Double? {
        val a = hByDay[d]?.hydrationMl; val b = appWater[d]
        return if (a == null && b == null) null else ((a ?: 0) + (b ?: 0)).toDouble()
    }
    val fmt = DateTimeFormatter.ofPattern("dd/MM/yy")
    val first = from.format(fmt)

    Column(Modifier.fillMaxSize().background(TP.Bg)) {
        BackBar("Mi salud", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            HealthConnectCard(app)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(30 to "30 días", 90 to "90 días", 365 to "1 año", 730 to "2 años", 0 to "Todo").forEach { (d, l) ->
                    FilterChip(days == d, { days = d }, { Text(l) })
                }
            }

            // Peso
            val wByDay = weights.associate { it.epochDay to it.kg }
            val wVals = axis.map { wByDay[it] }
            MetricCard("Peso", "kg", 1, wVals, TP.Bike, first, onClick = onWeight,
                extra = "Toca para anotar o corregir el peso.", trendDays = 7)

            // FC en reposo: el dato del reloj si existe; si no, la mínima del día (aproximación, «C»).
            val rest = axis.map { d -> hByDay[d]?.restingHr?.toDouble() }
            val usingMin = rest.all { it == null }
            val restVals = if (usingMin) axis.map { d -> hByDay[d]?.hrMin?.toDouble() } else rest
            MetricCard(if (usingMin) "FC mínima diaria (≈ reposo)" else "FC en reposo", "ppm", 0, restVals, HR, first, trendDays = 7,
                quality = if (usingMin) 'C' else 'M',
                extra = "Más baja = mejor forma aeróbica. Referencia general en adultos: 60–100 ppm; en personas entrenadas suele estar por debajo de 60.")

            // FC diaria: media y máxima
            val hrAvg = axis.map { hByDay[it]?.hrAvg?.toDouble() }
            val hrMax = axis.map { hByDay[it]?.hrMax?.toDouble() }
            if (hrAvg.any { it != null }) TPCard {
                Header("FC diaria", hrAvg.lastOrNull { it != null }?.let { "${int(it)} ppm media" })
                LabeledLineChart(listOf(Series(hrMax, HR.copy(alpha = 0.55f)), Series(hrAvg, HR)), first, "hoy", "Frecuencia cardíaca diaria", "ppm")
                Legend(listOf("Media del día" to HR, "Máxima del día" to HR.copy(alpha = 0.55f)))
            }

            MetricCard("Hidratación", "ml", 0, axis.map(::water), WATER, first,
                extra = "Suma de Health Connect y de lo anotado en la app después de cada actividad.")
            MetricCard("Pasos", "", 0, axis.map { hByDay[it]?.steps?.toDouble() }, TP.Walk, first, trendDays = 7)
            MetricCard("Sueño", "h", 1, axis.map { hByDay[it]?.sleepMin?.let { m -> m / 60.0 } }, SLEEP, first, trendDays = 7)

            ImprovementTable(health, weights.associate { it.epochDay to it.kg }, ::water, acts, today)
            PerformanceTable(acts, today)
            RecordsCard(acts, onActivity)
            Text("Datos de salud: Health Connect (escritos por Garmin Connect). Calculados en la app: tendencias, medias, eficiencia (metros por latido).",
                color = TP.Muted, fontSize = 11.sp)
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun HealthConnectCard(app: TuPedaladaApp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hc = app.health
    val state by hc.state.collectAsStateWithLifecycle()
    var availability by remember { mutableStateOf(hc.availability()) }
    var connected by remember { mutableStateOf<Boolean?>(null) }
    var toRequest by remember { mutableStateOf(hc.readPermissions) }
    var last by remember { mutableStateOf<Long?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        if (granted.any { it in hc.readPermissions }) scope.launch { hc.sync(); refresh++ } else refresh++
    }
    LaunchedEffect(refresh, state) {
        availability = hc.availability()
        if (availability == HealthConnectManager.Availability.AVAILABLE) {
            connected = hc.isConnected(); toRequest = hc.permissionsToRequest(); last = hc.lastSyncMs()
        } else connected = false
    }
    TPCard(borderColor = if (connected == true) TP.Walk.copy(alpha = 0.5f) else TP.Border) {
        Header("Health Connect", when {
            availability != HealthConnectManager.Availability.AVAILABLE -> "no disponible"
            connected == true -> "conectado"
            else -> "sin conectar"
        })
        when (availability) {
            HealthConnectManager.Availability.NOT_INSTALLED, HealthConnectManager.Availability.UPDATE_REQUIRED -> {
                Text(if (availability == HealthConnectManager.Availability.UPDATE_REQUIRED) "Hay que actualizar Health Connect." else "Health Connect no está instalado en este teléfono.",
                    color = TP.Muted, fontSize = 14.sp)
                Button(onClick = { runCatching { context.startActivity(hc.installIntent()) }; refresh++ }, modifier = Modifier.padding(top = 8.dp)) {
                    Text(if (availability == HealthConnectManager.Availability.UPDATE_REQUIRED) "Actualizar Health Connect" else "Instalar Health Connect")
                }
            }
            HealthConnectManager.Availability.AVAILABLE -> {
                if (connected != true) {
                    Text("Para ver la salud diaria del Garmin Enduro (peso, FC en reposo, pasos, sueño):", color = TP.Muted, fontSize = 13.sp)
                    Text("1. En la app Garmin Connect, activa Health Connect en sus aplicaciones conectadas.\n2. Pulsa «Conectar» y permite la lectura a Tu Pedalada.",
                        fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                    Button(onClick = { launcher.launch(toRequest) }, modifier = Modifier.padding(top = 8.dp)) { Text("Conectar") }
                } else {
                    Text("Última lectura: " + (last?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd/MM HH:mm")) } ?: "nunca"),
                        color = TP.Muted, fontSize = 13.sp)
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { scope.launch { hc.sync() } }, enabled = state != HealthConnectManager.State.Running) {
                            Text(if (state == HealthConnectManager.State.Running) "Leyendo…" else "Sincronizar ahora")
                        }
                        OutlinedButton(onClick = { launcher.launch(toRequest) }) { Text("Permisos") }
                    }
                    TextLink("Abrir ajustes de Health Connect") { runCatching { context.startActivity(hc.settingsIntent()) } }
                }
                when (val s = state) {
                    is HealthConnectManager.State.Failed -> Banner(s.message, TP.Warn)
                    is HealthConnectManager.State.Done -> Text("${s.days} días con datos actualizados.", color = TP.Walk, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun TextLink(text: String, onClick: () -> Unit) =
    Text(text, color = TP.Bike, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp).clickable(onClick = onClick))

@Composable
private fun Header(title: String, right: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(title); Spacer(Modifier.weight(1f))
        right?.let { Text(it, color = TP.Muted, fontSize = 12.sp) }
    }
}

/** Tarjeta de un indicador: último valor, media del periodo, gráfico con tendencia (media móvil). */
@Composable
private fun MetricCard(
    title: String, unit: String, decimals: Int, values: List<Double?>, color: Color, firstLabel: String,
    extra: String? = null, trendDays: Int = 0, quality: Char? = null, onClick: (() -> Unit)? = null,
) {
    val present = values.filterNotNull()
    TPCard(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(title)
            quality?.let { Spacer(Modifier.padding(start = 6.dp)); QualityBadge(it) }
            Spacer(Modifier.weight(1f))
        }
        if (present.isEmpty()) {
            Text("Sin datos en este periodo.", color = TP.Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
            extra?.let { Text(it, color = TP.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
            return@TPCard
        }
        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Bottom) {
            Text(km(present.last(), decimals), fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 30.sp, color = color)
            Text(" $unit  último", color = TP.Muted, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            Text("media ${km(present.average(), decimals)} $unit", color = TP.Muted, fontSize = 13.sp)
        }
        val trend = if (trendDays > 1) values.indices.map { i ->
            values.subList(maxOf(0, i - trendDays + 1), i + 1).filterNotNull().takeIf { it.isNotEmpty() }?.average()
        } else null
        LabeledLineChart(listOfNotNull(Series(values, color), trend?.let { Series(it, TP.Warn, dashed = true) }), firstLabel, "hoy",
            "Evolución de $title", unit, decimals)
        if (trend != null) Legend(listOf(title to color, "Tendencia $trendDays días" to TP.Warn))
        extra?.let { Text(it, color = TP.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
    }
}

private fun avg(xs: List<Double>): Double? = xs.takeIf { it.isNotEmpty() }?.average()

private fun monthRange(d: LocalDate) = d.withDayOfMonth(1) to d.withDayOfMonth(1).plusMonths(1)

/** Metros recorridos por latido (velocidad ÷ FC media): sube cuando mejora la forma aeróbica. */
private fun metersPerBeat(a: ActivityEntity): Double? {
    val hr = a.avgHr?.takeIf { it > 40 } ?: return null
    val mPerMin = a.avgSpeedKmh?.takeIf { it > 0 }?.let { it * 1000 / 60 }
        ?: a.avgPaceSecPerKm?.takeIf { it > 0 }?.let { 60000.0 / it }
        ?: run { val d = a.distanceKm ?: return null; val s = (a.movingSec ?: a.elapsedSec ?: return null).takeIf { it > 0 } ?: return null; d * 1000 / (s / 60.0) }
    return mPerMin / hr
}

/** Tabla de mejoría: este mes frente al anterior y al mismo mes del año pasado. */
@Composable
private fun ImprovementTable(health: List<DailyHealthEntity>, weights: Map<Long, Double>, water: (Long) -> Double?, acts: List<ActivityEntity>, today: LocalDate) {
    val periods = listOf(monthRange(today), monthRange(today.minusMonths(1)), monthRange(today.minusYears(1)))
    fun daysIn(p: Pair<LocalDate, LocalDate>) = (p.first.toEpochDay() until p.second.toEpochDay())
    fun healthAvg(p: Pair<LocalDate, LocalDate>, f: (DailyHealthEntity) -> Double?) = avg(health.filter { it.epochDay in daysIn(p) }.mapNotNull(f))
    fun actsIn(p: Pair<LocalDate, LocalDate>, s: Sport) = acts.filter { it.sport == s && dateOf(it.startEpochMs).let { d -> !d.isBefore(p.first) && d.isBefore(p.second) } }

    data class Row3(val name: String, val unit: String, val dec: Int, val better: Better, val v: List<Double?>, val fmt: ((Double) -> String)? = null)
    val rows = buildList {
        add(Row3("Peso", "kg", 1, Better.NEUTRAL, periods.map { p -> avg(daysIn(p).mapNotNull { weights[it] }) }))
        add(Row3("FC reposo", "ppm", 0, Better.DOWN, periods.map { p -> healthAvg(p) { it.restingHr?.toDouble() ?: it.hrMin?.toDouble() } }))
        add(Row3("Pasos/día", "", 0, Better.UP, periods.map { p -> healthAvg(p) { it.steps?.toDouble() } }))
        add(Row3("Sueño/día", "h", 1, Better.UP, periods.map { p -> healthAvg(p) { it.sleepMin?.let { m -> m / 60.0 } } }))
        add(Row3("Hidratación/día", "ml", 0, Better.UP, periods.map { p -> avg(daysIn(p).mapNotNull(water)) }))
        add(Row3("Km bici", "km", 0, Better.UP, periods.map { p -> actsIn(p, Sport.BIKE).sumOf { it.distanceKm ?: 0.0 }.takeIf { it > 0 } }))
        add(Row3("Vel. media bici", "km/h", 1, Better.UP, periods.map { p -> avg(actsIn(p, Sport.BIKE).mapNotNull { it.avgSpeedKmh }) }))
        add(Row3("Km a pie", "km", 0, Better.UP, periods.map { p -> (actsIn(p, Sport.RUN) + actsIn(p, Sport.WALK)).sumOf { it.distanceKm ?: 0.0 }.takeIf { it > 0 } }))
        add(Row3("Ritmo carrera", "/km", 0, Better.DOWN, periods.map { p -> avg(actsIn(p, Sport.RUN).mapNotNull { it.avgPaceSecPerKm?.toDouble() }) },
            fmt = { Formulas.formatPace(it.toInt()) }))
        add(Row3("FC media bici", "ppm", 0, Better.NEUTRAL, periods.map { p -> avg(actsIn(p, Sport.BIKE).mapNotNull { it.avgHr?.toDouble() }) }))
        add(Row3("Eficiencia bici", "m/latido", 2, Better.UP, periods.map { p -> avg(actsIn(p, Sport.BIKE).mapNotNull(::metersPerBeat)) }))
        add(Row3("Eficiencia a pie", "m/latido", 2, Better.UP, periods.map { p -> avg((actsIn(p, Sport.RUN) + actsIn(p, Sport.WALK)).mapNotNull(::metersPerBeat)) }))
    }.filter { r -> r.v.any { it != null } }

    TPCard {
        Label("Tabla de mejoría")
        Text("Medias mensuales. Verde = mejora; rojo = empeora (respecto a la columna).", color = TP.Muted, fontSize = 11.sp)
        Spacer(Modifier.height(8.dp))
        val mf = DateTimeFormatter.ofPattern("MMM yy", com.tupedalada.app.ui.ES)
        Row(Modifier.fillMaxWidth()) {
            Text("", Modifier.weight(1.5f))
            periods.forEach { p -> Text(p.first.format(mf), Modifier.weight(1f), color = TP.Muted, fontSize = 11.sp, textAlign = TextAlign.End) }
        }
        if (rows.isEmpty()) Text("Aún no hay datos suficientes.", color = TP.Muted)
        rows.forEach { r ->
            Row(Modifier.fillMaxWidth().padding(top = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1.5f)) {
                    Text(r.name, fontSize = 13.sp)
                    if (r.unit.isNotBlank()) Text(r.unit, color = TP.Muted, fontSize = 10.sp)
                }
                r.v.forEachIndexed { i, v ->
                    val cur = r.v[0]
                    val color = if (i == 0 || v == null || cur == null || r.better == Better.NEUTRAL || kotlin.math.abs(cur - v) < 1e-9) TP.Text
                    else if ((cur > v) == (r.better == Better.UP)) TP.Walk else TP.Error
                    val text = v?.let { r.fmt?.invoke(it) ?: km(it, r.dec) } ?: "—"
                    Text(text, Modifier.weight(1f), fontSize = 13.sp, textAlign = TextAlign.End,
                        fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal, color = if (i == 0) TP.Text else color.copy(alpha = if (color == TP.Text) 0.7f else 1f))
                }
            }
        }
        Text("El color de las columnas anteriores indica si el mes actual mejora respecto a ellas.", color = TP.Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

/** Rendimiento de los últimos 6 meses por modalidad. */
@Composable
private fun PerformanceTable(acts: List<ActivityEntity>, today: LocalDate) {
    var sport by rememberSaveable { mutableStateOf(Sport.BIKE) }
    val months = (5 downTo 0).map { today.minusMonths(it.toLong()).withDayOfMonth(1) }
    TPCard {
        Label("Rendimiento por meses")
        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Sport.entries.forEach { s -> FilterChip(sport == s, { sport = s }, { Text(TP.sportName(s)) }) }
        }
        val rows = months.map { m ->
            val l = acts.filter { it.sport == sport && dateOf(it.startEpochMs).let { d -> !d.isBefore(m) && d.isBefore(m.plusMonths(1)) } }
            m to l
        }
        val eff = rows.map { (_, l) -> avg(l.mapNotNull(::metersPerBeat)) }
        if (eff.count { it != null } >= 2) {
            LabeledLineChart(listOf(Series(eff, TP.sport(sport))), months.first().format(DateTimeFormatter.ofPattern("MMM", com.tupedalada.app.ui.ES)), "este mes",
                "Eficiencia aeróbica por mes", "m/latido", 2, height = 110.dp)
            Text("Eficiencia: metros recorridos por cada latido (velocidad ÷ FC media). Si sube, mejora tu forma.", color = TP.Muted, fontSize = 11.sp)
            Spacer(Modifier.height(8.dp))
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("Mes" to 1f, "Act." to 0.7f, "Km" to 0.9f, (if (sport == Sport.BIKE) "km/h" else "Ritmo") to 1f, "FC" to 0.7f, "m/lat" to 0.8f).forEach { (t, w) ->
                Text(t, Modifier.weight(w), color = TP.Muted, fontSize = 11.sp, textAlign = if (t == "Mes") TextAlign.Start else TextAlign.End)
            }
        }
        rows.forEachIndexed { i, (m, l) ->
            Row(Modifier.fillMaxWidth().padding(top = 5.dp)) {
                Text(m.format(DateTimeFormatter.ofPattern("MMM yy", com.tupedalada.app.ui.ES)), Modifier.weight(1f), fontSize = 13.sp)
                Text("${l.size}", Modifier.weight(0.7f), fontSize = 13.sp, textAlign = TextAlign.End)
                Text(km(l.sumOf { it.distanceKm ?: 0.0 }, 0), Modifier.weight(0.9f), fontSize = 13.sp, textAlign = TextAlign.End, fontWeight = FontWeight.SemiBold)
                val speed = if (sport == Sport.BIKE) avg(l.mapNotNull { it.avgSpeedKmh })?.let { km(it) }
                else avg(l.mapNotNull { it.avgPaceSecPerKm?.toDouble() })?.let { Formulas.formatPace(it.toInt()) }
                Text(speed ?: "—", Modifier.weight(1f), fontSize = 13.sp, textAlign = TextAlign.End)
                Text(avg(l.mapNotNull { it.avgHr?.toDouble() })?.let { int(it) } ?: "—", Modifier.weight(0.7f), fontSize = 13.sp, textAlign = TextAlign.End)
                Text(eff[i]?.let { km(it, 2) } ?: "—", Modifier.weight(0.8f), fontSize = 13.sp, textAlign = TextAlign.End)
            }
        }
    }
}

/** Récords personales por modalidad (toca uno para abrir la actividad). */
@Composable
private fun RecordsCard(acts: List<ActivityEntity>, onActivity: (Long) -> Unit) {
    TPCard {
        Label("Récords personales")
        Sport.entries.forEach { s ->
            val l = acts.filter { it.sport == s }
            if (l.isEmpty()) return@forEach
            Text(TP.sportName(s), color = TP.sport(s), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
            val recs = buildList {
                l.maxByOrNull { it.distanceKm ?: 0.0 }?.takeIf { (it.distanceKm ?: 0.0) > 0 }?.let { add(Triple("Más larga", "${km(it.distanceKm, 1)} km", it)) }
                if (s == Sport.BIKE) l.filter { (it.distanceKm ?: 0.0) >= 20 }.maxByOrNull { it.avgSpeedKmh ?: 0.0 }?.takeIf { it.avgSpeedKmh != null }
                    ?.let { add(Triple("Más rápida (≥ 20 km)", "${km(it.avgSpeedKmh)} km/h", it)) }
                else l.filter { (it.distanceKm ?: 0.0) >= 5 && (it.avgPaceSecPerKm ?: 0) > 0 }.minByOrNull { it.avgPaceSecPerKm!! }
                    ?.let { add(Triple("Mejor ritmo (≥ 5 km)", "${Formulas.formatPace(it.avgPaceSecPerKm)} /km", it)) }
                l.maxByOrNull { it.ascentM ?: 0 }?.takeIf { (it.ascentM ?: 0) > 0 }?.let { add(Triple("Más desnivel", "${int(it.ascentM)} m", it)) }
                l.maxByOrNull { it.movingSec ?: it.elapsedSec ?: 0 }?.takeIf { (it.movingSec ?: it.elapsedSec ?: 0) > 0 }
                    ?.let { add(Triple("Más tiempo", Formulas.formatDuration(it.movingSec ?: it.elapsedSec), it)) }
            }
            recs.forEach { (name, value, a) ->
                Row(Modifier.fillMaxWidth().clickable { onActivity(a.id) }.padding(vertical = 5.dp)) {
                    Text(name, Modifier.weight(1f), fontSize = 13.sp)
                    Text(dateOf(a.startEpochMs).format(DateTimeFormatter.ofPattern("dd/MM/yy")) + "   ", color = TP.Muted, fontSize = 12.sp)
                    Text(value, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }
        }
    }
}
