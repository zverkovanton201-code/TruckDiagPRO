package ru.truckdiag.pro

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val TDS_AI_SUPABASE_URL = "https://lkiysyuhhakevohufakz.supabase.co"
private const val TDS_AI_PUBLIC_KEY = "sb_publishable__7Soi-WIPyJp7QrAijuCVQ_ykIIDudx"

private data class TdsAiMessage(val role: String, val content: String)

private fun requestTdsAiAnswer(messages: List<TdsAiMessage>, vehicleContext: String): Pair<String, String> {
    val payloadMessages = JSONArray()
    messages.takeLast(14).forEach { item ->
        payloadMessages.put(JSONObject().put("role", item.role).put("content", item.content))
    }
    val payload = JSONObject()
        .put("messages", payloadMessages)
        .put("vehicleContext", vehicleContext.take(1500))

    val connection = (URL("$TDS_AI_SUPABASE_URL/functions/v1/tds-ai").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 20000
        readTimeout = 90000
        doOutput = true
        setRequestProperty("apikey", TDS_AI_PUBLIC_KEY)
        setRequestProperty("Authorization", "Bearer $TDS_AI_PUBLIC_KEY")
        setRequestProperty("Content-Type", "application/json; charset=utf-8")
        setRequestProperty("Accept", "application/json")
    }

    try {
        connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val status = connection.responseCode
        val responseText = (if (status in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val response = runCatching { JSONObject(responseText) }.getOrNull()
        if (status !in 200..299) {
            val detail = response?.optString("error").orEmpty().ifBlank { "HTTP $status" }
            if (status == 404) error("ИИ-сервер ещё не подключён. Следующим шагом настроим серверную функцию и ключ нейросети.")
            error("Не удалось получить ответ ИИ: $detail")
        }
        val answer = response?.optString("answer").orEmpty()
        if (answer.isBlank()) error("Нейросеть вернула пустой ответ.")
        return answer to response?.optString("provider").orEmpty()
    } finally {
        connection.disconnect()
    }
}

@Composable
fun AiDiagnosticScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var vehicleContext by remember { mutableStateOf("") }
    var question by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf("") }
    var providerName by remember { mutableStateOf("") }
    var messages by remember {
        mutableStateOf(
            listOf(
                TdsAiMessage(
                    "assistant",
                    "Здравствуйте! Я ИИ-диагност TDS. Помогу разобраться с неисправностью грузовика, автобуса или спецтехники.\n\nУкажите марку, модель, год, двигатель, симптомы и коды ошибок. Будем проверять по шагам."
                )
            )
        )
    }

    Column(Modifier.fillMaxWidth()) {
        Text("ИИ-ДИАГНОСТ TDS", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text("Помощник по электрике, механике, CAN/J1939, блокам управления и поиску неисправностей.")
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = vehicleContext,
            onValueChange = { vehicleContext = it },
            label = { Text("Данные автомобиля") },
            placeholder = { Text("Например: Volvo FH4 2019, D13, I-Shift") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            maxLines = 4
        )
        Spacer(Modifier.height(10.dp))
        Column(
            Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 420.dp)
                .verticalScroll(rememberScrollState())
        ) {
            messages.forEach { message ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (message.role == "assistant")
                            MaterialTheme.colorScheme.surfaceVariant
                        else MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(if (message.role == "assistant") "TDS ИИ" else "Вы",
                            style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(4.dp))
                        Text(message.content)
                    }
                }
            }
        }
        if (providerName.isNotBlank()) {
            Text("Модель: $providerName", style = MaterialTheme.typography.labelSmall)
        }
        if (errorText.isNotBlank()) {
            Text(errorText, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = question,
            onValueChange = { question = it },
            label = { Text("Опишите неисправность или задайте вопрос") },
            placeholder = { Text("Например: не выходит на связь блок EBS...") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            maxLines = 5
        )
        Spacer(Modifier.height(8.dp))
        Button(
            enabled = !loading && question.isNotBlank(),
            onClick = {
                val text = question.trim()
                val updated = messages + TdsAiMessage("user", text)
                messages = updated
                question = ""
                errorText = ""
                loading = true
                scope.launch {
                    try {
                        val result = withContext(Dispatchers.IO) {
                            requestTdsAiAnswer(updated, vehicleContext)
                        }
                        messages = messages + TdsAiMessage("assistant", result.first)
                        providerName = result.second
                    } catch (e: Exception) {
                        errorText = e.message ?: "Не удалось связаться с ИИ."
                    } finally {
                        loading = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (loading) "ИИ анализирует неисправность…" else "Отправить запрос")
        }
        Text(
            "Важно: рекомендации ИИ нужно подтверждать измерениями и документацией именно для вашей модели и года выпуска. Не проверяйте цепи под напряжением без соблюдения мер безопасности.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
