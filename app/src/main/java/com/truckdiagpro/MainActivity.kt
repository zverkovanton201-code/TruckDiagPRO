package com.truckdiagpro

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    val path: String,
    val brand: String = "",
    val model: String = ""
)

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TruckDiagApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("truckdiag", 0) }

    var section by remember { mutableStateOf<String?>(null) }
    var selectedBrand by remember { mutableStateOf<String?>(null) }
    var selectedModel by remember { mutableStateOf<String?>(null) }

    var adminBrand by remember { mutableStateOf<String?>(null) }
    var adminModel by remember { mutableStateOf<String?>(null) }

    var isAdmin by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    var showChangePassword by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf("") }

    var files by remember { mutableStateOf<List<TruckFile>>(emptyList()) }
    var fileToOpen by remember { mutableStateOf<TruckFile?>(null) }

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
                        path = item.optString("path"),
                        brand = item.optString("brand"),
                        model = item.optString("model")
                    )
                )
            }
        } catch (_: Exception) {
            // Damaged saved metadata is treated as an empty list.
        }
        return result
    }

    fun saveFiles(list: List<TruckFile>) {
        val array = JSONArray()
        list.forEach { file ->
            val item = JSONObject()
            item.put("name", file.name)
            item.put("path", file.path)
            item.put("brand", file.brand)
            item.put("model", file.model)
            array.put(item)
        }
        prefs.edit().putString("files", array.toString()).apply()
        files = list
    }

    fun displayName(uri: Uri): String {
        var result: String? = null
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) result = cursor.getString(index)
            }
        }
        return result ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Документ"
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val originalName = displayName(uri)
                val extension = originalName.substringAfterLast('.', "file")
                    .replace(Regex("[^A-Za-z0-9]"), "")
                    .ifBlank { "file" }
                val destination = File(
                    context.filesDir,
                    "truckdiag_${System.currentTimeMillis()}.$extension"
                )

                context.contentResolver.openInputStream(uri)?.use { input ->
                    destination.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: throw IllegalStateException("Не удалось прочитать выбранный файл")

                val brand = adminBrand.orEmpty()
                val model = adminModel.orEmpty()
                saveFiles(
                    files + TruckFile(
                        name = originalName,
                        path = destination.absolutePath,
                        brand = brand,
                        model = model
                    )
                )
                errorMessage = "Файл добавлен в память приложения."
            } catch (e: Exception) {
                errorMessage = "Ошибка добавления файла: ${e.localizedMessage ?: "неизвестная ошибка"}"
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

    val visibleFiles = when (section) {
        "Электросхемы" -> files.filter {
            it.brand == selectedBrand && it.model == selectedModel
        }
        "Мои файлы" -> files
        else -> emptyList()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("TruckDiagPRO") },
                navigationIcon = {
                    if (fileToOpen != null) {
                        TextButton(onClick = { fileToOpen = null }) {
                            Text("Назад")
                        }
                    } else if (section != null) {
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
        if (fileToOpen != null) {
            FileViewer(
                file = fileToOpen!!,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            )
        } else {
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
                    Spacer(Modifier.height(12.dp))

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
                                    ) { Text(brand) }
                                }
                            } else if (selectedModel == null) {
                                Text("Модели $selectedBrand")
                                brands[selectedBrand].orEmpty().forEach { model ->
                                    OutlinedButton(
                                        onClick = { selectedModel = model },
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text(model) }
                                }
                            } else {
                                Text("Выбрано: $selectedBrand $selectedModel")
                                Button(
                                    onClick = { section = "Электросхемы" },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Открыть электросхемы") }
                            }
                        }

                        "Электросхемы" -> {
                            if (selectedBrand == null || selectedModel == null) {
                                Text("Сначала выберите марку и модель в разделе «Марки и модели».")
                                Button(
                                    onClick = { section = "Марки и модели" },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Выбрать автомобиль") }
                            } else {
                                Text("Автомобиль: $selectedBrand $selectedModel")
                                if (visibleFiles.isEmpty()) {
                                    Text("Для этой модели пока нет добавленных файлов.")
                                } else {
                                    visibleFiles.forEach { file ->
                                        FileRow(
                                            file = file,
                                            onOpen = { fileToOpen = file },
                                            onDelete = null
                                        )
                                    }
                                }
                            }
                        }

                        "Диагностика" -> {
                            Text("Выберите марку автомобиля")
                            brands.keys.forEach { brand ->
                                OutlinedButton(
                                    onClick = { selectedBrand = brand },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(brand) }
                            }
                            selectedBrand?.let { Text("Выбрана марка: $it") }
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
                                    errorMessage = if (code.isBlank()) {
                                        "Введите код ошибки"
                                    } else {
                                        "Код $code пока отсутствует в локальной базе."
                                    }
                                }
                            ) { Text("Найти ошибку") }
                        }

                        "Мои файлы" -> {
                            if (visibleFiles.isEmpty()) {
                                Text("Файлы ещё не добавлены.")
                            } else {
                                visibleFiles.forEach { file ->
                                    FileRow(
                                        file = file,
                                        onOpen = { fileToOpen = file },
                                        onDelete = null
                                    )
                                }
                            }
                        }

                        "Администратор" -> {
                            if (!isAdmin) {
                                Text("Для входа нужен пароль администратора.")
                            } else {
                                Text("РЕЖИМ АДМИНИСТРАТОРА")
                                Text("Выберите марку, к которой относится документ:")
                                brands.keys.forEach { brand ->
                                    OutlinedButton(
                                        onClick = {
                                            adminBrand = brand
                                            adminModel = null
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text(if (adminBrand == brand) "✓ $brand" else brand) }
                                }

                                if (adminBrand != null) {
                                    Text("Выберите модель $adminBrand:")
                                    brands[adminBrand].orEmpty().forEach { model ->
                                        OutlinedButton(
                                            onClick = { adminModel = model },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(if (adminModel == model) "✓ $model" else model)
                                        }
                                    }
                                }

                                Button(
                                    onClick = {
                                        if (adminBrand == null || adminModel == null) {
                                            errorMessage = "Сначала выберите марку и модель."
                                        } else {
                                            filePicker.launch(
                                                arrayOf(
                                                    "application/pdf",
                                                    "image/*",
                                                    "text/*"
                                                )
                                            )
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Добавить файл для выбранной модели") }

                                Spacer(Modifier.height(12.dp))
                                Text("Документы этой модели:")
                                val adminFiles = files.filter {
                                    it.brand == adminBrand && it.model == adminModel
                                }
                                if (adminFiles.isEmpty()) {
                                    Text("Пока нет документов.")
                                } else {
                                    adminFiles.forEach { file ->
                                        FileRow(
                                            file = file,
                                            onOpen = { fileToOpen = file },
                                            onDelete = {
                                                File(file.path).delete()
                                                saveFiles(files.filterNot { it.path == file.path })
                                            }
                                        )
                                    }
                                }

                                Button(
                                    onClick = { showChangePassword = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Изменить пароль") }

                                Button(
                                    onClick = {
                                        isAdmin = false
                                        section = null
                                        adminBrand = null
                                        adminModel = null
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Выйти из администратора") }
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
                        val savedPassword = prefs.getString("admin_password", "1234")
                        if (password == savedPassword) {
                            isAdmin = true
                            showPassword = false
                            password = ""
                        } else {
                            errorMessage = "Неверный пароль"
                        }
                    }
                ) { Text("Войти") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showPassword = false
                        section = null
                        password = ""
                    }
                ) { Text("Отмена") }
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
                            prefs.edit().putString("admin_password", newPassword).apply()
                            newPassword = ""
                            showChangePassword = false
                            errorMessage = "Пароль изменён"
                        } else {
                            errorMessage = "Минимум 4 символа"
                        }
                    }
                ) { Text("Сохранить") }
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
                TextButton(onClick = { errorMessage = "" }) { Text("ОК") }
            }
        )
    }
}

