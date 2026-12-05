package sondy.fasite.bluebridge.designsystem

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.FontFamily as PlatformFontFamily
import android.graphics.fonts.SystemFonts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sondy.fasite.bluebridge.R
import sondy.fasite.bluebridge.data.prefs.ThemeMode

@Immutable
data class SondyColors(
    val isDark: Boolean,
    val paper: Color,
    val paper2: Color,
    val paper3: Color,
    val surface: Color,
    val surface2: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val ink4: Color,
    val line: Color,
    val line2: Color,
    val line3: Color,
    val accent: Color,
    val accent2: Color,
    val accent3: Color,
    val accentSoft: Color,
    val accentInk: Color,
    val ochre: Color,
    val ochreSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val ok: Color,
    val okSoft: Color,
    val warn: Color,
    val warnSoft: Color,
    val info: Color,
    val infoSoft: Color,
    val panelBg: Color,
    val panelBg2: Color,
    val panelInk: Color,
    val panelInk2: Color,
    val panelLine: Color,
    val panelAccent: Color,
    val track: Color,
    val scrim: Color,
)

val LightSondyColors = SondyColors(
    isDark = false,
    paper = Color(0xFFF4F0E7),
    paper2 = Color(0xFFEDE7DA),
    paper3 = Color(0xFFE6DFD0),
    surface = Color(0xFFFAF7F0),
    surface2 = Color(0xFFFFFDF7),
    ink = Color(0xFF211D18),
    ink2 = Color(0xFF544C40),
    ink3 = Color(0xFF8A8172),
    ink4 = Color(0xFFB0A695),
    line = Color(0x1A211D18),
    line2 = Color(0x38211D18),
    line3 = Color(0x61211D18),
    accent = Color(0xFF3C5A4B),
    accent2 = Color(0xFF2B4338),
    accent3 = Color(0xFF567565),
    accentSoft = Color(0xFFE4EAE1),
    accentInk = Color(0xFFF3F1E7),
    ochre = Color(0xFFA9762F),
    ochreSoft = Color(0xFFF0E6D4),
    danger = Color(0xFFA4422F),
    dangerSoft = Color(0xFFF4E3DD),
    ok = Color(0xFF3F6B4F),
    okSoft = Color(0xFFE3EBE1),
    warn = Color(0xFF8F6629),
    warnSoft = Color(0xFFF2E8D6),
    info = Color(0xFF48627A),
    infoSoft = Color(0xFFE4E9ED),
    panelBg = Color(0xFF23201A),
    panelBg2 = Color(0xFF2C2821),
    panelInk = Color(0xFFF2EDE2),
    panelInk2 = Color(0xFFBDB3A2),
    panelLine = Color(0x29F2EDE2),
    panelAccent = Color(0xFFA7C4B0),
    track = Color(0x21211D18),
    scrim = Color(0x6B1E1A14),
)

val DarkSondyColors = SondyColors(
    isDark = true,
    paper = Color(0xFF17140F),
    paper2 = Color(0xFF120F0B),
    paper3 = Color(0xFF0E0C08),
    surface = Color(0xFF211C15),
    surface2 = Color(0xFF282218),
    ink = Color(0xFFEDE6D8),
    ink2 = Color(0xFFB8AD9B),
    ink3 = Color(0xFF877D6D),
    ink4 = Color(0xFF60584C),
    line = Color(0x1CEDE6D8),
    line2 = Color(0x3DEDE6D8),
    line3 = Color(0x66EDE6D8),
    accent = Color(0xFFA7C4B0),
    accent2 = Color(0xFFC4DCCB),
    accent3 = Color(0xFF86A593),
    accentSoft = Color(0x24A7C4B0),
    accentInk = Color(0xFF17140F),
    ochre = Color(0xFFD6A75F),
    ochreSoft = Color(0x24D6A75F),
    danger = Color(0xFFE17C63),
    dangerSoft = Color(0x21E17C63),
    ok = Color(0xFF8FBF9E),
    okSoft = Color(0x218FBF9E),
    warn = Color(0xFFD6A75F),
    warnSoft = Color(0x21D6A75F),
    info = Color(0xFF9AB4C8),
    infoSoft = Color(0x219AB4C8),
    panelBg = Color(0xFFEDE6D8),
    panelBg2 = Color(0xFFF6F1E7),
    panelInk = Color(0xFF1B1712),
    panelInk2 = Color(0xFF5C5446),
    panelLine = Color(0x291B1712),
    panelAccent = Color(0xFF33513F),
    track = Color(0x29EDE6D8),
    scrim = Color(0x9E040302),
)

@Immutable
data class SondyTypography(
    val serifFamily: FontFamily,
    val sansFamily: FontFamily,
    val monoFamily: FontFamily,
    val display: TextStyle,
    val pageTitle: TextStyle,
    val title: TextStyle,
    val head: TextStyle,
    val body: TextStyle,
    val sub: TextStyle,
    val caption: TextStyle,
    val label: TextStyle,
    val mono: TextStyle,
)

