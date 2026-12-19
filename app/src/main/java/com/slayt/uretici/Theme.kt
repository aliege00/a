package com.slayt.uretici

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Tüm pill butonlar ve etiketler için ortak köşe şekli. */
val PillShape = RoundedCornerShape(50)

private val SlaytShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
)

/** Temaya bağlı yumuşak renkler: ışıma, kart yüzeyi ve vurgu geçişi. */
data class SlaytAmbient(
    val light: Boolean,
    val glowA: Color,
    val glowB: Color,
    val cardTop: Color,
    val cardBottom: Color,
    val accentGradient: List<Color>,
)

val LocalAmbient = staticCompositionLocalOf {
    SlaytAmbient(
        light = false,
        glowA = Color(0x332F7DF6),
        glowB = Color(0x2222D3EE),
        cardTop = Color(0xFF12294D),
        cardBottom = Color(0xFF0B1B33),
        accentGradient = listOf(Color(0xFF2F7DF6), Color(0xFF22D3EE)),
    )
}

private fun shiftHue(color: Color, degrees: Float): Color {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(
        AndroidColor.rgb((color.red * 255f).toInt(), (color.green * 255f).toInt(), (color.blue * 255f).toInt()),
        hsv,
    )
    hsv[0] = (hsv[0] + degrees + 360f) % 360f
    return Color(AndroidColor.HSVToColor(hsv))
}

private fun Typography.withFamily(family: FontFamily): Typography = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

@Composable
fun SlaytTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val theme = themeFor(settings)
    val light = theme.background.luminance() > 0.5f
    val font = remember(settings.fontMode, settings.customFontPath) {
        SlaytFont.configure(settings.fontMode, settings.customFontPath)
    }
    val onBackground = contrastOn(theme.background)
    val onSurface = contrastOn(theme.surface)
    val onPrimary = contrastOn(theme.primary)
    val secondary = shiftHue(theme.primary, if (light) -32f else 36f)
    val onSecondary = contrastOn(secondary)
    val surfaceVariant = lerp(theme.surface, theme.background, 0.32f)
    val onSurfaceVariant = contrastOn(surfaceVariant).copy(alpha = 0.78f)
    val primaryContainer = lerp(theme.primary, theme.surface, 0.72f)
    val onPrimaryContainer = contrastOn(primaryContainer)
    val outline = onBackground.copy(alpha = 0.24f)
    val scheme = if (light) {
        lightColorScheme(
            primary = theme.primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            background = theme.background,
            onBackground = onBackground,
            surface = theme.surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            outline = outline,
            error = theme.error,
            onError = Color.White,
        )
    } else {
        darkColorScheme(
            primary = theme.primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            background = theme.background,
            onBackground = onBackground,
            surface = theme.surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            outline = outline,
            error = theme.error,
            onError = Color.White,
        )
    }
    val ambient = SlaytAmbient(
        light = light,
        glowA = theme.primary.copy(alpha = if (light) 0.20f else 0.30f),
        glowB = secondary.copy(alpha = if (light) 0.14f else 0.20f),
        cardTop = lerp(theme.surface, onSurface, 0.06f),
        cardBottom = lerp(theme.surface, theme.background, if (light) 0.12f else 0.22f),
        accentGradient = listOf(theme.primary, lerp(theme.primary, secondary, 0.85f)),
    )
    val base = remember(font) { Typography().withFamily(font.family) }
    val typography = remember(base) {
        base.copy(
            headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, lineHeight = 42.sp),
            headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, lineHeight = 34.sp),
            headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
            titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp, lineHeight = 28.sp),
            titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold, lineHeight = 24.sp),
            bodyLarge = base.bodyLarge.copy(fontSize = 15.sp, lineHeight = 23.sp),
            bodyMedium = base.bodyMedium.copy(lineHeight = 21.sp),
            labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
        )
    }
    MaterialTheme(
        colorScheme = scheme,
        shapes = SlaytShapes,
        typography = typography,
    ) {
        CompositionLocalProvider(
            LocalTextStyle provides typography.bodyLarge,
            LocalAmbient provides ambient,
            content = content,
        )
    }
}
