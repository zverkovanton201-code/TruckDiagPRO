package ru.truckdiag.pro

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

private const val TDP_SUPABASE_URL = "https://lkiysyuhhakevohufakz.supabase.co"
private const val TDP_SUPABASE_KEY = "sb_publishable__7Soi-WIPyJp7QrAijuCVQ_ykIIDudx"

/** Access token is kept in memory only for the current app session. */
data class TruckDiagAdminSession(val accessToken: String, val userId: String)

fun signInTruckDiagAdmin(email: String, password: String): TruckDiagAdminSession {
    val login = (URL("$TDP_SUPABASE_URL/auth/v1/token?grant_type=password").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"; connectTimeout = 15000; readTimeout = 20000; doOutput = true
        setRequestProperty("apikey", TDP_SUPABASE_KEY)
        setRequestProperty("Content-Type", "application/json")
        setRequestProperty("Accept", "application/json")
    }
    val payload = JSONObject().put("email", email.trim()).put("password", password)
    val loginJson = try {
        login.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val code = login.responseCode
        val body = (if (code in 200..299) login.inputStream else login.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) {
            val message = runCatching { JSONObject(body).optString("msg").ifBlank { JSONObject(body).optString("message") } }.getOrDefault("")
            error(if (message.isBlank()) "Вход не выполнен (HTTP $code)." else message)
        }
        JSONObject(body)
    } finally { login.disconnect() }
    val token = loginJson.optString("access_token")
    val userId = loginJson.optJSONObject("user")?.optString("id").orEmpty()
    if (token.isBlank() || userId.isBlank()) error("Supabase не вернул данные учётной записи.")
    val checkUrl = "$TDP_SUPABASE_URL/rest/v1/truckdiag_admins?select=user_id&user_id=eq." + URLEncoder.encode(userId, "UTF-8")
    val check = (URL(checkUrl).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"; connectTimeout = 15000; readTimeout = 15000
        setRequestProperty("apikey", TDP_SUPABASE_KEY)
        setRequestProperty("Authorization", "Bearer $token")
        setRequestProperty("Accept", "application/json")
    }
    try {
        val code = check.responseCode
        val body = (if (code in 200..299) check.inputStream else check.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) error("Не удалось проверить права администратора (HTTP $code).")
        if (org.json.JSONArray(body).length() == 0) error("У этой учётной записи нет прав администратора TruckDiagPRO.")
    } finally { check.disconnect() }
    return TruckDiagAdminSession(token, userId)
}

/** Upload a document to the shared catalog. The caller must already have a server-verified admin session. */
fun uploadTruckDiagMaterial(
    session: TruckDiagAdminSession,
    fileName: String,
    bytes: ByteArray,
    brand: String,
    model: String,
    year: String,
    system: String,
    description: String
) {
    val safeName = fileName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "material.bin" }
    var path = ""
    var uploadSucceeded = false
    var lastNetworkError: java.io.IOException? = null
    for (attempt in 1..3) {
        // A fresh object path avoids a collision if the server accepted a previous upload
        // but the response was lost due to a transient connection reset.
        path = "${UUID.randomUUID()}_$safeName"
        val encodedPath = URLEncoder.encode(path, "UTF-8").replace("+", "%20")
        val upload = (URL("$TDP_SUPABASE_URL/storage/v1/object/truckdiag-materials/$encodedPath").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 45000; readTimeout = 120000; doOutput = true
            setRequestProperty("apikey", TDP_SUPABASE_KEY)
            setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            setRequestProperty("Content-Type", "application/octet-stream")
            setRequestProperty("x-upsert", "false")
        }
        try {
            upload.outputStream.use { it.write(bytes) }
            val code = upload.responseCode
            val body = (if (code in 200..299) upload.inputStream else upload.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("Не удалось загрузить файл в хранилище (HTTP $code): $body")
            uploadSucceeded = true
            lastNetworkError = null
            break
        } catch (e: java.io.IOException) {
            lastNetworkError = e
            if (attempt < 3) Thread.sleep(1500L * attempt)
        } finally { upload.disconnect() }
    }
    if (!uploadSucceeded) {
        error("Соединение с онлайн-хранилищем сбрасывается. Попробуйте сменить VPN/сеть и повторить загрузку. Детали: ${lastNetworkError?.localizedMessage ?: "ошибка сети"}")
    }

    val row = JSONObject()
        .put("name", fileName)
        .put("brand", brand)
        .put("model", model)
        .put("year", year)
        .put("system", system)
        .put("description", description)
        .put("storage_path", path)
    val insert = (URL("$TDP_SUPABASE_URL/rest/v1/catalog_files").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"; connectTimeout = 15000; readTimeout = 20000; doOutput = true
        setRequestProperty("apikey", TDP_SUPABASE_KEY)
        setRequestProperty("Authorization", "Bearer ${session.accessToken}")
        setRequestProperty("Content-Type", "application/json")
        setRequestProperty("Prefer", "return=representation")
    }
    try {
        insert.outputStream.use { it.write(row.toString().toByteArray(Charsets.UTF_8)) }
        val code = insert.responseCode
        val body = (if (code in 200..299) insert.inputStream else insert.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) error("Файл загружен, но запись каталога не создана (HTTP $code): $body")
        val savedRows = runCatching { org.json.JSONArray(body) }.getOrNull()
        if (savedRows == null || savedRows.length() == 0) {
            error("Сервер не подтвердил сохранение записи в каталоге. Файл не считается опубликованным.")
        }
        val saved = savedRows.getJSONObject(0)
        if (saved.optString("storage_path") != path || saved.optString("name") != fileName) {
            error("Сервер вернул запись каталога, но данные не совпадают. Проверьте публикацию.")
        }
    } finally { insert.disconnect() }
}


