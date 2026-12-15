package com.tupedalada.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class SportTotals(
    val sport: Sport,
    val count: Int,
    val distanceKm: Double?,
    val movingSec: Long?,
    val ascentM: Long?,
    val calories: Long?,
)

data class EquipmentKm(val equipmentName: String?, val km: Double?)

data class LooseRef(val sport: Sport, val startEpochMs: Long, val startTimeKnown: Boolean, val distanceKm: Double?)

data class LooseRefId(val id: Long, val sport: Sport, val startEpochMs: Long, val startTimeKnown: Boolean, val distanceKm: Double?)

data class RouteSummary(val name: String, val sport: Sport, val count: Int, val bestSec: Int?, val avgKm: Double?, val lastMs: Long, val lastId: Long)

data class PeriodTotal(val period: Int, val count: Int, val distanceKm: Double?, val movingSec: Long?)

@Dao
interface ActivityDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(items: List<ActivityEntity>): List<Long>

    @Insert
    suspend fun insert(item: ActivityEntity): Long

    @androidx.room.Update
    suspend fun update(item: ActivityEntity)

    @Query("SELECT * FROM activity WHERE id = :id")
    suspend fun get(id: Long): ActivityEntity?

    @Query("DELETE FROM activity WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM activity ORDER BY startEpochMs")
    suspend fun allOnce(): List<ActivityEntity>

    /** Todas las actividades confirmadas (estadísticas y evolución). */
    @Query("SELECT * FROM activity WHERE pendingConfirm = 0 ORDER BY startEpochMs")
    fun allFlow(): Flow<List<ActivityEntity>>

    /** Cambio de equipo (y opcionalmente de modalidad) en varias actividades a la vez. */
    @Query("UPDATE activity SET equipmentId = :equipmentId, equipmentName = :equipmentName WHERE id IN (:ids)")
    suspend fun setEquipment(ids: List<Long>, equipmentId: Long?, equipmentName: String?)

    @Query("UPDATE activity SET sport = :sport WHERE id IN (:ids)")
    suspend fun setSport(ids: List<Long>, sport: Sport)

    @Query("SELECT * FROM activity WHERE id IN (:ids)")
    suspend fun byIds(ids: List<Long>): List<ActivityEntity>

    @Query("SELECT * FROM activity WHERE sport = :sport AND routeName = :route AND routeName != '' ORDER BY startEpochMs DESC")
    fun sameRoute(sport: Sport, route: String): Flow<List<ActivityEntity>>

    /** Actividades con recorrido GPS guardado. */
    @Query(
        """SELECT * FROM activity WHERE EXISTS (SELECT 1 FROM gps_point g WHERE g.activityId = activity.id)
           AND (:sport IS NULL OR sport = :sport) ORDER BY startEpochMs DESC LIMIT :limit"""
    )
    fun withGps(sport: Sport?, limit: Int): Flow<List<ActivityEntity>>

    @Query(
        """SELECT routeName AS name, sport, COUNT(*) AS count, MIN(movingSec) AS bestSec, AVG(distanceKm) AS avgKm,
                  MAX(startEpochMs) AS lastMs, MAX(id) AS lastId
           FROM activity WHERE routeName != '' AND (:sport IS NULL OR sport = :sport)
           GROUP BY routeName, sport HAVING COUNT(*) >= 2 ORDER BY count DESC LIMIT 100"""
    )
    fun repeatedRoutes(sport: Sport?): Flow<List<RouteSummary>>

    /** Actividades con Garmin que aún no tienen recorrido descargado. */
    @Query(
        """SELECT * FROM activity WHERE garminActivityId IS NOT NULL
           AND NOT EXISTS (SELECT 1 FROM activity_sample s WHERE s.activityId = activity.id)
           ORDER BY startEpochMs DESC LIMIT :limit"""
    )
    suspend fun garminWithoutTrack(limit: Int): List<ActivityEntity>

    @Query("SELECT * FROM activity WHERE id = :id")
    fun observe(id: Long): Flow<ActivityEntity?>

    @Query("SELECT * FROM activity ORDER BY startEpochMs DESC LIMIT :limit")
    fun recent(limit: Int): Flow<List<ActivityEntity>>

    @Query("SELECT * FROM activity WHERE sport = :sport ORDER BY startEpochMs DESC LIMIT :limit")
    fun recentBySport(sport: Sport, limit: Int): Flow<List<ActivityEntity>>

    @Query(
        """SELECT * FROM activity
           WHERE startEpochMs >= :fromMs AND startEpochMs < :toMs
             AND (:sport IS NULL OR sport = :sport)
             AND (:equipment IS NULL OR equipmentName = :equipment)
             AND (:route IS NULL OR routeName = :route)
           ORDER BY startEpochMs DESC"""
    )
    fun filtered(fromMs: Long, toMs: Long, sport: Sport?, equipment: String?, route: String?): Flow<List<ActivityEntity>>

    @Query(
        """SELECT sport, COUNT(*) AS count, SUM(distanceKm) AS distanceKm, SUM(movingSec) AS movingSec,
                  SUM(ascentM) AS ascentM, SUM(calories) AS calories
           FROM activity WHERE startEpochMs >= :fromMs AND startEpochMs < :toMs GROUP BY sport"""
    )
    fun totals(fromMs: Long, toMs: Long): Flow<List<SportTotals>>

    @Query("SELECT equipmentName, SUM(distanceKm) AS km FROM activity WHERE sport = :sport GROUP BY equipmentName ORDER BY km DESC")
    fun kmByEquipment(sport: Sport): Flow<List<EquipmentKm>>

    @Query("SELECT dedupeKey FROM activity")
    suspend fun allDedupeKeys(): List<String>

    @Query("SELECT * FROM activity WHERE pendingConfirm = 1 ORDER BY startEpochMs DESC")
    fun pending(): Flow<List<ActivityEntity>>

    @Query("SELECT COUNT(*) FROM activity WHERE pendingConfirm = 1")
    fun pendingCount(): Flow<Int>

    @Query("UPDATE activity SET sport = :sport, equipmentId = :equipmentId, equipmentName = :equipmentName, pendingConfirm = 0 WHERE id = :id")
    suspend fun confirm(id: Long, sport: Sport, equipmentId: Long?, equipmentName: String?)

    @Query("DELETE FROM activity WHERE id = :id AND pendingConfirm = 1")
    suspend fun discardPending(id: Long)

    @Query("SELECT MAX(startEpochMs) FROM activity")
    suspend fun lastStartMs(): Long?

    /** Equipo más usado en una modalidad: se propone por defecto al confirmar. */
    @Query(
        """SELECT equipmentName FROM activity WHERE sport = :sport AND equipmentName IS NOT NULL AND pendingConfirm = 0
           GROUP BY equipmentName ORDER BY MAX(startEpochMs) DESC LIMIT 1"""
    )
    suspend fun lastEquipmentFor(sport: Sport): String?

    @Query("SELECT sport, startEpochMs, startTimeKnown, distanceKm FROM activity")
    suspend fun allLooseRefs(): List<LooseRef>

    @Query("SELECT id, sport, startEpochMs, startTimeKnown, distanceKm FROM activity")
    suspend fun allLooseRefsWithId(): List<LooseRefId>

    /** Totales por año (zona horaria del teléfono) para las casillas del histórico. */
    @Query(
        """SELECT CAST(strftime('%Y', startEpochMs / 1000, 'unixepoch', 'localtime') AS INTEGER) AS period,
                  COUNT(*) AS count, SUM(distanceKm) AS distanceKm, SUM(movingSec) AS movingSec
           FROM activity WHERE sport = :sport GROUP BY period ORDER BY period DESC"""
    )
    fun yearTotals(sport: Sport): Flow<List<PeriodTotal>>

    /** Totales por mes (1–12) de un año, para las casillas del histórico. */
    @Query(
        """SELECT CAST(strftime('%m', startEpochMs / 1000, 'unixepoch', 'localtime') AS INTEGER) AS period,
                  COUNT(*) AS count, SUM(distanceKm) AS distanceKm, SUM(movingSec) AS movingSec
           FROM activity
           WHERE sport = :sport AND strftime('%Y', startEpochMs / 1000, 'unixepoch', 'localtime') = :year
           GROUP BY period ORDER BY period"""
    )
    fun monthTotals(sport: Sport, year: String): Flow<List<PeriodTotal>>

    @Query("SELECT DISTINCT routeName FROM activity WHERE routeName != '' ORDER BY routeName")
    fun routeNames(): Flow<List<String>>

    @Query("SELECT DISTINCT equipmentName FROM activity WHERE equipmentName IS NOT NULL ORDER BY equipmentName")
    fun equipmentNames(): Flow<List<String>>

    @Query("SELECT MIN(startEpochMs) FROM activity")
    fun firstActivityMs(): Flow<Long?>

    @Query("SELECT COUNT(*) FROM activity")
    fun count(): Flow<Int>
}

