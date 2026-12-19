package com.slayt.uretici

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader

/** Önizlemede bir metin bloğunun anlık animasyon durumu (tasarım birimleri). */
data class BlockAnimState(
    val alpha: Float = 1f,
    val dx: Float = 0f,
    val dy: Float = 0f,
    val scale: Float = 1f,
)

/** Önizleme ve PDF için ortak çizim. Tasarım birimlerini [scale] ile ölçekler. */
object SlideDraw {

    private var cachedPath: String? = null
    private var cachedBitmap: Bitmap? = null

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    private fun lighten(color: Int, amount: Float): Int {
        val r = ((color shr 16) and 0xFF)
        val g = ((color shr 8) and 0xFF)
        val b = (color and 0xFF)
        val nr = (r + (255 - r) * amount).toInt().coerceIn(0, 255)
        val ng = (g + (255 - g) * amount).toInt().coerceIn(0, 255)
        val nb = (b + (255 - b) * amount).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
    }

    fun draw(canvas: Canvas, slide: FittedSlide, scale: Float, blockStates: List<BlockAnimState>? = null) {
        val w = SlideStyle.WIDTH * scale
        val h = SlideStyle.HEIGHT * scale
        val accent = slide.accent
        val minimal = slide.variant == ThemeVariant.MINIMAL
        val accentSlide = slide.variant == ThemeVariant.ACCENT

        // Zemin: koyu taban + yumuşak renk ışımaları.
        canvas.drawRect(0f, 0f, w, h, Paint().apply { color = SlideStyle.BG })

        val glowPaint = Paint().apply {
            isAntiAlias = true
            shader = RadialGradient(
                w * 0.88f, h * 0.02f, w * 0.82f,
                intArrayOf(
                    withAlpha(accent, if (minimal) 26 else if (accentSlide) 96 else 64),
                    withAlpha(accent, if (minimal) 8 else 20),
                    0,
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w, h, glowPaint)

        val glow2 = Paint().apply {
            isAntiAlias = true
            shader = RadialGradient(
                w * 0.04f, h * 1.02f, w * 0.68f,
                intArrayOf(withAlpha(SlideStyle.ACCENT_DARK, if (minimal) 40 else 120), 0),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w, h, glow2)

        // Çeşide göre yumuşak süslemeler.
        if (!minimal) {
            if (accentSlide) {
                val wash = Paint().apply {
                    isAntiAlias = true
                            shader = LinearGradient(
                        0f, 0f, 0f, 250f * scale,
                        withAlpha(accent, 68), 0,
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, w, 250f * scale, wash)
            }
            val ring = Paint().apply {
                isAntiAlias = true
                style = Paint.Style.STROKE
                strokeWidth = 3f * scale
                color = withAlpha(accent, if (accentSlide) 90 else 55)
            }
            canvas.drawCircle(1184f * scale, 26f * scale, 230f * scale, ring)
            val halo = Paint().apply {
                isAntiAlias = true
                color = withAlpha(accent, if (accentSlide) 34 else 22)
            }
            canvas.drawCircle(56f * scale, 716f * scale, 200f * scale, halo)
            val dot = Paint().apply {
                isAntiAlias = true
                color = withAlpha(accent, if (accentSlide) 160 else 110)
            }
            canvas.drawCircle(1184f * scale, 26f * scale, 14f * scale, dot)

            // Fotoğrafsız slaytlarda içerik arkasına yumuşak cam panel.
            val image = slide.imagePath?.let(::loadBitmap)
            if (image == null) {
                val panel = Paint().apply {
                    isAntiAlias = true
                    color = withAlpha(SlideStyle.WHITE, if (accentSlide) 18 else 12)
                }
                canvas.drawRoundRect(
                    52f * scale, 224f * scale, 1228f * scale, 588f * scale,
                    32f * scale, 32f * scale, panel,
                )
                val panelStroke = Paint().apply {
                    isAntiAlias = true
                    style = Paint.Style.STROKE
                    strokeWidth = 1.5f * scale
                    color = withAlpha(SlideStyle.WHITE, 22)
                }
                canvas.drawRoundRect(
                    52f * scale, 224f * scale, 1228f * scale, 588f * scale,
                    32f * scale, 32f * scale, panelStroke,
                )
            }
        }

        val image = slide.imagePath?.let(::loadBitmap)
        if (image != null) {
            drawImage(canvas, image, scale)
        }

        if (slide.showBar) {
            val bar = Paint().apply {
                isAntiAlias = true
                shader = LinearGradient(
                    SlideStyle.BAR_X * scale, 0f,
                    (SlideStyle.BAR_X + slide.barW) * scale, 0f,
                    accent, lighten(accent, 0.45f),
                    Shader.TileMode.CLAMP,
                )
            }
            val radius = (SlideStyle.BAR_H / 2f) * scale
            canvas.drawRoundRect(
                SlideStyle.BAR_X * scale,
                SlideStyle.BAR_Y * scale,
                (SlideStyle.BAR_X + slide.barW) * scale,
                (SlideStyle.BAR_Y + SlideStyle.BAR_H) * scale,
                radius,
                radius,
                bar,
            )
        }

        if (slide.highlightBox) {
            val box = Paint().apply {
                color = accent
                alpha = 48
                isAntiAlias = true
            }
            canvas.drawRoundRect(
                52f * scale,
                584f * scale,
                1228f * scale,
                680f * scale,
                22f * scale,
                22f * scale,
                box,
            )
            val boxStroke = Paint().apply {
                color = accent
                alpha = 120
                style = Paint.Style.STROKE
                strokeWidth = 2f * scale
                isAntiAlias = true
            }
            canvas.drawRoundRect(
                52f * scale,
                584f * scale,
                1228f * scale,
                680f * scale,
                22f * scale,
                22f * scale,
                boxStroke,
            )
        }

        val paint = Paint().apply { isAntiAlias = true }
        slide.blocks.forEachIndexed { index, b ->
            val state = blockStates?.getOrNull(index) ?: BlockAnimState()
            if (state.alpha <= 0.001f) return@forEachIndexed
            paint.color = b.color
            paint.alpha = (state.alpha.coerceIn(0f, 1f) * 255).toInt()
            paint.textSize = b.fontSize * scale
            paint.typeface = SlaytFont.current.typeface(b.bold)
            paint.textAlign = when (b.align) {
                TextBlock.CENTER -> Paint.Align.CENTER
                TextBlock.RIGHT -> Paint.Align.RIGHT
                else -> Paint.Align.LEFT
            }
            val x = (when (b.align) {
                TextBlock.CENTER -> (b.x + b.w / 2f) * scale
                TextBlock.RIGHT -> (b.x + b.w) * scale
                else -> b.x * scale
            }) + state.dx * scale
            val lineHeight = b.fontSize * 1.25f
            val scaled = state.scale != 1f
            if (scaled) {
                val cx = (b.x + b.w / 2f + state.dx) * scale
                val cy = (b.y + b.h / 2f + state.dy) * scale
                canvas.save()
                canvas.scale(state.scale, state.scale, cx, cy)
            }
            b.lines.forEachIndexed { i, line ->
                val baseline = (b.y + b.fontSize + i * lineHeight + state.dy) * scale
                canvas.drawText(line, x, baseline, paint)
            }
            if (scaled) canvas.restore()
        }
    }

    private fun loadBitmap(path: String): Bitmap? {
        if (path == cachedPath && cachedBitmap != null && !cachedBitmap!!.isRecycled) return cachedBitmap
        val bitmap = runCatching { BitmapFactory.decodeFile(path) }.getOrNull() ?: return null
        cachedPath = path
        cachedBitmap = bitmap
        return bitmap
    }

    /** Fotoğrafı sağdaki yuvarlatılmış alana oranını bozmadan kırparak çizer. */
    private fun drawImage(canvas: Canvas, bitmap: Bitmap, scale: Float) {
        val dst = RectF(
            SlideStyle.IMG_X * scale,
            SlideStyle.IMG_Y * scale,
            (SlideStyle.IMG_X + SlideStyle.IMG_W) * scale,
            (SlideStyle.IMG_Y + SlideStyle.IMG_H) * scale,
        )
        val bw = bitmap.width.toFloat()
        val bh = bitmap.height.toFloat()
        val dstRatio = dst.width() / dst.height().coerceAtLeast(1f)
        val srcRatio = bw / bh.coerceAtLeast(1f)
        val src: Rect
        if (srcRatio > dstRatio) {
            val cropW = (bh * dstRatio).toInt().coerceAtLeast(1)
            val left = ((bitmap.width - cropW) / 2).coerceAtLeast(0)
            src = Rect(left, 0, left + cropW, bitmap.height)
        } else {
            val cropH = (bw / dstRatio).toInt().coerceAtLeast(1)
            val top = ((bitmap.height - cropH) / 2).coerceAtLeast(0)
            src = Rect(0, top, bitmap.width, top + cropH)
        }
        val clip = Path().apply {
            addRoundRect(dst, 24f * scale, 24f * scale, Path.Direction.CW)
        }
        val paint = Paint().apply {
            isAntiAlias = true
            isFilterBitmap = true
        }
        canvas.save()
        canvas.clipPath(clip)
        canvas.drawBitmap(bitmap, src, dst, paint)
        canvas.restore()
    }
}
