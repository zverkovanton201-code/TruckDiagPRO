package ru.truckdiag.pro

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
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
    }
}

private data class TruckFile(
    val name: String,
    val path: String,
    val brand: String = "",
    val model: String = "",
    val description: String = ""
)


private data class MenuNode(
    val id: String,
    val name: String,
    val children: List<MenuNode> = emptyList(),
    val fileBrand: String = "",
    val fileModel: String = ""
)

private val volvoSystems = listOf(
    "Общие схемы", "Двигатель", "КПП / I-Shift", "ABS / EBS",
    "Электрика кабины", "Электрика двигателя", "Питание и массы",
    "CAN / J1939 / J1708", "AdBlue / SCR", "Приборная панель",
    "Освещение", "Датчики и исполнительные механизмы", "Разъёмы и распиновки"
)

private fun volvoModelNode(brand: String, model: String): MenuNode {
    val years = (1990..2026).toList().asReversed().map { year ->
        MenuNode(
            id = "year_${brand}_${model}_$year",
            name = year.toString(),
            children = volvoSystems.mapIndexed { index, system ->
                MenuNode(
                    id = "system_${brand}_${model}_${year}_$index",
                    name = system,
                    fileBrand = brand,
                    fileModel = model
                )
            }
        )
    }
    return MenuNode("model_${brand}_$model", model, years, brand, model)
}

private fun ensureVolvoStructure(nodes: List<MenuNode>): List<MenuNode> = nodes.map { node ->
    val children = ensureVolvoStructure(node.children)
    if (node.id == "brand_VOLVO" || node.name.equals("VOLVO", ignoreCase = true)) {
        val models = listOf("FH", "FH12", "FH4", "FM", "FMX", "VNL")
        val existing = children.associateBy { it.name }
        node.copy(children = models.map { model ->
            val current = existing[model]
            if (current == null || current.children.isEmpty()) volvoModelNode("VOLVO", model)
            else current.copy(children = current.children)
        } + children.filter { it.name !in models })
    } else node.copy(children = children)
}

private fun defaultMenuTree(): List<MenuNode> {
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
    val truckNodes = brands.map { (brand, models) ->
        MenuNode("brand_$brand", brand, models.map { model ->
            if (brand == "VOLVO") volvoModelNode(brand, model)
            else MenuNode("model_${brand}_$model", model, fileBrand = brand, fileModel = model)
        })
    }
    return listOf(
        MenuNode("root_trucks", "Грузовые", truckNodes),
        MenuNode("root_special", "Спецтехника"),
        MenuNode("root_buses", "Автобусы")
    )
}

private fun menuToJson(nodes: List<MenuNode>): JSONArray = JSONArray().apply {
    nodes.forEach { node ->
        put(JSONObject().put("id", node.id).put("name", node.name)
            .put("fileBrand", node.fileBrand).put("fileModel", node.fileModel)
            .put("children", menuToJson(node.children)))
    }
}

private fun menuFromJson(array: JSONArray): List<MenuNode> = buildList {
    for (i in 0 until array.length()) {
        val o = array.optJSONObject(i) ?: continue
        add(MenuNode(o.optString("id"), o.optString("name"),
            menuFromJson(o.optJSONArray("children") ?: JSONArray()),
            o.optString("fileBrand"), o.optString("fileModel")))
    }
}

private fun findMenuNode(nodes: List<MenuNode>, id: String): MenuNode? {
    nodes.forEach { node ->
        if (node.id == id) return node
        findMenuNode(node.children, id)?.let { return it }
    }
    return null
}

private fun updateMenuNode(nodes: List<MenuNode>, id: String, transform: (MenuNode) -> MenuNode): List<MenuNode> =
    nodes.map { node ->
        if (node.id == id) transform(node)
        else node.copy(children = updateMenuNode(node.children, id, transform))
    }

private fun removeMenuNode(nodes: List<MenuNode>, id: String): List<MenuNode> =
    nodes.filterNot { it.id == id }.map { it.copy(children = removeMenuNode(it.children, id)) }

