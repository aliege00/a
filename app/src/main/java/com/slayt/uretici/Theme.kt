package com.slayt.uretici

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val SlaytBlue = Color(0xFF2F7DF6)
val SlaytNavy = Color(0xFF0E2A52)
val SlaytBlack = Color(0xFF000000)
val SlaytWhite = Color(0xFFFFFFFF)
val SlaytError = Color(0xFFFF6B6B)

/** Tüm pill butonlar ve etiketler için ortak köşe şekli. */
val PillShape = RoundedCornerShape(50)

private val SlaytColors = darkColorScheme(
    primary = SlaytBlue,
    onPrimary = SlaytWhite,
    background = SlaytBlack,
    onBackground = SlaytWhite,
    surface = SlaytNavy,
    onSurface = SlaytWhite,
)

private val SlaytShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun SlaytTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SlaytColors,
        shapes = SlaytShapes,
        content = content,
    )
}
