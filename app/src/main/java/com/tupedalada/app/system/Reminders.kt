package com.tupedalada.app.system

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tupedalada.app.MainActivity
import com.tupedalada.app.R
import com.tupedalada.app.TuPedaladaApp
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/**
 * Tareas programadas con WorkManager (no hay servicios permanentes ni GPS en segundo plano):
 * - Recordatorio del peso una vez al día, a la hora elegida, solo si ese día no se ha registrado.
 * - Comprobación de actividades nuevas en Garmin cada 6 h (con internet), con aviso.
 * - Copia de seguridad automática semanal en el teléfono.
 */
object Reminders {
    const val CHANNEL = "recordatorios"

    fun createChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(NotificationChannel(CHANNEL, "Recordatorios y actividades nuevas", NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun schedule(context: Context, reminderEnabled: Boolean, hour: Int, garminCheck: Boolean, wifiOnly: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (reminderEnabled) {
            val now = LocalDateTime.now()
            var next = now.toLocalDate().atTime(hour, 0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            val delay = Duration.between(now, next).toMinutes()
            wm.enqueueUniquePeriodicWork("peso_diario", ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<WeightReminderWorker>(24, TimeUnit.HOURS).setInitialDelay(delay, TimeUnit.MINUTES).build())
        } else wm.cancelUniqueWork("peso_diario")

        if (garminCheck) {
            val c = Constraints.Builder().setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build()
            wm.enqueueUniquePeriodicWork("garmin_check", ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<GarminCheckWorker>(6, TimeUnit.HOURS).setConstraints(c).build())
        } else wm.cancelUniqueWork("garmin_check")

        wm.enqueueUniquePeriodicWork("copia_semanal", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<WeeklyBackupWorker>(7, TimeUnit.DAYS).build())
    }

    fun notify(context: Context, id: Int, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val pi = PendingIntent.getActivity(context, id, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title).setContentText(text)
            .setContentIntent(pi).setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, n)
    }
}

class WeightReminderWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as TuPedaladaApp
        val today = LocalDate.now().toEpochDay()
        if (app.db.weightDao().forDay(today) == null) {
            Reminders.notify(applicationContext, 1001, "¿Cuánto pesas hoy?", "Anota tu peso una vez al final del día en Tu Pedalada.")
        }
        return Result.success()
    }
}

class GarminCheckWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as TuPedaladaApp
        if (!app.garmin.client.hasKey) return Result.success()
        val before = app.db.activityDao().pendingCount().first()
        app.garmin.syncIfPossible(force = true)
        val after = app.db.activityDao().pendingCount().first()
        if (after > before) Reminders.notify(applicationContext, 1002, "Actividades nuevas de Garmin",
            "${after - before} nuevas · abre la app para confirmar modalidad y equipo.")
        return Result.success()
    }
}

class WeeklyBackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = runCatching {
        (applicationContext as TuPedaladaApp).backup.createAuto("semanal")
        Result.success()
    }.getOrElse { Result.retry() }
}
