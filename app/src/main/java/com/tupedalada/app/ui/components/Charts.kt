package com.tupedalada.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tupedalada.app.ui.theme.TP

/** Una serie de un gráfico de líneas. Los valores null son huecos (sin dato): no se interpolan. */
data class Series(val values: List<Double?>, val color: Color, val dashed: Boolean = false, val fill: Boolean = false)

/** Media móvil simple para suavizar (preferencia de gráficos). Mantiene los huecos. */
fun smooth(values: List<Double?>, window: Int): List<Double?> {
    if (window <= 1) return values
    return values.indices.map { i ->
        if (values[i] == null) null
        else {
            val from = maxOf(0, i - window / 2); val to = minOf(values.size - 1, i + window / 2)
            val xs = (from..to).mapNotNull { values[it] }
            if (xs.isEmpty()) null else xs.average()
        }
    }
}

/**
 * Gráfico de líneas con varias series, cada una con su propia escala vertical (para comparar
 * variables de unidades distintas). [cursor] dibuja una línea vertical (0–1).
 */
@Composable
fun LineChart(
    series: List<Series>,
    modifier: Modifier = Modifier,
    height: Dp = 160.dp,
    description: String,
    cursor: Float? = null,
    independentScales: Boolean = true,
) {
    Canvas(modifier.fillMaxWidth().height(height).semantics { contentDescription = description }) {
        val w = size.width; val h = size.height
        val pad = 6f
        for (k in 0..2) {
            val y = pad + (h - 2 * pad) * k / 2f
            drawLine(TP.Border, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        }
        val all = series.flatMap { it.values.filterNotNull() }
        val gMin = all.minOrNull() ?: 0.0; val gMax = all.maxOrNull() ?: 1.0
        series.forEach { s ->
            val vs = s.values
            if (vs.size < 2) return@forEach
            val mn = if (independentScales) vs.filterNotNull().minOrNull() ?: return@forEach else gMin
            val mx = if (independentScales) vs.filterNotNull().maxOrNull() ?: return@forEach else gMax
            val span = (mx - mn).takeIf { it > 1e-9 } ?: 1.0
            fun x(i: Int) = i * w / (vs.size - 1)
            fun y(v: Double) = (h - pad - (v - mn) / span * (h - 2 * pad)).toFloat()
            val path = Path(); var started = false
            vs.forEachIndexed { i, v ->
                if (v == null) { started = false; return@forEachIndexed }
                if (!started) { path.moveTo(x(i), y(v)); started = true } else path.lineTo(x(i), y(v))
            }
            if (s.fill) {
                val area = Path()
                val firstIdx = vs.indexOfFirst { it != null }; val lastIdx = vs.indexOfLast { it != null }
                area.moveTo(x(firstIdx), h)
                vs.forEachIndexed { i, v -> if (v != null) area.lineTo(x(i), y(v)) }
                area.lineTo(x(lastIdx), h); area.close()
                drawPath(area, s.color.copy(alpha = 0.18f))
            }
            drawPath(path, s.color, style = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round,
                pathEffect = if (s.dashed) PathEffect.dashPathEffect(floatArrayOf(14f, 10f)) else null))
        }
        cursor?.let { c -> val cx = c.coerceIn(0f, 1f) * w; drawLine(TP.Text, Offset(cx, 0f), Offset(cx, h), strokeWidth = 3f) }
    }
}

/** Barras verticales; [labels] debajo de cada barra. */
@Composable
fun BarChart(values: List<Double>, colors: List<Color>, labels: List<String>, description: String, height: Dp = 120.dp) {
    val max = (values.maxOrNull() ?: 0.0).coerceAtLeast(1e-9)
    Column(Modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(height).semantics { contentDescription = description }) {
            val n = values.size.coerceAtLeast(1)
            val gap = 8f
            val bw = (size.width - gap * (n - 1)) / n
            values.forEachIndexed { i, v ->
                val bh = if (v <= 0) 4f else (v / max * (size.height - 4)).toFloat().coerceAtLeast(4f)
                drawRoundRect(if (v <= 0) TP.Border else colors.getOrElse(i) { colors.last() },
                    topLeft = Offset(i * (bw + gap), size.height - bh), size = Size(bw, bh), cornerRadius = CornerRadius(8f, 8f))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i, l ->
                Text(l, Modifier.weight(1f), color = TP.Muted, fontSize = 10.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1)
                if (i < labels.size - 1) Spacer(Modifier.width(2.dp))
            }
        }
    }
}

