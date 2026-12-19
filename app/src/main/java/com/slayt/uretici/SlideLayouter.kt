package com.slayt.uretici

/** Tüm çıktıların (önizleme, PDF, PPTX) paylaştığı tasarım ölçüleri ve renkleri. */
object SlideStyle {
    const val WIDTH = 1280f
    const val HEIGHT = 720f
    const val BG = 0xFF000000.toInt()
    const val BLUE = 0xFF2F7DF6.toInt()
    const val ACCENT_LIGHT = 0xFF8BB8FF.toInt()
    const val ACCENT_DARK = 0xFF0E2A52.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()
    const val MUTED = 0xB3FFFFFF.toInt()
    const val MARGIN = 72f
    const val BAR_X = 72f
    const val BAR_Y = 60f
    const val BAR_W = 120f
    const val BAR_H = 10f
    const val IMG_X = 860f
    const val IMG_Y = 232f
    const val IMG_W = 348f
    const val IMG_H = 348f
}

/** Tek bir metin bloğu; satırlar önceden sarılmıştır. Konumlar 1280x720 tasarım birimidir. */
data class TextBlock(
    val lines: List<String>,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val fontSize: Float,
    val bold: Boolean,
    val color: Int,
    val align: Int = LEFT,
) {
    companion object {
        const val LEFT = 0
        const val CENTER = 1
        const val RIGHT = 2
    }
}

/** Taşma korumasından geçmiş tek sayfa. Önizleme, PDF ve PPTX bunu çizer. */
data class FittedSlide(
    val number: Int,
    val title: String,
    val blocks: List<TextBlock>,
    /** Bu sayfanın geldiği slaytın sıfır tabanlı sırası. */
    val slideIndex: Int = 0,
    /** Bu sayfada gösterilecek fotoğrafın yerel yolu; yoksa null. */
    val imagePath: String? = null,
    /** Tasarım ajanının seçtiği vurgu rengi (çubuk ve vurgu metni). */
    val accent: Int = SlideStyle.BLUE,
    /** Üstteki vurgu çubuğunun genişliği. */
    val barW: Float = SlideStyle.BAR_W,
    /** Üstteki vurgu çubuğu çizilsin mi. */
    val showBar: Boolean = true,
    /** Vurgu metninin arkasına kutu çizilsin mi. */
    val highlightBox: Boolean = false,
    /** Tasarım ajanının seçtiği tema çeşidi; süslemeleri belirler. */
    val variant: ThemeVariant = ThemeVariant.DEFAULT,
    /** Animasyon ajanının seçtiği slayt geçişi. */
    val transition: SlideTransition = SlideTransition.NONE,
    /** Animasyon ajanının seçtiği öğe animasyonları. */
    val animations: List<ElementAnimation> = emptyList(),
)

/**
 * Slaytları sayfalara yerleştirir. Sığmazsa önce yazı boyutunu küçültür,
 * olmazsa slaytı ikiye böler, en son çare olarak metni kısaltır.
 */
object SlideLayouter {
    private const val M = SlideStyle.MARGIN
    private const val CONTENT_W = SlideStyle.WIDTH - 2 * M
    private const val IMAGE_CONTENT_W = SlideStyle.IMG_X - 40f - M
    private const val TITLE_Y = 88f
    private const val TITLE_H = 136f
    private const val BODY_Y = 248f
    private const val BODY_H = 332f
    private const val HIGHLIGHT_Y = 596f
    private const val HIGHLIGHT_H = 88f
    private const val LINE = 1.25f
    private const val MIN_BULLET = 20f
    private const val FORCE_BULLET = 16f

    fun layout(slides: List<Slide>): List<FittedSlide> {
        val out = mutableListOf<FittedSlide>()
        for ((slideIndex, slide) in slides.withIndex()) {
            for (page in layoutSlide(slide)) {
                val number = out.size + 1
                val footer = TextBlock(
                    lines = listOf(number.toString()),
                    x = 1080f, y = 660f, w = 128f, h = 30f,
                    fontSize = 16f, bold = false, color = SlideStyle.MUTED,
                    align = TextBlock.RIGHT,
                )
                val image = if (page.imagePath != null) slide.image else null
                out.add(
                    page.copy(number = number, slideIndex = slideIndex, blocks = page.blocks + footer, imagePath = image)
                )
            }
        }
        return out
    }