@Dao
interface EquipmentDao {
    @Query("SELECT * FROM equipment ORDER BY sport, status, name")
    fun all(): Flow<List<EquipmentEntity>>

    @Query("SELECT * FROM equipment WHERE name = :name LIMIT 1")
    suspend fun byName(name: String): EquipmentEntity?

    @Query("SELECT * FROM equipment WHERE sport = :sport AND status != 'RETIRED' ORDER BY name")
    fun forSport(sport: Sport): Flow<List<EquipmentEntity>>

    @Query("SELECT * FROM equipment WHERE sport = :sport ORDER BY CASE status WHEN 'RETIRED' THEN 1 ELSE 0 END, name")
    fun allForSport(sport: Sport): Flow<List<EquipmentEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertNew(item: EquipmentEntity): Long

    @androidx.room.Update
    suspend fun update(item: EquipmentEntity)

    /** Al renombrar un equipo, sus actividades conservan el vínculo. */
    @Query("UPDATE activity SET equipmentName = :newName WHERE equipmentId = :id OR equipmentName = :oldName")
    suspend fun renameInActivities(id: Long, oldName: String, newName: String)

    @Query("UPDATE activity SET equipmentId = :id WHERE equipmentName = :name AND equipmentId IS NULL")
    suspend fun linkActivities(id: Long, name: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(item: EquipmentEntity): Long

    @Upsert
    suspend fun upsert(item: EquipmentEntity)
}

@Dao
interface RouteDao {
    @Query("SELECT * FROM route WHERE name = :name LIMIT 1")
    suspend fun byName(name: String): RouteEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(item: RouteEntity): Long
}

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profile WHERE id = 1")
    fun observe(): Flow<ProfileEntity?>

