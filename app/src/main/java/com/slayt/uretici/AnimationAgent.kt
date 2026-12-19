package com.slayt.uretici

import org.json.JSONObject

/** Animasyon ajanının (A5) bir slayt için kararı. Yalnızca geçiş ve öğe animasyonlarına dokunur. */
data class AnimationChoice(
    val transition: SlideTransition = SlideTransition.NONE,
    val animations: List<ElementAnimation> = emptyList(),
)

/** Animasyon model çağrısının geçerli sonucu. */
data class AnimationPass(val choices: List<AnimationChoice>)

/**
 * Animasyon ajanı (A5): kural tabanlı öneriyi üretir, modelin onayladığı/değiştirdiği kararı uygular.
 * Metne, düzene ve renklere dokunamaz. Kurallar: tüm sunumda en çok 2 farklı geçiş,
 * başlık slaytında yalnızca solma, özet slaytında öğe animasyonu yok, slayt başına en çok 3000 ms.
 */
object AnimationAgent {
    const val MAX_SLIDE_MS = 3000
    const val MAX_DECK_TRANSITIONS = 2
    const val MAX_ANIMATIONS = 4
    const val MAX_DELAY_MS = 2200
    const val MAX_DURATION_MS = 1200

    /** Sayfadaki metin bloğunun hangi animasyon hedefine ait olduğunu bulur; altbilgi null döner. */
    fun targetOf(slide: FittedSlide, blockIndex: Int): AnimationTarget? {
        val n = slide.blocks.size
        if (n == 0) return null
        return when {
            blockIndex == 0 -> AnimationTarget.TITLE
            blockIndex == n - 1 -> null
            blockIndex == n - 2 -> AnimationTarget.HIGHLIGHT
            else -> AnimationTarget.BODY
        }
    }

    /** Kural tabanlı öneri: geçiş ve öğe animasyonları. */
    fun rule(slide: Slide, index: Int, total: Int): AnimationChoice {
        val isTitle = index == 0
        val isSummary = total >= 3 && index == total - 1
        // Tüm sunumda en çok iki farklı geçiş: başlık/özet solma, diğerleri itme.
        val transition = if (isTitle || isSummary) SlideTransition.FADE else SlideTransition.PUSH
        if (isTitle || isSummary) return AnimationChoice(transition, emptyList())
        val anims = buildList {
            add(ElementAnimation(AnimationTarget.TITLE, AnimationPreset.FADE_IN, 0, 300))
            if (slide.image != null) {
                add(ElementAnimation(AnimationTarget.IMAGE, AnimationPreset.SCALE_IN, 150, 400))
                add(ElementAnimation(AnimationTarget.BODY, AnimationPreset.SLIDE_IN_UP, 250, 400))
            } else {
                add(ElementAnimation(AnimationTarget.BODY, AnimationPreset.SLIDE_IN_UP, 150, 400))
                if (slide.highlight.isNotBlank()) {
                    add(ElementAnimation(AnimationTarget.HIGHLIGHT, AnimationPreset.FADE_IN, 350, 400))
                }
            }
        }
        return AnimationChoice(transition, limit(anims, slide))
    }

    /** Kararı slayta uygular; yalnızca animasyon alanları değişir. */
    fun apply(slide: Slide, choice: AnimationChoice, index: Int, total: Int): Slide {
        val isTitle = index == 0
        val isSummary = total >= 3 && index == total - 1
        var transition = choice.transition
        if (isTitle) transition = if (transition == SlideTransition.NONE) SlideTransition.FADE else transition
        if (isTitle && transition != SlideTransition.FADE) transition = SlideTransition.FADE
        val anims = if (isTitle || isSummary) emptyList() else limit(choice.animations, slide)
        return slide.copy(transition = transition, animations = anims)
    }

    /** Kural önerisini uygular. */
    fun applyRule(slide: Slide, index: Int, total: Int): Slide = apply(slide, rule(slide, index, total), index, total)

    /** Model kararlarını slaytlara uygular; tüm sunumda en çok 2 farklı geçişi zorlar. */
    fun normalizeDeck(slides: List<Slide>, choices: List<AnimationChoice>): List<Slide> {
        val used = mutableListOf<SlideTransition>()
        return slides.mapIndexed { i, slide ->
            var choice = choices.getOrElse(i) { rule(slide, i, slides.size) }
            val t = choice.transition
            if (t != SlideTransition.NONE && t !in used) {
                if (used.size < MAX_DECK_TRANSITIONS) {
                    used.add(t)
                } else {
                    choice = choice.copy(transition = SlideTransition.FADE)
                }
            }
            apply(slide, choice, i, slides.size)
        }
    }