    private fun layoutSlide(slide: Slide): List<FittedSlide> {
        val hasImage = slide.image != null
        val bodyW = if (hasImage) IMAGE_CONTENT_W else CONTENT_W
        val body = fitBody(slide, bodyW)
        if (body != null) return listOf(build(slide, body, if (hasImage) slide.image else null))

        // Sığmadı: maddeleri iki sayfaya böl
        val groups = splitGroups(slide.bullets)
        if (groups.size > 1) {
            val firstImage = if (hasImage) slide.image else null
            return groups.mapIndexed { i, g ->
                build(slide, listOf(forceBlock(g, M, BODY_Y, bodyW, BODY_H)), if (i == 0) firstImage else null)
            }
        }
        return listOf(
            build(slide, listOf(forceBlock(slide.bullets, M, BODY_Y, bodyW, BODY_H)), if (hasImage) slide.image else null)
        )
    }

    private fun fitBody(slide: Slide, width: Float): List<TextBlock>? {
        if (slide.layout == SlideLayout.IKI_SUTUN && slide.bullets.size >= 2 && width == CONTENT_W) {
            val mid = (slide.bullets.size + 1) / 2
            val left = fitBlock(slide.bullets.take(mid), M, BODY_Y, 540f, BODY_H)
            val right = fitBlock(slide.bullets.drop(mid), M + 540f + 56f, BODY_Y, 540f, BODY_H)
            return if (left != null && right != null) listOf(left, right) else null
        }
        val block = fitBlock(slide.bullets, M, BODY_Y, width, BODY_H) ?: return null
        return listOf(block)
    }

    private fun fitBlock(bullets: List<String>, x: Float, y: Float, w: Float, h: Float): TextBlock? {
        if (bullets.isEmpty()) {
            return TextBlock(emptyList(), x, y, w, h, MIN_BULLET, false, SlideStyle.WHITE)
        }
        var size = 32f
        while (size >= MIN_BULLET) {
            val lines = wrapBullets(bullets, w, size)
            if (lines.size * size * LINE <= h) {
                return TextBlock(lines, x, y, w, h, size, false, SlideStyle.WHITE)
            }
            size -= 2f
        }
        return null
    }

    /** Son çare: en küçük boyutta yaz, yine taşarsa son satırı kısalt. */
    private fun forceBlock(bullets: List<String>, x: Float, y: Float, w: Float, h: Float): TextBlock {
        val size = FORCE_BULLET
        val maxLines = (h / (size * LINE)).toInt().coerceAtLeast(1)
        val all = wrapBullets(bullets, w, size)
        val lines = all.take(maxLines).toMutableList()
        if (all.size > maxLines && lines.isNotEmpty()) {
            lines[lines.lastIndex] = ellipsize(lines.last(), size, w, bold = false)
        }
        return TextBlock(lines, x, y, w, h, size, false, SlideStyle.WHITE)
    }

    private fun build(slide: Slide, body: List<TextBlock>, imagePath: String? = null): FittedSlide {
        val accent = if (slide.variant == ThemeVariant.ACCENT) SlideStyle.ACCENT_LIGHT else SlideStyle.BLUE
        val blocks = mutableListOf<TextBlock>()
        blocks.add(titleBlock(slide))
        blocks.addAll(body)
        blocks.add(highlightBlock(slide.highlight, accent))
        return FittedSlide(
            number = 0,
            title = slide.title,
            blocks = blocks,
            imagePath = imagePath,
            accent = accent,
            barW = if (slide.variant == ThemeVariant.ACCENT) 220f else SlideStyle.BAR_W,
            showBar = slide.variant != ThemeVariant.MINIMAL,
            highlightBox = slide.emphasis == Emphasis.HIGHLIGHT && slide.highlight.isNotBlank(),
            variant = slide.variant,
            transition = slide.transition,
            animations = slide.animations,
        )
    }

