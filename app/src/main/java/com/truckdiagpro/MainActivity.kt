package com.truckdiagpro

import android.os.Bundle
import android.net.Uri
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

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

data class TruckFile(
    val name: String,
    val path: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TruckDiagApp() {

    val context = LocalContext.current

    val prefs = remember {
        context.getSharedPreferences("truckdiag", 0)
    }

    var section by remember {
        mutableStateOf<String?>(null)
    }

    var selectedBrand by remember {
        mutableStateOf<String?>(null)
    }

    var selectedModel by remember {
        mutableStateOf<String?>(null)
    }

    var isAdmin by remember {
        mutableStateOf(false)
    }

    var showPassword by remember {
        mutableStateOf(false)
    }

    var showChangePassword by remember {
        mutableStateOf(false)
    }

    var password by remember {
        mutableStateOf("")
    }

    var newPassword by remember {
        mutableStateOf("")
    }

    var errorMessage by remember {
        mutableStateOf("")
    }

    var files by remember {
        mutableStateOf(listOf<TruckFile>())
    }
        fun loadFiles(): List<TruckFile> {

        val json = prefs.getString("files", "[]") ?: "[]"
        val result = mutableListOf<TruckFile>()

        try {
            val array = JSONArray(json)

            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)

                result.add(
                    TruckFile(
                        name = item.getString("name"),
                        path = item.getString("path")
                    )
                )
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        return result
    }

    fun saveFiles(list: List<TruckFile>) {

        val array = JSONArray()

        list.forEach {
            val item = JSONObject()
            item.put("name", it.name)
            item.put("path", it.path)
            array.put(item)
        }

        prefs.edit()
            .putString("files", array.toString())
            .apply()

        files = list
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->

        if (uri != null) {
            try {
                val input = context.contentResolver.openInputStream(uri)
                val name = "file_${System.currentTimeMillis()}"

                val destination = File(context.filesDir, name)

                input?.use { source ->
                    destination.outputStream().use { output ->
                        source.copyTo(output)
                    }
                }

                val newList = files + TruckFile(
                    name = uri.lastPathSegment ?: name,
                    path = destination.absolutePath
                )

                saveFiles(newList)

            } catch (e: Exception) {
                errorMessage = "Ошибка загрузки файла"
            }
        }
    }

    LaunchedEffect(Unit) {
        files = loadFiles()
    }

    val brands = linkedMapOf(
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
        Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text("TruckDiagPRO")
                },
                navigationIcon = {
                    if (section != null) {
                        TextButton(
                            onClick = {
                                if (selectedModel != null) {
                                    selectedModel = null
                                } else if (selectedBrand != null) {
                                    selectedBrand = null
                                } else {
                                    section = null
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
        ) {

            if (section == null) {

                Text(
                    "ДИАГНОСТИКА ГРУЗОВОГО ТРАНСПОРТА",
                    style = MaterialTheme.typography.titleLarge
                )

                Spacer(modifier = Modifier.height(20.dp))

                val sections = listOf(
                    "Марки и модели",
                    "Электросхемы",
                    "Диагностика",
                    "Коды ошибок",
                    "Мои файлы",
                    "Администратор"
                )

                sections.forEach { item ->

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
                    section ?: "",
                    style = MaterialTheme.typography.headlineSmall
                )
                                Spacer(modifier = Modifier.height(15.dp))

                when (section) {

                    "Марки и модели" -> {

                        if (selectedBrand == null) {

                            brands.keys.forEach { brand ->

                                OutlinedButton(
                                    onClick = {
                                        selectedBrand = brand
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(brand)
                                }
                            }

                        } else {

                            Text("Модели $selectedBrand")

                            brands[selectedBrand]?.forEach { model ->

                                OutlinedButton(
                                    onClick = {
                                        selectedModel = model
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(model)
                                }
                            }

                            if (selectedModel != null) {

                                Text("Выбрано: $selectedBrand $selectedModel")

                                Button(
                                    onClick = {
                                        section = "Электросхемы"
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Открыть электросхемы")
                                }
                            }
                        }
                    }

                    "Электросхемы" -> {

                        Text(
                            "Автомобиль: ${selectedBrand ?: "Не выбран"} ${selectedModel ?: ""}"
                        )

                        Button(
                            onClick = {
                                filePicker.launch(
                                    arrayOf("application/pdf", "image/*")
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Добавить схему")
                        }

                        files.forEach { file ->
                            Text(
                                file.name,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    "Диагностика" -> {

                        Text("Выберите марку автомобиля")

                        brands.keys.forEach { brand ->
                            OutlinedButton(
                                onClick = {
                                    selectedBrand = brand
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(brand)
                            }
                        }
                    }

                    "Коды ошибок" -> {

                        var code by remember {
                            mutableStateOf("")
                        }

                        Out
                                                OutlinedTextField(
                            value = code,
                            onValueChange = { code = it },
                            label = {
                                Text("Введите код ошибки")
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            onClick = {
                                errorMessage = "Поиск кода: $code"
                            }
                        ) {
                            Text("Найти ошибку")
                        }
                    }

                    "Мои файлы" -> {

                        Button(
                            onClick = {
                                filePicker.launch(arrayOf("*/*"))
                            }
                        ) {
                            Text("Добавить файл")
                        }

                        files.forEach { file ->
                            Text(file.name)
                        }
                    }

                    "Администратор" -> {

                        if (isAdmin) {

                            Text("РЕЖИМ АДМИНИСТРАТОРА")

                            Button(
                                onClick = {
                                    filePicker.launch(arrayOf("*/*"))
                                }
                            ) {
                                Text("Добавить файл или схему")
                            }

                            Button(
                                onClick = {
                                    showChangePassword = true
                                }
                            ) {
                                Text("Изменить пароль")
                            }

                            Button(
                                onClick = {
                                    isAdmin = false
                                    section = null
                                }
                            ) {
                                Text("Выйти")
                            }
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
            },
            title = {
                Text("Вход администратора")
            },
            text = {
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                    },
                    label = {
                        Text("Пароль")
                    }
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
                    }
                ) {
                    Text("Отмена")
                }
            }
        )
    }

    if (showChangePassword) {

        AlertDialog(
            onDismissRequest = {
                showChangePassword = false
            },
            title = {
                Text("Изменение пароля")
            },
            text = {
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = {
                        newPassword = it
                    },
                    label = {
                        Text("Новый пароль")
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {

                        if (newPassword.length >= 4) {

                            prefs.edit()
                                .putString(
                                    "admin_password",
                                    newPassword
                                )
                                .apply()

                            new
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
            }
        )
    }

    if (errorMessage.isNotEmpty()) {

        AlertDialog(
            onDismissRequest = {
                errorMessage = ""
            },
            title = {
                Text("TruckDiagPRO")
            },
            text = {
                Text(errorMessage)
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        errorMessage = ""
                    }
                ) {
                    Text("ОК")
                }
            }
        )
    }
}
