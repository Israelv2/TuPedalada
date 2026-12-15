package com.tupedalada.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tupedalada.app.ui.theme.TP
import com.tupedalada.app.ui.theme.TuPedaladaTheme

/** Política de privacidad que Health Connect muestra al conceder permisos (obligatoria). */
class HealthPermissionsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TuPedaladaTheme {
                Column(
                    Modifier.fillMaxSize().background(TP.Bg).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Tu Pedalada y Health Connect", color = TP.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    listOf(
                        "Tu Pedalada solo LEE de Health Connect: peso, frecuencia cardíaca, frecuencia cardíaca en reposo, pasos, sueño e hidratación.",
                        "Los usa para mostrarte tu evolución personal (gráficos y tablas de mejoría) dentro de la app.",
                        "Los datos se guardan únicamente en este teléfono, en la base de datos de la app. No se envían a ningún servidor ni a terceros, y no se escribe nada en Health Connect.",
                        "Puedes retirar los permisos cuando quieras desde los ajustes de Health Connect; los datos ya leídos se borran al desinstalar la app.",
                    ).forEach { Text(it, color = TP.Text, fontSize = 15.sp) }
                    Button(onClick = { finish() }) { Text("Entendido") }
                }
            }
        }
    }
}
