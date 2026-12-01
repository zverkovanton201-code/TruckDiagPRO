package ru.truckdiag.pro

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class TruckDiagUpdate(val versionCode: Long, val versionName: String, val downloadUrl: String, val releaseNotes: String)

fun checkForTruckDiagUpdate(context: Context): TruckDiagUpdate? {
    val connection = URL("https://api.github.com/repos/zverkovanton201-code/TruckDiagPRO/releases/tags/mobile-latest").openConnection() as HttpURLConnection
    connection.connectTimeout = 15000
    connection.readTimeout = 15000
    connection.setRequestProperty("Accept", "application/vnd.github+json")
    connection.setRequestProperty("User-Agent", "TruckDiagPRO-Android")
    try {
        if (connection.responseCode != HttpURLConnection.HTTP_OK) {
            throw IllegalStateException("Сервер обновлений ответил: HTTP ${connection.responseCode}")
        }
        val release = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        val versionText = Regex("versionCode\\s*:\\s*(\\d+)").find(release.optString("body"))?.groupValues?.get(1)
            ?: throw IllegalStateException("В релизе не указан номер версии.")
        val latestCode = versionText.toLong()
        val releaseNotes = release.optString("body")
            .lines()
            .filterNot { it.trim().matches(Regex("(?i)versionCode\\s*:\\s*\\d+")) }
            .joinToString("\\n")
            .trim()
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        @Suppress("DEPRECATION")
        val legacyVersionCode = info.versionCode.toLong()
        val currentCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else legacyVersionCode
        if (latestCode <= currentCode) return null
        val assets = release.getJSONArray("assets")
        var downloadUrl = ""
        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            if (asset.optString("name") == "TruckDiagPRO.apk") {
                downloadUrl = asset.optString("browser_download_url")
                break
            }
        }
        if (downloadUrl.isBlank()) throw IllegalStateException("APK не найден в публикации обновления.")
        return TruckDiagUpdate(latestCode, "сборка $latestCode", downloadUrl, releaseNotes.ifBlank { "Исправления и улучшения приложения." })
    } finally { connection.disconnect() }
}

fun downloadTruckDiagUpdate(context: Context, update: TruckDiagUpdate): File {
    val connection = URL(update.downloadUrl).openConnection() as HttpURLConnection
    connection.connectTimeout = 20000
    connection.readTimeout = 60000
    connection.setRequestProperty("User-Agent", "TruckDiagPRO-Android")
    val target = File(context.cacheDir, "TruckDiagPRO-update.apk")
    try {
        if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IllegalStateException("Не удалось скачать APK: HTTP ${connection.responseCode}")
        connection.inputStream.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
        if (!target.exists() || target.length() < 1_000_000L) {
            target.delete()
            throw IllegalStateException("Скачанный APK повреждён или слишком мал.")
        }
        return target
    } finally { connection.disconnect() }
}

fun installTruckDiagUpdate(context: Context, apk: File): String {
    if (!apk.exists() || apk.length() < 1_000_000L) return "Файл обновления не найден. Скачай его ещё раз."
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
        val intent = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return "Разреши TruckDiagPRO устанавливать приложения. Затем вернись и нажми «Установить скачанное обновление»."
    }
    val installer = context.packageManager.packageInstaller
    val sessionId = installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
    installer.openSession(sessionId).use { session ->
        apk.inputStream().use { input ->
            session.openWrite("TruckDiagPRO.apk", 0, apk.length()).use { output ->
                input.copyTo(output)
                session.fsync(output)
            }
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        val pending = PendingIntent.getBroadcast(context, sessionId, Intent(context, UpdateInstallReceiver::class.java), flags)
        session.commit(pending.intentSender)
    }
    return "APK скачан. Подтверди установку в системном окне Android. Старое приложение удалять не нужно."
}

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirmIntent = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            confirmIntent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (confirmIntent != null) context.startActivity(confirmIntent)
        } else if (status == PackageInstaller.STATUS_SUCCESS) {
            Toast.makeText(context, "TruckDiagPRO обновлён", Toast.LENGTH_LONG).show()
        } else {
            val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Ошибка установки"
            Toast.makeText(context, "Не удалось установить обновление: $message", Toast.LENGTH_LONG).show()
        }
    }
}
