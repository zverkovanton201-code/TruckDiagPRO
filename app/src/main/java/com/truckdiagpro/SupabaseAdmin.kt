package ru.truckdiag.pro

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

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
