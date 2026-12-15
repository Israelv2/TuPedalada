package com.tupedalada.app.importer.track

import com.tupedalada.app.data.db.Sport

/** Un punto del recorrido (GPS y/o sensores). Los campos ausentes son null: no se rellenan. */
data class TrackPoint(
    val epochMs: Long?,
    val lat: Double? = null,
    val lon: Double? = null,
    val altitudeM: Double? = null,
    val hr: Int? = null,
    val cadence: Int? = null,
    val distanceM: Double? = null,
    val speedMs: Double? = null,
    val powerW: Int? = null,
    val temperatureC: Double? = null,
) {
    val hasPosition: Boolean get() = lat != null && lon != null
}

/** Resumen que trae el propio archivo (FIT «session», TCX «Lap»). Todos los valores son medidos. */
data class TrackSummary(
    val startMs: Long? = null,
    val elapsedSec: Int? = null,
    val timerSec: Int? = null,
    val distanceM: Double? = null,
    val calories: Int? = null,
    val avgHr: Int? = null,
    val maxHr: Int? = null,
    val avgSpeedMs: Double? = null,
    val maxSpeedMs: Double? = null,
    val ascentM: Int? = null,
    val descentM: Int? = null,
    val avgCadence: Int? = null,
    val avgPowerW: Int? = null,
)

/** Resultado de leer un archivo de actividad (FIT, GPX o TCX). */
data class TrackFile(
    val format: String,
    val sport: Sport?,
    val sportLabel: String,
    val name: String?,
    val device: String?,
    val summary: TrackSummary?,
    val points: List<TrackPoint>,
)