private fun buildCompositeFontFamily(
    context: Context,
    latinFontRes: Int,
    fallbackSystem: String,
    defaultFallback: FontFamily,
): FontFamily = runCatching {
    val latinFont = android.graphics.fonts.Font.Builder(context.resources, latinFontRes).build()
    val latinFamily = PlatformFontFamily.Builder(latinFont).build()
    val builder = Typeface.CustomFallbackBuilder(latinFamily)
        .setSystemFallback(fallbackSystem)
    FontFamily(builder.build())
}.getOrElse {
    runCatching { FontFamily(Font(latinFontRes)) }.getOrDefault(defaultFallback)
}

fun createSondyTypography(context: Context): SondyTypography {
    val serif = buildCompositeFontFamily(context, R.font.newsreader_regular, "serif", FontFamily.Serif)
    val sans = buildCompositeFontFamily(context, R.font.instrument_sans_regular, "sans-serif", FontFamily.SansSerif)
    val mono = runCatching {
        FontFamily(
            Font(R.font.ibm_plex_mono_regular, FontWeight.Normal),
            Font(R.font.ibm_plex_mono_medium, FontWeight.Medium),
        )
    }.getOrDefault(FontFamily.Monospace)

    return SondyTypography(
        serifFamily = serif,
        sansFamily = sans,
        monoFamily = mono,
        display = TextStyle(
            fontFamily = serif,
            fontSize = 36.sp,
            lineHeight = 42.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = (-0.3).sp,
        ),
        pageTitle = TextStyle(
            fontFamily = serif,
            fontSize = 30.sp,
            lineHeight = 36.sp,
            fontWeight = FontWeight.Medium,
        ),
        title = TextStyle(
            fontFamily = serif,
            fontSize = 24.sp,
            lineHeight = 31.sp,
            fontWeight = FontWeight.Medium,
        ),
        head = TextStyle(
            fontFamily = sans,
            fontSize = 17.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.SemiBold,
        ),
        body = TextStyle(
            fontFamily = sans,
            fontSize = 15.sp,
            lineHeight = 25.sp,
            fontWeight = FontWeight.Normal,
        ),
        sub = TextStyle(
            fontFamily = sans,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Normal,
        ),
        caption = TextStyle(
            fontFamily = sans,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.Normal,
        ),
        label = TextStyle(
            fontFamily = mono,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 1.1.sp,
        ),
        mono = TextStyle(
            fontFamily = mono,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Normal,
            fontFeatureSettings = "tnum",
        ),
    )
}

object SondyDimens {
    val PagePad = 22.dp
    val RadiusCover = 3.dp
    val RadiusSm = 10.dp
    val RadiusMd = 16.dp
    val RadiusLg = 22.dp
    val RadiusXl = 30.dp
    val DockHeight = 62.dp
    val FabSize = 60.dp
    val MiniPlayerHeight = 60.dp
    val MinTouch = 48.dp
}

val LocalSondyColors = staticCompositionLocalOf { LightSondyColors }
val LocalSondyTypography = staticCompositionLocalOf<SondyTypography> {
    error("SondyTypography not provided")
}

object SondyTheme {
    val colors: SondyColors
        @Composable get() = LocalSondyColors.current

    val typography: SondyTypography
        @Composable get() = LocalSondyTypography.current
}

@Composable
fun SondyAppTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colors = if (dark) DarkSondyColors else LightSondyColors
    val context = LocalContext.current
    val sondyType = remember(context) { createSondyTypography(context) }

    val materialScheme = if (dark) {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = colors.accentInk,
            secondary = colors.ochre,
            background = colors.paper,
            onBackground = colors.ink,
            surface = colors.surface,
            onSurface = colors.ink,
            surfaceVariant = colors.paper2,
            onSurfaceVariant = colors.ink2,
            outline = colors.line2,
            error = colors.danger,
            onError = Color(0xFFFFF8F4),
        )
    } else {
        lightColorScheme(
            primary = colors.accent,
            onPrimary = colors.accentInk,
            secondary = colors.ochre,
            background = colors.paper,
            onBackground = colors.ink,
            surface = colors.surface,
            onSurface = colors.ink,
            surfaceVariant = colors.paper2,
            onSurfaceVariant = colors.ink2,
            outline = colors.line2,
            error = colors.danger,
            onError = Color(0xFFFFF8F4),
        )
    }

    val materialTypography = Typography(
        displayLarge = sondyType.display,
        headlineLarge = sondyType.pageTitle,
        headlineMedium = sondyType.title,
        titleMedium = sondyType.head,
        bodyLarge = sondyType.body,
        bodyMedium = sondyType.sub,
        bodySmall = sondyType.caption,
        labelSmall = sondyType.label,
    )

    CompositionLocalProvider(
        LocalSondyColors provides colors,
        LocalSondyTypography provides sondyType,
    ) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = materialTypography,
            content = content,
        )
    }
}
