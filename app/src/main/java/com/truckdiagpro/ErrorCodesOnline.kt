package ru.truckdiag.pro

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private const val ERROR_DB_URL = "https://lkiysyuhhakevohufakz.supabase.co"
private const val ERROR_DB_KEY = "sb_publishable__7Soi-WIPyJp7QrAijuCVQ_ykIIDudx"

private fun errorDbConnection(path: String, method: String, session: TruckDiagAdminSession? = null, body: String? = null, prefer: String? = null): HttpURLConnection {
    val c = (URL("$ERROR_DB_URL$path").openConnection() as HttpURLConnection).apply {
        requestMethod = method
        connectTimeout = 15000
        readTimeout = 25000
        if (body != null) doOutput = true
        setRequestProperty("apikey", ERROR_DB_KEY)
        setRequestProperty("Authorization", "Bearer ${session?.accessToken ?: ERROR_DB_KEY}")
        setRequestProperty("Accept", "application/json")
        if (body != null) setRequestProperty("Content-Type", "application/json")
        if (prefer != null) setRequestProperty("Prefer", prefer)
    }
    if (body != null) c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
    return c
}

private fun errorCodePayload(item: ErrorCode) = JSONObject()
    .put("brand", item.brand.trim())
    .put("model", item.model.trim())
    .put("code", item.code.trim())
    .put("title", item.title.trim())
    .put("description", item.description)
    .put("causes", JSONArray(item.causes))
    .put("checks", JSONArray(item.checks))
    .put("repair", JSONArray(item.repair))

private fun errorCodeFromCloud(o: JSONObject): ErrorCode {
    fun list(key: String): List<String> {
        val a = o.optJSONArray(key) ?: JSONArray()
        return (0 until a.length()).map { a.optString(it) }
    }
    return ErrorCode(
        brand = o.optString("brand"),
        model = o.optString("model"),
        code = o.optString("code"),
        title = o.optString("title"),
        description = o.optString("description"),
        causes = list("causes"),
        checks = list("checks"),
        repair = list("repair")
    )
}

fun fetchOnlineErrorCodes(): List<ErrorCode> {
    val c = errorDbConnection("/rest/v1/error_code_entries?select=brand,model,code,title,description,causes,checks,repair&order=brand.asc,model.asc,code.asc", "GET")
    try {
        val status = c.responseCode
        val body = (if (status in 200..299) c.inputStream else c.errorStream).bufferedReader().use { it.readText() }
        if (status !in 200..299) error("Онлайн-база кодов: HTTP $status $body")
        val a = JSONArray(body)
        return (0 until a.length()).map { errorCodeFromCloud(a.getJSONObject(it)) }
    } finally { c.disconnect() }
}

/** Migration uses ignore-duplicates so existing cloud descriptions are never overwritten. */
fun insertOnlineErrorCodeIfMissing(session: TruckDiagAdminSession, item: ErrorCode) {
    val path = "/rest/v1/error_code_entries?on_conflict=brand,model,code"
    val c = errorDbConnection(path, "POST", session, JSONArray().put(errorCodePayload(item)).toString(), "resolution=ignore-duplicates,return=minimal")
    try {
        val status = c.responseCode
        val body = (if (status in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (status !in 200..299) error("Не удалось перенести код ${item.code}: HTTP $status $body")
    } finally { c.disconnect() }
}

fun upsertOnlineErrorCode(session: TruckDiagAdminSession, item: ErrorCode) {
    val path = "/rest/v1/error_code_entries?on_conflict=brand,model,code"
    val c = errorDbConnection(path, "POST", session, JSONArray().put(errorCodePayload(item)).toString(), "resolution=merge-duplicates,return=minimal")
    try {
        val status = c.responseCode
        val body = (if (status in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (status !in 200..299) error("Не удалось опубликовать код: HTTP $status $body")
    } finally { c.disconnect() }
}

fun deleteOnlineErrorCode(session: TruckDiagAdminSession, item: ErrorCode) {
    fun q(v: String) = URLEncoder.encode(v, "UTF-8")
    val path = "/rest/v1/error_code_entries?brand=eq.${q(item.brand)}&model=eq.${q(item.model)}&code=eq.${q(item.code)}"
    val c = errorDbConnection(path, "DELETE", session, prefer = "return=minimal")
    try {
        val status = c.responseCode
        val body = (if (status in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (status !in 200..299) error("Не удалось удалить код: HTTP $status $body")
    } finally { c.disconnect() }
}
