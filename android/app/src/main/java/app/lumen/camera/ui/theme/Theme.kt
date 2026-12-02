package app.lumen.camera.ui.theme

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lumen.camera.R

/**
 * Lumen design system. Camera-black canvas, white type, one warm accent; grouped surfaces in
 * settings; spring motion everywhere; light haptics on every discrete change.
 */
object LumenColors {
    val Background = Color(0xFF000000)
    /** Grouped list cell (settings, sheets). */
    val Surface = Color(0xFF1C1C1E)
    val SurfaceHigh = Color(0xFF2C2C2E)
    val SurfacePressed = Color(0xFF3A3A3C)
    val Separator = Color(0xFF38383A)
    val Chip = Color(0x66000000)
    val Text = Color(0xFFFFFFFF)
    val TextDim = Color(0xFF98989F)
    val TextFaint = Color(0xFF636366)
    val Accent = Color(0xFFFFC83D)
    val Record = Color(0xFFFF3B30)
    val Good = Color(0xFF30D158)
    val Destructive = Color(0xFFFF453A)
}

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)
val InterDisplay = FontFamily(
    Font(R.font.inter_display_semibold, FontWeight.SemiBold),
    Font(R.font.inter_display_bold, FontWeight.Bold),
)

/** Type scale (sizes/leading like a native mobile system scale, tracking tuned for Inter). */
object LumenType {
    val LargeTitle = TextStyle(fontFamily = InterDisplay, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 39.sp, letterSpacing = (-0.4).sp)
    val Title = TextStyle(fontFamily = InterDisplay, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 25.sp, letterSpacing = (-0.2).sp)
    val Headline = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = (-0.3).sp)
    val Body = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = (-0.3).sp)
    val Callout = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 21.sp, letterSpacing = (-0.25).sp)
    val Subhead = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.2).sp)
    val Footnote = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = (-0.05).sp)
    val Caption = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp)
    /** Camera labels (modes, zoom, chips): compact, slightly tracked, all caps where used. */
    val Control = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 0.6.sp)
    val ControlSmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.4.sp)
    val Mono = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 18.sp,
        fontFeatureSettings = "tnum")
}

/** Motion tokens: critically-damped-ish springs feel physical and never overshoot much. */
object Motion {
    fun <T> standard(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.86f, stiffness = 420f)
    fun <T> snappy(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.9f, stiffness = 900f)
    fun <T> bouncy(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.62f, stiffness = 520f)
    fun <T> gentle(): FiniteAnimationSpec<T> = spring(dampingRatio = 1f, stiffness = Spring.StiffnessLow)
    fun <T> fade(ms: Int = 180): FiniteAnimationSpec<T> = tween(ms)
    val offsetSpring = spring(dampingRatio = 0.86f, stiffness = 420f, visibilityThreshold = IntOffset(1, 1))
    val PressScale = 0.92f
    val CornerSmall = 8.dp
    val CornerCell = 12.dp
    val CornerSheet = 22.dp
}

/** Haptic vocabulary, gated by the user's setting. */
class Haptics(private val view: View, private val enabled: () -> Boolean) {
    private fun play(c: Int) { if (enabled()) view.performHapticFeedback(c) }
    /** Dial detents, mode changes, zoom stops. */
    fun tick() = play(if (android.os.Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK)
    /** Buttons and toggles. */
    fun tap() = play(HapticFeedbackConstants.KEYBOARD_TAP)
    /** Shutter, record start/stop, AE/AF lock. */
    fun confirm() = play(if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS)
    fun heavy() = play(HapticFeedbackConstants.LONG_PRESS)
    fun reject() = play(if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
}

val LocalHaptics = staticCompositionLocalOf<Haptics> { error("Haptics not provided") }

@Composable
fun LumenTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = LumenColors.Accent,
            onPrimary = Color.Black,
            background = LumenColors.Background,
            surface = LumenColors.Surface,
            onSurface = LumenColors.Text,
            surfaceVariant = LumenColors.SurfaceHigh,
            surfaceContainer = LumenColors.Surface,
            surfaceContainerHigh = LumenColors.SurfaceHigh,
        ),
        typography = Typography(
            bodyLarge = LumenType.Body, bodyMedium = LumenType.Subhead, bodySmall = LumenType.Footnote,
            titleLarge = LumenType.Title, titleMedium = LumenType.Headline, titleSmall = LumenType.Subhead,
            labelLarge = LumenType.Headline, labelMedium = LumenType.Caption, labelSmall = LumenType.ControlSmall,
            headlineLarge = LumenType.LargeTitle, headlineMedium = LumenType.Title, headlineSmall = LumenType.Headline,
        ),
        content = content,
    )
}
