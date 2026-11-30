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

       
