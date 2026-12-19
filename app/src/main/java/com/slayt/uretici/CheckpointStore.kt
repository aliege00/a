package com.slayt.uretici

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Yarım kalan üretimin kaydı: taslak, özetlenmiş notlar ve o ana kadar üretilen slaytlar. */
data class Checkpoint(
    val outline: Outline,
    val notes: String,
    val slides: List<Slide>,
) {
    /** Kalan slayt varsa üretime devam edilebilir. */
    val resumable: Boolean get() = slides.size < outline.items.size
}

/** Üretim durumunu her slayttan sonra diske yazar; süreç ölürse devam etmeyi sağlar. */
object CheckpointStore {
    private const val FILE = "checkpoint.json"
    private const val VERSION = 1

    fun save(dir: File, checkpoint: Checkpoint) {
        try {
            val root = JSONObject()
                .put("version", VERSION)
                .put("notes", checkpoint.notes)
            val outlineObj = JSONObject().put("title", checkpoint.outline.title)
            val items = JSONArray()
            checkpoint.outline.items.forEach { item ->
                items.put(JSONObject().put("title", item.title).put("layout", item.layout.wire))
            }
            outlineObj.put("items", items)
            root.put("outline", outlineObj)
            val slides = JSONArray()
            checkpoint.slides.forEach { slide ->
                slides.put(
                    JSONObject()
                        .put("title", slide.title)
                        .put("bullets", JSONArray(slide.bullets))
                        .put("highlight", slide.highlight)
                        .put("layout", slide.layout.wire)
                        .put("image", slide.image ?: "")
                )
            }
            root.put("slides", slides)

            val target = File(dir, FILE)
            val tmp = File(dir, "$FILE.tmp")
            tmp.writeText(root.toString())
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                target.writeText(root.toString())
                tmp.delete()
            }
        } catch (_: Exception) {
            // Kayıt yazılamazsa üretim devam eder; devam ettirme özelliği kullanılmaz.
        }
    }

    fun load(dir: File): Checkpoint? {
        return try {
            val file = File(dir, FILE)
            if (!file.exists()) return null
            val root = JSONObject(file.readText())
            if (root.optInt("version", 0) != VERSION) return null
            val outlineObj = root.optJSONObject("outline") ?: return null
            val items = outlineObj.optJSONArray("items") ?: return null
            if (items.length() == 0) return null
            val outlineItems = (0 until items.length()).map { i ->
                val o = items.getJSONObject(i)
                OutlineItem(o.optString("title"), SlideLayout.fromWire(o.optString("layout")))
            }
            val slidesArr = root.optJSONArray("slides") ?: JSONArray()
            val slides = (0 until slidesArr.length()).map { i ->
                val o = slidesArr.getJSONObject(i)
                val bulletsArr = o.optJSONArray("bullets") ?: JSONArray()
                val bullets = (0 until bulletsArr.length()).map { j -> bulletsArr.getString(j) }
                Slide(
                    number = i + 1,
                    title = o.optString("title"),
                    bullets = bullets,
                    highlight = o.optString("highlight"),
                    layout = SlideLayout.fromWire(o.optString("layout")),
                    image = o.optString("image").takeIf { it.isNotEmpty() },
                )
            }
            Checkpoint(
                outline = Outline(outlineObj.optString("title"), outlineItems),
                notes = root.optString("notes"),
                slides = slides,
            )
        } catch (_: Exception) {
            null
        }
    }

    fun clear(dir: File) {
        try {
            File(dir, FILE).delete()
        } catch (_: Exception) {
        }
    }
}