private fun findMenuPath(nodes: List<MenuNode>, id: String, path: List<MenuNode> = emptyList()): List<MenuNode>? {
    nodes.forEach { node ->
        val next = path + node
        if (node.id == id) return next
        findMenuPath(node.children, id, next)?.let { return it }
    }
    return null
}

private fun isImage(file: TruckFile): Boolean =
    file.name.substringAfterLast('.', "").lowercase() in
        listOf("jpg", "jpeg", "png", "webp", "bmp", "gif")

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
    var showChangePassword by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf("") }
    var files by remember { mutableStateOf<List<TruckFile>>(emptyList()) }
    var fileToOpen by remember { mutableStateOf<TruckFile?>(null) }
    var treeUri by remember {
        mutableStateOf(prefs.getString("storage_tree_uri", null)?.let(Uri::parse))
    }
    var pendingDescription by remember { mutableStateOf("") }
    var showDescriptionDialog by remember { mutableStateOf(false) }
    var fh4Year by remember { mutableIntStateOf(2020) }
    var fh4YearMenuExpanded by remember { mutableStateOf(false) }
    var fh4Category by remember { mutableStateOf("Общие схемы") }

    var menuTree by remember { mutableStateOf(runCatching {
        val saved = prefs.getString("menu_tree_v1", null)
        if (saved.isNullOrBlank()) defaultMenuTree() else ensureVolvoStructure(menuFromJson(JSONArray(saved)))
    }.getOrElse { defaultMenuTree() }) }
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
                    o.optString("description")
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
        LaunchedEffect(Unit) {
        val old = prefs.getString("admin_password", null)
        if (old == null || old == "1234") {
            prefs.edit().putString("admin_password", "159357").apply()
        }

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

    LaunchedEffect(menuTree) {
        prefs.edit().putString("menu_tree_v1", menuToJson(menuTree).toString()).apply()
    }

    val currentPath = selectedNodeId?.let { findMenuPath(menuTree, it) }.orEmpty()
    val currentNode = selectedNodeId?.let { findMenuNode(menuTree, it) }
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
                title = { Text("TruckDiagPRO") },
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
    if (section == "Коды ошибок") Modifier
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
                        "Коды ошибок",
                        "Мои файлы",
                        "Администратор"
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
                                        pendingDescription = "[$fh4Category] "
                                        showDescriptionDialog = true
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Добавить схему для $fh4Year года") }
                            }
                        }

                        "Электросхемы" -> {
                            if (currentNode == null || currentNode.fileBrand.isBlank()) {
                                Text("Сначала выберите технику в каталоге.")
                                Button(onClick = { section = "Каталог техники" }) { Text("Открыть каталог") }
                            } else {
                                Text("Раздел: ${currentPath.joinToString(" / ") { it.name }}")
                                if (visibleFiles.isEmpty()) {
                                    Text("Для этой модели пока нет добавленных файлов.")
                                } else {
                                    visibleFiles.forEach { f ->
                                        FileRow(f, { fileToOpen = f }, null)
                                    }
                                }
                            }
                        }

                        "Диагностика" -> {
                            Text("Выберите марку автомобиля")
                            menuTree.forEach { root ->
                                OutlinedButton(
                                    onClick = { selectedNodeId = root.id; section = "Каталог техники" },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(root.name) }
                            }
                        }
                        "Коды ошибок" -> {
    ErrorCodesScreen(
        isAdmin = isAdmin,
        onBack = { section = null }
    )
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
                                    adminBrand = brandKey
                                    adminModel = modelKey
                                    Text("Материалы выбранного пункта:")
                                    Button(
    onClick = { showDescriptionDialog = true },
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
                        adminNodeId = newId
                        showMenuDialog = false
                    } else {
                        menuDialogTargetId?.let { id ->
                            menuTree = updateMenuNode(menuTree, id) { it.copy(name = name) }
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
            title = { Text("Вход администратора") },
            text = {
                OutlinedTextField(
                    password,
                    { password = it },
                    label = { Text("Пароль") }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (password == (prefs.getString("admin_password", "159357") ?: "159357")) {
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
                    newPassword,
                    { newPassword = it },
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
                TextButton(onClick = { showChangePassword = false }) { Text("Отмена") }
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

@Composable
private fun FileRow(
    file: TruckFile,
    onOpen: () -> Unit,
    onDelete: (() -> Unit)?
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(
            file.name,
            Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(vertical = 8.dp),
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            listOf(file.brand, file.model).filter { it.isNotBlank() }.joinToString(" "),
            style = MaterialTheme.typography.bodySmall
        )
        if (file.description.isNotBlank()) {
            Text(file.description, style = MaterialTheme.typography.bodySmall)
        }
        if (onDelete != null) {
            TextButton(onClick = onDelete) { Text("Удалить файл") }
        }
    }
}

@Composable
private fun FileViewer(
    file: TruckFile,
    gallery: List<TruckFile>,
    startIndex: Int,
    modifier: Modifier = Modifier
) {
    when {
        file.name.substringAfterLast('.', "").lowercase() == "pdf" ->
            PdfFileViewer(file, modifier)

        isImage(file) ->
            ImageFileViewer(gallery, startIndex, modifier)

        else -> Column(modifier.padding(20.dp)) {
            Text("Этот тип файла пока нельзя просмотреть внутри приложения.")
            Text(file.name)
            if (file.description.isNotBlank()) Text(file.description)
        }
    }
}

private suspend fun decodeImage(
    context: android.content.Context,
    path: String
): Bitmap? = withContext(Dispatchers.IO) {
    try {
        if (path.startsWith("content://")) {
            context.contentResolver.openInputStream(Uri.parse(path))
                ?.use { BitmapFactory.decodeStream(it) }
        } else {
            BitmapFactory.decodeFile(path)
        }
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun ImageFileViewer(
    gallery: List<TruckFile>,
    startIndex: Int,
    modifier: Modifier = Modifier
) {
    var index by remember(gallery, startIndex) {
        mutableIntStateOf(startIndex.coerceIn(0, (gallery.size - 1).coerceAtLeast(0)))
    }
    val file = gallery.getOrNull(index)
    var bitmap by remember(file?.path) { mutableStateOf<Bitmap?>(null) }
    var scale by remember(file?.path) { mutableFloatStateOf(1f) }
    var offsetX by remember(file?.path) { mutableFloatStateOf(0f) }
    var offsetY by remember(file?.path) { mutableFloatStateOf(0f) }
    val appContext = LocalContext.current

    LaunchedEffect(file?.path) {
        bitmap = file?.let { decodeImage(appContext, it.path) }
    }

    Column(modifier.padding(8.dp)) {
        Text(file?.name.orEmpty(), style = MaterialTheme.typography.titleMedium)

        Box(
            Modifier.weight(1f).fillMaxWidth().clipToBounds()
                .pointerInput(file?.path, index) {
                    var totalPanX = 0f
                    var swipeHandled = false

                    detectTransformGestures { _, pan, zoom, _ ->
                        val next = (scale * zoom).coerceIn(1f, 6f)

                        if (zoom != 1f || scale > 1.01f) {
                            scale = next
                            if (scale > 1.01f) {
                                offsetX += pan.x
                                offsetY += pan.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                                totalPanX = 0f
                            }
                        } else {
                            totalPanX += pan.x
                            if (!swipeHandled && abs(totalPanX) > 100f) {
                                swipeHandled = true
                                if (totalPanX < 0 && index < gallery.lastIndex) {
                                    index++
                                } else if (totalPanX > 0 && index > 0) {
                                    index--
                                }
                            }
                        }
                    }
                }
        ) {
            bitmap?.let {
                Image(
                    it.asImageBitmap(),
                    file?.name,
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offsetX
                        translationY = offsetY
                    },
                    contentScale = ContentScale.Fit
                )
            } ?: Text("Не удалось загрузить изображение или идёт загрузка…")
        }

        if (!file?.description.isNullOrBlank()) {
            Text(
                file!!.description,
                Modifier.fillMaxWidth().padding(vertical = 6.dp)
            )
        }

        if (gallery.size > 1) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OutlinedButton(onClick = { if (index > 0) index-- }, enabled = index > 0) {
                    Text("Предыдущее фото")
                }
                Text("${index + 1} / ${gallery.size}", Modifier.padding(top = 12.dp))
                OutlinedButton(
                    onClick = { if (index < gallery.lastIndex) index++ },
                    enabled = index < gallery.lastIndex
                ) { Text("Следующее фото") }
            }
        }
    }
}

@Composable
private fun PdfFileViewer(
    file: TruckFile,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var pageIndex by remember(file.path) { mutableIntStateOf(0) }
    var pageCount by remember(file.path) { mutableIntStateOf(0) }
    var bitmap by remember(file.path, pageIndex) { mutableStateOf<Bitmap?>(null) }
    var scale by remember(file.path, pageIndex) { mutableFloatStateOf(1f) }
    var offsetX by remember(file.path, pageIndex) { mutableFloatStateOf(0f) }
    var offsetY by remember(file.path, pageIndex) { mutableFloatStateOf(0f) }

    LaunchedEffect(file.path, pageIndex) {
        val result = withContext(Dispatchers.IO) {
            try {
                val pfd = if (file.path.startsWith("content://")) {
                    context.contentResolver.openFileDescriptor(Uri.parse(file.path), "r")
                } else {
                    ParcelFileDescriptor.open(
                        File(file.path),
                        ParcelFileDescriptor.MODE_READ_ONLY
                    )
                }

                pfd?.use { parcel ->
                    PdfRenderer(parcel).use { renderer ->
                        if (renderer.pageCount == 0) {
                            null to 0
                        } else {
                            val safe = pageIndex.coerceIn(0, renderer.pageCount - 1)
                            renderer.openPage(safe).use { page ->
                                val factor = (1800f / page.width).coerceAtMost(3f)
                                val bmp = Bitmap.createBitmap(
                                    (page.width * factor).toInt().coerceAtLeast(1),
                                    (page.height * factor).toInt().coerceAtLeast(1),
                                    Bitmap.Config.ARGB_8888
                                )
                                page.render(
                                    bmp,
                                    null,
                                    null,
                                    PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                                )
                                bmp to renderer.pageCount
                            }
                        }
                    }
                } ?: (null to 0)
            } catch (_: Exception) {
                null to 0
            }
        }

        bitmap = result.first
        pageCount = result.second
    }

    Column(modifier.padding(8.dp)) {
        Text(file.name, style = MaterialTheme.typography.titleMedium)

        Box(
            Modifier.weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .pointerInput(file.path, pageIndex, pageCount) {
                    var totalPanX = 0f
                    var swipeHandled = false

                    detectTransformGestures { _, pan, zoom, _ ->
                        val next = (scale * zoom).coerceIn(1f, 6f)

                        // При увеличении документа жест двигает изображение.
                        // При масштабе 100% горизонтальный свайп меняет страницу.
                        if (zoom != 1f || scale > 1.01f) {
                            scale = next

                            if (scale > 1.01f) {
                                offsetX += pan.x
                                offsetY += pan.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                                totalPanX = 0f
                            }
                        } else {
                            totalPanX += pan.x

                            if (!swipeHandled && abs(totalPanX) > 90f) {
                                swipeHandled = true

                                if (totalPanX < 0 && pageIndex < pageCount - 1) {
                                    pageIndex++
                                } else if (totalPanX > 0 && pageIndex > 0) {
                                    pageIndex--
                                }
                            }
                        }
                    }
                }
        ) {
            bitmap?.let {
                Image(
                    it.asImageBitmap(),
                    "Страница PDF ${pageIndex + 1}",
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offsetX
                        translationY = offsetY
                    },
                    contentScale = ContentScale.Fit
                )
            } ?: Text("Загрузка PDF…")
        }

        if (pageCount > 0) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OutlinedButton(
                    onClick = { if (pageIndex > 0) pageIndex-- },
                    enabled = pageIndex > 0
                ) { Text("Предыдущая") }

                Text(
                    "Страница ${pageIndex + 1} из $pageCount",
                    Modifier.padding(top = 12.dp)
                )

                OutlinedButton(
                    onClick = { if (pageIndex < pageCount - 1) pageIndex++ },
                    enabled = pageIndex < pageCount - 1
                ) { Text("Следующая") }
            }
        } else {
            Text("Не удалось открыть PDF.")
        }
    }
}
