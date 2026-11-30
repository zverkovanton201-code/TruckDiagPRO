package ru.truckdiag.pro

import android.content.Context
import org.json.JSONObject
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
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

fun loadErrorCodes(context: Context): List<ErrorCode> {
    return try {
        val json = context.assets
            .open("error_codes.json")
            .bufferedReader()
            .use { it.readText() }

        val root = JSONObject(json)
        val array = root.getJSONArray("codes")

        val result = mutableListOf<ErrorCode>()

        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)

            fun readList(key: String): List<String> {
                val values = mutableListOf<String>()
                val list = item.optJSONArray(key)

                if (list != null) {
                    for (j in 0 until list.length()) {
                        values.add(list.optString(j))
                    }
                }

                return values
            }

            result.add(
                ErrorCode(
                    brand = item.optString("brand"),
                    code = item.optString("code"),
                    title = item.optString("title"),
                    description = item.optString("description"),
                    causes = readList("causes"),
                    checks = readList("checks"),
                    repair = readList("repair")
                )
            )
        }

        result

    } catch (e: Exception) {
        emptyList()
    }
}

@Composable
fun ErrorCodesScreen(
    onBack: () -> Unit = {}
) {
    val context = LocalContext.current

    val allCodes = remember {
        loadErrorCodes(context)
    }

    var searchText by remember {
        mutableStateOf("")
    }

    var selectedBrand by remember {
        mutableStateOf("Все марки")
    }

    var brandMenuExpanded by remember {
        mutableStateOf(false)
    }

    var selectedCode by remember {
        mutableStateOf<ErrorCode?>(null)
    }

    val brands = remember(allCodes) {
        listOf("Все марки") +
                allCodes.map { it.brand }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .sorted()
    }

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

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Назад")
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = searchText,
                onValueChange = {
                    searchText = it
                },
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text("Поиск ошибки")
                },
                placeholder = {
                    Text("Например: MID 128, FMI 9")
                },
                singleLine = true
            )

            Spacer(modifier = Modifier.height(12.dp))

            Box {
                OutlinedButton(
                    onClick = {
                        brandMenuExpanded = true
                    },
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
                    brands.forEach { brand ->
                        DropdownMenuItem(
                            text = {
                                Text(brand)
                            },
                            onClick = {
                                selectedBrand = brand
                                brandMenuExpanded = false
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Найдено ошибок: ${filteredCodes.size}",
                style = MaterialTheme.typography.bodyMedium
            )

            Spacer(modifier = Modifier.height(8.dp))

            if (filteredCodes.isEmpty()) {

                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = "Коды не найдены",
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = if (allCodes.isEmpty()) {
                                "База пока пустая. Ошибки будут появляться здесь после добавления записей в файл error_codes.json."
                            } else {
                                "Попробуйте изменить поисковый запрос или выбрать другую марку."
                            }
                        )
                    }
                }

            } else {

                filteredCodes.forEach { item ->

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp)
                            .clickable {
                                selectedCode = item
                            }
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Text(
                                text = "${item.brand} — ${item.code}",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            Text(text = item.title)

                            if (item.description.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))

                                Text(
                                    text = item.description,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = "Нажмите для подробностей",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

        } else {

            val item = selectedCode!!

            Text(
                text = "Описание ошибки",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = {
                    selectedCode = null
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Назад к списку")
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "${item.brand} — ${item.code}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = item.title,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(item.description)

            Spacer(modifier = Modifier.height(16.dp))

            if (item.causes.isNotEmpty()) {
                Text(
                    text = "Возможные причины:",
                    fontWeight = FontWeight.Bold
                )

                item.causes.forEach {
                    Text("• $it")
                }

                Spacer(modifier = Modifier.height(12.dp))
            }

            if (item.checks.isNotEmpty()) {
                Text(
                    text = "Что проверить:",
                    fontWeight = FontWeight.Bold
                )

                item.checks.forEach {
                    Text("• $it")
                }

                Spacer(modifier = Modifier.height(12.dp))
            }

            if (item.repair.isNotEmpty()) {
                Text(
                    text = "Способы устранения:",
                    fontWeight = FontWeight.Bold
                )

                item.repair.forEach {
                    Text("• $it")
                }
            }
        }
    }
}
