package com.tupedalada.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tupedalada.app.data.db.ActivityEntity
import com.tupedalada.app.data.db.AppDatabase
import com.tupedalada.app.data.db.EquipmentEntity
import com.tupedalada.app.data.db.Sport
import com.tupedalada.app.ui.components.Label
import com.tupedalada.app.ui.theme.TP
import kotlinx.coroutines.launch

/**
 * Corrección de una o varias actividades: equipo (lo más habitual, cuando el reloj o la importación
 * asignan el material equivocado), modalidad y, si es una sola, el nombre de la ruta.
 * Se puede crear un equipo nuevo desde aquí mismo. Los km por equipo se recalculan solos.
 */
@Composable
fun ActivityEditDialog(db: AppDatabase, acts: List<ActivityEntity>, onDismiss: () -> Unit, onSaved: () -> Unit = {}) {
    if (acts.isEmpty()) return
    val scope = rememberCoroutineScope()
    val single = acts.size == 1
    val first = acts.first()
    val mixedSport = acts.map { it.sport }.distinct().size > 1
    var sport by remember { mutableStateOf<Sport?>(if (mixedSport) null else first.sport) }
    val sameEquipment = acts.map { it.equipmentName }.distinct().size == 1
    var eq by remember { mutableStateOf(if (sameEquipment) first.equipmentName else null) }
    var eqTouched by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(first.routeName) }
    var newEq by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val listSport = sport ?: first.sport
    // Incluye los equipos retirados: para corregir actividades antiguas hace falta poder elegirlos.
    val equipment by remember(listSport) { db.equipmentDao().allForSport(listSport) }.collectAsStateWithLifecycle(initialValue = emptyList())

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TP.Surface,
        title = { Text(if (single) "Editar actividad" else "Editar ${acts.size} actividades") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (single) OutlinedTextField(name, { name = it }, label = { Text("Nombre / ruta") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Label("Modalidad")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (mixedSport) FilterChip(sport == null, { sport = null }, { Text("Sin cambiar") })
                    Sport.entries.forEach { s -> FilterChip(sport == s, { if (sport != s) { sport = s; eq = null; eqTouched = true } }, { Text(TP.sportName(s)) }) }
                }
                Label("Equipo")
                if (!single && !sameEquipment && !eqTouched) Text("Ahora tienen equipos distintos; elige uno para asignarlo a todas.", color = TP.Muted, fontSize = 12.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(eqTouched && eq == null || (!eqTouched && sameEquipment && eq == null), { eq = null; eqTouched = true }, { Text("Sin equipo") })
                    equipment.forEach { e ->
                        FilterChip(eq == e.name && (eqTouched || sameEquipment), { eq = e.name; eqTouched = true; newEq = "" },
                            { Text(if (e.status == "RETIRED") "${e.name} (retirado)" else e.name) })
                    }
                }
                OutlinedTextField(newEq, { newEq = it; error = null }, label = { Text("…o crea un equipo nuevo") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                error?.let { Text(it, color = TP.Error, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            Button(onClick = {
                scope.launch {
                    val ids = acts.map { it.id }
                    val dao = db.activityDao()
                    var eqName = eq
                    var assignEq = eqTouched || single
                    if (newEq.isNotBlank()) {
                        val n = newEq.trim()
                        val existing = db.equipmentDao().byName(n)
                        if (existing == null) db.equipmentDao().insert(EquipmentEntity(name = n, sport = listSport))
                        eqName = n; assignEq = true
                    }
                    if (sport != null) dao.setSport(ids, sport!!)
                    if (assignEq) dao.setEquipment(ids, eqName?.let { db.equipmentDao().byName(it)?.id }, eqName)
                    if (single) {
                        dao.get(first.id)?.let { cur -> dao.update(cur.copy(routeName = name.trim(), pendingConfirm = false)) }
                    }
                    onSaved(); onDismiss()
                }
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
