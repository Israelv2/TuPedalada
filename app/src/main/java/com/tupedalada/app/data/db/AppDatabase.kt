package com.tupedalada.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Converters {
    @TypeConverter fun sportToString(s: Sport): String = s.name
    @TypeConverter fun stringToSport(s: String): Sport = Sport.valueOf(s)
}

@Database(
    entities = [
        ProfileEntity::class, WeightEntity::class, DeviceEntity::class, EquipmentEntity::class,
        RouteEntity::class, ImportedFileEntity::class, ActivityEntity::class, ActivitySampleEntity::class,
        GpsPointEntity::class, StatisticEntity::class, HydrationEntity::class, FoodEntity::class,
        RecoveryEntity::class, HeartRateZoneEntity::class, SyncHistoryEntity::class, SettingEntity::class,
        AppVersionEntity::class, DailyHealthEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun activityDao(): ActivityDao
    abstract fun equipmentDao(): EquipmentDao
    abstract fun routeDao(): RouteDao
    abstract fun profileDao(): ProfileDao
    abstract fun weightDao(): WeightDao
    abstract fun afterActivityDao(): AfterActivityDao
    abstract fun importDao(): ImportDao
    abstract fun miscDao(): MiscDao
    abstract fun healthDao(): HealthDao

    companion object {
        const val NAME = "tupedalada.db"

        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, NAME)
                // Nunca destruir datos en una migración: si falta una migración, la app falla en vez de borrar.
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build().also { instance = it }
        }

        /** Cierra la base de datos (para restaurar una copia); la siguiente llamada a [get] la reabre. */
        fun closeInstance() = synchronized(this) { instance?.close(); instance = null }

        /** Vuelca el diario WAL al archivo principal para que la copia de la base de datos esté completa. */
        fun checkpoint(context: Context) {
            runCatching { get(context).openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() } }
        }

        /** v3 (2.0.0): resumen diario de salud desde Health Connect. Conserva todos los datos. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `daily_health` (`epochDay` INTEGER NOT NULL, `restingHr` INTEGER, `hrMin` INTEGER, " +
                        "`hrAvg` INTEGER, `hrMax` INTEGER, `steps` INTEGER, `sleepMin` INTEGER, `hydrationMl` INTEGER, " +
                        "`weightKg` REAL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`epochDay`))"
                )
            }
        }

        /** v2 (beta 3): actividades de Garmin Connect pendientes de confirmar. Conserva todos los datos. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE activity ADD COLUMN garminActivityId INTEGER")
                db.execSQL("ALTER TABLE activity ADD COLUMN pendingConfirm INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
