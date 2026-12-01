package ru.truckdiag.pro

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

data class ErrorCode(
    val brand: String,
    val code: String,
    val title: String,
    val description: String,
    val causes: List<String>,
    val checks: List<String>,
    val repair: List<String>,
    val model: String = ""
)

private fun errorCodeToJson(item: ErrorCode) = JSONObject().apply {
    put("brand", item.brand)
    put("model", item.model)
    put("code", item.code)
    put("title", item.title)
    put("description", item.description)
    put("causes", JSONArray(item.causes))
    put("checks", JSONArray(item.checks))
    put("repair", JSONArray(item.repair))
}

private fun jsonToErrorCode(item: JSONObject): ErrorCode {
    fun readList(key: String): List<String> {
        val array = item.optJSONArray(key) ?: JSONArray()
        return (0 until array.length()).map { array.optString(it) }
    }

    return ErrorCode(
        brand = item.optString("brand"),
        code = item.optString("code"),
        title = item.optString("title"),
        description = item.optString("description"),
        causes = readList("causes"),
        checks = readList("checks"),
        repair = readList("repair"),
        model = item.optString("model")
    )
}

private fun parseErrorCodes(json: String): List<ErrorCode> {
    val array = JSONObject(json).optJSONArray("codes") ?: JSONArray()
    return (0 until array.length()).mapNotNull { index ->
        array.optJSONObject(index)?.let { jsonToErrorCode(it) }
    }
}

private fun errorCodeKey(item: ErrorCode): String =
    "${item.brand.trim().lowercase()}|${item.model.trim().lowercase()}|${item.code.trim().replace(Regex("\\s+"), "").lowercase()}"

fun loadErrorCodes(context: Context): List<ErrorCode> {
    // Встроенная база всегда загружается первой. Локальные записи не могут
    // случайно скрыть её, даже если локальный файл пустой или повреждён.
    val builtIn = runCatching {
        context.assets.open("error_codes.json").bufferedReader().use {
            parseErrorCodes(it.readText())
        }
    }.getOrDefault(emptyList())

    val local = runCatching {
        val file = context.getFileStreamPath("error_codes_user.json")
        if (file.exists()) parseErrorCodes(file.readText()) else emptyList()
    }.getOrDefault(emptyList())

    // Пользовательская запись с тем же ключом заменяет встроенную;
    // остальные встроенные и пользовательские записи сохраняются.
    val merged = linkedMapOf<String, ErrorCode>()
    builtIn.forEach { merged[errorCodeKey(it)] = it }
    local.forEach { merged[errorCodeKey(it)] = it }
    return merged.values.toList()
}