/** Leyenda sencilla: punto de color + texto. */
@Composable
fun Legend(items: List<Pair<String, Color>>) {
    Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)) {
        items.forEach { (t, c) ->
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Box(Modifier.width(10.dp).height(10.dp).background(c, androidx.compose.foundation.shape.RoundedCornerShape(3.dp)))
                Spacer(Modifier.width(5.dp)); Text(t, color = TP.Muted, fontSize = 12.sp)
            }
        }
    }
}

/** Porción de un gráfico circular. */
data class Slice(val label: String, val value: Double, val color: Color)

/** Paleta para porciones sin color propio (equipos, años…): distinguible sobre fondo oscuro. */
val SlicePalette = listOf(
    Color(0xFF4EA3F0), Color(0xFFF2994A), Color(0xFF6CC59A), Color(0xFFE57399), Color(0xFFB39DDB),
    Color(0xFFF5C26B), Color(0xFF4DD0E1), Color(0xFFA1887F), Color(0xFF90A4AE), Color(0xFFDCE775),
)

/**
 * Gráfico circular tipo anillo con el total en el centro y la leyenda con valor y porcentaje.
 * Las porciones menores del 3 % se agrupan en «Otros» para que se lean.
 */
@Composable
fun DonutChart(
    slices: List<Slice>,
    centerValue: String,
    centerLabel: String,
    description: String,
    unit: String = "km",
    size: Dp = 150.dp,
    format: (Double) -> String = { com.tupedalada.app.ui.km(it) },
) {
    val total = slices.sumOf { it.value }
    val shown = run {
        val big = slices.filter { total > 0 && it.value / total >= 0.03 }.sortedByDescending { it.value }
        val rest = slices.filter { total > 0 && it.value / total < 0.03 }.sumOf { it.value }
        if (rest > 0) big + Slice("Otros", rest, TP.Muted) else big
    }
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Box(Modifier.width(size).height(size), contentAlignment = androidx.compose.ui.Alignment.Center) {
            Canvas(Modifier.width(size).height(size).semantics { contentDescription = description }) {
                val stroke = this.size.minDimension * 0.18f
                val d = this.size.minDimension - stroke
                val tl = Offset((this.size.width - d) / 2, (this.size.height - d) / 2)
                if (total <= 0) {
                    drawArc(TP.Border, 0f, 360f, false, tl, Size(d, d), style = Stroke(stroke))
                } else {
                    var start = -90f
                    shown.forEach { s ->
                        val sweep = (s.value / total * 360f).toFloat()
                        drawArc(s.color, start, (sweep - 1.5f).coerceAtLeast(0.5f), false, tl, Size(d, d), style = Stroke(stroke, cap = StrokeCap.Butt))
                        start += sweep
                    }
                }
            }
            Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                Text(centerValue, color = TP.Text, fontSize = 20.sp, fontFamily = com.tupedalada.app.ui.theme.Condensed,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                Text(centerLabel, color = TP.Muted, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
            if (shown.isEmpty()) Text("Sin datos en este periodo", color = TP.Muted, fontSize = 13.sp)
            shown.forEach { s ->
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Box(Modifier.width(10.dp).height(10.dp).background(s.color, androidx.compose.foundation.shape.RoundedCornerShape(3.dp)))
                    Spacer(Modifier.width(6.dp))
                    Text(s.label, Modifier.weight(1f), color = TP.Text, fontSize = 13.sp, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text("${format(s.value)} $unit", color = TP.Text, fontSize = 13.sp)
                    Text("  ${(s.value / total * 100).toInt()} %", color = TP.Muted, fontSize = 12.sp)
                }
            }
        }
    }
}

/**
 * Barras agrupadas: cada grupo tiene una barra por serie (p. ej. este año frente al anterior).
 * [groups][g][s] = valor de la serie s en el grupo g.
 */
@Composable
fun GroupedBarChart(groups: List<List<Double>>, colors: List<Color>, labels: List<String>, description: String, height: Dp = 140.dp) {
    val max = groups.flatten().maxOrNull()?.coerceAtLeast(1e-9) ?: 1.0
    Column(Modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(height).semantics { contentDescription = description }) {
            val n = groups.size.coerceAtLeast(1)
            val groupGap = 10f
            val gw = (size.width - groupGap * (n - 1)) / n
            for (k in 1..3) {
                val y = size.height * k / 4f
                drawLine(TP.Border, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            }
            groups.forEachIndexed { g, vals ->
                val m = vals.size.coerceAtLeast(1)
                val bw = (gw - 2f * (m - 1)) / m
                vals.forEachIndexed { s, v ->
                    val bh = if (v <= 0) 0f else (v / max * (size.height - 2)).toFloat().coerceAtLeast(3f)
                    if (bh > 0) drawRoundRect(colors.getOrElse(s) { colors.last() },
                        topLeft = Offset(g * (gw + groupGap) + s * (bw + 2f), size.height - bh), size = Size(bw, bh), cornerRadius = CornerRadius(5f, 5f))
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEach { l -> Text(l, Modifier.weight(1f), color = TP.Muted, fontSize = 10.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1) }
        }
    }
}

/** Barras apiladas: [stacks][g] = lista de (valor, color) de abajo arriba. */
@Composable
fun StackedBarChart(stacks: List<List<Pair<Double, Color>>>, labels: List<String>, description: String, height: Dp = 140.dp) {
    val max = stacks.maxOfOrNull { st -> st.sumOf { it.first } }?.coerceAtLeast(1e-9) ?: 1.0
    Column(Modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(height).semantics { contentDescription = description }) {
            val n = stacks.size.coerceAtLeast(1)
            val gap = 8f
            val bw = (size.width - gap * (n - 1)) / n
            stacks.forEachIndexed { i, st ->
                var top = size.height
                st.forEach { (v, c) ->
                    if (v <= 0) return@forEach
                    val bh = (v / max * (size.height - 2)).toFloat()
                    drawRect(c, topLeft = Offset(i * (bw + gap), top - bh), size = Size(bw, bh))
                    top -= bh
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEach { l -> Text(l, Modifier.weight(1f), color = TP.Muted, fontSize = 10.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1) }
        }
    }
}

/** Línea pequeña de tendencia (sin ejes) para tarjetas. */
@Composable
fun Sparkline(values: List<Double?>, color: Color, modifier: Modifier = Modifier, height: Dp = 36.dp) {
    LineChart(listOf(Series(values, color, fill = true)), modifier, height = height, description = "Tendencia", independentScales = true)
}

/** Gráfico de líneas con escala común, valores mínimo y máximo rotulados y fechas extremas. */
@Composable
fun LabeledLineChart(series: List<Series>, firstLabel: String, lastLabel: String, description: String, unit: String, decimals: Int = 0, height: Dp = 150.dp) {
    val all = series.flatMap { it.values.filterNotNull() }
    Column(Modifier.fillMaxWidth()) {
        if (all.isNotEmpty()) Row(Modifier.fillMaxWidth()) {
            Text("máx. ${com.tupedalada.app.ui.km(all.max(), decimals)} $unit", color = TP.Muted, fontSize = 11.sp)
            Spacer(Modifier.weight(1f))
            Text("mín. ${com.tupedalada.app.ui.km(all.min(), decimals)} $unit", color = TP.Muted, fontSize = 11.sp)
        }
        LineChart(series, height = height, description = description, independentScales = false)
        Row(Modifier.fillMaxWidth()) {
            Text(firstLabel, color = TP.Muted, fontSize = 11.sp)
            Spacer(Modifier.weight(1f))
            Text(lastLabel, color = TP.Muted, fontSize = 11.sp)
        }
    }
}
