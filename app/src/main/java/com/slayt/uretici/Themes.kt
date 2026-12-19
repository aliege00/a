package com.slayt.uretici

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** Arayüz teması: vurgu, arka plan ve kart yüzeyi renkleri. */
data class AppTheme(
    val id: String,
    val name: String,
    val primary: Color,
    val background: Color,
    val surface: Color,
    val error: Color = Color(0xFFFF6B6B),
)

val AppThemes: List<AppTheme> = listOf(
    AppTheme("default", "Varsayılan", Color(0xFF2F7DF6), Color(0xFF000000), Color(0xFF0E2A52)),
    AppTheme("ocean", "Okyanus", Color(0xFF22D3EE), Color(0xFF03151F), Color(0xFF0B2A3A)),
    AppTheme("forest", "Orman", Color(0xFF34D399), Color(0xFF04140C), Color(0xFF0E2E1E)),
    AppTheme("sunset", "Gün Batımı", Color(0xFFFB923C), Color(0xFF1A0B05), Color(0xFF3A1A0C)),
    AppTheme("violet", "Mor", Color(0xFFA78BFA), Color(0xFF0B0718), Color(0xFF231541)),
    AppTheme("rose", "Gül", Color(0xFFF472B6), Color(0xFF170610), Color(0xFF3A1228)),
    AppTheme(
        "light", "Açık", Color(0xFF1565C0), Color(0xFFF5F7FB), Color(0xFFFFFFFF),
        error = Color(0xFFD32F2F),
    ),
)

/** Özel tema seçiminde kullanılan renk seçenekleri. */
val AccentPalette: List<Long> = listOf(
    0xFF2F7DF6, 0xFF22D3EE, 0xFF34D399, 0xFF84CC16, 0xFFFACC15, 0xFFFB923C,
    0xFFF43F5E, 0xFFF472B6, 0xFFA78BFA, 0xFF8B5CF6, 0xFF14B8A6, 0xFF64748B,
)

val BackgroundPalette: List<Long> = listOf(
    0xFF000000, 0xFF03151F, 0xFF04140C, 0xFF1A0B05, 0xFF0B0718, 0xFF170610,
    0xFF101418, 0xFFF5F7FB, 0xFFFFFFFF, 0xFFFDF2E9,
)

val SurfacePalette: List<Long> = listOf(
    0xFF0E2A52, 0xFF0B2A3A, 0xFF0E2E1E, 0xFF3A1A0C, 0xFF231541, 0xFF3A1228,
    0xFF1E2630, 0xFFE3EAF5, 0xFFFFFFFF, 0xFFF3E5D8,
)

/** Verilen ayarlara göre geçerli temayı döndürür. */
fun themeFor(settings: AppSettings): AppTheme {
    if (settings.themeId == AppSettingsStore.CUSTOM_THEME_ID) {
        val bg = Color(settings.customBackground)
        val light = bg.luminance() > 0.5f
        return AppTheme(
            id = AppSettingsStore.CUSTOM_THEME_ID,
            name = "Özel",
            primary = Color(settings.customPrimary),
            background = bg,
            surface = Color(settings.customSurface),
            error = if (light) Color(0xFFC62828) else Color(0xFFFF6B6B),
        )
    }
    return AppThemes.firstOrNull { it.id == settings.themeId } ?: AppThemes.first()
}

/** Bir arka plan rengi üzerinde okunabilir yazı rengi seçer. */
fun contrastOn(background: Color): Color =
    if (background.luminance() > 0.5f) Color(0xFF0E2A52) else Color.White
