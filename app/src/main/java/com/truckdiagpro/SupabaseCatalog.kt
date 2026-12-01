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
    var deleteTarget by remember { mutableStateOf<OnlineMaterial?>(null) }
    fun refresh() { scope.launch {
        loading=true
        try { materials=withContext(Dispatchers.IO){ fetchOnlineMaterials() }; message=if(materials.isEmpty()) "В онлайн-каталоге пока нет документов." else "Материалов: ${materials.size}" }
        catch(e:Exception){ message="Не удалось загрузить: ${e.message ?: "ошибка сети"}" }
        finally { loading=false }
    } }
    val replacePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = replaceTarget
        val session = adminSession
        if (uri != null && target != null && session != null) scope.launch {
            busyId = target.id
            try {
                val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Не удалось прочитать файл") }
                val newName = withContext(Dispatchers.IO) {
                    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur ->
                        if (cur.moveToFirst()) cur.getString(0) else null
                    }
                }.orEmpty().ifBlank { target.name }
                withContext(Dispatchers.IO) { replaceTruckDiagMaterial(session, target.id, newName, bytes) }
                actionMessage = "Документ заменён для всех пользователей."
                refresh()
            } catch (e: Exception) { actionMessage = e.message ?: "Не удалось заменить документ." }
            finally { busyId = null; replaceTarget = null }
        }
    }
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
                            OutlinedButton(onClick = { replaceTarget = item; replacePicker.launch(arrayOf("*/*")) }, enabled = busyId == null) {
                                Text(if (busyId == item.id) "Заменяем…" else "Заменить документ")
                            }
                            OutlinedButton(onClick = { deleteTarget = item }, enabled = busyId == null) {
                                Text(if (busyId == item.id) "Удаляем…" else "Удалить документ")
                            }
                        }
                    }
                }
            }
        }
    }
    val targetToDelete = deleteTarget
    if (targetToDelete != null) {
        AlertDialog(
            onDismissRequest = { if (busyId == null) deleteTarget = null },
            title = { Text("Удалить документ?") },
            text = { Text("«${targetToDelete.name}» будет удалён из общего каталога для всех пользователей. Это действие нельзя отменить.") },
            confirmButton = {
                TextButton(onClick = {
                    val session = adminSession
                    if (session != null && busyId == null) scope.launch {
                        busyId = targetToDelete.id
                        try {
                            val result = withContext(Dispatchers.IO) { deleteTruckDiagMaterial(session, targetToDelete.id, targetToDelete.storagePath) }
                            actionMessage = result
                            deleteTarget = null
                            refresh()
                        } catch (e: Exception) {
                            actionMessage = e.message ?: "Не удалось удалить документ."
                        } finally { busyId = null }
                    }
                }, enabled = adminSession != null && busyId == null) { Text("Удалить") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }, enabled = busyId == null) { Text("Отмена") }
            }
        )
    }
}

private fun fetchOnlineMaterials():List<OnlineMaterial>{
    val url="${SupabaseConfig.PROJECT_URL}/rest/v1/catalog_files?select=id,name,brand,model,year,system,description,storage_path&order=created_at.desc"
    val c=(URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod="GET"; connectTimeout=15000; readTimeout=20000
        setRequestProperty("apikey",SupabaseConfig.PUBLISHABLE_KEY)
        setRequestProperty("Authorization","Bearer ${SupabaseConfig.PUBLISHABLE_KEY}")
        setRequestProperty("Accept","application/json")
    }
    try {
        val code=c.responseCode; val body=(if(code in 200..299)c.inputStream else c.errorStream).bufferedReader().use{it.readText()}
        if(code !in 200..299) error("Supabase HTTP $code: $body")
        val a=JSONArray(body)
        return (0 until a.length()).map { i -> val o=a.getJSONObject(i); OnlineMaterial(o.optString("id"),o.optString("name"),o.optString("brand"),o.optString("model"),o.optString("year"),o.optString("system"),o.optString("description"),o.optString("storage_path")) }
    } finally { c.disconnect() }
}

/** Loads shared cloud documents for display directly inside the equipment menu. */
fun fetchOnlineMenuMaterials(): List<TruckFile> =
    fetchOnlineMaterials().map { item ->
        TruckFile(
            name = item.name,
            path = item.storagePath,
            brand = item.brand,
            model = item.model,
            description = item.description,
            year = item.year,
            system = item.system
        )
    }

/** Downloads a menu document to the app-private cache so it can be opened and reused offline. */
fun downloadOnlineMenuMaterial(context: Context, item: TruckFile): File {
    val safeName = item.name.replace(Regex("[^A-Za-zА-Яа-яЁё0-9._-]"), "_").ifBlank { "material.bin" }
    val dir = File(context.filesDir, "online_materials").apply { mkdirs() }
    val out = File(dir, "${item.path.hashCode()}_$safeName")
    if (out.exists() && out.length() > 0L) return out

    val encodedPath = item.path.split("/").joinToString("/") {
        URLEncoder.encode(it, "UTF-8").replace("+", "%20")
    }
    val url = "${SupabaseConfig.PROJECT_URL}/storage/v1/object/public/${SupabaseConfig.BUCKET}/$encodedPath"
    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 15000
        readTimeout = 30000
        setRequestProperty("apikey", SupabaseConfig.PUBLISHABLE_KEY)
        setRequestProperty("Authorization", "Bearer ${SupabaseConfig.PUBLISHABLE_KEY}")
    }
    try {
        val code = connection.responseCode
        if (code !in 200..299) error("Не удалось скачать материал из хранилища (HTTP $code).")
        val temp = File(dir, "${out.name}.part")
        connection.inputStream.use { input -> temp.outputStream().use { output -> input.copyTo(output) } }
        if (!temp.renameTo(out)) {
            temp.copyTo(out, overwrite = true)
            temp.delete()
        }
        return out
    } finally {
        connection.disconnect()
    }
}

private fun downloadOnlineMaterial(context:Context,item:OnlineMaterial):File{
    val p=item.storagePath.split("/").joinToString("/") { URLEncoder.encode(it,"UTF-8").replace("+","%20") }
    val url="${SupabaseConfig.PROJECT_URL}/storage/v1/object/public/${SupabaseConfig.BUCKET}/$p"
    val c=(URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod="GET"; connectTimeout=15000; readTimeout=30000
        setRequestProperty("apikey",SupabaseConfig.PUBLISHABLE_KEY)
        setRequestProperty("Authorization","Bearer ${SupabaseConfig.PUBLISHABLE_KEY}")
    }
    try {
        val code=c.responseCode
        if(code !in 200..299) error("Storage HTTP $code: ${c.errorStream?.bufferedReader()?.use{it.readText()}.orEmpty()}")
        val dir=File(context.filesDir,"online_materials").apply{mkdirs()}
        val safe=item.name.replace(Regex("[^A-Za-zА-Яа-яЁё0-9._-]"),"_").ifBlank{"material.bin"}
        val out=File(dir,"${System.currentTimeMillis()}_$safe")
        c.inputStream.use{input->out.outputStream().use{input.copyTo(it)}}
        return out
    } finally { c.disconnect() }
}
