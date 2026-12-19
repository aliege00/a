package com.slayt.uretici

import android.os.SystemClock

/**
 * Tipografi ve Detay ajanı (A2). Kural tabanlıdır, model çağırmaz.
 * Sayfaları yerleştirir, yazı boyutlarını ölçekler ve taşma korumasını uygular.
 */
object TypographyAgent {
    /** Sayfaları yerleştirir ve süreyi (ms) ölçüme bildirir. */
    fun layout(slides: List<Slide>, onMeasure: (ms: Long) -> Unit): List<FittedSlide> {
        val start = SystemClock.elapsedRealtime()
        val pages = SlideLayouter.layout(slides)
        onMeasure(SystemClock.elapsedRealtime() - start)
        return pages
    }
}
