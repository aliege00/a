package com.slayt.uretici

import org.json.JSONObject

/** Tasarım ajanının (A3) bir slayt için kararı. Yalnızca düzen, vurgu ve tema çeşidi alanlarına dokunur. */
data class DesignChoice(
    val layout: SlideLayout? = null,
    val emphasis: Emphasis = Emphasis.NONE,
    val variant: ThemeVariant = ThemeVariant.DEFAULT,
)

/**
 * Tasarım ajanı: kural tabanlı öneriyi üretir ve modelin onayladığı/değiştirdiği kararı uygular.
 * Metne dokunamaz; bilinmeyen değerler mevcut alanı korur.
 */
/** Tasarım model çağrısının geçerli sonucu. */
data class DesignPass(val choices: List<DesignChoice>)

object DesignAgent {
    /** Kural tabanlı öneri: içerik yapısına göre düzen, vurgu ve tema çeşidi. */
    fun rule(slide: Slide, index: Int, total: Int): DesignChoice {
        val bullets = slide.bullets
        val layout = when {
            index == 0 && bullets.size <= 3 -> SlideLayout.BASLIK
            index == total - 1 && total >= 3 -> SlideLayout.OZET
            bullets.size >= 4 && bullets.all { it.length <= 44 } -> SlideLayout.IKI_SUTUN
            else -> SlideLayout.MADDE_LISTESI
        }
        val emphasis = when {
            layout == SlideLayout.BASLIK -> Emphasis.TITLE
            layout == SlideLayout.OZET && slide.highlight.isNotBlank() -> Emphasis.HIGHLIGHT
            else -> Emphasis.NONE
        }
        val variant = when (layout) {
            SlideLayout.BASLIK, SlideLayout.OZET -> ThemeVariant.ACCENT
            else -> ThemeVariant.DEFAULT
        }
        return DesignChoice(layout, emphasis, variant)
    }

    /** Kararı slayta uygular; yalnızca sahip olunan alanlar değişir. */
    fun apply(slide: Slide, choice: DesignChoice): Slide = slide.copy(
        layout = choice.layout ?: slide.layout,
        emphasis = choice.emphasis,
        variant = choice.variant,
    )

    fun applyRule(slide: Slide, index: Int, total: Int): Slide = apply(slide, rule(slide, index, total))

    /** Tasarım ajanına tek slayt için istek metni; slaytın sunumdaki sırası korunur. */
    fun userPromptOne(topic: String, slide: Slide, index: Int, total: Int): String {
        val r = rule(slide, index, total)
        val sb = StringBuilder()
        sb.append("Presentation topic: ").append(SlidePipeline.truncate(topic, 120)).append("\n")
        sb.append("Slide ").append(index + 1).append(" of ").append(total).append(":\n")
        sb.append("title: ").append(SlidePipeline.truncate(slide.title, 80)).append("\n")
        sb.append("bullet count: ").append(slide.bullets.size).append("\n")
        sb.append("current layout: ").append(slide.layout.wire).append("\n")
        sb.append("rule suggestion: ").append(r.layout?.wire).append(" / ").append(r.emphasis.wire)
            .append(" / ").append(r.variant.wire).append("\n")
        sb.append("\nReturn JSON: {\"slides\":[{\"layout\":...,\"emphasis\":...,\"theme_variant\":...}]} ")
        sb.append("with exactly one item for this slide.")
        return sb.toString()
    }

    /** Tasarım ajanına tüm slaytlar için tek istek metni. */
    fun userPrompt(topic: String, slides: List<Slide>): String {
        val sb = StringBuilder()
        sb.append("Presentation topic: ").append(SlidePipeline.truncate(topic, 120)).append("\n")
        sb.append("Slides (index | title | bullet count | current layout | rule suggestion):\n")
        slides.forEachIndexed { i, s ->
            val r = rule(s, i, slides.size)
            sb.append(i + 1).append(" | ").append(SlidePipeline.truncate(s.title, 60))
                .append(" | ").append(s.bullets.size)
                .append(" | ").append(s.layout.wire)
                .append(" | ").append(r.layout?.wire).append(" / ").append(r.emphasis.wire)
                .append(" / ").append(r.variant.wire)
                .append("\n")
        }
        sb.append("\nReturn JSON: {\"slides\":[{\"layout\":...,\"emphasis\":...,\"theme_variant\":...}]} ")
        sb.append("in the same order and count as the slides.")
        return sb.toString()
    }

    /** Model çıktısını çözer; slayt sayısı eşleşmezse veya JSON bozuksa null döner. */
    fun parse(raw: String, count: Int): List<DesignChoice>? {
        return try {
            val json = SlidePipeline.extractJson(raw) ?: return null
            val arr = JSONObject(json).optJSONArray("slides") ?: return null
            val out = mutableListOf<DesignChoice>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val layout = SlideLayout.entries.firstOrNull { it.wire == o.optString("layout", "") }
                out.add(
                    DesignChoice(
                        layout = layout,
                        emphasis = Emphasis.fromWire(o.optString("emphasis", "")),
                        variant = ThemeVariant.fromWire(o.optString("theme_variant", "")),
                    )
                )
            }
            if (out.size != count) null else out
        } catch (_: Exception) {
            null
        }
    }
}