    @Upsert
    suspend fun upsert(p: ProfileEntity)
}

@Dao
interface WeightDao {
    @Query("SELECT * FROM weight ORDER BY epochDay")
    fun all(): Flow<List<WeightEntity>>

    @Query("SELECT * FROM weight WHERE epochDay = :day LIMIT 1")
    suspend fun forDay(day: Long): WeightEntity?

    @Query("SELECT * FROM weight ORDER BY epochDay DESC LIMIT 1")
    fun latest(): Flow<WeightEntity?>

    @Upsert
    suspend fun upsert(w: WeightEntity)

    @Query("DELETE FROM weight WHERE epochDay = :day")
    suspend fun deleteDay(day: Long)

    @Query("SELECT epochDay FROM weight WHERE source = 'manual'")
    suspend fun manualDays(): List<Long>

    /** Guarda el peso de un día: si ya hay registro ese día lo actualiza (mismo id), si no lo crea. */
    @androidx.room.Transaction
    suspend fun save(day: Long, kg: Double, source: String = "manual") {
        val existing = forDay(day)
        upsert(existing?.copy(kg = kg, source = source) ?: WeightEntity(epochDay = day, kg = kg, source = source))
    }
}

@Dao
interface HealthDao {
    @Upsert suspend fun upsertAll(items: List<DailyHealthEntity>)