@Composable
private fun FileRow(
    file: TruckFile,
    onOpen: () -> Unit,
    onDelete: (() -> Unit)?
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Text(
            text = file.name,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen)
                .padding(vertical = 10.dp),
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = listOf(file.brand, file.model).filter { it.isNotBlank() }.joinToString(" "),
            style = MaterialTheme.typography.bodySmall
        )
        if (onDelete != null) {
            TextButton(onClick = onDelete) { Text("Удалить файл") }
        }
    }
}

@Composable
private fun FileViewer(file: TruckFile, modifier: Modifier = Modifier) {
    val extension = file.name.substringAfterLast('.', "").lowercase()
    when {
        extension == "pdf" -> PdfFileViewer(file = file, modifier = modifier)
        extension in listOf("jpg", "jpeg", "png", "webp", "bmp", "gif") ->
            ImageFileViewer(file = file, modifier = modifier)
        else -> {
            Column(modifier = modifier.padding(20.dp)) {
                Text("Этот тип файла пока нельзя просмотреть внутри приложения.")
                Spacer(Modifier.height(8.dp))
                Text(file.name)
                Text("Поддерживаются PDF и изображения JPG, PNG, WEBP, BMP, GIF.")
            }
        }
    }
}

@Composable
private fun ImageFileViewer(file: TruckFile, modifier: Modifier = Modifier) {
    var bitmap by remember(file.path) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(file.path) { mutableStateOf(false) }
    var scale by remember(file.path) { mutableStateOf(1f) }
    var offsetX by remember(file.path) { mutableStateOf(0f) }
    var offsetY by remember(file.path) { mutableStateOf(0f) }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val newScale = (scale * zoomChange).coerceIn(1f, 6f)
        scale = newScale
        offsetX += panChange.x
        offsetY += panChange.y
        if (newScale == 1f) {
            offsetX = 0f
            offsetY = 0f
        }
    }

    LaunchedEffect(file.path) {
        bitmap = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path) }
        loadError = bitmap == null
    }

    Column(modifier = modifier.fillMaxSize()) {
        Text(
            text = file.name,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            OutlinedButton(onClick = { scale = (scale / 1.25f).coerceAtLeast(1f); if (scale == 1f) { offsetX = 0f; offsetY = 0f } }) { Text("−") }
            TextButton(onClick = { scale = 1f; offsetX = 0f; offsetY = 0f }) { Text("Сбросить масштаб") }
            OutlinedButton(onClick = { scale = (scale * 1.25f).coerceAtMost(6f) }) { Text("+") }
        }
        if (loadError) {
            Text("Не удалось открыть изображение.", modifier = Modifier.padding(12.dp))
        } else if (bitmap != null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(4.dp),
                contentAlignment = androidx.compose.ui.Alignment.Center
            ) {
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = file.name,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offsetX
                            translationY = offsetY
                        }
                        .transformable(transformState),
                    contentScale = ContentScale.Fit
                )
            }
        } else {
            Text("Загрузка изображения…", modifier = Modifier.padding(12.dp))
        }
    }
}

