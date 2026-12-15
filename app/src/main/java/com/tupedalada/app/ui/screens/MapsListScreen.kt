package com.tupedalada.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tupedalada.app.data.db.AppDatabase
import com.tupedalada.app.data.db.Sport
import com.tupedalada.app.importer.excel.Formulas
import com.tupedalada.app.ui.components.BackBar
import com.tupedalada.app.ui.components.EmptyState
import com.tupedalada.app.ui.components.TPCard
import com.tupedalada.app.ui.dayLabel
import com.tupedalada.app.ui.km
import com.tupedalada.app.ui.theme.TP

/** Menú «Mapas y rutas»: actividades con recorrido GPS y rutas repetidas. */
@Composable
fun MapsListScreen(db: AppDatabase, onBack: () -> Unit, onMap: (Long) -> Unit, onCompare: (Long) -> Unit, onImport: () -> Unit) {
    var sport by rememberSaveable { mutableStateOf<Sport?>(null) }
    var tab by rememberSaveable { mutableStateOf(0) }
    val withGps by remember(sport) { db.activityDao().withGps(sport, 300) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val routes by remember(sport) { db.activityDao().repeatedRoutes(sport) }.collectAsStateWithLifecycle(initialValue = emptyList())
    Column(Modifier.fillMaxSize().background(TP.Bg)) {
        BackBar("Mapas y rutas", onBack)
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(tab == 0, { tab = 0 }, { Text("Recorridos GPS") })
            FilterChip(tab == 1, { tab = 1 }, { Text("Rutas repetidas") })
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(sport == null, { sport = null }, { Text("Todas") })
            Sport.entries.forEach { s -> FilterChip(sport == s, { sport = s }, { Text(TP.sportName(s)) }) }
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (tab == 0) {
                if (withGps.isEmpty()) item {
                    EmptyState("Aún no hay recorridos GPS", "Llegan solos desde Garmin Connect al sincronizar, o importando archivos FIT, GPX o TCX.")
                    Text("Importar archivo", color = TP.Bike, modifier = Modifier.clickable(onClick = onImport).padding(12.dp))
                }
                items(withGps, key = { it.id }) { a -> ActivityRow(a) { onMap(a.id) } }
            } else {
                if (routes.isEmpty()) item { EmptyState("Sin rutas repetidas", "Las actividades se agrupan por nombre de ruta; aparecen aquí las que tienen dos o más recorridos.") }
                items(routes, key = { it.name + it.sport }) { r ->
                    TPCard(Modifier.clickable { onCompare(r.lastId) }) {
                        Row {
                            Column(Modifier.weight(1f)) {
                                Text(r.name, fontWeight = FontWeight.SemiBold)
                                Text("${TP.sportName(r.sport)} · ${r.count} recorridos · último ${dayLabel(r.lastMs)}", color = TP.Muted, fontSize = 13.sp)
                            }
                            Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                                Text("${km(r.avgKm)} km", fontWeight = FontWeight.SemiBold)
                                Text("Mejor ${Formulas.formatDuration(r.bestSec)}", color = TP.Walk, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