    @Query("SELECT * FROM daily_health ORDER BY epochDay")
    fun all(): Flow<List<DailyHealthEntity>>

    @Query("SELECT * FROM daily_health ORDER BY epochDay DESC LIMIT 1")
    fun latest(): Flow<DailyHealthEntity?>

    @Query("SELECT COUNT(*) FROM daily_health")
    fun count(): Flow<Int>
}

@Dao
interface AfterActivityDao {
    @Insert suspend fun insertHydration(items: List<HydrationEntity>)
    @Insert suspend fun insertFood(items: List<FoodEntity>)
    @Upsert suspend fun upsertRecovery(r: RecoveryEntity)

    @Query("SELECT * FROM recovery WHERE activityId = :activityId")
    fun recovery(activityId: Long): Flow<RecoveryEntity?>

    @Query("SELECT COALESCE(SUM(ml),0) FROM hydration WHERE activityId = :activityId")
    fun hydrationMl(activityId: Long): Flow<Int>

    @Query("SELECT * FROM hydration ORDER BY epochMs")
    fun allHydration(): Flow<List<HydrationEntity>>
}

@Dao
interface ImportDao {
    @Insert suspend fun insertFile(f: ImportedFileEntity): Long
    @Insert suspend fun insertSync(s: SyncHistoryEntity): Long

    @Query("SELECT * FROM sync_history ORDER BY epochMs DESC LIMIT 20")
    fun syncHistory(): Flow<List<SyncHistoryEntity>>

    @Query("SELECT COUNT(*) FROM imported_file WHERE sha256 = :sha")
    suspend fun countBySha(sha: String): Int
}

@Dao
interface MiscDao {
    @Upsert suspend fun upsertZones(z: List<HeartRateZoneEntity>)
    @Query("SELECT * FROM hr_zone ORDER BY zone") fun zones(): Flow<List<HeartRateZoneEntity>>
    @Upsert suspend fun upsertSetting(s: SettingEntity)
    @Query("SELECT value FROM setting WHERE `key` = :key") suspend fun setting(key: String): String?
    @Insert suspend fun insertVersion(v: AppVersionEntity)
    @Query("SELECT * FROM app_version ORDER BY installedAt DESC") fun versions(): Flow<List<AppVersionEntity>>
    @Upsert suspend fun upsertStatistic(s: StatisticEntity)
    @Insert suspend fun insertDevice(d: DeviceEntity): Long
    @Query("SELECT * FROM device") fun devices(): Flow<List<DeviceEntity>>
    @Insert suspend fun insertSamples(s: List<ActivitySampleEntity>)
    @Insert suspend fun insertGps(p: List<GpsPointEntity>)
    @Query("SELECT * FROM gps_point WHERE activityId = :id ORDER BY seq") fun gps(id: Long): Flow<List<GpsPointEntity>>
    @Query("SELECT * FROM activity_sample WHERE activityId = :id ORDER BY epochMs") fun samples(id: Long): Flow<List<ActivitySampleEntity>>
    @Query("SELECT * FROM activity_sample WHERE activityId = :id ORDER BY epochMs") suspend fun samplesOnce(id: Long): List<ActivitySampleEntity>
    @Query("SELECT COUNT(*) FROM activity_sample WHERE activityId = :id") suspend fun sampleCount(id: Long): Int
    @Query("SELECT COUNT(*) FROM gps_point WHERE activityId = :id") fun gpsCount(id: Long): Flow<Int>
    @Query("DELETE FROM activity_sample WHERE activityId = :id") suspend fun deleteSamples(id: Long)
    @Query("DELETE FROM gps_point WHERE activityId = :id") suspend fun deleteGps(id: Long)
    @Query("SELECT value FROM setting WHERE `key` = :key") fun settingFlow(key: String): Flow<String?>
    @Query("SELECT * FROM setting") fun settings(): Flow<List<SettingEntity>>
    @Query("SELECT * FROM setting") suspend fun allSettings(): List<SettingEntity>
    @Query("DELETE FROM device") suspend fun clearDevices()
}