fun replaceTruckDiagMaterial(session: TruckDiagAdminSession, id: String, fileName: String, bytes: ByteArray) {
    val safeName = fileName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "material.bin" }
    val newPath = "${UUID.randomUUID()}_$safeName"
    val encoded = URLEncoder.encode(newPath, "UTF-8").replace("+", "%20")
    val upload = (URL("$TDP_SUPABASE_URL/storage/v1/object/truckdiag-materials/$encoded").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"; connectTimeout = 20000; readTimeout = 60000; doOutput = true
        setRequestProperty("apikey", TDP_SUPABASE_KEY); setRequestProperty("Authorization", "Bearer ${session.accessToken}")
        setRequestProperty("Content-Type", "application/octet-stream"); setRequestProperty("x-upsert", "false")
    }
    try {
        upload.outputStream.use { it.write(bytes) }
        val code = upload.responseCode
        val body = (if (code in 200..299) upload.inputStream else upload.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) error("Не удалось загрузить новый файл (HTTP $code): $body")
    } finally { upload.disconnect() }
    val patchUrl = "$TDP_SUPABASE_URL/rest/v1/catalog_files?id=eq." + URLEncoder.encode(id, "UTF-8")
    val patch = (URL(patchUrl).openConnection() as HttpURLConnection).apply {
        requestMethod = "PATCH"; connectTimeout = 15000; readTimeout = 20000; doOutput = true
        setRequestProperty("apikey", TDP_SUPABASE_KEY); setRequestProperty("Authorization", "Bearer ${session.accessToken}")
        setRequestProperty("Content-Type", "application/json"); setRequestProperty("Prefer", "return=minimal")
    }
    try {
        patch.outputStream.use { it.write(JSONObject().put("name", fileName).put("storage_path", newPath).toString().toByteArray(Charsets.UTF_8)) }
        val code = patch.responseCode
        val body = (if (code in 200..299) patch.inputStream else patch.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) error("Новый файл загружен, но карточка каталога не обновлена (HTTP $code): $body")
    } finally { patch.disconnect() }
}

// Shared catalog replacement helper is used by the administrator catalog screen.


/** Delete a catalog row first, then its Storage object. If Storage cleanup fails,
 * the catalog entry is still removed and the returned message warns about an orphaned object. */
fun deleteTruckDiagMaterial(session: TruckDiagAdminSession, id: String, storagePath: String): String {
    val rowUrl = "$TDP_SUPABASE_URL/rest/v1/catalog_files?id=eq." + URLEncoder.encode(id, "UTF-8")
    val rowDelete = (URL(rowUrl).openConnection() as HttpURLConnection).apply {
        requestMethod = "DELETE"; connectTimeout = 15000; readTimeout = 20000
        setRequestProperty("apikey", TDP_SUPABASE_KEY)
        setRequestProperty("Authorization", "Bearer ${session.accessToken}")
        setRequestProperty("Accept", "application/json")
        setRequestProperty("Prefer", "return=representation")
    }
    try {
        val code = rowDelete.responseCode
        val body = (if (code in 200..299) rowDelete.inputStream else rowDelete.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) error("Не удалось удалить запись каталога (HTTP $code): $body")
        if (org.json.JSONArray(body).length() == 0) error("Запись не удалена: сервер не подтвердил удаление. Проверьте права администратора.")
    } finally { rowDelete.disconnect() }

    val encodedPath = storagePath.split("/").joinToString("/") {
        URLEncoder.encode(it, "UTF-8").replace("+", "%20")
    }
    val objectDelete = (URL("$TDP_SUPABASE_URL/storage/v1/object/truckdiag-materials/$encodedPath").openConnection() as HttpURLConnection).apply {
        requestMethod = "DELETE"; connectTimeout = 15000; readTimeout = 30000
        setRequestProperty("apikey", TDP_SUPABASE_KEY)
        setRequestProperty("Authorization", "Bearer ${session.accessToken}")
    }
    try {
        val code = objectDelete.responseCode
        val body = (if (code in 200..299) objectDelete.inputStream else objectDelete.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) return "Запись удалена из каталога, но файл в хранилище не удалён (HTTP $code)."
    } finally { objectDelete.disconnect() }
    return "Документ удалён из общего каталога и хранилища."
}