    private fun titleBlock(slide: Slide): TextBlock {
        val big = slide.layout == SlideLayout.BASLIK || slide.emphasis == Emphasis.TITLE
        val maxSize = if (big) 64f else 52f
        val align = if (big) TextBlock.CENTER else TextBlock.LEFT
        var size = maxSize
        while (size >= 28f) {
            val lines = wrap(slide.title, CONTENT_W, size, bold = true)
            if (lines.size <= 2 && lines.size * size * LINE <= TITLE_H) {
                return TextBlock(lines, M, TITLE_Y, CONTENT_W, TITLE_H, size, true, SlideStyle.WHITE, align)
            }
            size -= 2f
        }
        val all = wrap(slide.title, CONTENT_W, 28f, bold = true)
        val lines = all.take(2).toMutableList()
        if (all.size > 2 && lines.isNotEmpty()) {
            lines[lines.lastIndex] = ellipsize(lines.last(), 28f, CONTENT_W, bold = true)
        }
        return TextBlock(lines.ifEmpty { listOf(slide.title) }, M, TITLE_Y, CONTENT_W, TITLE_H, 28f, true, SlideStyle.WHITE, align)
    }

    private fun highlightBlock(text: String, color: Int): TextBlock {
        var size = 30f
        while (size >= 18f) {
            val lines = wrap(text, CONTENT_W, size, bold = true)
            if (lines.size <= 2 && lines.size * size * LINE <= HIGHLIGHT_H) {
                return TextBlock(lines, M, HIGHLIGHT_Y, CONTENT_W, HIGHLIGHT_H, size, true, color)
            }
            size -= 2f
        }
        val all = wrap(text, CONTENT_W, 18f, bold = true)
        val lines = all.take(2).toMutableList()
        if (all.size > 2 && lines.isNotEmpty()) {
            lines[lines.lastIndex] = ellipsize(lines.last(), 18f, CONTENT_W, bold = true)
        }
        return TextBlock(lines.ifEmpty { listOf(text) }, M, HIGHLIGHT_Y, CONTENT_W, HIGHLIGHT_H, 18f, true, color)
    }

    private fun splitGroups(bullets: List<String>): List<List<String>> {
        if (bullets.size >= 2) {
            val mid = (bullets.size + 1) / 2
            return listOf(bullets.take(mid), bullets.drop(mid))
        }
        val only = bullets.firstOrNull() ?: return emptyList()
        val words = only.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size < 8) return listOf(bullets)
        val half = words.size / 2
        return listOf(
            listOf(words.take(half).joinToString(" ")),
            listOf(words.drop(half).joinToString(" ")),
        )
    }

    private fun wrapBullets(bullets: List<String>, w: Float, size: Float): List<String> =
        bullets.flatMap { wrap("• $it", w, size, bold = false) }

    /** Metni kutu genişliğine göre kelime sınırından böler. */
    fun wrap(text: String, boxW: Float, fontSize: Float, bold: Boolean): List<String> {
        val charW = fontSize * (if (bold) 0.58f else 0.55f)
        val maxChars = (boxW / charW).toInt().coerceAtLeast(4)
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return listOf("")
        val lines = mutableListOf<String>()
        val cur = StringBuilder()
        for (word in words) {
            if (word.length > maxChars) {
                if (cur.isNotEmpty()) {
                    lines.add(cur.toString())
                    cur.clear()
                }
                var i = 0
                while (i < word.length) {
                    val end = minOf(i + maxChars, word.length)
                    val part = word.substring(i, end)
                    if (end < word.length) lines.add(part) else cur.append(part)
                    i = end
                }
                continue
            }
            if (cur.isNotEmpty() && cur.length + 1 + word.length > maxChars) {
                lines.add(cur.toString())
                cur.clear()
            }
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(word)
        }
        if (cur.isNotEmpty()) lines.add(cur.toString())
        return lines
    }

    private fun ellipsize(line: String, size: Float, w: Float, bold: Boolean): String {
        val charW = size * (if (bold) 0.58f else 0.55f)
        val maxChars = (w / charW).toInt().coerceAtLeast(4)
        val base = if (line.length >= maxChars) line.take(maxChars - 1).trimEnd() else line
        return base + "…"
    }
}
