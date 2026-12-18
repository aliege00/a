package com.slayt.uretici

import android.graphics.pdf.PdfDocument
import java.io.OutputStream

/** Sayfaları 16:9 tek PDF dosyasına yazar. */
object PdfExporter {
    private const val SCALE = 0.75f // 1280x720 -> 960x540 pt (13.3 x 7.5 in)

    fun write(pages: List<FittedSlide>, out: OutputStream) {
        if (pages.isEmpty()) return
        val doc = PdfDocument()
        val w = (SlideStyle.WIDTH * SCALE).toInt()
        val h = (SlideStyle.HEIGHT * SCALE).toInt()
        try {
            for (page in pages) {
                val info = PdfDocument.PageInfo.Builder(w, h, page.number).create()
                val pdfPage = doc.startPage(info)
                SlideDraw.draw(pdfPage.canvas, page, SCALE)
                doc.finishPage(pdfPage)
            }
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }
}
