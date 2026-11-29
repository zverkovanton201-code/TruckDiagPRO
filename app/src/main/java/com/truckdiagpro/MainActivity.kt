package com.truckdiagpro

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
                MainScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    val sections = listOf(
        "VOLVO",
        "MAN",
        "MERCEDES-BENZ",
        "DAF",
        "SCANIA",
        "RENAULT",
        "КАМАЗ",
        "HITACHI",
        "JCB",
        "CATERPILLAR",
        "КОМАТSU",
        "ЭЛЕКТРОСХЕМЫ",
        "ДИАГНОСТИКА",
        "МОИ ФАЙЛЫ"
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("TruckDiagPRO") }
            )
        }
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(12.dp)
        ) {
            items(sections.size) { index ->
                Card(
                    modifier = Modifier
                        .padding(6.dp)
                        .fillMaxWidth()
                        .height(100.dp)
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(sections[index])
                    }
                }
            }
        }
    }
}
