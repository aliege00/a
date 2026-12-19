package com.slayt.uretici

import android.graphics.Typeface
import android.os.Build
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import java.io.File

/** Çözülmüş yazı tipi: Compose ailesi, tuval yazı tipi ve PPTX adı. */
class ResolvedFont(
    val family: FontFamily,
    private val typefaceFor: (Boolean) -> Typeface,
    val pptxName: String,
) {
    fun typeface(bold: Boolean): Typeface = typefaceFor(bold)
}

/**
 * Uygulama yazı tipi. Üç mod vardır:
 * - SAMSUNG: SamsungOne / One UI Sans (cihazda varsa), yoksa gömülü Inter.
 * - DEVICE: cihazın varsayılan yazı tipi.
 * - CUSTOM: kullanıcının yüklediği TTF/OTF dosyası.
 */
object SlaytFont {

    /** Tuval çizimi ve PPTX için geçerli yazı tipi; tema kurulurken güncellenir. */
    @Volatile
    var current: ResolvedFont = resolve(FontMode.SAMSUNG, null)
        private set

    fun configure(mode: FontMode, customPath: String?): ResolvedFont {
        val resolved = resolve(mode, customPath)
        current = resolved
        return resolved
    }

    fun resolve(mode: FontMode, customPath: String?): ResolvedFont = when (mode) {
        FontMode.DEVICE -> deviceFont()
        FontMode.CUSTOM -> customFont(customPath) ?: resolve(FontMode.SAMSUNG, null)
        FontMode.SAMSUNG -> samsungFont()
    }

    private fun deviceFont(): ResolvedFont = ResolvedFont(
        family = FontFamily.Default,
        typefaceFor = { bold ->
            Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
        },
        pptxName = "Arial",
    )

    private fun customFont(path: String?): ResolvedFont? {
        val file = path?.let(::File) ?: return null
        if (!file.exists()) return null
        val base = runCatching { Typeface.createFromFile(file) }.getOrNull() ?: return null
        val name = file.nameWithoutExtension.ifEmpty { "CustomFont" }
        return ResolvedFont(
            family = FontFamily(base),
            typefaceFor = { bold ->
                runCatching { Typeface.create(base, if (bold) 700 else 400, false) }.getOrDefault(base)
            },
            pptxName = name,
        )
    }

    private fun samsungFont(): ResolvedFont {
        val name = detectSamsungFamily()
        if (name != null) {
            val base = runCatching { Typeface.create(name, Typeface.NORMAL) }.getOrNull()
            if (base != null) {
                return ResolvedFont(
                    family = FontFamily(base),
                    typefaceFor = { bold ->
                        runCatching { Typeface.create(base, if (bold) 700 else 400, false) }.getOrDefault(base)
                    },
                    pptxName = "SamsungOne",
                )
            }
        }
        return ResolvedFont(
            family = FontFamily(
                Font(R.font.inter_regular, FontWeight.Normal),
                Font(R.font.inter_medium, FontWeight.Medium),
                Font(R.font.inter_semibold, FontWeight.SemiBold),
                Font(R.font.inter_bold, FontWeight.Bold),
            ),
            typefaceFor = { bold ->
                Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
            },
            pptxName = "Inter",
        )
    }

    private fun detectSamsungFamily(): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val candidates = listOf("samsungone", "samsungoneui", "One UI Sans APP VF", "OneUISans", "One UI Sans")
        for (candidate in candidates) {
            val tf = runCatching { Typeface.create(candidate, Typeface.NORMAL) }.getOrNull() ?: continue
            val actual = runCatching { tf.systemFontFamilyName }.getOrNull() ?: continue
            val lower = actual.lowercase()
            if (lower.contains("samsung") || lower.contains("oneui") || lower.contains("one ui")) return actual
        }
        return null
    }
}
