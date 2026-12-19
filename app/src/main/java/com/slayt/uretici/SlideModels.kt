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
)

data class OutlineItem(val title: String, val layout: SlideLayout)

data class Outline(val title: String, val items: List<OutlineItem>)
