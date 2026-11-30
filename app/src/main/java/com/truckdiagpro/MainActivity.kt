package com.truckdiagpro

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TruckDiagApp() {

    var section by remember { mutableStateOf<String?>(null) }
    var selectedItem by remember { mutableStateOf<String?>(null) }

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
        "ЭЛЕКТРОСХЕМЫ" to listOf("Двигатель", "КПП", "ABS", "EBS"),
        "ДИАГНОСТИКА" to listOf("Коды ошибок", "Блоки управления", "Разъёмы"),
        "МОИ ФАЙЛЫ" to listOf("Мои документы", "Добавить PDF")
    )

    val items = if (section == null) {
        data.keys.toList()
    } else {
        data[section] ?: emptyList()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(selectedItem ?: section ?: "TruckDiagPRO")
                },
                navigationIcon = {
                    if (section != null) {
                        TextButton(
                            onClick = {
                                if (selectedItem != null) {
                                    selectedItem = null
                                } else {
                                    section = null
                                }
                            }
                        ) {
                            Text("← НАЗАД")
                        }
                    }
                }
            )
        }
    ) { padding ->

        if (selectedItem != null) {

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(20.dp)
            ) {
                Text(
                    text = selectedItem!!,
                    style = MaterialTheme.typography.headlineSmall
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    "Здесь будет техническая документация, " +
                    "электросхемы и диагностическая информация."
                )
            }

        } else {

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(10.dp)
            ) {
                items(items) { item ->

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(6.dp)
                            .height(105.dp)
                            .clickable {
                                if (section == null) {
                                    section = item
                                } else {
                                    selectedItem = item
                                }
                            }
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = item,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    }
                }
            }
        }
    }
}
