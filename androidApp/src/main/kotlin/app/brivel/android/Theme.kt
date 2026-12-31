package app.brivel.android

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// Pulso (docs/DISENO_PULSO.md): tonos de bosque y piel, formas suaves; el color dice cómo estás. Mismos valores en iOS.
data class Colors(
    val bg: Color, val surface: Color, val chip: Color, val text: Color, val muted: Color,
    val ok: Color, val onOk: Color, val okSoft: Color, val band: Color,
    val caution: Color, val cautionSoft: Color, val danger: Color,
)

val DarkColors = Colors(
    bg = Color(0xFF0F1412), surface = Color(0xFF18201C), chip = Color(0xFF243029), text = Color(0xFFEEF2EE), muted = Color(0xFFA3B0A8),
    ok = Color(0xFF5FD3A4), onOk = Color(0xFF0B1F16), okSoft = Color(0xFF16302A), band = Color(0xFF1E4A3B),
    caution = Color(0xFFF2B95A), cautionSoft = Color(0xFF3A2E17), danger = Color(0xFFFF8A73),
)

val LightColors = Colors(
    bg = Color(0xFFF3F0E9), surface = Color(0xFFFFFFFF), chip = Color(0xFFECE7DC), text = Color(0xFF1B2420), muted = Color(0xFF5D6762),
    ok = Color(0xFF1F7A5C), onOk = Color(0xFFFFFFFF), okSoft = Color(0xFFDCEFE5), band = Color(0xFFCDE8DA),
    caution = Color(0xFF8C5A00), cautionSoft = Color(0xFFF6E7C8), danger = Color(0xFFB3402A),
)

val LocalColors = staticCompositionLocalOf { DarkColors }

/** Acceso corto a los colores del modo actual. */
object Palette {
    val bg: Color @Composable @ReadOnlyComposable get() = LocalColors.current.bg
    val surface: Color @Composable @ReadOnlyComposable get() = LocalColors.current.surface
    val chip: Color @Composable @ReadOnlyComposable get() = LocalColors.current.chip
    val text: Color @Composable @ReadOnlyComposable get() = LocalColors.current.text
    val muted: Color @Composable @ReadOnlyComposable get() = LocalColors.current.muted
    val ok: Color @Composable @ReadOnlyComposable get() = LocalColors.current.ok
    val onOk: Color @Composable @ReadOnlyComposable get() = LocalColors.current.onOk
    val okSoft: Color @Composable @ReadOnlyComposable get() = LocalColors.current.okSoft
    val band: Color @Composable @ReadOnlyComposable get() = LocalColors.current.band
    val caution: Color @Composable @ReadOnlyComposable get() = LocalColors.current.caution
    val cautionSoft: Color @Composable @ReadOnlyComposable get() = LocalColors.current.cautionSoft
    val danger: Color @Composable @ReadOnlyComposable get() = LocalColors.current.danger

    // Las zonas no cambian con el modo: son el mismo código de color en la app, el reloj y la documentación
    val zones = mapOf("Z1" to Color(0xFF4ECDC4), "Z2" to Color(0xFF45B7D1), "Z3" to Color(0xFFFFA500),
        "Z4" to Color(0xFFFF6B35), "Z5" to Color(0xFFFF4757), "Z6" to Color(0xFFC0392B))
    val onZone = Color(0xFF0B1F22)
}

// Escala única de Pulso (R6 §3 reconciliada; decisión 4 de Gabriel, 2026-12-09): los mismos valores y nombres en
// web/src/styles.css (:root) e iosApp/iosApp/Components.swift. Ni un tamaño suelto en las pantallas (scripts/reglas.mjs).
// La letra va en sp y crece con la del sistema; el espacio y el radio, en dp, no.

/** Espacio: 11 valores. */
object Space {
    val hair = 2.dp        // subtítulo pegado al título
    val tight = 4.dp       // segmentos, pasos, cifra y unidad
    val text = 6.dp        // título → motivos, etiqueta → valor
    val row = 8.dp         // chips y botones en fila
    val inCard = 10.dp     // entre piezas de una tarjeta
    val group = 12.dp      // widgets en rejilla, bloques de una sección
    val cards = 14.dp      // entre tarjetas; relleno de StateCard
    val screenY = 16.dp    // arriba y abajo
    val screenX = 18.dp    // margen lateral de todas las pantallas y hojas; relleno de Module
    val section = 24.dp    // antes de un GroupTitle; final de una subpantalla
    val screenXWide = 32.dp  // margen a partir de 900 dp
}

