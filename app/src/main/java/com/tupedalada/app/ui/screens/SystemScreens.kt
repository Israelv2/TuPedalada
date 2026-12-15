package com.tupedalada.app.ui.screens

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tupedalada.app.BuildConfig
import com.tupedalada.app.TuPedaladaApp
import com.tupedalada.app.data.SettingsRepository
import com.tupedalada.app.data.db.AppVersionEntity
import com.tupedalada.app.data.db.Sport
import com.tupedalada.app.system.Reminders
import com.tupedalada.app.system.UpdateManager
import com.tupedalada.app.ui.components.BackBar
import com.tupedalada.app.ui.components.Banner
import com.tupedalada.app.ui.components.Label
import com.tupedalada.app.ui.components.TPCard
import com.tupedalada.app.ui.theme.Condensed
import com.tupedalada.app.ui.theme.TP
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date

private val PALETTES = mapOf(
    Sport.BIKE to listOf(Color(0xFF4EA3F0), Color(0xFF5B7BF0), Color(0xFF3FC1E0), Color(0xFF8CC4F7)),
    Sport.RUN to listOf(Color(0xFFF2994A), Color(0xFFE5484D), Color(0xFFF5C26B), Color(0xFFD96BA8)),
    Sport.WALK to listOf(Color(0xFF6CC59A), Color(0xFF4FC3C8), Color(0xFFA3C96B), Color(0xFF9B8CF0)),
)

/** Pantalla 19: configuración. */
@Composable
fun SettingsScreen(app: TuPedaladaApp, onBack: () -> Unit, onChangePin: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = app.settings
    var bio by remember { mutableStateOf(app.pin.biometricEnabled) }
    var lock by remember { mutableIntStateOf(app.pin.autoLockSeconds) }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun reschedule() = Reminders.schedule(context, s.reminderEnabled, s.reminderHour, s.notifyNewActivity && app.garmin.client.hasKey, s.syncWifiOnly)
    fun askNotifications() { if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }

    Column(Modifier.fillMaxSize().background(TP.Bg)) {
        BackBar("Configuración", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Label("Colores por actividad")
            TPCard {
                Sport.entries.forEach { sp ->
                    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(TP.sportName(sp), Modifier.weight(1f), color = TP.sport(sp), fontWeight = FontWeight.SemiBold)
                        PALETTES.getValue(sp).forEach { c ->
                            Box(Modifier.padding(start = 8.dp).size(32.dp).background(c, CircleShape)
                                .border(3.dp, if (TP.sport(sp) == c) TP.Text else Color.Transparent, CircleShape)
                                .clickable { scope.launch { s.setColor(sp, c) } })
                        }
                    }
                }
                OutlinedButton(onClick = { scope.launch { s.resetColors() } }, modifier = Modifier.padding(top = 6.dp)) { Text("Colores originales") }
            }
            Label("Tamaño del texto")
            TPCard {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.9f to "Pequeño", 1f to "Normal", 1.15f to "Grande", 1.3f to "Muy grande").forEach { (v, l) ->
                        FilterChip(s.fontScale == v, { scope.launch { s.updateFontScale(v) } }, { Text(l) })
                    }
                }
            }
            Label("Mapas y gráficos")
            TPCard {
                Text("Estilo del mapa", color = TP.Muted, fontSize = 13.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(SettingsRepository.MAP_DARK to "Oscuro", SettingsRepository.MAP_LIGHT to "Detallado", SettingsRepository.MAP_POSITRON to "Claro").forEach { (u, l) ->
                        FilterChip(s.mapStyle == u, { scope.launch { s.updateMapStyle(u) } }, { Text(l) })
                    }
                }
                SwitchRow("Suavizar gráficos", s.chartSmoothing) { scope.launch { s.updateChartSmoothing(it) } }
                Text("Unidades: sistema métrico (km, m, kg, °C).", color = TP.Muted, fontSize = 12.sp)
            }
            Label("Notificaciones")
            TPCard {
                SwitchRow("Recordar el peso al final del día", s.reminderEnabled) { v -> scope.launch { s.updateReminder(v, s.reminderHour); reschedule() }; if (v) askNotifications() }
                if (s.reminderEnabled) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(19, 20, 21, 22, 23).forEach { h -> FilterChip(s.reminderHour == h, { scope.launch { s.updateReminder(true, h); reschedule() } }, { Text("$h:00") }) }
                }
                SwitchRow("Avisar de actividades nuevas de Garmin (cada 6 h)", s.notifyNewActivity) { v -> scope.launch { s.updateNotifyNew(v); reschedule() }; if (v) askNotifications() }
            }
            Label("Sincronización")
            TPCard {
                SwitchRow("Solo con Wi-Fi (comprobación periódica)", s.syncWifiOnly) { v -> scope.launch { s.updateWifiOnly(v); reschedule() } }
                Text("Al abrir la app se comprueba siempre si hay actividades nuevas (con internet). No se usa el GPS del teléfono.", color = TP.Muted, fontSize = 12.sp)
            }
            Label("Seguridad")
            TPCard {
                SwitchRow("Acceso con huella", bio) { bio = it; app.pin.biometricEnabled = it }
                Text("Bloqueo automático tras salir de la app", color = TP.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(30 to "30 s", 60 to "1 min", 300 to "5 min").forEach { (sec, l) -> FilterChip(lock == sec, { lock = sec; app.pin.autoLockSeconds = sec }, { Text(l) }) }
                }
                FilledTonalButton(onClick = onChangePin, modifier = Modifier.padding(top = 8.dp)) { Text("Cambiar PIN") }
            }
            Text("Tu Pedalada ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", color = TP.Muted, fontSize = 12.sp)
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SwitchRow(text: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), fontSize = 15.sp)
        Switch(value, onChange)
    }
}

