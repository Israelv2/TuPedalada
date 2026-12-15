package com.tupedalada.app

import android.app.Application
import com.tupedalada.app.data.ImportRepository
import com.tupedalada.app.data.SettingsRepository
import com.tupedalada.app.data.TrackRepository
import com.tupedalada.app.data.db.AppDatabase
import com.tupedalada.app.garmin.GarminClient
import com.tupedalada.app.garmin.GarminSync
import com.tupedalada.app.security.PinManager
import com.tupedalada.app.system.BackupManager
import com.tupedalada.app.system.Reminders
import com.tupedalada.app.system.UpdateManager

/** Contenedor sencillo de dependencias (sin framework de inyección). */
class TuPedaladaApp : Application() {
    val db: AppDatabase by lazy { AppDatabase.get(this) }
    val pin: PinManager by lazy { PinManager(this) }
    val imports: ImportRepository by lazy { ImportRepository(this, db) }
    val tracks: TrackRepository by lazy { TrackRepository(this, db) }
    val garmin: GarminSync by lazy { GarminSync(this, db, GarminClient(this), tracks) }
    val settings: SettingsRepository by lazy { SettingsRepository(db) }
    val backup: BackupManager by lazy { BackupManager(this) }
    val updates: UpdateManager by lazy { UpdateManager(this, backup) }
    val health: com.tupedalada.app.system.HealthConnectManager by lazy { com.tupedalada.app.system.HealthConnectManager(this, db) }

    override fun onCreate() {
        super.onCreate()
        Reminders.createChannel(this)
    }
}