    /** Modelin öğe animasyonlarını temizler: hedef ve süre sınırları. */
    private fun limit(animations: List<ElementAnimation>, slide: Slide): List<ElementAnimation> {
        val out = mutableListOf<ElementAnimation>()
        for (a in animations) {
            if (out.size >= MAX_ANIMATIONS) break
            if (a.target == AnimationTarget.IMAGE && slide.image == null) continue
            val delay = a.delayMs.coerceIn(0, MAX_DELAY_MS)
            val duration = a.durationMs.coerceIn(100, MAX_DURATION_MS)
            if (out.none { it.target == a.target }) {
                out.add(ElementAnimation(a.target, a.preset, delay, duration))
            }
        }
        // Toplam süre 3000 ms'yi geçmesin: son animasyonların süresini kıs ya da at.
        while (out.isNotEmpty() && out.maxOf { it.delayMs + it.durationMs } > MAX_SLIDE_MS) {
            val last = out.last()
            val room = MAX_SLIDE_MS - last.delayMs
            if (room >= 100) {
                out[out.lastIndex] = last.copy(durationMs = minOf(last.durationMs, room))
                if (out.none { it.delayMs + it.durationMs > MAX_SLIDE_MS }) break
            } else {
                out.removeAt(out.lastIndex)
            }
        }
        return out
    }

    /** Animasyon ajanına tek slayt için istek metni. */
    fun userPromptOne(topic: String, slide: Slide, index: Int, total: Int): String {
        val r = rule(slide, index, total)
        val sb = StringBuilder()
        sb.append("Presentation topic: ").append(SlidePipeline.truncate(topic, 120)).append("\n")
        sb.append("Slide ").append(index + 1).append(" of ").append(total).append(":\n")
        sb.append("title: ").append(SlidePipeline.truncate(slide.title, 80)).append("\n")
        sb.append("layout: ").append(slide.layout.wire).append("\n")
        sb.append("has image: ").append(if (slide.image != null) "yes" else "no").append("\n")
        sb.append("rule suggestion: transition ").append(r.transition.wire).append(", animations ")
            .append(r.animations.joinToString(", ") { it.target.wire + ":" + it.preset.wire })
            .append("\n")
        sb.append("\nReturn JSON: {\"slides\":[{\"transition\":...,\"animations\":[{\"target\":...,\"preset\":...,\"delay_ms\":...,\"duration_ms\":...}]}]} ")
        sb.append("with exactly one item for this slide.")
        return sb.toString()
    }

    /** Animasyon ajanına tüm slaytlar için tek istek metni. */
    fun userPrompt(topic: String, slides: List<Slide>): String {
        val sb = StringBuilder()
        sb.append("Presentation topic: ").append(SlidePipeline.truncate(topic, 120)).append("\n")
        sb.append("Slides (index | title | layout | has image | rule suggestion):\n")
        slides.forEachIndexed { i, s ->
            val r = rule(s, i, slides.size)
            sb.append(i + 1).append(" | ").append(SlidePipeline.truncate(s.title, 50))
                .append(" | ").append(s.layout.wire)
                .append(" | ").append(if (s.image != null) "yes" else "no")
                .append(" | ").append(r.transition.wire).append(": ")
                .append(r.animations.joinToString(", ") { it.target.wire + ":" + it.preset.wire })
                .append("\n")
        }
        sb.append("\nReturn JSON: {\"slides\":[{\"transition\":...,\"animations\":[...]}]} ")
        sb.append("in the same order and count as the slides. Use at most 2 different transitions in the whole deck.")
        return sb.toString()
    }

    /** Model çıktısını çözer; slayt sayısı eşleşmezse veya JSON bozuksa null döner. */
    fun parse(raw: String, count: Int): List<AnimationChoice>? {
        return try {
            val json = SlidePipeline.extractJson(raw) ?: return null
            val arr = JSONObject(json).optJSONArray("slides") ?: return null
            val out = mutableListOf<AnimationChoice>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val transition = SlideTransition.fromWire(o.optString("transition", ""))
                val animArr = o.optJSONArray("animations")
                val anims = mutableListOf<ElementAnimation>()
                if (animArr != null) {
                    for (j in 0 until animArr.length()) {
                        val a = animArr.optJSONObject(j) ?: continue
                        val target = AnimationTarget.fromWire(a.optString("target", "")) ?: continue
                        val preset = AnimationPreset.fromWire(a.optString("preset", ""))
                        val delay = a.optInt("delay_ms", 0)
                        val duration = a.optInt("duration_ms", 400)
                        anims.add(ElementAnimation(target, preset, delay, duration))
                    }
                }
                out.add(AnimationChoice(transition, anims))
            }
            if (out.size != count) null else out
        } catch (_: Exception) {
            null
        }
    }
}
