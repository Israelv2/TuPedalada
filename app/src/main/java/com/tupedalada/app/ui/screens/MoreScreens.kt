package com.tupedalada.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tupedalada.app.BuildConfig
import com.tupedalada.app.data.db.AppDatabase
import com.tupedalada.app.data.db.FoodEntity
import com.tupedalada.app.data.db.HydrationEntity
import com.tupedalada.app.data.db.ProfileEntity
import com.tupedalada.app.data.db.RecoveryEntity
import com.tupedalada.app.data.db.WeightEntity
import com.tupedalada.app.importer.excel.Formulas
import com.tupedalada.app.security.PinManager
import com.tupedalada.app.ui.components.BackBar
import com.tupedalada.app.ui.components.Banner
import com.tupedalada.app.ui.components.Label
import com.tupedalada.app.ui.components.TPCard
import com.tupedalada.app.ui.km
import com.tupedalada.app.ui.theme.Condensed
import com.tupedalada.app.ui.theme.TP
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Pantalla 15: perfil personal. */
@Composable
fun ProfileScreen(db: AppDatabase, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val stored by db.profileDao().observe().collectAsStateWithLifecycle(initialValue = null)
    val weight by db.weightDao().latest().collectAsStateWithLifecycle(initialValue = null)
    var p by remember { mutableStateOf(ProfileEntity()) }
    var loaded by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    LaunchedEffect(stored) { if (!loaded && stored != null) { p = stored!!; loaded = true } }
    var birth by remember(loaded) { mutableStateOf(p.birthDateEpochDay?.let { LocalDate.ofEpochDay(it).toString() } ?: "") }

    val context = androidx.compose.ui.platform.LocalContext.current
    val pickPhoto = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) savePhoto(context, uri, "perfil")?.let { p = p.copy(photoUri = it); saved = false }
    }
    val pickBg = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) savePhoto(context, uri, "fondo")?.let { p = p.copy(backgroundUri = it); saved = false }
    }
    val imageOnly = androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)

    Column(Modifier.fillMaxSize().background(TP.Bg)) {
        BackBar("Perfil", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val bg = remember(p.backgroundUri) { loadPhoto(p.backgroundUri, 900) }
            val ph = remember(p.photoUri) { loadPhoto(p.photoUri, 300) }
            androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().height(150.dp).background(TP.Surface2, androidx.compose.foundation.shape.RoundedCornerShape(16.dp))) {
                if (bg != null) androidx.compose.foundation.Image(bg, "Foto de fondo", Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                androidx.compose.foundation.layout.Box(Modifier.align(Alignment.BottomStart).padding(12.dp).size(84.dp).background(TP.Bg, CircleShape), contentAlignment = Alignment.Center) {
                    if (ph != null) androidx.compose.foundation.Image(ph, "Foto de perfil", Modifier.size(78.dp).clip(CircleShape), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    else Text(p.name.take(1).uppercase().ifBlank { "?" }, fontFamily = Condensed, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { pickPhoto.launch(imageOnly) }) { Text("Foto de perfil") }
                FilledTonalButton(onClick = { pickBg.launch(imageOnly) }) { Text("Foto de fondo") }
            }
            Label("Datos personales")
            Field("Nombre", p.name) { p = p.copy(name = it) }
            Field("Fecha de nacimiento (aaaa-mm-dd)", birth) { birth = it }
            Field("Nacionalidad", p.nationality) { p = p.copy(nationality = it) }
            Field("Altura (cm)", p.heightCm?.toString() ?: "", KeyboardType.Decimal) { p = p.copy(heightCm = it.replace(',', '.').toDoubleOrNull()) }
            Label("Salud")
            Field("Enfermedades / condiciones", p.conditions) { p = p.copy(conditions = it) }
            Field("Medicación relevante", p.medication) { p = p.copy(medication = it) }
            Label("Parámetros deportivos")
            Field("FC máxima (ppm)", p.maxHr?.toString() ?: "", KeyboardType.Number) { p = p.copy(maxHr = it.toIntOrNull()) }
            Field("FC en reposo (ppm)", p.restHr?.toString() ?: "", KeyboardType.Number) { p = p.copy(restHr = it.toIntOrNull()) }
            Field("FTP bici (W)", p.ftpWatts?.toString() ?: "", KeyboardType.Number) { p = p.copy(ftpWatts = it.toIntOrNull()) }
            Field("Objetivo de pasos", p.stepGoal.toString(), KeyboardType.Number) { p = p.copy(stepGoal = it.toIntOrNull() ?: 10_000) }
            val bmi = weight?.kg?.let { w -> p.heightCm?.let { h -> Formulas.bmi(w, h) } }
            TPCard { Label("IMC (calculado)"); Text(bmi?.let { km(it) } ?: "Faltan peso o altura", fontFamily = Condensed, fontSize = 22.sp) }
            Text("Los datos se guardan solo en este teléfono.", color = TP.Muted, fontSize = 12.sp)
            if (saved) Banner("Perfil guardado.", TP.Walk)
            Button(onClick = {
                val b = runCatching { LocalDate.parse(birth.trim()).toEpochDay() }.getOrNull()
                scope.launch { db.profileDao().upsert(p.copy(birthDateEpochDay = b)); saved = true }
            }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Guardar perfil") }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Field(label: String, value: String, type: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) =
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = type), modifier = Modifier.fillMaxWidth())

/**
 * Pantalla auxiliar A04: peso. Parte del último peso registrado; se ajusta con ±0,1 y ±1 kg o
 * tocando la cifra para escribirla con el teclado numérico. Se puede corregir o borrar cualquier día.
 */
@Composable
fun WeightScreen(db: AppDatabase, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val latest by db.weightDao().latest().collectAsStateWithLifecycle(initialValue = null)
    val all by db.weightDao().all().collectAsStateWithLifecycle(initialValue = emptyList())
    val profile by db.profileDao().observe().collectAsStateWithLifecycle(initialValue = null)
    val today = LocalDate.now()
    var day by remember { mutableStateOf(today) }
    val record = all.firstOrNull { it.epochDay == day.toEpochDay() }
    var tenths by remember { mutableIntStateOf(0) }
    var typing by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    // Valor de partida: el del día elegido si existe; si no, el último registrado (o 70 kg).
    LaunchedEffect(day, record?.kg, latest?.kg) {
        if (!typing) tenths = Math.round(((record?.kg ?: latest?.kg ?: 70.0) * 10)).toInt()
    }
    fun commitText(): Boolean {
        val v = text.replace(',', '.').trim().toDoubleOrNull()
        return if (v != null && v in 25.0..300.0) { tenths = Math.round(v * 10).toInt(); typing = false; true }
        else { message = "Escribe un peso entre 25 y 300 kg (p. ej. 72,4)."; false }
    }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    Column(Modifier.fillMaxSize().background(TP.Bg)) {
        BackBar("Peso", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // Día a registrar o corregir.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = { day = day.minusDays(1); typing = false; message = null }) { Text("◀") }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (day == today) "Hoy" else day.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMM yyyy", com.tupedalada.app.ui.ES)),
                        fontWeight = FontWeight.SemiBold)
                    Text(record?.let { "Registrado: ${km(it.kg)} kg" + if (it.source != "manual") " (Health Connect)" else "" } ?: "Sin registro ese día",
                        color = TP.Muted, fontSize = 12.sp)
                }
                FilledTonalButton(onClick = { if (day < today) { day = day.plusDays(1); typing = false; message = null } }, enabled = day < today) { Text("▶") }
            }
            TPCard {
                if (typing) {
                    OutlinedTextField(
                        value = text, onValueChange = { v -> text = v.filter { it.isDigit() || it == ',' || it == '.' }.take(6); message = null },
                        label = { Text("Peso en kg") }, singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 34.sp, fontFamily = Condensed, fontWeight = FontWeight.Bold, color = TP.Text),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { if (commitText()) keyboard?.hide() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                    LaunchedEffect(Unit) { focus.requestFocus(); keyboard?.show() }
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.OutlinedButton(onClick = { typing = false; message = null; keyboard?.hide() }) { Text("Cancelar") }
                        Button(onClick = { if (commitText()) keyboard?.hide() }) { Text("Aceptar") }
                    }
                } else {
                    Text("Toca la cifra para escribirla", color = TP.Muted, fontSize = 12.sp, modifier = Modifier.fillMaxWidth(),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Text("${km(tenths / 10.0)} kg", fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 54.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().clickable { text = km(tenths / 10.0); typing = true; message = null })
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(-10 to "−1", -1 to "−0,1", 1 to "+0,1", 10 to "+1").forEach { (delta, label) ->
                            FilledTonalButton(onClick = { tenths = (tenths + delta).coerceIn(250, 3000); message = null }, modifier = Modifier.weight(1f).height(52.dp)) {
                                Text(label, fontSize = 17.sp)
                            }
                        }
                    }
                    latest?.let { l ->
                        val diff = tenths / 10.0 - l.kg
                        if (l.epochDay != day.toEpochDay() && kotlin.math.abs(diff) >= 0.05)
                            Text("${if (diff > 0) "+" else "−"}${km(kotlin.math.abs(diff))} kg respecto al último registro (${km(l.kg)} kg)",
                                color = TP.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                }
                profile?.heightCm?.let { h -> Text("IMC: ${km(Formulas.bmi(tenths / 10.0, h))}", color = TP.Muted, modifier = Modifier.padding(top = 6.dp)) }
            }
            message?.let { Banner(it, if (it.startsWith("Peso")) TP.Walk else TP.Warn) }
            Button(enabled = !typing, onClick = {
                scope.launch { db.weightDao().save(day.toEpochDay(), tenths / 10.0); message = "Peso guardado: ${km(tenths / 10.0)} kg." }
            }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(if (record != null) "Corregir peso de este día" else "Guardar peso")
            }
            if (record != null) androidx.compose.material3.TextButton(onClick = {
                scope.launch { db.weightDao().deleteDay(day.toEpochDay()); message = "Peso del día borrado." }
            }) { Text("Borrar el registro de este día", color = TP.Error) }

            if (all.size >= 2) TPCard {
                val since = today.minusDays(90).toEpochDay()
                val recent = all.filter { it.epochDay >= since }.ifEmpty { all.takeLast(30) }
                Label("Últimos 90 días")
                val days = (recent.first().epochDay..today.toEpochDay()).toList()
                val byDay = recent.associate { it.epochDay to it.kg }
                val values = days.map { byDay[it] }
                // Tendencia: media de los últimos 7 registros disponibles hasta cada día.
                val trend = days.indices.map { i -> days.subList(0, i + 1).mapNotNull { byDay[it] }.takeLast(7).takeIf { it.isNotEmpty() }?.average() }
                com.tupedalada.app.ui.components.LabeledLineChart(
                    listOf(com.tupedalada.app.ui.components.Series(values.fill(), TP.Bike), com.tupedalada.app.ui.components.Series(trend, TP.Warn, dashed = true)),
                    LocalDate.ofEpochDay(days.first()).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM")), "hoy",
                    "Evolución del peso", "kg", 1)
                com.tupedalada.app.ui.components.Legend(listOf("Peso" to TP.Bike, "Tendencia (7 registros)" to TP.Warn))
            }
            if (all.isNotEmpty()) TPCard {
                Label("Registros (toca uno para corregirlo)")
                all.takeLast(15).reversed().forEachIndexed { i, w ->
                    val prev = all.getOrNull(all.size - 2 - i)
                    Row(Modifier.fillMaxWidth().clickable { day = LocalDate.ofEpochDay(w.epochDay); typing = false; message = null }.padding(vertical = 7.dp)) {
                        Text(LocalDate.ofEpochDay(w.epochDay).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")), Modifier.weight(1f), fontSize = 14.sp)
                        if (w.source != "manual") Text("HC  ", color = TP.Muted, fontSize = 12.sp)
                        prev?.let { p -> val d = w.kg - p.kg; if (kotlin.math.abs(d) >= 0.05) Text("${if (d > 0) "+" else "−"}${km(kotlin.math.abs(d))}  ", color = TP.Muted, fontSize = 12.sp) }
                        Text("${km(w.kg)} kg", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

/** Rellena huecos entre registros uniendo con el último valor conocido (solo para dibujar la línea). */
private fun List<Double?>.fill(): List<Double?> {
    var last: Double? = null
    return map { v -> if (v != null) { last = v; v } else last }
}

/** Pantalla 17: hidratación, alimentación y recuperación tras la actividad. */
@Composable
fun AfterActivityScreen(db: AppDatabase, activityId: Long, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var water by remember { mutableIntStateOf(0) }
    var drink by remember { mutableStateOf("") }
    var drinkMl by remember { mutableStateOf("") }
    var food by remember { mutableStateOf("") }
    var foodQty by remember { mutableStateOf("") }
    var fatigue by remember { mutableIntStateOf(3) }
    var rpe by remember { mutableFloatStateOf(5f) }
    var rec by remember { mutableStateOf("NORMAL") }
    var saved by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(TP.Bg)) {
        BackBar("Después de la actividad", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TPCard {
                Label("Agua consumida")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(onClick = { water = (water - 250).coerceAtLeast(0) }, shape = CircleShape) { Text("−") }
                    Text("  $water ml  ", fontFamily = Condensed, fontSize = 36.sp, color = TP.Bike)
                    FilledTonalButton(onClick = { water += 250 }, shape = CircleShape) { Text("+") }
                }
            }
            TPCard {
                Label("Otra bebida")
                Field("Bebida", drink) { drink = it }
                Field("Cantidad (ml)", drinkMl, KeyboardType.Number) { drinkMl = it }
            }
            TPCard {
                Label("Alimento")
                Field("Alimento", food) { food = it }
                Field("Cantidad", foodQty) { foodQty = it }
            }
            TPCard {
                Label("Fatiga (1 fresco · 5 agotado)")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { (1..5).forEach { n -> FilterChip(fatigue == n, { fatigue = n }, { Text("$n") }) } }
            }
            TPCard {
                Label("Esfuerzo percibido (RPE): ${rpe.toInt()} / 10")
                Slider(rpe, { rpe = it }, valueRange = 1f..10f, steps = 8)
            }
            TPCard {
                Label("Sensación de recuperación")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("MALA", "NORMAL", "BUENA").forEach { r -> FilterChip(rec == r, { rec = r }, { Text(r.lowercase().replaceFirstChar { it.uppercase() }) }) } }
            }
            if (saved) Banner("Registro guardado. El peso se pide una vez al final del día.", TP.Walk)
            Button(onClick = {
                val now = System.currentTimeMillis()
                scope.launch {
                    val dao = db.afterActivityDao()
                    val drinks = buildList {
                        if (water > 0) add(HydrationEntity(activityId = activityId, epochMs = now, drink = "Agua", ml = water))
                        drinkMl.toIntOrNull()?.let { if (drink.isNotBlank()) add(HydrationEntity(activityId = activityId, epochMs = now, drink = drink.trim(), ml = it)) }
                    }
                    if (drinks.isNotEmpty()) dao.insertHydration(drinks)
                    if (food.isNotBlank()) dao.insertFood(listOf(FoodEntity(activityId = activityId, epochMs = now, name = food.trim(), quantity = foodQty.trim())))
                    dao.upsertRecovery(RecoveryEntity(activityId = activityId, fatigue1to5 = fatigue, rpe1to10 = rpe.toInt(), recovery = rec))
                    saved = true
                }
            }, enabled = !saved, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Guardar") }
            Spacer(Modifier.height(16.dp))
        }
    }
}
