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
import androidx.compose.runtime.snapshots.SnapshotStateList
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
    val repair: List<String>
)

private fun errorCodeToJson(item: ErrorCode): JSONObject {
    return JSONObject().apply {
        put("brand", item.brand)
        put("code", item.code)
        put("title", item.title)
        put("description", item.description)
        put("causes", JSONArray(item.causes))
        put("checks", JSONArray(item.checks))
        put("repair", JSONArray(item.repair))
    }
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
        repair = readList("repair")
    )
}

fun loadErrorCodes(context: Context): List<ErrorCode> {
    return try {
        val localFile = context.getFileStreamPath("error_codes_user.json")

        val json = if (localFile.exists()) {
            localFile.readText()
        } else {
            context.assets.open("error_codes.json")
                .bufferedReader()
                .use { it.readText() }
        }

        val root = JSONObject(json)
        val array = root.optJSONArray("codes") ?: JSONArray()

        (0 until array.length()).mapNotNull {
            array.optJSONObject(it)?.let { obj ->
                jsonToErrorCode(obj)
            }
        }
    } catch (e: Exception) {
        emptyList()
    }
}

private fun saveErrorCodes(
    context: Context,
    codes: List<ErrorCode>
) {
    val array = JSONArray()

    codes.forEach {
        array.put(errorCodeToJson(it))
    }

    val root = JSONObject()
        .put("version", 1)
        .put("codes", array)

    context.openFileOutput(
        "error_codes_user.json",
        Context.MODE_PRIVATE
    ).bufferedWriter().use {
        it.write(root.toString())
    }
}

