package com.slayt.uretici

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface

/** Önizleme ve PDF için ortak çizim. Tasarım birimlerini [scale] ile ölçekler. */
object SlideDraw {
    fun draw(canvas: Canvas, slide: FittedSlide, scale: Float) {
        val bg = Paint().apply { color = SlideStyle.BG }
        canvas.drawRect(0f, 0f, SlideStyle.WIDTH * scale, SlideStyle.HEIGHT * scale, bg)

        val bar = Paint().apply { color = SlideStyle.BLUE; isAntiAlias = true }
        canvas.drawRect(
            SlideStyle.BAR_X * scale,
            SlideStyle.BAR_Y * scale,
            (SlideStyle.BAR_X + SlideStyle.BAR_W) * scale,
            (SlideStyle.BAR_Y + SlideStyle.BAR_H) * scale,
            bar,
        )

        val paint = Paint().apply { isAntiAlias = true }
        for (b in slide.blocks) {
            paint.color = b.color
            paint.textSize = b.fontSize * scale
            paint.typeface = Typeface.create(
                Typeface.SANS_SERIF,
                if (b.bold) Typeface.BOLD else Typeface.NORMAL,
            )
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
}
