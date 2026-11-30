package com.truckdiagpro

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import android.net.Uri
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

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

    var section by remember { mutableStateOf<String?>(null) }
    var selectedItem by remember { mutableStateOf<String?>(null) }

    var isAdmin by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }

    var files by remember { mutableStateOf(listOf<TruckFile>()) }

    val prefs = remember {
        context.getSharedPreferences("truckdiag", 0)
    }

    // Загрузка сохранённых файлов
    fun loadFiles(): List<TruckFile> {
        val json = prefs.getString("files", "[]") ?: "[]"
        val result = mutableListOf<TruckFile>()

        try {
            val array = JSONArray(json)

            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)

                val file = TruckFile(
                    obj.getString("name"),
                    obj.getString("path")
                )

                if (File(file.path).exists()) {
                    result.add(file)
                }
            }
        } catch (_: Exception) {
        }

        return result
    }

    fun saveFiles(list: List<TruckFile>) {
        val array = JSONArray()

        list.forEach {
            val obj = JSONObject()
            obj.put("name", it.name)
            obj.put("path", it.path)
            array.put(obj)
        }

        prefs.edit()
            .putString("files", array.toString())
            .apply()

        files = list
    }

    LaunchedEffect(Unit) {
        files = loadFiles()
    }

    // Выбор документа
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->

        if (uri != null) {
            try {
                val input = context.contentResolver.openInputStream(uri)

                if (input != null) {

                    val originalName = uri.lastPathSegment
                        ?.substringAfterLast("/")
                        ?: "Документ"

                    val extension = originalName
                        .substringAfterLast(".", "")
                        .lowercase()

                    if (extension !in listOf("pdf", "jpg", "jpeg", "png")) {
                        input.close()
                        return@rememberLauncherForActivityResult
                    }

                    val directory = File(
                        context.filesDir,
                        "TruckDiagFiles"
                    )

                    directory.mkdirs()

                    val newFile = File(
                        directory,
                        "${System.currentTimeMillis()}_$originalName"
                    )

                    input.use { source ->
                        newFile.outputStream().use { output ->
                            source.copyTo(output)
                        }
                    }

                    val newList = files.toMutableList()

                    newList.add(
                        TruckFile(
                            originalName,
                            newFile.absolutePath
                        )
                    )

                    saveFiles(newList)
                }

            } catch (_: Exception) {
            }
        }
    }

    val data = linkedMapOf(
        "VOLVO" to listOf("FH", "FH12", "FH4", "FM", "FMX", "VNL"),
        "MAN" to listOf("F2000", "TGA", "TGL", "TGM", "TGS", "TGX"),
        "MERCEDES-BENZ" to listOf("Actros", "Atego", "Axor", "Arocs"),
        "DAF" to listOf("XF", "CF", "LF", "XG"),
        "SCANIA" to listOf("4 Series", "P Series", "R Series"),
        "RENAULT" to listOf("Premium", "Kerax", "Magnum", "T Series"),
        "КАМАЗ" to listOf("65115", "6520", "65117", "5490"),
        "HITACHI" to listOf("ZX200", "ZX330", "ZX350", "ZX450"),
        "JCB" to listOf("3CX", "4CX", "JS220"),
        "CATERPILLAR" to listOf("320", "330", "336"),
        "KOMATSU" to listOf("PC200", "PC300", "PC400"),
        "ЭЛЕКТРОСХЕМЫ" to listOf("Двигатель", "КП
