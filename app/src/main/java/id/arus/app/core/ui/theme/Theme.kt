package id.arus.app.core.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import id.arus.app.R

/** ARUS colours, as in the web (arus_ui_new: src/config/brands.ts and index.css). */
object ArusColors {
    val Primary = Color(0xFF099994)
    val Secondary = Color(0xFF62D6BA)
    val Danger = Color(0xFFFF5757)
    val TextPrimary = Color(0xFF111827)
    val TextMuted = Color(0xFF636D72)
    val Background = Color(0xFFFFFFFF)

    /** Background of the launcher icon. */
    val DarkGreen = Color(0xFF184C4A)

    /** "ARUS" in "Selamat Datang di ARUS" on the login card. */
    val BrandGreen = Color(0xFF34CC67)

    /** Main button (web: .btn-gradient). */
    val Button = Color(0xFF62D6BA)

    /** Login card over the background photo (web: rgba(0,0,0,0.55)). */
    val LoginCard = Color(0x8C000000)

    /** Error text on the dark login card (web: .login-form-dark error). */
    val ErrorOnDark = Color(0xFFFF7875)

    /** Shown behind the login photo while it loads (web: #0a3d62). */
    val LoginFallback = Color(0xFF0A3D62)
}

/** The web's font (Poppins 400/500/600/700), bundled in res/font. Licence: assets/licenses/poppins_OFL.txt. */
val Poppins = FontFamily(
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_semibold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold),
)

private val ArusTypography = Typography().let { base ->
    fun TextStyle.poppins() = copy(fontFamily = Poppins)
    base.copy(
        displayLarge = base.displayLarge.poppins(),
        displayMedium = base.displayMedium.poppins(),
        displaySmall = base.displaySmall.poppins(),
        headlineLarge = base.headlineLarge.poppins(),
        headlineMedium = base.headlineMedium.poppins(),
        headlineSmall = base.headlineSmall.poppins(),
        titleLarge = base.titleLarge.poppins(),
        titleMedium = base.titleMedium.poppins(),
        titleSmall = base.titleSmall.poppins(),
        bodyLarge = base.bodyLarge.poppins(),
        bodyMedium = base.bodyMedium.poppins(),
        bodySmall = base.bodySmall.poppins(),
        labelLarge = base.labelLarge.poppins(),
        labelMedium = base.labelMedium.poppins(),
        labelSmall = base.labelSmall.poppins(),
    )
}

private val ArusColorScheme = lightColorScheme(
    primary = ArusColors.Primary,
    onPrimary = Color.White,
    secondary = ArusColors.Secondary,
    onSecondary = Color.White,
    error = ArusColors.Danger,
    onError = Color.White,
    background = ArusColors.Background,
    onBackground = ArusColors.TextPrimary,
    surface = ArusColors.Background,
    onSurface = ArusColors.TextPrimary,
    onSurfaceVariant = ArusColors.TextMuted,
)

@Composable
fun ArusTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ArusColorScheme, typography = ArusTypography, content = content)
}
