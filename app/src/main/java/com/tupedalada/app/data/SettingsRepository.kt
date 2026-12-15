package com.tupedalada.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.tupedalada.app.data.db.AppDatabase
import com.tupedalada.app.data.db.SettingEntity
import com.tupedalada.app.data.db.Sport
import com.tupedalada.app.ui.theme.TP

/** Preferencias de la pantalla 19, guardadas en la tabla «setting» (se incluyen en las copias). */
class SettingsRepository(private val db: AppDatabase) {
    var fontScale by mutableFloatStateOf(1f)
    var mapStyle by mutableStateOf(MAP_DARK)
    var chartSmoothing by mutableStateOf(true)
    var reminderEnabled by mutableStateOf(true)
    var reminderHour by mutableStateOf(21)
    var notifyNewActivity by mutableStateOf(true)
    var syncWifiOnly by mutableStateOf(false)
    var loaded by mutableStateOf(false)

    suspend fun load() {
        val m = db.miscDao().allSettings().associate { it.key to it.value }
        Sport.entries.forEach { s -> m["color.${s.name}"]?.toLongOrNull()?.let { TP.setSport(s, Color(it.toInt())) } }
        fontScale = m["fontScale"]?.toFloatOrNull() ?: 1f
        mapStyle = m["mapStyle"] ?: MAP_DARK
        chartSmoothing = m["chartSmoothing"]?.toBooleanStrictOrNull() ?: true
        reminderEnabled = m["reminderEnabled"]?.toBooleanStrictOrNull() ?: true
        reminderHour = m["reminderHour"]?.toIntOrNull() ?: 21
        notifyNewActivity = m["notifyNewActivity"]?.toBooleanStrictOrNull() ?: true
        syncWifiOnly = m["syncWifiOnly"]?.toBooleanStrictOrNull() ?: false
        loaded = true
    }

    suspend fun setColor(s: Sport, c: Color) { TP.setSport(s, c); put("color.${s.name}", c.toArgb().toLong().toString()) }
    suspend fun resetColors() {
        TP.setSport(Sport.BIKE, TP.DEFAULT_BIKE); TP.setSport(Sport.RUN, TP.DEFAULT_RUN); TP.setSport(Sport.WALK, TP.DEFAULT_WALK)
        Sport.entries.forEach { put("color.${it.name}", "") }
    }
    suspend fun updateFontScale(v: Float) { fontScale = v; put("fontScale", v.toString()) }
    suspend fun updateMapStyle(v: String) { mapStyle = v; put("mapStyle", v) }
    suspend fun updateChartSmoothing(v: Boolean) { chartSmoothing = v; put("chartSmoothing", v.toString()) }
    suspend fun updateReminder(enabled: Boolean, hour: Int) { reminderEnabled = enabled; reminderHour = hour; put("reminderEnabled", enabled.toString()); put("reminderHour", hour.toString()) }
    suspend fun updateNotifyNew(v: Boolean) { notifyNewActivity = v; put("notifyNewActivity", v.toString()) }
    suspend fun updateWifiOnly(v: Boolean) { syncWifiOnly = v; put("syncWifiOnly", v.toString()) }

    private suspend fun put(k: String, v: String) = db.miscDao().upsertSetting(SettingEntity(k, v))

    companion object {
        /** Estilos de OpenFreeMap (teselas de OpenStreetMap, sin clave). */
        const val MAP_DARK = "https://tiles.openfreemap.org/styles/dark"
        const val MAP_LIGHT = "https://tiles.openfreemap.org/styles/liberty"
        const val MAP_POSITRON = "https://tiles.openfreemap.org/styles/positron"
    }
}