/** Pantalla 21: copias de seguridad y exportación. */
@Composable
fun BackupScreen(app: TuPedaladaApp, onBack: () -> Unit, onRestored: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var restorePassword by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var autos by remember { mutableStateOf(app.backup.autoBackups()) }
    var pendingRestore by remember { mutableStateOf<Uri?>(null) }
    val f = remember { SimpleDateFormat("dd/MM/yyyy HH:mm") }

    fun run(label: String, block: suspend () -> String) {
        busy = label
        scope.launch {
            message = runCatching { withContext(Dispatchers.IO) { block() } }.fold({ it to true }, { (it.message ?: "Error") to false })
            autos = app.backup.autoBackups(); busy = null
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) run("Creando copia cifrada…") { app.backup.export(uri, password.toCharArray()); "Copia guardada. Guarda también la contraseña: sin ella no se puede restaurar." }
    }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) run("Exportando…") { exportCsv(app, uri); "Actividades exportadas en CSV (se abre con Excel)." }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> pendingRestore = uri }

    Column(Modifier.fillMaxSize().background(TP.Bg)) {
        BackBar("Copias y exportación", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            message?.let { (t, ok) -> Banner(t, if (ok) TP.Walk else TP.Error) }
            busy?.let { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(22.dp)); Text("  $it") } }
            TPCard {
                Label("Copia cifrada para guardar fuera del teléfono")
                Text("Incluye actividades, recorridos, perfil, peso, equipos, fotos y los archivos originales importados. No incluye el PIN ni la clave de Garmin.", color = TP.Muted, fontSize = 13.sp)
                OutlinedTextField(password, { password = it }, label = { Text("Contraseña de la copia (mín. 8)") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                Button(onClick = { exportLauncher.launch("TuPedalada_${java.time.LocalDate.now()}.tpbak") }, enabled = password.length >= 8 && busy == null,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Crear copia cifrada…") }
            }
            TPCard {
                Label("Exportar datos")
                OutlinedButton(onClick = { csvLauncher.launch("TuPedalada_actividades_${java.time.LocalDate.now()}.csv") }, enabled = busy == null, modifier = Modifier.fillMaxWidth()) {
                    Text("Actividades a CSV (Excel)")
                }
                Text("Para el recorrido de una actividad usa su archivo original, que se conserva en la copia.", color = TP.Muted, fontSize = 12.sp)
            }
            TPCard {
                Label("Restaurar")
                OutlinedButton(onClick = { restoreLauncher.launch(arrayOf("*/*")) }, enabled = busy == null, modifier = Modifier.fillMaxWidth()) { Text("Restaurar desde un archivo .tpbak…") }
                pendingRestore?.let { uri ->
                    OutlinedTextField(restorePassword, { restorePassword = it }, label = { Text("Contraseña de esa copia") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    Text("Se sustituirán todos los datos actuales (antes se guarda una copia automática).", color = TP.Warn, fontSize = 12.sp)
                    Button(onClick = {
                        run("Restaurando…") {
                            context.contentResolver.openInputStream(uri)!!.use { app.backup.restore(it, restorePassword.toCharArray()) }
                            "Copia restaurada. La app se reinicia."
                        }
                    }, enabled = busy == null, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("Restaurar ahora") }
                }
                if (autos.isNotEmpty()) {
                    Text("Copias automáticas en este teléfono", color = TP.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                    autos.take(6).forEach { a ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(f.format(Date(a.createdAt)), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text(a.file.name.substringAfter('_').substringAfter('_').removeSuffix(".tpbak").replace('_', ' ') + " · " + "%.1f MB".format(a.sizeBytes / 1_048_576.0), color = TP.Muted, fontSize = 12.sp)
                            }
                            OutlinedButton(onClick = { run("Restaurando…") { app.backup.restoreAuto(a.file); "Copia restaurada. La app se reinicia." } }, enabled = busy == null) { Text("Restaurar") }
                        }
                    }
                }
                Text("Se crea una copia automática cada semana y antes de cada actualización.", color = TP.Muted, fontSize = 12.sp)
            }
            OutlinedButton(onClick = { run("Creando copia…") { app.backup.createAuto("manual"); "Copia automática creada en el teléfono." } }, enabled = busy == null) { Text("Crear copia en el teléfono ahora") }
            Spacer(Modifier.height(16.dp))
        }
    }
    LaunchedEffect(message) { if (message?.first?.contains("se reinicia") == true) { kotlinx.coroutines.delay(1200); onRestored() } }
}

/** CSV con separador «;» y BOM UTF-8 (Excel en español lo abre directamente). */
private suspend fun exportCsv(app: TuPedaladaApp, uri: Uri) {
    val acts = app.db.activityDao().allOnce()
    val zone = java.time.ZoneId.systemDefault()
    val fmt = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    fun n(v: Number?) = v?.toString()?.replace('.', ',') ?: ""
    fun q(s: String?) = "\"" + (s ?: "").replace("\"", "\"\"") + "\""
    app.applicationContext.contentResolver.openOutputStream(uri)!!.bufferedWriter(Charsets.UTF_8).use { w ->
        w.write("﻿")
        w.write("Modalidad;Fecha;Hora conocida;Ruta;Distancia km;Tiempo movimiento s;Tiempo total s;Calorías;FC media;FC máx;Vel. media km/h;Vel. máx km/h;Desnivel +;Desnivel −;Alt. mín;Alt. máx;Temp. mín;Temp. máx;Cadencia;Potencia;Pasos;Equipo;Origen\n")
        acts.forEach { a ->
            val t = java.time.Instant.ofEpochMilli(a.startEpochMs).atZone(zone)
            w.write(listOf(TP.sportName(a.sport), fmt.format(t), if (a.startTimeKnown) "sí" else "no", q(a.routeName), n(a.distanceKm), n(a.movingSec), n(a.elapsedSec),
                n(a.calories), n(a.avgHr), n(a.maxHr), n(a.avgSpeedKmh?.let { Math.round(it * 10) / 10.0 }), n(a.maxSpeedKmh?.let { Math.round(it * 10) / 10.0 }),
                n(a.ascentM), n(a.descentM), n(a.altMinM), n(a.altMaxM), n(a.tempMinC), n(a.tempMaxC), n(a.avgCadence), n(a.avgPowerW), n(a.steps),
                q(a.equipmentName), q(a.sourceRef)).joinToString(";") + "\n")
        }
    }
}

/** Pantalla 20: actualizaciones desde la propia app. */
@Composable
fun UpdatesScreen(app: TuPedaladaApp, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val um = app.updates
    var release by remember { mutableStateOf<UpdateManager.Release?>(null) }
    var checking by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(-1f) }
    var check by remember { mutableStateOf<UpdateManager.Check?>(null) }
    var apk by remember { mutableStateOf<java.io.File?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val versions by app.db.miscDao().versions().collectAsStateWithLifecycle(initialValue = emptyList())
    val lastInstallError = remember { context.getSharedPreferences("updates", 0).getString("last_error", null) }
    val pickApk = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            error = null; check = null
            runCatching { withContext(Dispatchers.IO) { val f = um.copyFromUri(uri); f to um.verify(f, null) } }
                .onSuccess { (f, c) -> apk = f; check = c }.onFailure { error = it.message }
        }
    }
    fun search() {
        checking = true; error = null
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { um.latestRelease() } }
                .onSuccess { release = it; if (it == null) error = "Todavía no hay versiones publicadas." }
                .onFailure { error = "No se pudo consultar GitHub: ${it.message}" }
            checking = false
        }
    }
    LaunchedEffect(Unit) { if (isOnline(context)) search() }

    Column(Modifier.fillMaxSize().background(TP.Bg)) {
        BackBar("Actualizaciones", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TPCard {
                Label("Versión instalada")
                Text(BuildConfig.VERSION_NAME, fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 28.sp)
                Text("Compilación ${BuildConfig.VERSION_CODE} · base de datos v2", color = TP.Muted, fontSize = 13.sp)
            }
            lastInstallError?.let { Banner("La última instalación no se completó: $it", TP.Warn) }
            error?.let { Banner(it, TP.Warn) }
            TPCard {
                Label("Última versión publicada")
                val r = release
                when {
                    checking -> Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(22.dp)); Text("  Consultando…") }
                    r == null -> OutlinedButton(onClick = { search() }) { Text("Buscar actualizaciones") }
                    !um.isNewer(r.version) -> { Text("Estás al día (${r.version}).", color = TP.Walk); OutlinedButton(onClick = { search() }) { Text("Volver a buscar") } }
                    else -> {
                        Text("Disponible: ${r.version}", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                        if (r.notes.isNotBlank()) Text(r.notes.take(1200), color = TP.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                        if (progress >= 0f && apk == null) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                        Button(onClick = {
                            error = null; progress = 0f
                            scope.launch {
                                runCatching { withContext(Dispatchers.IO) { val (f, sha) = um.download(r) { p -> progress = p }; f to um.verify(f, sha) } }
                                    .onSuccess { (f, c) -> apk = f; check = c }.onFailure { error = "Descarga fallida: ${it.message}" }
                                progress = -1f
                            }
                        }, enabled = progress < 0f, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Descargar y comprobar (${"%.0f".format(r.sizeBytes / 1_048_576.0)} MB)") }
                    }
                }
            }
            OutlinedButton(onClick = { pickApk.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*")) }, modifier = Modifier.fillMaxWidth()) {
                Text("Seleccionar archivo de actualización (.apk)")
            }
            check?.let { c ->
                TPCard(borderColor = if (c.ok) TP.Walk else TP.Error) {
                    Label("Comprobaciones")
                    CheckRow("Misma aplicación", c.packageOk)
                    CheckRow("Firma idéntica a la instalada", c.signatureOk)
                    CheckRow("Versión superior (${c.versionName ?: "?"})", c.versionOk)
                    CheckRow("Compatible con tu Android", c.sdkOk)
                    c.hashOk?.let { CheckRow("Huella SHA-256 publicada", it) }
                    Text("SHA-256: ${c.sha256.take(16)}…${c.sha256.takeLast(8)}", color = TP.Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                    Text(c.message, fontSize = 14.sp, color = if (c.ok) TP.Walk else TP.Error, modifier = Modifier.padding(top = 6.dp))
                    if (c.ok) {
                        if (!um.canInstall()) {
                            Text("Android necesita que permitas a Tu Pedalada instalar aplicaciones (solo la primera vez).", color = TP.Warn, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                            OutlinedButton(onClick = { context.startActivity(um.unknownSourcesSettings()) }, modifier = Modifier.fillMaxWidth()) { Text("Abrir el permiso") }
                        }
                        Button(onClick = {
                            val f = apk ?: return@Button
                            scope.launch {
                                runCatching { withContext(Dispatchers.IO) { um.install(f) } }.onFailure { error = "No se pudo iniciar la instalación: ${it.message}" }
                            }
                        }, enabled = um.canInstall(), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Copia de seguridad e instalar") }
                        Text("Se crea una copia automática y Android pedirá confirmar. Tus datos se conservan.", color = TP.Muted, fontSize = 12.sp)
                    }
                }
            }
            if (versions.isNotEmpty()) TPCard {
                Label("Historial de versiones en este teléfono")
                val df = remember { SimpleDateFormat("dd/MM/yyyy") }
                versions.forEach { v: AppVersionEntity -> Text("${v.versionName} · ${df.format(Date(v.installedAt))}", fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp)) }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CheckRow(text: String, ok: Boolean) {
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(if (ok) TP.Walk else TP.Error, CircleShape))
        Text("  $text", fontSize = 14.sp)
        Spacer(Modifier.weight(1f))
        Text(if (ok) "Correcto" else "No", color = if (ok) TP.Walk else TP.Error, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
