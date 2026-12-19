package com.slayt.uretici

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/** Tüm pill butonlar ve etiketler için ortak köşe şekli. */
val PillShape = RoundedCornerShape(50)

private val SlaytShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
)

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
    val scheme = if (light) {
        lightColorScheme(
            primary = theme.primary,
            onPrimary = onPrimary,
            background = theme.background,
            onBackground = onBackground,
            surface = theme.surface,
            onSurface = onSurface,
            error = theme.error,
            onError = Color.White,
        )
    } else {
        darkColorScheme(
            primary = theme.primary,
            onPrimary = onPrimary,
            background = theme.background,
            onBackground = onBackground,
            surface = theme.surface,
            onSurface = onSurface,
            error = theme.error,
            onError = Color.White,
        )
    }
    val typography = remember(font) { Typography().withFamily(font.family) }
    MaterialTheme(
        colorScheme = scheme,
        shapes = SlaytShapes,
        typography = typography,
    ) {
        CompositionLocalProvider(
            LocalTextStyle provides typography.bodyLarge,
            content = content,
        )
    }
}
