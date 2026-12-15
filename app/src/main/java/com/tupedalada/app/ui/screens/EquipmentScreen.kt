package com.tupedalada.app.ui.screens

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tupedalada.app.data.db.AppDatabase
import com.tupedalada.app.data.db.EquipmentEntity
import com.tupedalada.app.data.db.Sport
import com.tupedalada.app.ui.components.BackBar
import com.tupedalada.app.ui.components.Banner
import com.tupedalada.app.ui.components.EmptyState
import com.tupedalada.app.ui.components.Label
import com.tupedalada.app.ui.components.ProgressBar
import com.tupedalada.app.ui.components.TPCard
import com.tupedalada.app.ui.km
import com.tupedalada.app.ui.theme.Condensed
import com.tupedalada.app.ui.theme.TP
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/** Copia una imagen elegida a la carpeta privada de la app y devuelve su ruta. */
fun savePhoto(context: Context, uri: Uri, prefix: String): String? = runCatching {
    val dir = File(context.filesDir, "fotos").apply { mkdirs() }
    val f = File(dir, "${prefix}_${System.currentTimeMillis()}.jpg")
    context.contentResolver.openInputStream(uri)!!.use { input -> f.outputStream().use { input.copyTo(it) } }
    f.absolutePath
}.getOrNull()

/** Carga una foto reducida (máx. ~[maxPx] px) para mostrarla sin gastar memoria. */
fun loadPhoto(path: String?, maxPx: Int = 512): ImageBitmap? {
    if (path == null || !File(path).exists()) return null
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, opts)
    var sample = 1
    while (opts.outWidth / (sample * 2) >= maxPx && opts.outHeight / (sample * 2) >= maxPx) sample *= 2
    return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}

