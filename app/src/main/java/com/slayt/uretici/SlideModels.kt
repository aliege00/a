package com.slayt.uretici

/** Slayt düzeni. Wire değerleri JSON şemasındaki enum ile aynıdır. */
enum class SlideLayout(val wire: String) {
    BASLIK("baslik"),
    IKI_SUTUN("iki_sutun"),
    MADDE_LISTESI("madde_listesi"),
    OZET("ozet");

    companion object {
        fun fromWire(value: String?): SlideLayout =
            entries.firstOrNull { it.wire == value } ?: MADDE_LISTESI
    }
}

/** Tasarım ajanının seçtiği görsel vurgu. */
enum class Emphasis(val wire: String) {
    NONE("none"),
    TITLE("title"),
    HIGHLIGHT("highlight");

    companion object {
        fun fromWire(value: String?): Emphasis =
            entries.firstOrNull { it.wire == value } ?: NONE
    }
}

/** Tasarım ajanının seçtiği renk/çubuk çeşidi. */
enum class ThemeVariant(val wire: String) {
    DEFAULT("default"),
    ACCENT("accent"),
    MINIMAL("minimal");

    companion object {
        fun fromWire(value: String?): ThemeVariant =
            entries.firstOrNull { it.wire == value } ?: DEFAULT
    }
}

/** Animasyon ajanının seçtiği slayt geçişi. */
enum class SlideTransition(val wire: String) {
    NONE("none"),
    FADE("fade"),
    PUSH("push"),
    WIPE("wipe"),
    ZOOM_SUBTLE("zoom_subtle");

    companion object {
        fun fromWire(value: String?): SlideTransition =
            entries.firstOrNull { it.wire == value } ?: NONE
    }
}

/** Animasyon ajanının seçtiği öğe animasyonu çeşidi. */
enum class AnimationPreset(val wire: String) {
    APPEAR("appear"),
    FADE_IN("fade_in"),
    SLIDE_IN_LEFT("slide_in_left"),
    SLIDE_IN_UP("slide_in_up"),
    SCALE_IN("scale_in");

    companion object {
        fun fromWire(value: String?): AnimationPreset =
            entries.firstOrNull { it.wire == value } ?: FADE_IN
    }
}

/** Öğe animasyonunun hedefi. */
enum class AnimationTarget(val wire: String) {
    TITLE("title"),
    BODY("body"),
    HIGHLIGHT("highlight"),
    IMAGE("image");

    companion object {
        fun fromWire(value: String?): AnimationTarget? =
            entries.firstOrNull { it.wire == value }
    }
}

/** Tek bir öğe animasyonu: hedef, çeşit, gecikme ve süre (ms). */
data class ElementAnimation(
    val target: AnimationTarget,
    val preset: AnimationPreset,
    val delayMs: Int = 0,
    val durationMs: Int = 400,
)

data class Slide(
    val number: Int,
    val title: String,
    val bullets: List<String>,
    val highlight: String,
    val layout: SlideLayout,
    /** İnternetten indirilen fotoğrafın yerel dosya yolu; yoksa null. */
    val image: String? = null,
    /** Konuşmacı notu; yoksa boş. */
    val notes: String = "",
    /** Tasarım ajanı: görsel vurgu. */
    val emphasis: Emphasis = Emphasis.NONE,
    /** Tasarım ajanı: renk/çubuk çeşidi. */
    val variant: ThemeVariant = ThemeVariant.DEFAULT,
    /** Animasyon ajanı: slayt geçişi. */
    val transition: SlideTransition = SlideTransition.NONE,
    /** Animasyon ajanı: öğe animasyonları. */
    val animations: List<ElementAnimation> = emptyList(),
)

data class OutlineItem(val title: String, val layout: SlideLayout)

data class Outline(val title: String, val items: List<OutlineItem>)
