package ru.truckdiag.pro

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private object SupabaseConfig {
    const val PROJECT_URL = "https://lkiysyuhhakevohufakz.supabase.co"
    const val PUBLISHABLE_KEY = "sb_publishable__7Soi-WIPyJp7QrAijuCVQ_ykIIDudx"
    const val BUCKET = "truckdiag-materials"
}
private data class OnlineMaterial(val id:String,val name:String,val brand:String,val model:String,val year:String,val system:String,val description:String,val storagePath:String)

@Composable
fun OnlineCatalogScreen(adminSession: TruckDiagAdminSession? = null, onOpen:(String,String,String,String,String)->Unit) {
    val context= LocalContext.current
    val scope= rememberCoroutineScope()
    var materials by remember { mutableStateOf<List<OnlineMaterial>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Загружаем онлайн-каталог…") }
    var filter by remember { mutableStateOf("") }
    var actionMessage by remember { mutableStateOf("") }
    var busyId by remember { mutableStateOf<String?>(null) }
    var replaceTarget by remember { mutableStateOf<OnlineMaterial?>(null) }
    val replacePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = replaceTarget
        val session = adminSession
        if (uri != null && target != null && session != null) scope.launch {
            busyId = target.id
            try {
                val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Не удалось прочитать файл") }
                val newName = withContext(Dispatchers.IO) { context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur -> if (cur.moveToFirst()) cur.getString(0) else null } }.orEmpty().ifBlank { target.name }
                withContext(Dispatchers.IO) { replaceTruckDiagMaterial(session, target.id, newName, bytes) }
                actionMessage = "Документ заменён для всех пользователей."
                refresh()
            } catch (e: Exception) { actionMessage = e.message ?: "Не удалось заменить документ." }
            finally { busyId = null; replaceTarget = null }
        }
    }
    fun refresh() { scope.launch {
        loading=true
        try { materials=withContext(Dispatchers.IO){ fetchOnlineMaterials() }; message=if(materials.isEmpty()) "В онлайн-каталоге пока нет документов." else "Материалов: ${materials.size}" }
        catch(e:Exception){ message="Не удалось загрузить: ${e.message ?: "ошибка сети"}" }
        finally { loading=false }
    } }
    LaunchedEffect(Unit){ refresh() }
    val shown=materials.filter { m -> val q=filter.trim().lowercase(); q.isEmpty() || listOf(m.name,m.brand,m.model,m.year,m.system,m.description).any{it.lowercase().contains(q)} }
    Column(Modifier.fillMaxSize()) {
        Text("Единый онлайн-каталог TruckDiagPRO",style=MaterialTheme.typography.titleLarge)
        Text("Общие документы для всех пользователей. Скачанные файлы сохраняются внутри приложения для работы офлайн.")
        OutlinedTextField(filter,{filter=it},label={Text("Поиск по марке, модели, году или системе")},modifier=Modifier.fillMaxWidth(),singleLine=true)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
            Button(onClick={refresh()},enabled=!loading){Text("Обновить")}
            if(loading) CircularProgressIndicator(Modifier.size(22.dp))
        }
        Text(message,style=MaterialTheme.typography.bodySmall)
        if (actionMessage.isNotBlank()) Text(actionMessage, style=MaterialTheme.typography.bodySmall)
        LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            items(shown){ item ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(item.name,style=MaterialTheme.typography.titleMedium)
                        Text(listOf(item.brand,item.model,item.year,item.system).filter{it.isNotBlank()}.joinToString(" • "))
                        if(item.description.isNotBlank()) Text(item.description)
                        var downloading by remember(item.storagePath){mutableStateOf(false)}
                        Button(onClick={scope.launch {
                            downloading=true
                            try { val f=withContext(Dispatchers.IO){downloadOnlineMaterial(context,item)}; onOpen(item.name,f.absolutePath,item.brand,item.model,item.description) }
                            catch(e:Exception){message="Ошибка скачивания: ${e.message ?: "неизвестно"}"}
                            finally{downloading=false}
                        }},enabled=!downloading){Text(if(downloading) "Скачиваем…" else "Скачать и открыть")}
                        if (adminSession != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { replaceTarget = item; replacePicker.launch(arrayOf("*/*")) }, enabled = busyId == null) { Text("Заменить") }