@Composable
private fun PdfFileViewer(file: TruckFile, modifier: Modifier = Modifier) {
    var pageIndex by remember(file.path) { mutableStateOf(0) }
    var pageCount by remember(file.path) { mutableStateOf(0) }
    var bitmap by remember(file.path, pageIndex) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(file.path, pageIndex) { mutableStateOf(false) }
    var scale by remember(file.path, pageIndex) { mutableStateOf(1f) }
    var offsetX by remember(file.path, pageIndex) { mutableStateOf(0f) }
    var offsetY by remember(file.path, pageIndex) { mutableStateOf(0f) }
    var horizontalDrag by remember(file.path, pageIndex) { mutableStateOf(0f) }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val newScale = (scale * zoomChange).coerceIn(1f, 6f)
        scale = newScale
        offsetX += panChange.x
        offsetY += panChange.y
        if (newScale == 1f) {
            offsetX = 0f
            offsetY = 0f
        }
    }

    LaunchedEffect(file.path, pageIndex) {
        val result = withContext(Dispatchers.IO) {
            try {
                val descriptor = ParcelFileDescriptor.open(
                    File(file.path), ParcelFileDescriptor.MODE_READ_ONLY
                )
                descriptor.use { parcel ->
                    PdfRenderer(parcel).use { renderer ->
                        if (renderer.pageCount == 0) {
                            null to 0
                        } else {
                            val safeIndex = pageIndex.coerceIn(0, renderer.pageCount - 1)
                            renderer.openPage(safeIndex).use { page ->
                                // Рендерим страницу в повышенном разрешении, чтобы схема оставалась чёткой при увеличении.
                                val scaleFactor = (2400f / page.width).coerceAtMost(4f)
                                val width = (page.width * scaleFactor).toInt().coerceAtLeast(1)
                                val height = (page.height * scaleFactor).toInt().coerceAtLeast(1)
                                val rendered = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                                page.render(rendered, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                rendered to renderer.pageCount
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                null to 0
            }
        }
        bitmap = result.first
        pageCount = result.second
        loadError = result.first == null
    }

    Column(modifier = modifier.fillMaxSize()) {
        Text(
            text = file.name,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            OutlinedButton(onClick = { scale = (scale / 1.25f).coerceAtLeast(1f); if (scale == 1f) { offsetX = 0f; offsetY = 0f } }) { Text("−") }
            TextButton(onClick = { scale = 1f; offsetX = 0f; offsetY = 0f }) { Text("Сбросить масштаб") }
            OutlinedButton(onClick = { scale = (scale * 1.25f).coerceAtMost(6f) }) { Text("+") }
        }

        if (loadError) {
            Text("Не удалось открыть PDF. Возможно, файл повреждён.", modifier = Modifier.padding(12.dp))
        } else if (bitmap != null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(4.dp)
                    .pointerInput(pageIndex, pageCount) {
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { _, dragAmount -> horizontalDrag += dragAmount },
                            onDragEnd = {
                                if (horizontalDrag < -70f && pageIndex < pageCount - 1) pageIndex++
                                else if (horizontalDrag > 70f && pageIndex > 0) pageIndex--
                                horizontalDrag = 0f
                            },
                            onDragCancel = { horizontalDrag = 0f }
                        )
                    },
                contentAlignment = androidx.compose.ui.Alignment.Center
            ) {
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = "Страница PDF ${pageIndex + 1}",
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offsetX
                            translationY = offsetY
                        }
                        .transformable(transformState),
                    contentScale = ContentScale.Fit
                )
            }
        } else {
            Text("Загрузка PDF…", modifier = Modifier.padding(12.dp))
        }

        if (pageCount > 0) {
            Text(
                text = "Страница ${pageIndex + 1} из $pageCount  •  Свайп влево/вправо для перелистывания",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                style = MaterialTheme.typography.bodySmall
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OutlinedButton(
                    onClick = { if (pageIndex > 0) pageIndex-- },
                    enabled = pageIndex > 0
                ) { Text("Предыдущая") }
                OutlinedButton(
                    onClick = { if (pageIndex < pageCount - 1) pageIndex++ },
                    enabled = pageIndex < pageCount - 1
                ) { Text("Следующая") }
            }
        }
    }
}
