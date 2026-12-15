package com.tupedalada.app.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.tupedalada.app.data.db.AppDatabase
import com.tupedalada.app.data.db.DailyHealthEntity
import com.tupedalada.app.data.db.SettingEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate
import java.time.Period

/**
 * Lectura de salud diaria desde Health Connect. El reloj (Garmin Enduro) sincroniza con la app
 * Garmin Connect, y esta escribe en Health Connect peso, frecuencia cardíaca, pasos y sueño.
 * Tu Pedalada solo LEE; no escribe nada en Health Connect.
 */
class HealthConnectManager(private val context: Context, private val db: AppDatabase) {

    enum class Availability { AVAILABLE, NOT_INSTALLED, UPDATE_REQUIRED }

    sealed interface State {
        data object Idle : State
        data object Running : State
        data class Done(val days: Int) : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    val readPermissions: Set<String> = setOf(
        HealthPermission.getReadPermission(WeightRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(RestingHeartRateRecord::class),
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(HydrationRecord::class),
    )

    /** Permiso para leer más de 30 días hacia atrás (si el Health Connect del teléfono lo admite). */
    val historyPermission = "android.permission.health.READ_HEALTH_DATA_HISTORY"

    fun availability(): Availability = when (HealthConnectClient.getSdkStatus(context, PROVIDER)) {
        HealthConnectClient.SDK_AVAILABLE -> Availability.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> Availability.UPDATE_REQUIRED
        else -> Availability.NOT_INSTALLED
    }

    private fun client(): HealthConnectClient? =
        if (availability() == Availability.AVAILABLE) runCatching { HealthConnectClient.getOrCreate(context) }.getOrNull() else null

    /** Permisos a pedir: los de lectura y, si se admite, el de historial. */
    suspend fun permissionsToRequest(): Set<String> {
        val c = client() ?: return readPermissions
        val history = runCatching {
            c.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
        }.getOrDefault(false)
        return if (history) readPermissions + historyPermission else readPermissions
    }

    suspend fun granted(): Set<String> = client()?.let { runCatching { it.permissionController.getGrantedPermissions() }.getOrNull() } ?: emptySet()

    suspend fun isConnected(): Boolean = granted().any { it in readPermissions }

    /** Ficha de Health Connect en Google Play (Android 9–13; en Android 14+ viene con el sistema). */
    fun installIntent(): Intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$PROVIDER&url=healthconnect%3A%2F%2Fonboarding"))
        .setPackage("com.android.vending").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun settingsIntent(): Intent = Intent("androidx.health.ACTION_HEALTH_CONNECT_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    suspend fun lastSyncMs(): Long? = db.miscDao().setting(KEY_LAST)?.toLongOrNull()

    /** Sincroniza al abrir la app, como mucho cada 6 horas, solo si ya está conectada. */
    suspend fun syncIfDue() {
        val last = lastSyncMs() ?: return
        if (System.currentTimeMillis() - last < 6 * 3600_000L) return
        sync()
    }

    /**
     * Lee resúmenes diarios. La primera vez, hasta 2 años (o 30 días si Health Connect no permite
     * historial); después, desde la última sincronización con 3 días de margen.
     */
    suspend fun sync(): State {
        val c = client() ?: return State.Failed("Health Connect no está disponible en este teléfono.").also { _state.value = it }
        _state.value = State.Running
        val result = runCatching {
            val granted = c.permissionController.getGrantedPermissions()
            if (granted.none { it in readPermissions }) error("Falta dar permiso de lectura en Health Connect.")
            val today = LocalDate.now()
            val last = lastSyncMs()
            val from = when {
                last != null -> java.time.Instant.ofEpochMilli(last).atZone(java.time.ZoneId.systemDefault()).toLocalDate().minusDays(3)
                historyPermission in granted -> today.minusYears(2)
                else -> today.minusDays(30)
            }
            val metrics = buildSet<AggregateMetric<*>> {
                if (HealthPermission.getReadPermission(HeartRateRecord::class) in granted) { add(HeartRateRecord.BPM_MIN); add(HeartRateRecord.BPM_AVG); add(HeartRateRecord.BPM_MAX) }
                if (HealthPermission.getReadPermission(RestingHeartRateRecord::class) in granted) add(RestingHeartRateRecord.BPM_AVG)
                if (HealthPermission.getReadPermission(StepsRecord::class) in granted) add(StepsRecord.COUNT_TOTAL)
                if (HealthPermission.getReadPermission(SleepSessionRecord::class) in granted) add(SleepSessionRecord.SLEEP_DURATION_TOTAL)
                if (HealthPermission.getReadPermission(HydrationRecord::class) in granted) add(HydrationRecord.VOLUME_TOTAL)
                if (HealthPermission.getReadPermission(WeightRecord::class) in granted) add(WeightRecord.WEIGHT_AVG)
            }
            val rows = mutableListOf<DailyHealthEntity>()
            var start = from
            while (start.isBefore(today.plusDays(1))) {
                val end = minOf(start.plusDays(CHUNK_DAYS), today.plusDays(1))
                val groups = c.aggregateGroupByPeriod(
                    AggregateGroupByPeriodRequest(
                        metrics = metrics,
                        timeRangeFilter = TimeRangeFilter.between(start.atStartOfDay(), end.atStartOfDay()),
                        timeRangeSlicer = Period.ofDays(1),
                    )
                )
                groups.forEach { g ->
                    val r = g.result
                    val row = DailyHealthEntity(
                        epochDay = g.startTime.toLocalDate().toEpochDay(),
                        restingHr = r[RestingHeartRateRecord.BPM_AVG]?.toInt(),
                        hrMin = r[HeartRateRecord.BPM_MIN]?.toInt(),
                        hrAvg = r[HeartRateRecord.BPM_AVG]?.toInt(),
                        hrMax = r[HeartRateRecord.BPM_MAX]?.toInt(),
                        steps = r[StepsRecord.COUNT_TOTAL],
                        sleepMin = r[SleepSessionRecord.SLEEP_DURATION_TOTAL]?.toMinutes()?.toInt(),
                        hydrationMl = r[HydrationRecord.VOLUME_TOTAL]?.inMilliliters?.toInt(),
                        weightKg = r[WeightRecord.WEIGHT_AVG]?.inKilograms,
                    )
                    if (listOf(row.restingHr, row.hrAvg, row.steps, row.sleepMin, row.hydrationMl, row.weightKg).any { it != null }) rows += row
                }
                start = end
            }
            db.healthDao().upsertAll(rows)
            // El peso de la báscula/Garmin pasa al registro de peso solo los días sin peso anotado a mano.
            val manual = db.weightDao().manualDays().toSet()
            rows.filter { it.weightKg != null && it.epochDay !in manual }.forEach {
                db.weightDao().save(it.epochDay, Math.round(it.weightKg!! * 10) / 10.0, source = "healthconnect")
            }
            db.miscDao().upsertSetting(SettingEntity(KEY_LAST, System.currentTimeMillis().toString()))
            State.Done(rows.size)
        }.getOrElse { e ->
            State.Failed(
                when (e) {
                    is SecurityException -> "Health Connect ha retirado algún permiso. Vuelve a conectar."
                    else -> e.message ?: e.javaClass.simpleName
                }
            )
        }
        _state.value = result
        return result
    }

    companion object {
        const val PROVIDER = "com.google.android.apps.healthdata"
        private const val KEY_LAST = "hc_last_sync"
        private const val CHUNK_DAYS = 60L
    }
}
