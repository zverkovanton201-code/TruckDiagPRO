package ru.truckdiag.pro

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray

data class ErrorCode(
    val brand: String,
    val code: String,
    val title: String,
    val description: String,
    val causes: List<String>,
    val checks: List<String>,
    val repair: List<String>
)

private fun jsonList(array: JSONArray?): List<String> {
    if (array == null) return emptyList()
    return (0 until array.length()).map { array.optString(it) }
}

private suspend fun loadErrorCodes(
    context: android.content.Context
): List<ErrorCode> = withContext(Dispatchers.IO) {
    try {
        val json = context.assets.open("error_codes.json")
            .bufferedReader()
            .use { it.readText() }

        val array = JSONObject(json).getJSONArray("codes")

        (0 until array.length()).map { i ->
            val item = array.getJSONObject(i)

            ErrorCode(
                brand = item.optString("brand"),
                code = item.optString("code"),
                title = item.optString("title"),
                description = item.optString("description"),
                causes = jsonList(item.optJSONArray("causes")),
                checks = jsonList(item.optJSONArray("checks")),
                repair = jsonList(item.optJSONArray("repair"))
            )
        }
    } catch (_: Exception) {
        emptyList()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ErrorCodesScreen(
    onBack: () -> Unit = {}
) {
    val context = LocalContext.current

    var codes by remember { mutableStateOf<List<ErrorCode>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var selectedBrand by remember { mutableStateOf("Все марки") }
    var expanded by remember { mutableStateOf(false) }
    var selectedCode by remember { mutableStateOf<ErrorCode?>(null) }

    LaunchedEffect(Unit) {
        codes = loadErrorCodes(context)
    }

    val brands = listOf(
        "Все марки",
        "VOLVO",
        "MAN",
        "MERCEDES-BENZ",
        "SCANIA",
        "DAF",
        "RENAULT",
        "IVECO",
        "KAMAZ",
        "MAZ",
        "HINO",
        "HYUNDAI"
    )

    val filtered = codes.filter { item ->
        val brandMatch =
            selectedBrand == "Все марки" ||
            item.brand.equals(selectedBrand, ignoreCase = true)

        val searchMatch =
            search.isBlank() ||
            item.code.contains(search, ignoreCase = true) ||
            item.title.contains(search, ignoreCase = true) ||
            item.description.contains(search, ignoreCase = true)

        brandMatch && searchMatch
    }

    Column(
        Modifier.fillMaxSize().padding(16.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "БАЗА КОДОВ ОШИБОК",
                style = MaterialTheme.typ