private fun saveErrorCodes(context: Context, codes: List<ErrorCode>) {
    val root = JSONObject().put(
        "version", 2
    ).put(
        "codes",
        JSONArray().apply {
            codes.forEach { put(errorCodeToJson(it)) }
        }
    )

    context.openFileOutput(
        "error_codes_user.json",
        Context.MODE_PRIVATE
    ).bufferedWriter().use {
        it.write(root.toString())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ErrorCodesScreen(
    isAdmin: Boolean = false,
    adminSession: TruckDiagAdminSession? = null,
    onBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cloudLoading by remember { mutableStateOf(false) }
    var cloudStatus by remember { mutableStateOf("Загружаем общую базу…") }

    val allCodes = remember {
        mutableStateListOf<ErrorCode>().apply {
            addAll(loadErrorCodes(context))
        }
    }

    var searchText by remember { mutableStateOf("") }
    var selectedVehicle by remember { mutableStateOf("Все автомобили") }
    var vehicleMenu by remember { mutableStateOf(false) }
    var selectedCode by remember { mutableStateOf<ErrorCode?>(null) }

    var showEditor by remember { mutableStateOf(false) }
    var editingIndex by remember { mutableIntStateOf(-1) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    var brand by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var causes by remember { mutableStateOf("") }
    var checks by remember { mutableStateOf("") }
    var repair by remember { mutableStateOf("") }

    LaunchedEffect(adminSession) {
        cloudLoading = true
        cloudStatus = "Синхронизация с общей базой…"
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val remote = fetchOnlineErrorCodes()
                if (adminSession != null) {
                    // Import existing bundled/local entries once; existing cloud entries are never overwritten.
                    loadErrorCodes(context).forEach { runCatching { insertOnlineErrorCodeIfMissing(adminSession, it) } }
                }
                remote + if (adminSession != null) fetchOnlineErrorCodes() else emptyList()
            }
        }
        result.onSuccess { remote ->
            val merged = linkedMapOf<String, ErrorCode>()
            loadErrorCodes(context).forEach { merged[errorCodeKey(it)] = it }
            remote.forEach { merged[errorCodeKey(it)] = it }
            allCodes.clear()
            allCodes.addAll(merged.values)
            saveErrorCodes(context, allCodes.toList())
            cloudStatus = "Общая база подключена • онлайн-записей: ${remote.size}"
        }.onFailure {
            cloudStatus = "Нет связи с общей базой. Показаны сохранённые коды."
        }
        cloudLoading = false
    }

    fun refreshCloud() {
        scope.launch {
            cloudLoading = true
            cloudStatus = "Обновляем базу…"
            val result = withContext(Dispatchers.IO) { runCatching { fetchOnlineErrorCodes() } }
            result.onSuccess { remote ->
                val merged = linkedMapOf<String, ErrorCode>()
                loadErrorCodes(context).forEach { merged[errorCodeKey(it)] = it }
                remote.forEach { merged[errorCodeKey(it)] = it }
                allCodes.clear()
                allCodes.addAll(merged.values)
                saveErrorCodes(context, allCodes.toList())
                cloudStatus = "Обновлено • онлайн-записей: ${remote.size}"
            }.onFailure { cloudStatus = "Ошибка обновления: ${it.message}" }
            cloudLoading = false
        }
    }

    val vehicles = listOf("Все автомобили") +
        allCodes.map {
            if (it.model.isBlank()) it.brand
            else "${it.brand} ${it.model}"
        }.filter { it.isNotBlank() }.distinct().sorted()

    fun openEditor(index: Int) {
        editingIndex = index
        val item = allCodes.getOrNull(index)

        brand = item?.brand.orEmpty()
        model = item?.model.orEmpty()
        code = item?.code.orEmpty()
        title = item?.title.orEmpty()
        description = item?.description.orEmpty()
        causes = item?.causes?.joinToString("\n").orEmpty()
        checks = item?.checks?.joinToString("\n").orEmpty()
        repair = item?.repair?.joinToString("\n").orEmpty()

        showEditor = true
    }

    fun saveEditor() {
        if (brand.isBlank() || code.isBlank() || title.isBlank()) return

        fun lines(value: String) =
            value.lines().map { it.trim() }.filter { it.isNotBlank() }

        val item = ErrorCode(
            brand.trim(),
            code.trim(),
            title.trim(),
            description.trim(),
            lines(causes),
            lines(checks),
            lines(repair),
            model.trim()
        )

        val oldItem = if (editingIndex >= 0) allCodes.getOrNull(editingIndex) else null
        if (editingIndex >= 0) {
            allCodes[editingIndex] = item
        } else {
            allCodes.add(item)
        }

        saveErrorCodes(context, allCodes.toList())
        if (adminSession != null) {
            scope.launch {
                cloudLoading = true
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        if (oldItem != null && errorCodeKey(oldItem) != errorCodeKey(item)) {
                            deleteOnlineErrorCode(adminSession, oldItem)
                        }
                        upsertOnlineErrorCode(adminSession, item)
                    }
                }
                cloudStatus = if (result.isSuccess) "Код опубликован в общей базе." else "Сохранено на телефоне, но онлайн-отправка не удалась: ${result.exceptionOrNull()?.message}"
                cloudLoading = false
            }
        } else {
            cloudStatus = "Сохранено на этом устройстве. Для публикации войдите как администратор."
        }

        selectedCode = null
        showEditor = false
    }

    val filtered = allCodes.filter { item ->
        val vehicle = if (item.model.isBlank()) {
            item.brand
        } else {
            "${item.brand} ${item.model}"
        }

        (selectedVehicle == "Все автомобили" ||
            vehicle.equals(selectedVehicle, true)) &&
            (
                searchText.isBlank() ||
                    item.code.replace(Regex("\\s+"), "").contains(searchText.replace(Regex("\\s+"), ""), true) ||
                    item.title.contains(searchText, true) ||
                    item.description.contains(searchText, true) ||
                    item.brand.contains(searchText, true) ||
                    item.model.contains(searchText, true)
            )
    }

    if (showEditor) {
        AlertDialog(
            onDismissRequest = { showEditor = false },
            title = {
                Text(
                    if (editingIndex >= 0)
                        "Изменить код ошибки"
                    else
                        "Добавить код ошибки"
                )
            },
            text = {
                Column(
                    Modifier.fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    OutlinedTextField(
                        brand,
                        { brand = it },
                        label = { Text("Марка автомобиля") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        model,
                        { model = it },
                        label = { Text("Модель") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        code,
                        { code = it },
                        label = { Text("Код ошибки") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        title,
                        { title = it },
                        label = { Text("Название ошибки") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        description,
                        { description = it },
                        label = { Text("Расшифровка / описание") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2
                    )

                    OutlinedTextField(
                        causes,
                        { causes = it },
                        label = {
                            Text("Причины — каждый пункт с новой строки")
                        },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2
                    )

                    OutlinedTextField(
                        checks,
                        { checks = it },
                        label = {
                            Text("Что проверить — каждый пункт с новой строки")
                        },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2
                    )

                    OutlinedTextField(
                        repair,
                        { repair = it },
                        label = {
                            Text("Действия по устранению")
                        },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { saveEditor() },
                    enabled = brand.isNotBlank() &&
                        code.isNotBlank() &&
                        title.isNotBlank()
                ) {
                    Text("Сохранить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditor = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Удалить запись?") },
            text = {
                Text("Код ошибки будет удалён из базы.")
            },
            confirmButton = {
                TextButton(onClick = {
                    val index = allCodes.indexOf(selectedCode)

                    if (index >= 0) {
                        val removed = allCodes.removeAt(index)
                        saveErrorCodes(context, allCodes.toList())
                        if (adminSession != null) {
                            scope.launch {
                                val result = withContext(Dispatchers.IO) { runCatching { deleteOnlineErrorCode(adminSession, removed) } }
                                cloudStatus = if (result.isSuccess) "Код удалён из общей базы." else "Ошибка удаления из онлайн-базы: ${result.exceptionOrNull()?.message}"
                            }
                        }
                    }

                    selectedCode = null
                    showDeleteDialog = false
                }) {
                    Text("Удалить")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                }) {
                    Text("Отмена")
                }
            }
        )
    }

    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        if (selectedCode == null) {

            Text(
                "ПОИСК КОДОВ ОШИБОК",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            if (isAdmin) {
                Spacer(Modifier.height(8.dp))
                Text(cloudStatus, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(
                    onClick = { refreshCloud() },
                    enabled = !cloudLoading,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (cloudLoading) "Обновление…" else "⟳ Обновить общую базу") }
            }

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = searchText,
                onValueChange = { searchText = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(if (isAdmin) "Поиск по коду или описанию" else "Введите код ошибки") },
                placeholder = { Text("Например: MID 128 FMI 9") },
                singleLine = true
            )

            if (isAdmin) {
                Spacer(Modifier.height(10.dp))
                ExposedDropdownMenuBox(
                    expanded = vehicleMenu,
                    onExpandedChange = { vehicleMenu = !vehicleMenu }
                ) {
                    OutlinedTextField(
                        value = selectedVehicle,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Выберите автомобиль") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = vehicleMenu) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = vehicleMenu,
                        onDismissRequest = { vehicleMenu = false }
                    ) {
                        vehicles.forEach { vehicle ->
                            DropdownMenuItem(
                                text = { Text(vehicle) },
                                onClick = {
                                    selectedVehicle = vehicle
                                    vehicleMenu = false
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("Все записи базы: ${allCodes.size}")
            } else if (searchText.isBlank()) {
                Spacer(Modifier.height(12.dp))
                Text("Введите код ошибки — приложение найдёт расшифровку в общей базе.")
            } else {
                Spacer(Modifier.height(12.dp))
                Text("Результаты поиска: ${filtered.size}")
            }

            if (isAdmin || searchText.isNotBlank()) filtered.forEach { item ->
                Card(
                    Modifier.fillMaxWidth()
                        .padding(vertical = 5.dp)
                        .clickable {
                            selectedCode = item
                        }
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            "${item.brand} ${item.model} • ${item.code}",
                            fontWeight = FontWeight.Bold
                        )

                        Text(item.title)

                        Text(
                            "Открыть расшифровку и действия",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (searchText.isNotBlank() && filtered.isEmpty()) {
                Text("Код не найден. Проверьте написание или попробуйте другой формат.")
            }

            if (isAdmin && adminSession != null) {
                Spacer(Modifier.height(14.dp))

                Button(
                    onClick = { openEditor(-1) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("+ Добавить код ошибки")
                }
            }

        } else {

            val item = selectedCode!!

            Text(
                "РАСШИФРОВКА ОШИБКИ",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(10.dp))

            OutlinedButton(
                onClick = { selectedCode = null },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Назад к поиску")
            }

            Spacer(Modifier.height(14.dp))

            Text(
                "${item.brand} ${item.model} • ${item.code}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            Text(
                item.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            if (item.description.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(item.description)
            }

            if (item.causes.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text("ВОЗМОЖНЫЕ ПРИЧИНЫ", fontWeight = FontWeight.Bold)

                item.causes.forEach {
                    Text("• $it")
                }
            }

            if (item.checks.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text("ЧТО ПРОВЕРИТЬ", fontWeight = FontWeight.Bold)

                item.checks.forEach {
                    Text("• $it")
                }
            }

            if (item.repair.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text("ДЕЙСТВИЯ ПО УСТРАНЕНИЮ", fontWeight = FontWeight.Bold)

                item.repair.forEach {
                    Text("• $it")
                }
            }

            if (isAdmin && adminSession != null) {
                Spacer(Modifier.height(18.dp))

                OutlinedButton(
                    onClick = {
                        openEditor(allCodes.indexOf(item))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Редактировать запись")
                }

                TextButton(
                    onClick = { showDeleteDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Удалить запись")
                }
            }
        }
    }
}