@Composable
fun ErrorCodesScreen(
    onBack: () -> Unit = {}
) {
    val context = LocalContext.current

    val allCodes = remember {
        mutableStateListOf<ErrorCode>().apply {
            addAll(loadErrorCodes(context))
        }
    }

    var searchText by remember { mutableStateOf("") }
    var selectedBrand by remember { mutableStateOf("Все марки") }
    var brandMenuExpanded by remember { mutableStateOf(false) }
    var selectedCode by remember { mutableStateOf<ErrorCode?>(null) }

    var showEditor by remember { mutableStateOf(false) }
    var editingIndex by remember { mutableIntStateOf(-1) }

    var brand by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var causes by remember { mutableStateOf("") }
    var checks by remember { mutableStateOf("") }
    var repair by remember { mutableStateOf("") }

    var showDeleteDialog by remember { mutableStateOf(false) }

    fun openEditor(index: Int) {
        editingIndex = index

        val item = if (index >= 0) allCodes[index] else null

        brand = item?.brand ?: ""
        code = item?.code ?: ""
        title = item?.title ?: ""
        description = item?.description ?: ""
        causes = item?.causes?.joinToString("\n") ?: ""
        checks = item?.checks?.joinToString("\n") ?: ""
        repair = item?.repair?.joinToString("\n") ?: ""

        showEditor = true
    }

    fun saveEditor() {
        if (brand.isBlank() || code.isBlank() || title.isBlank()) {
            return
        }

        fun parseLines(value: String): List<String> {
            return value.lines()
                .map { it.trim() }
                .filter { it.isNotBlank() }
        }

        val item = ErrorCode(
            brand = brand.trim(),
            code = code.trim(),
            title = title.trim(),
            description = description.trim(),
            causes = parseLines(causes),
            checks = parseLines(checks),
            repair = parseLines(repair)
        )

        if (editingIndex >= 0) {
            allCodes[editingIndex] = item
        } else {
            allCodes.add(item)
        }

        saveErrorCodes(context, allCodes.toList())

        selectedCode = null
        showEditor = false
    }

    val brands = listOf("Все марки") +
        allCodes.map { it.brand }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()

    val filteredCodes = allCodes.filter { item ->
        val matchesBrand =
            selectedBrand == "Все марки" ||
            item.brand.equals(selectedBrand, ignoreCase = true)

        val query = searchText.trim()

        val matchesSearch =
            query.isEmpty() ||
            item.code.contains(query, ignoreCase = true) ||
            item.title.contains(query, ignoreCase = true) ||
            item.description.contains(query, ignoreCase = true) ||
            item.brand.contains(query, ignoreCase = true)

        matchesBrand && matchesSearch
    }

    if (showEditor) {
        AlertDialog(
            onDismissRequest = { showEditor = false },
            title = {
                Text(
                    if (editingIndex >= 0) {
                        "Редактировать ошибку"
                    } else {
                        "Добавить ошибку"
                    }
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 500.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    OutlinedTextField(
                        value = brand,
                        onValueChange = { brand = it },
                        label = { Text("Марка техники") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it },
                        label = { Text("Код ошибки") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Название ошибки") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Описание") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2
                    )

                    OutlinedTextField(
                        value = causes,
                        onValueChange = { causes = it },
                        label = { Text("Причины — каждый пункт с новой строки") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )

                    OutlinedTextField(
                        value = checks,
                        onValueChange = { checks = it },
                        label = { Text("Что проверить — каждый пункт с новой строки") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )

                    OutlinedTextField(
                        value = repair,
                        onValueChange = { repair = it },
                        label = { Text("Ремонт — каждый пункт с новой строки") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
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
                TextButton(
                    onClick = { showEditor = false }
                ) {
                    Text("Отмена")
                }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Удалить ошибку?") },
            text = { Text("Запись будет удалена из базы.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val index = allCodes.indexOf(selectedCode)
                        if (index >= 0) {
                            allCodes.removeAt(index)
                            saveErrorCodes(context, allCodes.toList())
                        }

                        selectedCode = null
                        showDeleteDialog = false
                    }
                ) {
                    Text("Удалить")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteDialog = false }
                ) {
                    Text("Отмена")
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
    ) {
        if (selectedCode == null) {
            Text(
                text = "База кодов ошибок",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(12.dp))

            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Назад")
            }

            Spacer(Modifier.height(8.dp))

            Button(
                onClick = { openEditor(-1) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("+ Добавить ошибку")
            }

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = searchText,
                onValueChange = { searchText = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Поиск ошибки") },
                placeholder = { Text("Например: MID 128, FMI 9") },
                singleLine = true
            )

            Spacer(Modifier.height(12.dp))

            Box {
                OutlinedButton(
                    onClick = { brandMenuExpanded = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(selectedBrand)
                }

                DropdownMenu(
                    expanded = brandMenuExpanded,
                    onDismissRequest = {
                        brandMenuExpanded = false
                    }
                ) {
                    brands.forEach { item ->
                        DropdownMenuItem(
                            text = { Text(item) },
                            onClick = {
                                selectedBrand = item
                                brandMenuExpanded = false
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Text("Найдено ошибок: ${filteredCodes.size}")

            Spacer(Modifier.height(8.dp))

            if (filteredCodes.isEmpty()) {
                Text("Ошибок пока нет. Нажмите «Добавить ошибку».")
            }

            filteredCodes.forEach { item ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp)
                        .clickable {
                            selectedCode = item
                        }
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            "${item.brand} — ${item.code}",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )

                        Text(item.title)

                        if (item.description.isNotBlank()) {
                            Text(
                                item.description,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }

                        Text(
                            "Нажмите для подробностей",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        } else {
            val item = selectedCode!!

            Text(
                "Описание ошибки",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(12.dp))

            OutlinedButton(
                onClick = { selectedCode = null },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Назад к списку")
            }

            Spacer(Modifier.height(12.dp))

            Button(
                onClick = {
                    openEditor(allCodes.indexOf(item))
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Редактировать")
            }

            Spacer(Modifier.height(6.dp))

            OutlinedButton(
                onClick = { showDeleteDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Удалить ошибку")
            }

            Spacer(Modifier.height(16.dp))

            Text(
                "${item.brand} — ${item.code}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(12.dp))

            Text(item.title, fontWeight = FontWeight.Bold)

            Spacer(Modifier.height(8.dp))

            Text(item.description)

            if (item.causes.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text("Возможные причины:", fontWeight = FontWeight.Bold)
                item.causes.forEach { Text("• $it") }
            }

            if (item.checks.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text("Что проверить:", fontWeight = FontWeight.Bold)
                item.checks.forEach { Text("• $it") }
            }

            if (item.repair.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text("Способы устранения:", fontWeight = FontWeight.Bold)
                item.repair.forEach { Text("• $it") }
            }
        }
    }
}
