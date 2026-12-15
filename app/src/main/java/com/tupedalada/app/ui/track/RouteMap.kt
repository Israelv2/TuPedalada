package com.tupedalada.app.ui.track

import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.tupedalada.app.ui.theme.TP
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/** Un tramo del recorrido para dibujar: puntos (lat, lon) y su color. */
data class RouteSegment(val points: List<Pair<Double, Double>>, val color: Color)

/**
 * Mapa MapLibre con teselas de OpenStreetMap (OpenFreeMap). Dibuja el recorrido por tramos de
 * color, marca inicio y fin, y una posición móvil para la reproducción.
 */
@Composable
fun RouteMap(
    segments: List<RouteSegment>,
    position: Pair<Double, Double>?,
    styleUrl: String,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    onStyleError: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context).also { mv ->
            mv.onCreate(null)
            // Sin conexión el estilo no carga: se avisa para mostrar el recorrido sin mapa de fondo.
            mv.addOnDidFailLoadingMapListener { _ -> onStyleError() }
        }
    }
    var style by remember { mutableStateOf<Style?>(null) }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var fitted by remember { mutableStateOf(false) }

    DisposableEffect(lifecycle, mapView) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs)
            mapView.onPause(); mapView.onStop(); mapView.onDestroy()
        }
    }

    LaunchedEffect(styleUrl) {
        style = null; fitted = false
        mapView.getMapAsync { m ->
            map = m
            m.uiSettings.isRotateGesturesEnabled = false
            if (!interactive) m.uiSettings.setAllGesturesEnabled(false)
            m.setStyle(Style.Builder().fromUri(styleUrl)) { s ->
                s.addSource(GeoJsonSource(SRC_ROUTE, FeatureCollection.fromFeatures(emptyList<Feature>())))
                s.addSource(GeoJsonSource(SRC_ENDS, FeatureCollection.fromFeatures(emptyList<Feature>())))
                s.addSource(GeoJsonSource(SRC_POS, FeatureCollection.fromFeatures(emptyList<Feature>())))
                s.addLayer(LineLayer("route-casing", SRC_ROUTE).withProperties(
                    PropertyFactory.lineColor("#0F1214"), PropertyFactory.lineWidth(8f),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)))
                s.addLayer(LineLayer("route-line", SRC_ROUTE).withProperties(
                    PropertyFactory.lineColor(Expression.get("color")), PropertyFactory.lineWidth(5f),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)))
                s.addLayer(CircleLayer("ends-layer", SRC_ENDS).withProperties(
                    PropertyFactory.circleRadius(7f), PropertyFactory.circleColor(Expression.get("color")),
                    PropertyFactory.circleStrokeColor("#0F1214"), PropertyFactory.circleStrokeWidth(3f)))
                s.addLayer(CircleLayer("pos-layer", SRC_POS).withProperties(
                    PropertyFactory.circleRadius(9f), PropertyFactory.circleColor("#F2EEE6"),
                    PropertyFactory.circleStrokeColor("#0F1214"), PropertyFactory.circleStrokeWidth(3f)))
                style = s
            }
        }
    }

    // Recorrido y extremos
    LaunchedEffect(style, segments) {
        val s = style ?: return@LaunchedEffect
        val features = segments.filter { it.points.size >= 2 }.map { seg ->
            Feature.fromGeometry(LineString.fromLngLats(seg.points.map { Point.fromLngLat(it.second, it.first) }))
                .also { it.addStringProperty("color", TrackSeries.hex(seg.color)) }
        }
        s.getSourceAs<GeoJsonSource>(SRC_ROUTE)?.setGeoJson(FeatureCollection.fromFeatures(features))
        val all = segments.flatMap { it.points }
        if (all.size >= 2) {
            val ends = listOf(
                Feature.fromGeometry(Point.fromLngLat(all.first().second, all.first().first)).also { it.addStringProperty("color", "#6CC59A") },
                Feature.fromGeometry(Point.fromLngLat(all.last().second, all.last().first)).also { it.addStringProperty("color", "#E5484D") },
            )
            s.getSourceAs<GeoJsonSource>(SRC_ENDS)?.setGeoJson(FeatureCollection.fromFeatures(ends))
            val distinct = all.distinct()
            if (!fitted && distinct.size >= 2) {
                val b = LatLngBounds.Builder().includes(distinct.map { LatLng(it.first, it.second) }).build()
                map?.moveCamera(CameraUpdateFactory.newLatLngBounds(b, 70))
                fitted = true
            }
        }
    }

    // Posición de la reproducción
    LaunchedEffect(style, position) {
        val s = style ?: return@LaunchedEffect
        val fc = position?.let { FeatureCollection.fromFeatures(listOf(Feature.fromGeometry(Point.fromLngLat(it.second, it.first)))) }
            ?: FeatureCollection.fromFeatures(emptyList<Feature>())
        s.getSourceAs<GeoJsonSource>(SRC_POS)?.setGeoJson(fc)
    }

    AndroidView(factory = { mapView.also { it.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO } }, modifier = modifier)
}

/** Recorrido dibujado sin mapa de fondo (sin conexión o como miniatura). */
@Composable
fun RouteCanvas(segments: List<RouteSegment>, position: Pair<Double, Double>?, modifier: Modifier = Modifier) {
    val all = segments.flatMap { it.points }
    Canvas(modifier.semantics { contentDescription = "Recorrido de la actividad" }) {
        if (all.size < 2) return@Canvas
        val minLat = all.minOf { it.first }; val maxLat = all.maxOf { it.first }
        val minLon = all.minOf { it.second }; val maxLon = all.maxOf { it.second }
        val cosLat = kotlin.math.cos(Math.toRadians((minLat + maxLat) / 2))
        val spanX = ((maxLon - minLon) * cosLat).coerceAtLeast(1e-9); val spanY = (maxLat - minLat).coerceAtLeast(1e-9)
        val pad = 24f
        val scale = minOf((size.width - 2 * pad) / spanX, (size.height - 2 * pad) / spanY)
        val ox = (size.width - spanX * scale) / 2; val oy = (size.height - spanY * scale) / 2
        fun p(ll: Pair<Double, Double>) = Offset((ox + (ll.second - minLon) * cosLat * scale).toFloat(), (oy + (maxLat - ll.first) * scale).toFloat())
        segments.forEach { seg ->
            for (i in 1 until seg.points.size) drawLine(seg.color, p(seg.points[i - 1]), p(seg.points[i]), strokeWidth = 7f, cap = StrokeCap.Round)
        }
        drawCircle(Color(0xFF6CC59A), 10f, p(all.first()))
        drawCircle(Color(0xFFE5484D), 10f, p(all.last()))
        position?.let { drawCircle(TP.Text, 12f, p(it)); drawCircle(TP.Bg, 12f, p(it), style = androidx.compose.ui.graphics.drawscope.Stroke(4f)) }
    }
}

private const val SRC_ROUTE = "route"
private const val SRC_ENDS = "ends"
private const val SRC_POS = "pos"
