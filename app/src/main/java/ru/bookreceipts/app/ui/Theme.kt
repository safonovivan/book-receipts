package ru.bookreceipts.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.view.View
import android.view.Window
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

enum class AppThemeMode(val storageValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark")
}

object ThemePrefs {
    private const val FILE = "ui"
    private const val KEY = "theme_mode"

    fun read(context: Context): AppThemeMode =
        decode(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null))

    fun write(context: Context, mode: AppThemeMode) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, mode.storageValue)
            .apply()
    }

    fun decode(value: String?): AppThemeMode = when (value) {
        AppThemeMode.LIGHT.storageValue -> AppThemeMode.LIGHT
        AppThemeMode.DARK.storageValue -> AppThemeMode.DARK
        else -> AppThemeMode.SYSTEM
    }
}

fun resolveDark(mode: AppThemeMode, systemDark: Boolean): Boolean = when (mode) {
    AppThemeMode.SYSTEM -> systemDark
    AppThemeMode.LIGHT -> false
    AppThemeMode.DARK -> true
}

private fun Context.systemDark(): Boolean =
    (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES

private val Cream = Color(0xFFFBF7EF)
private val Paper = Color(0xFFFFFDF8)
private val Ink = Color(0xFF2B2520)
private val Muted = Color(0xFF8C7D6D)
private val Terracotta = Color(0xFFB4553B)
private val TerracottaDark = Color(0xFF8C3E2A)
private val Sand = Color(0xFFF1E6D6)
private val Line = Color(0xFFE8DCCB)

val QrPaper = Color(0xFFFFFFFF)
val QrInk = Color(0xFF000000)

private val BookLightColors = lightColorScheme(
    primary = Terracotta,
    onPrimary = Color(0xFFFFF6EE),
    primaryContainer = Sand,
    onPrimaryContainer = TerracottaDark,
    inversePrimary = Color(0xFFE2A184),
    secondary = Color(0xFF6F7B58),
    onSecondary = Color(0xFFFFF6EE),
    secondaryContainer = Color(0xFFE9E4D4),
    onSecondaryContainer = Color(0xFF3E4630),
    tertiary = Color(0xFF8C6A4A),
    onTertiary = Color(0xFFFFF6EE),
    tertiaryContainer = Color(0xFFF0E0CE),
    onTertiaryContainer = Color(0xFF3F2A18),
    background = Cream,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Sand,
    onSurfaceVariant = Muted,
    surfaceTint = Terracotta,
    inverseSurface = Ink,
    inverseOnSurface = Cream,
    error = Color(0xFF9B3A2E),
    onError = Color(0xFFFFF6EE),
    errorContainer = Color(0xFFF7DAD3),
    onErrorContainer = Color(0xFF5A1A12),
    outline = Line,
    outlineVariant = Color(0xFFF0E7DA),
    scrim = Color(0xFF000000),
    surfaceBright = Paper,
    surfaceDim = Color(0xFFEDE4D8),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Paper,
    surfaceContainer = Color(0xFFFAF4EA),
    surfaceContainerHigh = Color(0xFFF4EBDE),
    surfaceContainerHighest = Color(0xFFEEE2D2)
)

internal val BookDarkColors = darkColorScheme(
    primary = Color(0xFFE2A184),
    onPrimary = Color(0xFF3B1A10),
    primaryContainer = Color(0xFF4B2A1F),
    onPrimaryContainer = Color(0xFFF6CDBB),
    inversePrimary = Terracotta,
    secondary = Color(0xFFB9C39B),
    onSecondary = Color(0xFF2A301C),
    secondaryContainer = Color(0xFF3C4630),
    onSecondaryContainer = Color(0xFFD8E3BC),
    tertiary = Color(0xFFD7B48F),
    onTertiary = Color(0xFF3A2413),
    tertiaryContainer = Color(0xFF4A3521),
    onTertiaryContainer = Color(0xFFF3DCC4),
    background = Color(0xFF201B17),
    onBackground = Color(0xFFF2E9DC),
    surface = Color(0xFF2A241F),
    onSurface = Color(0xFFF2E9DC),
    surfaceVariant = Color(0xFF332C26),
    onSurfaceVariant = Color(0xFFC6B6A4),
    surfaceTint = Color(0xFFE2A184),
    inverseSurface = Color(0xFFF2E9DC),
    inverseOnSurface = Color(0xFF241F1A),
    error = Color(0xFFF2A79A),
    onError = Color(0xFF3C0F09),
    errorContainer = Color(0xFF5A2018),
    onErrorContainer = Color(0xFFFFD9D1),
    outline = Color(0xFF5C4F44),
    outlineVariant = Color(0xFF3E352D),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF3A322B),
    surfaceDim = Color(0xFF17130F),
    surfaceContainerLowest = Color(0xFF17130F),
    surfaceContainerLow = Color(0xFF1F1A16),
    surfaceContainer = Color(0xFF25201B),
    surfaceContainerHigh = Color(0xFF2E2822),
    surfaceContainerHighest = Color(0xFF38312A)
)

private val BookTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 38.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 19.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 11.5.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp
    )
)

private val BookShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun BookTheme(
    mode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val dark = resolveDark(mode, isSystemInDarkTheme())
    val colors = if (dark) BookDarkColors else BookLightColors
    val view = LocalView.current

    SideEffect {
        val window = view.context.findActivity()?.window ?: return@SideEffect
        applySystemBars(window, view, dark, colors.background)
    }

    CompositionLocalProvider(LocalContentColor provides colors.onBackground) {
        MaterialTheme(
            colorScheme = colors,
            typography = BookTypography,
            shapes = BookShapes,
            content = content
        )
    }
}

@Suppress("DEPRECATION")
internal fun applySystemBars(window: Window, view: View, dark: Boolean, background: Color) {
    val argb = background.toArgb()
    window.statusBarColor = argb
    window.navigationBarColor = argb
    window.decorView.setBackgroundColor(argb)
    WindowCompat.getInsetsController(window, view).apply {
        isAppearanceLightStatusBars = !dark
        isAppearanceLightNavigationBars = !dark
    }
}

internal fun applyWindowTheme(activity: Activity, mode: AppThemeMode) {
    val dark = resolveDark(mode, activity.systemDark())
    val background = if (dark) BookDarkColors.background else BookLightColors.background
    applySystemBars(activity.window, activity.window.decorView, dark, background)
}

internal fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}
