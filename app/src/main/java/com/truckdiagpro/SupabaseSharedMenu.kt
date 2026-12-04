package ru.truckdiag.pro

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private const val TDP_MENU_URL = "https://lkiysyuhhakevohufakz.supabase.co"
private const val TDP_MENU_KEY = "sb_publishable__7Soi-WIPyJp7QrAijuCVQ_ykIIDudx"

/** Returns null when the shared menu row has not yet been initialized. */
fun fetchTruckDiagSharedMenu(): List<MenuNode>? {
    val endpoint = "$TDP_MENU_URL/rest/v1/truckdiag_menu_tree?select=menu_json,updated_at&id=eq.main"
    val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 15000
        readTimeout = 20000
        setRequestProperty("apikey", TDP_MENU_KEY)
        setRequestProperty("Authorization", "Bearer $TDP_MENU_KEY")
        setRequestProperty("Accept", "application/json")
    }
    try {
        val code = connection.responseCode
        val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) error("Supabase: не удалось загрузить общее меню (HTTP $code): $body")
        val rows = JSONArray(body)
        if (rows.length() == 0) return null
        val json = rows.getJSONObject(0).optJSONArray("menu_json")
            ?: error("Облачная запись меню имеет неверный формат.")
        return menuFromJson(json)
    } finally {
        connection.disconnect()
    }
}

/** Publishes the complete menu tree. RLS on Supabase limits this write to verified TDS admins. */
fun publishTruckDiagSharedMenu(session: TruckDiagAdminSession, nodes: List<MenuNode>) {
    val payload = JSONObject()
        .put("id", "main")
        .put("menu_json", menuToJson(nodes))
        .put("updated_by", session.userId)
    val endpoint = "$TDP_MENU_URL/rest/v1/truckdiag_menu_tree?on_conflict=id"
    val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 15000
        readTimeout = 25000
        doOutput = true
        setRequestProperty("apikey", TDP_MENU_KEY)
        setRequestProperty("Authorization", "Bearer ${session.accessToken}")
        setRequestProperty("Content-Type", "application/json")
        setRequestProperty("Accept", "application/json")
        setRequestProperty("Prefer", "resolution=merge-duplicates,return=minimal")
    }
    try {
        connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) error("Supabase: не удалось сохранить общее меню (HTTP $code): $body")
    } finally {
        connection.disconnect()
    }
}