/** Pantalla 14: inventario de equipamiento. */
@Composable
fun EquipmentScreen(db: AppDatabase, onBack: () -> Unit) {
    var sport by rememberSaveable { mutableStateOf(Sport.BIKE) }
    var editing by remember { mutableStateOf<EquipmentEntity?>(null) }
    val items by remember(sport) { db.equipmentDao().allForSport(sport) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val kms by remember(sport) { db.activityDao().kmByEquipment(sport) }.collectAsStateWithLifecycle(initialValue = emptyList())
    Column(Modifier.fillMaxSize().background(TP.Bg)) {
        BackBar("Equipamiento", onBack) {
            IconButton(onClick = { editing = EquipmentEntity(name = "", sport = sport) }) { Icon(Icons.Default.Add, "Añadir equipo") }
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Sport.entries.forEach { s ->
                FilterChip(sport == s, { sport = s; editing = null }, { Text(TP.sportName(s)) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = TP.sport(s), selectedLabelColor = TP.Bg))
            }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            editing?.let { e -> EquipmentForm(db, e, onDone = { editing = null }) }
            if (items.isEmpty() && editing == null) EmptyState("Sin equipos de ${TP.sportName(sport)}", "Añade tu bici o tus zapatillas con el botón + para llevar sus kilómetros.")
            items.forEach { e ->
                val actKm = kms.firstOrNull { it.equipmentName == e.name }?.km ?: 0.0
                EquipmentCard(e, e.initialKm + actKm) { editing = e }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun EquipmentCard(e: EquipmentEntity, totalKm: Double, onEdit: () -> Unit) {
    val photo = remember(e.photoUri) { loadPhoto(e.photoUri, 300) }
    val color = TP.sport(e.sport)
    val (stLabel, stColor) = when (e.status) { "REVIEW" -> "Revisión" to TP.Warn; "RETIRED" -> "Retirado" to TP.Muted; else -> "Activo" to TP.Walk }
    TPCard(Modifier.clickable(onClick = onEdit)) {
        Row {
            Box(Modifier.size(88.dp).background(TP.Surface2, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                if (photo != null) Image(photo, "Foto de ${e.name}", Modifier.size(88.dp), contentScale = ContentScale.Crop)
                else Icon(Icons.Default.PhotoCamera, null, tint = TP.Muted)
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Row {
                    Text(e.name, fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                    Text(stLabel, color = stColor, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.border(1.dp, stColor, RoundedCornerShape(999.dp)).padding(horizontal = 8.dp, vertical = 2.dp))
                }
                Text(listOf(e.brand, e.model).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Sin marca ni modelo" }, color = TP.Muted, fontSize = 13.sp)
                Row(Modifier.padding(top = 4.dp)) {
                    Column(Modifier.weight(1f)) { Text("Desde", color = TP.Muted, fontSize = 12.sp); Text(e.acquiredEpochDay?.let { LocalDate.ofEpochDay(it).toString() } ?: "—", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                    Column(Modifier.weight(1f)) { Text("Kilómetros", color = TP.Muted, fontSize = 12.sp); Text("${km(totalKm, 0)} km", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                }
                e.lifeKm?.let { life ->
                    val f = (totalKm / life).toFloat()
                    Spacer(Modifier.height(6.dp))
                    ProgressBar(f, if (f > 0.85f) TP.Warn else color)
                    Text("${(f * 100).toInt()} % de ${km(life, 0)} km de vida útil" + if (f > 0.85f) " · conviene revisarlo" else "", color = TP.Muted, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun EquipmentForm(db: AppDatabase, e: EquipmentEntity, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember(e) { mutableStateOf(e.name) }
    var brand by remember(e) { mutableStateOf(e.brand) }
    var model by remember(e) { mutableStateOf(e.model) }
    var date by remember(e) { mutableStateOf(e.acquiredEpochDay?.let { LocalDate.ofEpochDay(it).toString() } ?: "") }
    var initial by remember(e) { mutableStateOf(if (e.initialKm > 0) e.initialKm.toString() else "") }
    var life by remember(e) { mutableStateOf(e.lifeKm?.toString() ?: "") }
    var status by remember(e) { mutableStateOf(e.status) }
    var photo by remember(e) { mutableStateOf(e.photoUri) }
    var isDefault by remember(e) { mutableStateOf(e.isDefault) }
    var error by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { photo = withContext(Dispatchers.IO) { savePhoto(context, uri, "equipo") } ?: photo }
    }
    TPCard(borderColor = TP.sport(e.sport)) {
        Label(if (e.id == 0L) "Nuevo equipo de ${TP.sportName(e.sport)}" else "Editar equipo")
        val bmp = remember(photo) { loadPhoto(photo, 300) }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(72.dp).background(TP.Surface2, RoundedCornerShape(12.dp)).clickable {
                pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }, contentAlignment = Alignment.Center) {
                if (bmp != null) Image(bmp, "Foto del equipo", Modifier.size(72.dp), contentScale = ContentScale.Crop)
                else Icon(Icons.Default.PhotoCamera, "Elegir foto", tint = TP.Muted)
            }
            Text("  Toca para elegir una foto", color = TP.Muted, fontSize = 13.sp)
        }
        OutlinedTextField(name, { name = it }, label = { Text("Nombre (como aparece en tus actividades)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(brand, { brand = it }, label = { Text("Marca") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(model, { model = it }, label = { Text("Modelo") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        OutlinedTextField(date, { date = it }, label = { Text("Fecha de compra (aaaa-mm-dd)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(initial, { initial = it }, label = { Text("Km previos") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
            OutlinedTextField(life, { life = it }, label = { Text("Vida útil (km)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
        }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("ACTIVE" to "Activo", "REVIEW" to "Revisión", "RETIRED" to "Retirado").forEach { (k, l) -> FilterChip(status == k, { status = k }, { Text(l) }) }
        }
        FilterChip(isDefault, { isDefault = !isDefault }, { Text("Proponer por defecto en ${TP.sportName(e.sport)}") })
        error?.let { Banner(it) }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onDone) { Text("Cancelar") }
            Button(onClick = {
                val n = name.trim()
                val d = date.trim().takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it).toEpochDay() }.getOrNull() ?: run { error = "Fecha no válida (aaaa-mm-dd)"; return@Button } }
                if (n.isEmpty()) { error = "Pon un nombre"; return@Button }
                val item = e.copy(name = n, brand = brand.trim(), model = model.trim(), acquiredEpochDay = d,
                    initialKm = initial.replace(',', '.').toDoubleOrNull() ?: 0.0, lifeKm = life.replace(',', '.').toDoubleOrNull(),
                    status = status, photoUri = photo, isDefault = isDefault)
                scope.launch {
                    runCatching {
                        val dao = db.equipmentDao()
                        if (e.id == 0L) {
                            val id = dao.insertNew(item); dao.linkActivities(id, n)
                        } else {
                            dao.update(item)
                            if (n != e.name) dao.renameInActivities(e.id, e.name, n)
                            dao.linkActivities(e.id, n)
                        }
                    }.onSuccess { onDone() }.onFailure { error = "Ya existe un equipo con ese nombre." }
                }
            }) { Text("Guardar") }
        }
    }
}
