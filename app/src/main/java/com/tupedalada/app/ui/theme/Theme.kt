package com.tupedalada.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.tupedalada.app.data.db.Sport

/** Paleta aprobada en el prototipo v1 (05/11/2026). */
object TP {
    val Bg = Color(0xFF0F1214)
    val Surface = Color(0xFF1A1F23)
    val Surface2 = Color(0xFF232A2F)
    val Border = Color(0xFF262E34)
    val Text = Color(0xFFF2EEE6)
    val Muted = Color(0xFFA4ABB0)
    val Warn = Color(0xFFF5C26B)
    val Error = Color(0xFFFF8A80)

    val DEFAULT_BIKE = Color(0xFF4EA3F0)
    val DEFAULT_RUN = Color(0xFFF2994A)
    val DEFAULT_WALK = Color(0xFF6CC59A)

    // Colores por modalidad: configurables (pantalla 19). Son estado de Compose para que toda la
    // app se repinte al cambiarlos.
    var Bike by mutableStateOf(DEFAULT_BIKE)
    var Run by mutableStateOf(DEFAULT_RUN)
    var Walk by mutableStateOf(DEFAULT_WALK)

    fun sport(s: Sport) = when (s) { Sport.BIKE -> Bike; Sport.RUN -> Run; Sport.WALK -> Walk }
    fun sportName(s: Sport) = when (s) { Sport.BIKE -> "Biking"; Sport.RUN -> "Running"; Sport.WALK -> "Walking" }
    fun setSport(s: Sport, c: Color) { when (s) { Sport.BIKE -> Bike = c; Sport.RUN -> Run = c; Sport.WALK -> Walk = c } }
}

/** Tipografía condensada del sistema (sans-serif-condensed) para títulos y cifras, como el rótulo del logo. */
val Condensed: FontFamily = FontFamily(
    androidx.compose.ui.text.font.Typeface(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.NORMAL))
)

private val typography = Typography(
    headlineLarge = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 30.sp),
    headlineMedium = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 24.sp),
    titleLarge = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 22.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelSmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.5.sp),
)

@Composable
fun TuPedaladaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = TP.Bike, onPrimary = TP.Bg, secondary = TP.Run, onSecondary = TP.Bg, tertiary = TP.Walk, onTertiary = TP.Bg,
            primaryContainer = TP.Surface2, onPrimaryContainer = TP.Text,
            secondaryContainer = TP.Surface2, onSecondaryContainer = TP.Text,
            background = TP.Bg, onBackground = TP.Text, surface = TP.Surface, onSurface = TP.Text,
            surfaceVariant = TP.Surface2, onSurfaceVariant = TP.Muted, outline = TP.Border, outlineVariant = TP.Border,
            surfaceContainer = TP.Surface, surfaceContainerLow = TP.Surface, surfaceContainerHigh = TP.Surface2,
            surfaceContainerHighest = TP.Surface2, surfaceContainerLowest = TP.Bg,
            inverseSurface = TP.Text, inverseOnSurface = TP.Bg, error = TP.Error, onError = TP.Bg,
        ),
        typography = typography,
    ) {
        // Color de texto por defecto: crema sobre fondo oscuro, en todas las pantallas.
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides TP.Text, content = content)
    }
}
