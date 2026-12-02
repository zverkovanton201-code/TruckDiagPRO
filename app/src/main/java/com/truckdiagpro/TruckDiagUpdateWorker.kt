package ru.truckdiag.pro

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

class TruckDiagUpdateWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        return try {
            val update = checkForTruckDiagUpdate(applicationContext) ?: return Result.success()
            val prefs = applicationContext.getSharedPreferences("truckdiag", Context.MODE_PRIVATE)
            if (prefs.getLong("last_notified_update_code", -1L) >= update.versionCode) return Result.success()

            val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channelId = "tds_updates"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                manager.createNotificationChannel(
                    NotificationChannel(channelId, "Обновления TDS", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return Result.success()

            val launchIntent = applicationContext.packageManager.getLaunchIntentForPackage(applicationContext.packageName)
            val pendingIntent = launchIntent?.let {
                PendingIntent.getActivity(applicationContext, 198, it,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            }
            val notification = NotificationCompat.Builder(applicationContext, channelId)
                .setSmallIcon(applicationContext.applicationInfo.icon)
                .setContentTitle("TDS — доступно обновление")
                .setContentText("Вышла новая версия ${update.versionName}. Нажмите, чтобы открыть приложение.")
                .setStyle(NotificationCompat.BigTextStyle().bigText("Вышла новая версия ${update.versionName}. Откройте TDS и установите обновление."))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            NotificationManagerCompat.from(applicationContext).notify(198, notification)
            prefs.edit().putLong("last_notified_update_code", update.versionCode).apply()
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

fun scheduleTruckDiagUpdateChecks(context: Context) {
    val request = PeriodicWorkRequestBuilder<TruckDiagUpdateWorker>(6, TimeUnit.HOURS).build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        "tds_update_check", ExistingPeriodicWorkPolicy.KEEP, request
    )
}
