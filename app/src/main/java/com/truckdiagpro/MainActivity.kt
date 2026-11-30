package com.truckdiagpro

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                TruckDiagApp()
            }
        }
    }
}

private data class TruckFile(
    val name: String,
    val path: String
)

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TruckDiagApp() {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences("truckdiag", 0)
    }

    var section by remember { mutableStateOf<String?>(null) }
    var selectedBrand by remember { mutableStateOf<String?>(null) }
    var selectedModel by remember { mutableStateOf<String?>(null) }

    var isAdmin by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    var showChangePassword by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf("") }

    var files by remember { mutableStateOf<List<TruckFile>>(emptyList()) }

    fun loadFiles(): List<TruckFile> {
        val json = prefs.getString("files", "[]") ?: "[]"
        val result = mutableListOf<TruckFile>()
        try {
            val array = JSONArray(json)
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                result.add(
                    TruckFile(
                        name = item.optString("name"),
                        path = item.optString("path")
                    )
                )
            }
        } catch (_: Exception) {
            // If saved data is damaged, show an empty file list.
        }
        return result
    }

    fun saveFiles(list: List<TruckFile>) {
        val array = JSONArray()
        list.forEach { file ->
            val item = JSONObject()
            item.put("name", file.name)
            item.put("path", file.path)
            array.put(item)
        }
        prefs.edit().putString("files", array.toString()).apply()
        files = list
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val displayName = uri.lastPathSegment
                    ?.substringAfterLast('/')
                    ?.takeIf { it.isNotBlank() }
                    ?: "Файл ${System.currentTimeMillis()}"
                val destination = File(
                    context.filesDir,
                    "truckdiag_${System.currentTimeMillis()}_${displayName.substringAfterLast('.', "file")}"
                )
                context.contentResolver.openInputStream(uri)?.use { input ->
                    destination.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: throw IllegalStateException("Не удалось открыть файл")

                saveFiles(
                    files + TruckFile(
                        name = displayName,
                        path = destination.absolutePath
                    )
                )
                errorMessage = "Файл добавлен: $displayName"
            } catch (e: Exception) {
                errorMessage = "Не удалось добавить файл: ${e.localizedMessage ?: "ошибка"}"
            }
        }
    }

    LaunchedEffect(Unit) {
        files = loadFiles()
    }

    val brands = remember {
        linkedMapOf(
            "VOLVO" to listOf("FH", "FH12", "FH4", "FM", "FMX", "VNL"),
            "MAN" to listOf("F2000", "TGA", "TGL", "TGM", "TGS", "TGX"),
            "MERCEDES-BENZ" to listOf("Actros", "Atego", "Axor", "Arocs"),
            "DAF" to listOf("XF", "CF", "LF", "XG"),
            "SCANIA" to listOf("R", "P", "G", "S", "4 Series"),
            "RENAULT" to listOf("Premium", "Magnum", "Kerax", "T"),
            "IVECO" to listOf("EuroCargo", "EuroTech", "Stralis", "S-Way"),
            "KAMAZ" to listOf("65115", "6520", "65117", "5490"),
            "MAZ" to listOf("5440", "6430", "6312"),
            "HINO" to listOf("300", "500", "700"),
            "HYUNDAI" to listOf("HD65", "HD78", "HD120")
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("TruckDiagPRO") },
                navigationIcon = {
                    if (section != null) {
                        TextButton(
                            onClick = {
                                when {
                                    selectedModel != null -> selectedModel = null
                                    selectedBrand != null -> selectedBrand = null
                                    else -> section = null
                                }
                            }
                        ) {
                            Text("Назад")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Top
        ) {
            if (section == null) {
                Text(
                    "ДИАГНОСТИКА ГРУЗОВОГО ТРАНСПОРТА",
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(Modifier.height(20.dp))

                listOf(
                    "Марки и модели",
                    "Электросхемы",
                    "Диагностика",
                    "Коды ошибок",
                    "Мои файлы",
                    "Администратор"
                ).forEach { item ->
                    Button(
                        onClick = {
                            section = item
                            selectedBrand = null
                            selectedModel = null
                            if (item == "Администратор" && !isAdmin) {
                                showPassword = true
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp)
                    ) {
                        Text(item)
                    }
                }
            } else {
                Text(
                    section.orEmpty(),
                    style = MaterialTheme.typography.headlineSmall
                )
                Spacer(Modifier.height(15.dp))

                when (section) {
                    "Марки и модели" -> {
                        if (selectedBrand == null) {
                            brands.keys.forEach { brand ->
                                OutlinedButton(
                                    onClick = {
                                        selectedBrand = brand
                                        selectedModel = null
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(brand)
                                }
                            }
                        } else {
                            Text("Модели $selectedBrand")
                            brands[selectedBrand].orEmpty().forEach { model ->
                                OutlinedButton(
                                    onClick = { selectedModel = model },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(model)
                                }
                            }
                            if (selectedModel != null) {
                                Text("Выбрано: $selectedBrand $selectedModel")
                                Button(
                                    onClick = { section = "Электросхемы" },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Открыть электросхемы")
                                }
                            }
                        }
                    }

                    "Электросхемы" -> {
                        Text(
                            "Автомобиль: ${selectedBrand ?: "Не выбран"} ${selectedModel.orEmpty()}"
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                filePicker.launch(arrayOf("application/pdf", "image/*"))
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Добавить схему")
                        }
                        if (files.isEmpty()) {
                            Text("Пока нет добавленных файлов.")
                        } else {
                            files.forEach { file ->
                                Text(
                                    text = file.name,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            errorMessage =
                                                "Файл сохранён в приложении:\n${file.path}"
                                        }
                                        .padding(12.dp)
                                )
                            }
                        }
                    }

                    "Диагностика" -> {
                        Text("Выберите марку автомобиля")
                        brands.keys.forEach { brand ->
                            OutlinedButton(
                                onClick = { selectedBrand = brand },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(brand)
                            }
                        }
                        selectedBrand?.let {
                            Text("Выбрана марка: $it")
                        }
                    }

                    "Коды ошибок" -> {
                        var code by remember { mutableStateOf("") }
                        OutlinedTextField(
                            value = code,
                            onValueChange = { code = it },
                            label = { Text("Введите код ошибки") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                errorMessage =
                                    if (code.isBlank()) "Введите код ошибки"
                                    else "Код $code пока отсутствует в локальной базе."
                            }
                        ) {
                            Text("Найти ошибку")
                        }
                    }

                    "Мои файлы" -> {
                        Button(
                            onClick = { filePicker.launch(arrayOf("*/*")) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Добавить файл")
                        }
                        if (files.isEmpty()) {
                            Text("Файлы ещё не добавлены.")
                        } else {
                            files.forEach { file ->
                                Text(
                                    text = file.name,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            errorMessage =
                                                "Файл хранится в приложении:\n${file.path}"
                                        }
                                        .padding(10.dp)
                                )
                            }
                        }
                    }

                    "Администратор" -> {
                        if (isAdmin) {
                            Text("РЕЖИМ АДМИНИСТРАТОРА")
                            Button(
                                onClick = { filePicker.launch(arrayOf("*/*")) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Добавить файл или электросхему")
                            }
                            Button(
                                onClick = { showChangePassword = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Изменить пароль")
                            }
                            Button(
                                onClick = {
                                    isAdmin = false
                                    section = null
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Выйти из администратора")
                            }
                        } else {
                            Text("Для входа нужен пароль администратора.")
                        }
                    }
                }
            }
        }
    }

    if (showPassword) {
        AlertDialog(
            onDismissRequest = {
                showPassword = false
                section = null
                password = ""
            },
            title = { Text("Вход администратора") },
            text = {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Пароль") }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val savedPassword =
                            prefs.getString("admin_password", "1234")
                        if (password == savedPassword) {
                            isAdmin = true
                            showPassword = false
                            password = ""
                        } else {
                            errorMessage = "Неверный пароль"
                        }
                    }
                ) {
                    Text("Войти")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showPassword = false
                        section = null
                        password = ""
                    }
                ) {
                    Text("Отмена")
                }
            }
        )
    }

    if (showChangePassword) {
        AlertDialog(
            onDismissRequest = { showChangePassword = false },
            title = { Text("Изменение пароля") },
            text = {
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    label = { Text("Новый пароль") }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newPassword.length >= 4) {
                            prefs.edit()
                                .putString("admin_password", newPassword)
                                .apply()
                            newPassword = ""
                            showChangePassword = false
                            errorMessage = "Пароль изменён"
                        } else {
                            errorMessage = "Минимум 4 символа"
                        }
                    }
                ) {
                    Text("Сохранить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showChangePassword = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    if (errorMessage.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { errorMessage = "" },
            title = { Text("TruckDiagPRO") },
            text = { Text(errorMessage) },
            confirmButton = {
                TextButton(onClick = { errorMessage = "" }) {
                    Text("ОК")
                }
            }
        )
    }
}
