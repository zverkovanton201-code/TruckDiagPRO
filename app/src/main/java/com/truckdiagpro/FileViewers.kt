package ru.truckdiag.pro

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

@Composable
fun FileRow(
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
fun FileViewer(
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

suspend fun decodeImage(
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
fun ImageFileViewer(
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
fun PdfFileViewer(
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
                                // PDF page may contain transparent background areas.
                                // Paint a white paper background first so dark app theme
                                // cannot show through and make document text unreadable.
                                Canvas(bmp).drawColor(Color.WHITE)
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
