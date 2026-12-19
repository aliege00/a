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
)

data class OutlineItem(val title: String, val layout: SlideLayout)

data class Outline(val title: String, val items: List<OutlineItem>)
