package ru.truckdiag.pro

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.provider.Settings
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
    val darkColors = darkColorScheme(
        primary = androidx.compose.ui.graphics.Color(0xFF42D6C8),
        onPrimary = androidx.compose.ui.graphics.Color(0xFF00201D),
        secondary = androidx.compose.ui.graphics.Color(0xFF8FAFC0),
        background = androidx.compose.ui.graphics.Color(0xFF0A1017),
        surface = androidx.compose.ui.graphics.Color(0xFF121C26),
        onBackground = androidx.compose.ui.graphics.Color(0xFFE6EDF3),
        onSurface = androidx.compose.ui.graphics.Color(0xFFE6EDF3)
    )

    MaterialTheme(colorScheme = darkColors) {
        TruckDiagApp()
    }
}
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2026)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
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
    var adminEmail by remember { mutableStateOf("zverkovaalina201@gmail.com") }
    var password by remember { mutableStateOf("") }
    var adminSession by remember { mutableStateOf<TruckDiagAdminSession?>(null) }
    var adminLoginLoading by remember { mutableStateOf(false) }
    val adminLoginScope = rememberCoroutineScope()
    var errorMessage by remember { mutableStateOf("") }
    var updateChecking by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<TruckDiagUpdate?>(null) }
    var updateDownloadInProgress by remember { mutableStateOf(false) }
    val updateScope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<TruckFile>>(emptyList()) }
    var onlineMenuFiles by remember { mutableStateOf<List<TruckFile>>(emptyList()) }
    var onlineMenuLoading by remember { mutableStateOf(false) }
    var onlineMenuError by remember { mutableStateOf("") }
    var fileToOpen by remember { mutableStateOf<TruckFile?>(null) }
    var treeUri by remember {
        mutableStateOf(prefs.getString("storage_tree_uri", null)?.let(Uri::parse))
    }
    var pendingDescription by remember { mutableStateOf("") }
    var pendingOnlineSystem by remember { mutableStateOf("") }
    var showDescriptionDialog by remember { mutableStateOf(false) }
    var fh4Year by remember { mutableIntStateOf(2020) }
    var fh4YearMenuExpanded by remember { mutableStateOf(false) }
    var fh4Category by remember { mutableStateOf("Общие схемы") }

    LaunchedEffect(Unit) {
        scheduleTruckDiagUpdateChecks(context)
    }

    var menuTree by remember { mutableStateOf(runCatching {
        val saved = prefs.getString("menu_tree_v1", null)
        if (saved.isNullOrBlank()) defaultMenuTree() else ensureVolvoStructure(menuFromJson(JSONArray(saved)))
    }.getOrElse { defaultMenuTree() }) }
    var sharedMenuLoaded by remember { mutableStateOf(false) }
    var menuDirty by remember { mutableStateOf(false) }
    var selectedNodeId by remember { mutableStateOf<String?>(null) }
    var adminNodeId by remember { mutableStateOf<String?>(null) }
    var showMenuDialog by remember { mutableStateOf(false) }
    var menuDialogMode by remember { mutableStateOf("add") }
    var menuDialogName by remember { mutableStateOf("") }
    var menuDialogTargetId by remember { mutableStateOf<String?>(null) }

    // Системный жест/кнопка «Назад» возвращает на предыдущий экран приложения.
    BackHandler(enabled = fileToOpen != null || section != null) {
        when {
            fileToOpen != null -> fileToOpen = null
            section == "Каталог техники" && selectedNodeId != null -> {
                val path = selectedNodeId?.let { findMenuPath(menuTree, it) }.orEmpty()
                selectedNodeId = path.dropLast(1).lastOrNull()?.id
            }
            section != null -> { section = null; selectedNodeId = null }
        }
    }

    fun parseCatalog(json: String): List<TruckFile> {
        val out = mutableListOf<TruckFile>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out += TruckFile(
                    o.optString("name"),
                    o.optString("path"),
                    o.optString("brand"),
                    o.optString("model"),
                    o.optString("description"),
                    o.optString("year"),
                    o.optString("system")
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

        fun loadCatalog() {
        try {
            val catalog = File(context.filesDir, "catalog.json")
            if (catalog.exists()) {
                files = parseCatalog(catalog.readText())
            } else {
                files = emptyList()
            }
        } catch (e: Exception) {
            errorMessage = "Не удалось прочитать каталог: ${e.localizedMessage}"
        }
    }

    fun saveCatalog(list: List<TruckFile>) {
        try {
            val arr = JSONArray()
            list.forEach { f ->
                arr.put(
                    JSONObject()
                        .put("name", f.name)
                        .put("path", f.path)
                        .put("brand", f.brand)
                        .put("model", f.model)
                        .put("description", f.description)
                        .put("year", f.year)
                        .put("system", f.system)
                )
            }

            val catalog = File(context.filesDir, "catalog.json")
            catalog.writeText(arr.toString())
            files = list
        } catch (e: Exception) {
            errorMessage = "Ошибка сохранения: ${e.localizedMessage ?: "неизвестно"}"
        }
    }
    fun displayName(uri: Uri): String {
        var name: String? = null
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val ix = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (ix >= 0) name = c.getString(ix)
            }
        }
        return name ?: "Документ"
    }
        val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val original = displayName(uri)
                val ext = original.substringAfterLast('.', "bin")
                    .replace(Regex("[^A-Za-z0-9]"), "")
                    .ifBlank { "bin" }

                val folder = File(context.filesDir, "materials")
                if (!folder.exists()) folder.mkdirs()

                val dest = File(folder, "tdp_${System.currentTimeMillis()}.$ext")

                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: throw IllegalStateException("Не удалось прочитать исходный файл")

                val entry = TruckFile(
                    original,
                    dest.absolutePath,
                    adminBrand.orEmpty(),
                    adminModel.orEmpty(),
                    pendingDescription.trim()
                )

                saveCatalog(files + entry)
                pendingDescription = ""
                errorMessage = "Файл сохранён во внутреннюю память TruckDiagPRO."
            } catch (e: Exception) {
                errorMessage = "Ошибка добавления: ${e.localizedMessage ?: "неизвестно"}"
            }
        }
    }
        val onlineMaterialPicker = rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri != null) {
                val session = adminSession
                if (session == null) {
                    errorMessage = "Сначала войдите в учётную запись администратора."
                } else {
                    adminLoginScope.launch {
                        try {
                            val original = displayName(uri)
                            val bytes = withContext(Dispatchers.IO) {
                                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                    ?: error("Не удалось прочитать выбранный файл.")
                            }
                            withContext(Dispatchers.IO) {
                                val year = Regex("(20[0-9]{2})").find(adminModel.orEmpty())?.value.orEmpty()
                                uploadTruckDiagMaterial(
                                    session = session,
                                    fileName = original,
                                    bytes = bytes,
                                    brand = adminBrand.orEmpty(),
                                    model = adminModel.orEmpty(),
                                    year = year,
                                    system = pendingOnlineSystem.ifBlank { adminNodeId?.let { findMenuNode(menuTree, it)?.name }.orEmpty() },
                                    description = pendingDescription.trim()
                                )
                            }
                            pendingDescription = ""
                            pendingOnlineSystem = ""
                            errorMessage = "Файл сохранён в онлайн-хранилище и привязан к выбранному пункту меню. Он появится у всех пользователей."
                        } catch (e: Exception) {
                            errorMessage = e.message ?: "Не удалось опубликовать документ."
                        }
                    }
                }
            }
        }
        LaunchedEffect(Unit) {
        try {
            availableUpdate = withContext(Dispatchers.IO) { checkForTruckDiagUpdate(context) }
            val dismissedCode = prefs.getLong("dismissed_update_code", 0L)
            if (availableUpdate != null && availableUpdate!!.versionCode > dismissedCode) {
                showUpdateDialog = true
            }
        } catch (_: Exception) { }
    }

    LaunchedEffect(Unit) {
        val catalog = File(context.filesDir, "catalog.json")

        if (!catalog.exists() && treeUri != null) {
            try {
                val oldDoc = DocumentFile.fromTreeUri(context, treeUri!!)
                    ?.findFile("catalog.json")

                if (oldDoc != null) {
                    val oldJson = context.contentResolver
                        .openInputStream(oldDoc.uri)
                        ?.bufferedReader()
                        ?.use { it.readText() }

                    if (!oldJson.isNullOrBlank()) {
                        val oldFiles = parseCatalog(oldJson)
                        val folder = File(context.filesDir, "materials")
                        folder.mkdirs()

                        val migrated = oldFiles.map { item ->
                            try {
                                val source = context.contentResolver
                                    .openInputStream(Uri.parse(item.path))

                                if (source != null) {
                                    val ext = item.name.substringAfterLast('.', "bin")
                                    val target = File(
                                        folder,
                                        "tdp_${System.currentTimeMillis()}.$ext"
                                    )
                                    source.use { input ->
                                        target.outputStream().use { output ->
                                            input.copyTo(output)
                                        }
                                    }
                                    item.copy(path = target.absolutePath)
                                } else {
                                    item
                                }
                            } catch (_: Exception) {
                                item
                            }
                        }

                        saveCatalog(migrated)
                        errorMessage = "Перенос завершён. Материалов: ${migrated.size}"
                    }
                }
            } catch (e: Exception) {
                errorMessage = "Ошибка переноса старых материалов: ${e.localizedMessage}"
            }
        }

        loadCatalog()
    }

    // Load the shared menu from Supabase first. Local preferences remain a fallback for offline use.
    LaunchedEffect(Unit) {
        try {
            val shared = withContext(Dispatchers.IO) { fetchTruckDiagSharedMenu() }
            if (shared != null) {
                menuTree = ensureVolvoStructure(shared)
                menuDirty = false
            } else {
                // A fresh cloud installation has no row yet; publish the current starter menu
                // after the verified administrator signs in.
                menuDirty = true
            }
        } catch (e: Exception) {
            onlineMenuError = e.message ?: "Не удалось получить общее меню из облака."
        } finally {
            sharedMenuLoaded = true
        }
    }

    LaunchedEffect(menuTree, sharedMenuLoaded, menuDirty, adminSession) {
        prefs.edit().putString("menu_tree_v1", menuToJson(menuTree).toString()).apply()
        val session = adminSession
        if (sharedMenuLoaded && menuDirty && session != null) {
            try {
                withContext(Dispatchers.IO) { publishTruckDiagSharedMenu(session, menuTree) }
                menuDirty = false
                errorMessage = "Изменения меню опубликованы онлайн и доступны всем пользователям."
            } catch (e: Exception) {
                errorMessage = e.message ?: "Не удалось синхронизировать меню с облаком."
            }
        }
    }

    LaunchedEffect(section, selectedNodeId) {
        if (section == "Каталог техники" || section == "Электросхемы") {
            onlineMenuLoading = true
            onlineMenuError = ""
            try {
                onlineMenuFiles = withContext(Dispatchers.IO) { fetchOnlineMenuMaterials() }
            } catch (e: Exception) {
                onlineMenuError = e.message ?: "Не удалось загрузить материалы из онлайн-хранилища."
            } finally {
                onlineMenuLoading = false
            }
        }
    }

    // Periodically refresh shared menu and files while screens are open, so edits made by
    // the administrator become visible to other users without restarting the application.
    LaunchedEffect(sharedMenuLoaded, menuDirty) {
        if (sharedMenuLoaded && !menuDirty) {
            while (true) {
                kotlinx.coroutines.delay(12000)
                if (!menuDirty) {
                    try {
                        val shared = withContext(Dispatchers.IO) { fetchTruckDiagSharedMenu() }
                        if (shared != null && !menuDirty) {
                            val normalized = ensureVolvoStructure(shared)
                            menuTree = normalized
                            if (selectedNodeId != null && findMenuNode(normalized, selectedNodeId.orEmpty()) == null) {
                                selectedNodeId = null
                            }
                            if (adminNodeId != null && findMenuNode(normalized, adminNodeId.orEmpty()) == null) {
                                adminNodeId = null
                            }
                        }
                        onlineMenuFiles = withContext(Dispatchers.IO) { fetchOnlineMenuMaterials() }
                    } catch (e: Exception) {
                        onlineMenuError = e.message ?: "Не удалось обновить общие данные."
                    }
                }
            }
        }
    }

    val currentPath = selectedNodeId?.let { findMenuPath(menuTree, it) }.orEmpty()
    val currentNode = selectedNodeId?.let { findMenuNode(menuTree, it) }

    val selectedYear = currentPath.firstOrNull { it.name.matches(Regex("20[0-9]{2}")) }?.name.orEmpty()
    val currentOnlineModel = currentNode?.fileModel.orEmpty().let { base ->
        if (base.isNotBlank() && selectedYear.isNotBlank() && !base.endsWith("-$selectedYear")) "$base-$selectedYear" else base
    }
    val currentOnlineFiles = onlineMenuFiles.filter { item ->
        currentNode != null && item.brand == currentNode.fileBrand &&
            item.model == currentOnlineModel &&
            (item.system.isBlank() || item.system == currentNode.name)
    }
    val adminPath = adminNodeId?.let { findMenuPath(menuTree, it) }.orEmpty()
    val adminNode = adminNodeId?.let { findMenuNode(menuTree, it) }


    val visibleFiles = when (section) {
        "Электросхемы" -> currentNode?.let { node ->
            val key = node.fileBrand.ifBlank { node.id }
            files.filter { it.brand == key && it.model == node.fileModel }
        }.orEmpty()
        "Мои файлы" -> files
        else -> emptyList()
    }
    val imageFiles = visibleFiles.filter(::isImage)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("TDS") },
                actions = {
                    if (section == null && fileToOpen == null) {
                        IconButton(onClick = {
                            section = "Администратор"
                            if (!isAdmin) showPassword = true
                        }) {
                            Text("👤", style = MaterialTheme.typography.titleLarge)
                        }
                    }
                },
                navigationIcon = {
                    if (fileToOpen != null) {
                        TextButton(onClick = { fileToOpen = null }) { Text("Назад") }
                    } else if (section != null) {
                        TextButton(
                            onClick = {
                                when {
                                    section == "Каталог техники" && selectedNodeId != null -> {
                                        val path = selectedNodeId?.let { findMenuPath(menuTree, it) }.orEmpty()
                                        selectedNodeId = path.dropLast(1).lastOrNull()?.id
                                    }
                                    else -> { section = null; selectedNodeId = null }
                                }
                            }
                        ) { Text("Назад") }
                    }
                }
            )
        }
    ) { padding ->
        if (fileToOpen != null) {
            val opened = fileToOpen!!
            val gallery = if (isImage(opened)) imageFiles.ifEmpty { listOf(opened) }
                else emptyList()
            val startIndex = gallery.indexOfFirst { it.path == opened.path }.coerceAtLeast(0)
            FileViewer(
                opened,
                gallery,
                startIndex,
                Modifier.fillMaxSize().padding(padding)
            )
        } else {
            Column(
                Modifier.fillMaxSize()
                    .padding(padding)
                    .padding(16.dp)
                    .then(
    if (section == "Коды ошибок" || section == "Онлайн-каталог") Modifier
    else Modifier.verticalScroll(rememberScrollState())
)
            ) {
                if (section == null) {
                    Text(
                        "ДИАГНОСТИКА ГРУЗОВОГО ТРАНСПОРТА",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Spacer(Modifier.height(20.dp))
                    listOf(
                        "Каталог техники",
                        "Диагностика",
                        "Коды ошибок"
                    ).forEach { item ->
                        Button(
                            onClick = {
                                section = item
                                selectedBrand = null
                                selectedModel = null
                                selectedNodeId = null
                                if (item == "Администратор" && !isAdmin) showPassword = true
                            },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)
                        ) { Text(item) }
                    }
                    Button(
                        onClick = {
                            updateChecking = true
                            updateScope.launch {
                                try {
                                    availableUpdate = withContext(Dispatchers.IO) { checkForTruckDiagUpdate(context) }
                                    if (availableUpdate != null) showUpdateDialog = true
                                    else errorMessage = "Установлена последняя версия TruckDiagPRO."
                                } catch (e: Exception) {
                                    errorMessage = e.message ?: "Не удалось проверить обновление."
                                } finally { updateChecking = false }
                            }
                        },
                        enabled = !updateChecking,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)
                    ) { Text(if (updateChecking) "Проверяем обновления…" else "⟳ Проверить обновление") }
                    if (isAdmin) {
    Spacer(Modifier.height(12.dp))

    OutlinedButton(
        onClick = {
            section = "Администратор"
            adminNodeId = null
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("⚙ УПРАВЛЕНИЕ МЕНЮ")
    }
                    }
                } else {
                    Text(section.orEmpty(), style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(12.dp))

                    when (section) {
                        "Каталог техники" -> {
                            if (currentPath.isNotEmpty()) {
                                Text(currentPath.joinToString("  /  ") { it.name })
                                Spacer(Modifier.height(8.dp))
                            }
                            val children = currentNode?.children ?: menuTree
                            if (children.isEmpty()) {
                                Text("В этом разделе пока нет подразделов.")
                            } else {
                                children.forEach { node ->
                                    OutlinedButton(
                                        onClick = { selectedNodeId = node.id },
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text(node.name) }
                                }
                            }
                            if (currentNode != null && currentNode.fileBrand.isNotBlank()) {
                                Button(
                                    onClick = {
                                        selectedBrand = currentNode.fileBrand.ifBlank { currentNode.id }
                                        selectedModel = currentNode.fileModel
                                        section = "Электросхемы"
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Открыть электросхемы и материалы") }
                            }
                        }

                        "Схемы Volvo FH4" -> {
                            val fh4Categories = listOf(
                                "Общие схемы",
                                "Питание и массы",
                                "Сеть CAN / J1939",
                                "EMS — двигатель",
                                "EBS / ABS — тормоза",
                                "SCR / AdBlue",
                                "Коробка передач I-Shift",
                                "Освещение и приборная панель",
                                "Датчики и исполнительные механизмы"
                            )
                            Text("Выберите год выпуска Volvo FH4:")
                            Box {
                                OutlinedButton(
                                    onClick = { fh4YearMenuExpanded = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Год: $fh4Year  ▼") }
                                DropdownMenu(
                                    expanded = fh4YearMenuExpanded,
                                    onDismissRequest = { fh4YearMenuExpanded = false }
                                ) {
                                    (2012..2020).toList().reversed().forEach { year ->
                                        DropdownMenuItem(
                                            text = { Text(year.toString()) },
                                            onClick = {
                                                fh4Year = year
                                                fh4YearMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("Разделы схем:")
                            fh4Categories.forEach { category ->
                                OutlinedButton(
                                    onClick = { fh4Category = category },
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                                ) {
                                    Text(if (fh4Category == category) "✓ $category" else category)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text("Volvo FH4 $fh4Year — $fh4Category",
                                style = MaterialTheme.typography.titleMedium)
                            val fh4Files = files.filter {
                                it.brand == "VOLVO" &&
                                it.model == "FH4-$fh4Year" &&
                                it.description.startsWith("[$fh4Category]")
                            }
                            if (fh4Files.isEmpty()) {
                                Text("Для этого года и раздела схемы пока не загружены. Заводские распиновки и соединения не подменяются универсальными схемами.")
                            } else {
                                fh4Files.forEach { item ->
                                    FileRow(item, { fileToOpen = item }, null)
                                }
                            }
                            if (isAdmin) {
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = {
                                        adminBrand = "VOLVO"
                                        adminModel = "FH4-$fh4Year"
                                        pendingDescription = ""
                                        pendingOnlineSystem = fh4Category
                                        if (adminSession == null) errorMessage = "Сначала войдите в учётную запись администратора."
                                        else onlineMaterialPicker.launch(arrayOf("*/*"))
                                    },
                                    enabled = adminSession != null,
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Добавить схему в меню для $fh4Year года") }
                            }
                        }

                        "Электросхемы" -> {
                            if (currentNode == null || currentNode.fileBrand.isBlank()) {
                                Text("Сначала выберите технику в каталоге.")
                                Button(onClick = { section = "Каталог техники" }) { Text("Открыть каталог") }
                            } else {
                                Text("Раздел: ${currentPath.joinToString(" / ") { it.name }}")
                                if (currentPath.any { it.name == "FH4" } &&
                                    currentPath.any { it.name == "2019" } &&
                                    currentPath.any { it.name == "VOLVO" }
                                ) {
                                    Spacer(Modifier.height(8.dp))
                                    Fh4Euro6SystemReference(systemName = currentNode.name)
                                    Spacer(Modifier.height(12.dp))
                                    Text("Загруженные заводские схемы и документы", style = MaterialTheme.typography.titleMedium)
                                }
                                Text("Материалы в меню")
                                visibleFiles.forEach { f ->
                                    FileRow(f, { fileToOpen = f }, null)
                                }
                                Text("Файлы из общего онлайн-хранилища", style = MaterialTheme.typography.titleMedium)
                                if (onlineMenuLoading) CircularProgressIndicator()
                                if (onlineMenuError.isNotBlank()) Text("Онлайн: $onlineMenuError")
                                if (currentOnlineFiles.isEmpty() && !onlineMenuLoading) {
                                    Text("Для этого пункта меню онлайн-файлы пока не добавлены.")
                                }
                                currentOnlineFiles.forEach { cloudFile ->
                                    FileRow(cloudFile, {
                                        adminLoginScope.launch {
                                            try {
                                                val downloaded = withContext(Dispatchers.IO) {
                                                    downloadOnlineMenuMaterial(context, cloudFile)
                                                }
                                                fileToOpen = cloudFile.copy(path = downloaded.absolutePath)
                                            } catch (e: Exception) {
                                                errorMessage = e.message ?: "Не удалось скачать файл."
                                            }
                                        }
                                    }, null)
                                }
                            }
                        }

                        "Диагностика" -> {
                            AiDiagnosticScreen()
                        }
                        "ИИ-диагност" -> {
                            AiDiagnosticScreen()
                        }
                        "Коды ошибок" -> {
    ErrorCodesScreen(
        isAdmin = isAdmin,
        adminSession = adminSession,
        onBack = { section = null }
    )
}

                      "Онлайн-каталог" -> {
                            OnlineCatalogScreen(adminSession = adminSession) { name, path, brand, model, description ->
                                fileToOpen = TruckFile(name, path, brand, model, description)
                            }
                        }

                      "Мои файлы" -> {
                            if (files.isEmpty()) {
                                Text("Файлы ещё не добавлены.")
                            } else {
                                files.forEach { f -> FileRow(f, { fileToOpen = f }, null) }
                            }
                        }

                        "Администратор" -> {
                            if (!isAdmin) {
                                Text("Для входа нужен пароль администратора.")
                            } else {
                               Text("Хранилище: внутренняя память TruckDiagPRO")
Text("Материалы сохраняются внутри приложения и доступны офлайн.")

                                OutlinedButton(
                                    onClick = { section = "Онлайн-каталог" },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Управление общими онлайн-файлами") }

                                Text("УПРАВЛЕНИЕ МЕНЮ")
                                OutlinedButton(
                                    onClick = { adminNodeId = null },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("К главным разделам") }
                                Text("Выберите раздел или подраздел:")
                                val adminChildren = adminNode?.children ?: menuTree
                                adminChildren.forEach { node ->
                                    OutlinedButton(
                                        onClick = { adminNodeId = node.id },
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text(if (adminNodeId == node.id) "✓ ${node.name}" else node.name) }
                                }
                                if (adminPath.isNotEmpty()) {
                                    Text("Выбрано: ${adminPath.joinToString(" / ") { it.name }}")
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(
                                        onClick = {
                                            menuDialogMode = "add"
                                            menuDialogTargetId = adminNodeId
                                            menuDialogName = ""
                                            showMenuDialog = true
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Добавить") }
                                    Button(
                                        onClick = {
                                            if (adminNode != null) {
                                                menuDialogMode = "edit"
                                                menuDialogTargetId = adminNode.id
                                                menuDialogName = adminNode.name
                                                showMenuDialog = true
                                            } else errorMessage = "Сначала выберите элемент меню."
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Изменить") }
                                }
                                Button(
                                    onClick = {
                                        if (adminNode == null) errorMessage = "Сначала выберите элемент меню."
                                        else {
                                            menuTree = removeMenuNode(menuTree, adminNode.id)
                                            menuDirty = true
                                            adminNodeId = null
                                            errorMessage = "Элемент меню и его подразделы удалены."
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = adminNode != null
                                ) { Text("Удалить выбранный элемент") }

                                if (adminNode != null) {
                                    val brandKey = adminNode.fileBrand.ifBlank { adminNode.id }
                                    val modelKey = adminNode.fileModel
                                    val adminYear = adminPath.firstOrNull { it.name.matches(Regex("20[0-9]{2}")) }?.name.orEmpty()
                                    val onlineModelKey = if (modelKey.isNotBlank() && adminYear.isNotBlank() && !modelKey.endsWith("-$adminYear")) "$modelKey-$adminYear" else modelKey
                                    adminBrand = brandKey
                                    adminModel = onlineModelKey
                                    pendingOnlineSystem = adminNode.name
                                    Text("Материалы выбранного пункта:")
                                    Button(
                                        onClick = {
                                            pendingDescription = ""
                                            if (adminSession == null) errorMessage = "Сначала войдите в учётную запись администратора."
                                            else onlineMaterialPicker.launch(arrayOf("*/*"))
                                        },
                                        enabled = adminSession != null,
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text("Добавить файл / фото / PDF сюда") }
                                    val adminFiles = files.filter { it.brand == brandKey && it.model == modelKey }
                                    if (adminFiles.isEmpty()) Text("Пока нет документов.")
                                    adminFiles.forEach { f ->
    FileRow(f, { fileToOpen = f }) {
        runCatching {
            val local = File(f.path)
            if (local.exists()) local.delete()
            else DocumentFile.fromSingleUri(context, Uri.parse(f.path))?.delete()
        }
        saveCatalog(files.filterNot { it.path == f.path })
    }
}

                                Button(
                                    onClick = {
                                        isAdmin = false
                                        adminSession = null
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

    val updateToShow = availableUpdate
    if (showUpdateDialog && updateToShow != null) {
        val update = updateToShow
        fun dismissUpdateNotice() {
            prefs.edit().putLong("dismissed_update_code", update.versionCode).apply()
            showUpdateDialog = false
        }
        AlertDialog(
            onDismissRequest = { if (!updateDownloadInProgress) dismissUpdateNotice() },
            title = { Text("Доступно обновление TruckDiagPRO") },
            text = {
                Column(
                    Modifier.fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text("Новая версия ${update.versionName} доступна.")
                    Spacer(Modifier.height(12.dp))
                    Text("Что нового:", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    Text(update.releaseNotes)
                    if (updateDownloadInProgress) {
                        Spacer(Modifier.height(16.dp))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("Скачиваем APK и запускаем установку…")
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !updateDownloadInProgress,
                    onClick = {
                        updateDownloadInProgress = true
                        updateScope.launch {
                            try {
                                val apk = withContext(Dispatchers.IO) {
                                    downloadTruckDiagUpdate(context, update)
                                }
                                val resultMessage = withContext(Dispatchers.IO) {
                                    installTruckDiagUpdate(context, apk)
                                }
                                dismissUpdateNotice()
                                errorMessage = resultMessage
                            } catch (e: Exception) {
                                errorMessage = e.message ?: "Не удалось скачать или установить обновление."
                            } finally {
                                updateDownloadInProgress = false
                            }
                        }
                    }
                ) {
                    Text(if (updateDownloadInProgress) "Загрузка…" else "Скачать и установить")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !updateDownloadInProgress,
                    onClick = { dismissUpdateNotice() }
                ) { Text("Позже") }
            }
        )
    }

    if (showMenuDialog) {
        AlertDialog(
            onDismissRequest = { showMenuDialog = false },
            title = { Text(if (menuDialogMode == "add") "Добавить пункт меню" else "Изменить пункт меню") },
            text = {
                OutlinedTextField(
                    menuDialogName,
                    { menuDialogName = it },
                    label = { Text("Название") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = menuDialogName.trim()
                    if (name.isBlank()) {
                        errorMessage = "Введите название пункта меню."
                    } else if (menuDialogMode == "add") {
                        val newId = "node_${System.currentTimeMillis()}"
                        val newNode = MenuNode(newId, name, fileBrand = newId)
                        menuTree = if (menuDialogTargetId == null) menuTree + newNode
                        else updateMenuNode(menuTree, menuDialogTargetId!!) {
                            it.copy(children = it.children + newNode)
                        }
                        menuDirty = true
                        adminNodeId = newId
                        showMenuDialog = false
                    } else {
                        menuDialogTargetId?.let { id ->
                            menuTree = updateMenuNode(menuTree, id) { it.copy(name = name) }
                            menuDirty = true
                        }
                        showMenuDialog = false
                    }
                }) { Text("Сохранить") }
            },
            dismissButton = {
                TextButton(onClick = { showMenuDialog = false }) { Text("Отмена") }
            }
        )
    }

    if (showPassword) {
        AlertDialog(
            onDismissRequest = {
                showPassword = false
                section = null
                password = ""
            },
            title = { Text("Вход администратора TruckDiagPRO") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = adminEmail,
                        onValueChange = { adminEmail = it },
                        label = { Text("Электронная почта") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Пароль Supabase") },
                        singleLine = true
                    )
                    if (adminLoginLoading) CircularProgressIndicator()
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !adminLoginLoading && adminEmail.isNotBlank() && password.isNotBlank(),
                    onClick = {
                        adminLoginLoading = true
                        adminLoginScope.launch {
                            try {
                                val session = withContext(Dispatchers.IO) {
                                    signInTruckDiagAdmin(adminEmail, password)
                                }
                                adminSession = session
                                isAdmin = true
                                showPassword = false
                                password = ""
                                errorMessage = "Вход выполнен. Права администратора подтверждены сервером."
                            } catch (e: Exception) {
                                errorMessage = e.message ?: "Не удалось войти."
                            } finally {
                                adminLoginLoading = false
                            }
                        }
                    }
                ) { Text("Войти") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPassword = false
                    section = null
                    password = ""
                }) { Text("Отмена") }
            }
        )
    }

    if (showDescriptionDialog) {
        AlertDialog(
            onDismissRequest = { showDescriptionDialog = false },
            title = { Text("Описание схемы Volvo FH4") },
            text = {
                OutlinedTextField(
                    pendingDescription,
                    { pendingDescription = it },
                    label = { Text("Категория указана автоматически — добавьте уточнение") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDescriptionDialog = false
                        filePicker.launch(arrayOf("application/pdf", "image/*", "text/*"))
                    }
                ) { Text("Выбрать файл") }
            },
            dismissButton = {
                TextButton(onClick = { showDescriptionDialog = false }) { Text("Отмена") }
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
}