/** Radio: 7 valores, más la hoja. La cápsula es Radius.pill (o CircleShape en lo redondo). */
object Radius {
    val card = 24.dp
    val group = 20.dp
    val inset = 16.dp
    val badge = 12.dp
    val cell = 8.dp
    val mark = 4.dp
    val pill = 999.dp
    val sheet = 28.dp
}

/** Letra de la interfaz (Figtree): 10 tamaños. Cualquiera puede ir en Mono para cifras en columna. */
object Type {
    val display = 36.sp
    val question = 30.sp
    val screenTitle = 26.sp
    val cardTitle = 22.sp  // revisa la decisión del 2026-10-29 (24): decisión 4 de Gabriel, 2026-12-09
    val title = 20.sp
    val headline = 17.sp
    val body = 15.sp       // también type.section, en negrita
    val secondary = 14.sp
    val label = 13.sp
    val caption = 12.sp
}

/** Cifras grandes (IBM Plex Mono 600). */
object Num {
    val S = 17.sp
    val M = 22.sp
    val L = 28.sp
    val XL = 48.sp
    val far = 64.sp  // solo en la pantalla completa (sesión de fuerza, grabar): se lee a un metro
}

/** Objetivos de toque. */
object Target {
    val min = 48.dp
    val button = 50.dp
    val row = 56.dp
    val large = 56.dp  // barra de acción de la pantalla completa (− / +: 64 × 56)
}

val Figtree = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal), Font(R.font.figtree_medium, FontWeight.Medium),
    Font(R.font.figtree_semi_bold, FontWeight.SemiBold), Font(R.font.figtree_bold, FontWeight.Bold),
    Font(R.font.figtree_extra_bold, FontWeight.ExtraBold),
)

val Mono = FontFamily(
    Font(R.font.plex_mono_regular, FontWeight.Normal), Font(R.font.plex_mono_medium, FontWeight.Medium),
    Font(R.font.plex_mono_semi_bold, FontWeight.SemiBold),
)

// Guion al partir palabras largas («Calenta-miento»): con letra grande, una palabra no siempre cabe en su línea.
// Sin el espaciado entre letras de Material (hasta 0,5): iOS y la web no lo llevan, y aquí la misma frase ocupaba más
private fun TextStyle.pulso(weight: FontWeight? = fontWeight) = copy(fontFamily = Figtree, fontWeight = weight, letterSpacing = 0.sp, hyphens = Hyphens.Auto)
private val typography = Typography().run {
    copy(
        displayLarge = displayLarge.pulso(), displayMedium = displayMedium.pulso(), displaySmall = displaySmall.pulso(),
        headlineLarge = headlineLarge.pulso(), headlineMedium = headlineMedium.pulso(), headlineSmall = headlineSmall.pulso(FontWeight.ExtraBold).copy(fontSize = Type.cardTitle, lineHeight = 28.sp),  // el título de los diálogos
       
        titleLarge = titleLarge.pulso(), titleMedium = titleMedium.pulso(), titleSmall = titleSmall.pulso(),
        bodyLarge = bodyLarge.pulso(), bodyMedium = bodyMedium.pulso(), bodySmall = bodySmall.pulso(),
        labelLarge = labelLarge.pulso(FontWeight.Bold), labelMedium = labelMedium.pulso(), labelSmall = labelSmall.pulso(),
    )
}

@Composable
fun BrivelTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val c = if (dark) DarkColors else LightColors
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        background = c.bg, onBackground = c.text, surface = c.surface, onSurface = c.text,
        surfaceVariant = c.chip, onSurfaceVariant = c.muted, surfaceContainer = c.surface, surfaceContainerLow = c.surface,
        surfaceContainerHigh = c.surface, surfaceContainerHighest = c.chip, surfaceContainerLowest = c.bg,
        primary = c.ok, onPrimary = c.onOk, primaryContainer = c.okSoft, onPrimaryContainer = c.text,
        secondary = c.ok, onSecondary = c.onOk, secondaryContainer = c.chip, onSecondaryContainer = c.text,
        tertiary = c.caution, error = c.danger, outline = c.muted, outlineVariant = c.chip,
        // El aviso (Notice.kt): fondo text, texto bg y «Deshacer» en inverseOk, el ok del otro modo (UX T2)
        inverseSurface = c.text, inverseOnSurface = c.bg, inversePrimary = (if (dark) LightColors else DarkColors).ok,
    )
    CompositionLocalProvider(LocalColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = typography) {
            // El interlineado del texto normal, según su tamaño: con los 24 fijos de Material, los textos de 12 quedaban sueltos. Aquí
            // y no en la tipografía: el campo de texto anima entre dos estilos y no sabe pasar de em a sp
            CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(lineHeight = 1.35.em), content = content)
        }
    }
}
