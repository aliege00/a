package com.slayt.uretici

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF

/** Önizleme ve PDF için ortak çizim. Tasarım birimlerini [scale] ile ölçekler. */
object SlideDraw {

    private var cachedPath: String? = null
    private var cachedBitmap: Bitmap? = null

    fun draw(canvas: Canvas, slide: FittedSlide, scale: Float) {
        val bg = Paint().apply { color = SlideStyle.BG }
        canvas.drawRect(0f, 0f, SlideStyle.WIDTH * scale, SlideStyle.HEIGHT * scale, bg)

        val image = slide.imagePath?.let(::loadBitmap)
        if (image != null) {
            drawImage(canvas, image, scale)
        }

        if (slide.showBar) {
            val bar = Paint().apply { color = slide.accent; isAntiAlias = true }
            canvas.drawRect(
                SlideStyle.BAR_X * scale,
                SlideStyle.BAR_Y * scale,
                (SlideStyle.BAR_X + slide.barW) * scale,
                (SlideStyle.BAR_Y + SlideStyle.BAR_H) * scale,
                bar,
            )
        }

        if (slide.highlightBox) {
            val box = Paint().apply {
                color = slide.accent
                alpha = 60
                isAntiAlias = true
            }
            canvas.drawRoundRect(
                52f * scale,
                584f * scale,
                1228f * scale,
                680f * scale,
                16f * scale,
                16f * scale,
                box,
            )
        }

        val paint = Paint().apply { isAntiAlias = true }
        for (b in slide.blocks) {
            paint.color = b.color
            paint.textSize = b.fontSize * scale
            paint.typeface = SlaytFont.current.typeface(b.bold)
            paint.textAlign = when (b.align) {
                TextBlock.CENTER -> Paint.Align.CENTER
                TextBlock.RIGHT -> Paint.Align.RIGHT
                else -> Paint.Align.LEFT
            }
            val x = when (b.align) {
                TextBlock.CENTER -> (b.x + b.w / 2f) * scale
                TextBlock.RIGHT -> (b.x + b.w) * scale
                else -> b.x * scale
            }
            val lineHeight = b.fontSize * 1.25f
            b.lines.forEachIndexed { i, line ->
                val baseline = (b.y + b.fontSize + i * lineHeight) * scale
                canvas.drawText(line, x, baseline, paint)
            }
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
