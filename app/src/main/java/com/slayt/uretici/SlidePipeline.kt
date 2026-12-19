package com.slayt.uretici

import org.json.JSONObject

/**
 * Adım 1 iş akışının saf yardımcıları: şemalar, istemler, parçalama, JSON ayrıştırma,
 * doğrulama ve yedek slayt üretimi. Aygıt/model çağrısı yapmaz.
 */
/** Akış sırasında yarım kalan slayttan şimdiye kadar yazılan parçalar. */
data class PartialSlide(
    val title: String = "",
    val bullets: List<String> = emptyList(),
    val highlight: String = "",
) {
    val isEmpty: Boolean get() = title.isEmpty() && bullets.isEmpty() && highlight.isEmpty()
}

object SlideSchemas {
    /** Taslak: sunum başlığı + 3-6 slayt başlığı ve düzeni. */
    const val OUTLINE = """
{
  "type": "object",
  "properties": {
    "title": { "type": "string" },
    "slides": {
      "type": "array",
      "minItems": 3,
      "maxItems": 6,
      "items": {
        "type": "object",
        "properties": {
          "title": { "type": "string" },
          "layout": { "type": "string", "enum": ["baslik", "iki_sutun", "madde_listesi", "ozet"] }
        },
        "required": ["title", "layout"],
        "additionalProperties": false
      }
    }
  },
  "required": ["title", "slides"],
  "additionalProperties": false
}
"""

    /** İnternet araştırma planı: adımlar ve arama soruları. */
    const val RESEARCH = """
{
  "type": "object",
  "properties": {
    "plan": { "type": "array", "minItems": 2, "maxItems": 5, "items": { "type": "string" } },
    "queries": { "type": "array", "minItems": 1, "maxItems": 3, "items": { "type": "string" } }
  },
  "required": ["plan", "queries"],
  "additionalProperties": false
}
"""

    /** Tek slayt: title, bullets (2-4), highlight, layout; isteğe bağlı notes. */
    const val SLIDE = """
{
  "type": "object",
  "properties": {
    "title": { "type": "string" },
    "bullets": { "type": "array", "minItems": 2, "maxItems": 4, "items": { "type": "string" } },
    "highlight": { "type": "string" },
    "notes": { "type": "string" },
    "layout": { "type": "string", "enum": ["baslik", "iki_sutun", "madde_listesi", "ozet"] }
  },
  "required": ["title", "bullets", "highlight", "layout"],
  "additionalProperties": false
}
"""
    /** Tasarım ajanı: her slayt için düzen, vurgu ve tema çeşidi. */
    const val DESIGN = """
{
  "type": "object",
  "properties": {
    "slides": {
      "type": "array",
      "minItems": 1,
      "maxItems": 6,
      "items": {
        "type": "object",
        "properties": {
          "layout": { "type": "string", "enum": ["baslik", "iki_sutun", "madde_listesi", "ozet"] },
          "emphasis": { "type": "string", "enum": ["none", "title", "highlight"] },
          "theme_variant": { "type": "string", "enum": ["default", "accent", "minimal"] }
        },
        "required": ["layout", "emphasis", "theme_variant"],
        "additionalProperties": false
      }
    }
  },
  "required": ["slides"],
  "additionalProperties": false
}
"""

    /** Animasyon ajanı: her slayt için geçiş ve öğe animasyonları. */
    const val ANIMATION = """
{
  "type": "object",
  "properties": {
    "slides": {
      "type": "array",
      "minItems": 1,
      "maxItems": 12,
      "items": {
        "type": "object",
        "properties": {
          "transition": { "type": "string", "enum": ["none", "fade", "push", "wipe", "zoom_subtle"] },
          "animations": {
            "type": "array",
            "maxItems": 4,
            "items": {
              "type": "object",
              "properties": {
                "target": { "type": "string", "enum": ["title", "body", "highlight", "image"] },
                "preset": { "type": "string", "enum": ["appear", "fade_in", "slide_in_left", "slide_in_up", "scale_in"] },
                "delay_ms": { "type": "integer" },
                "duration_ms": { "type": "integer" }
              },
              "required": ["target", "preset"],
              "additionalProperties": false
            }
          }
        },
        "required": ["transition", "animations"],
        "additionalProperties": false
      }
    }
  },
  "required": ["slides"],
  "additionalProperties": false
}
"""
}

data class ResearchPlan(val plan: List<String>, val queries: List<String>)

object SlidePipeline {
    const val CHUNK_CHARS = 900
    const val MAX_CHUNKS = 4
    const val OUTLINE_TOKENS = 320
    const val SLIDE_TOKENS = 260
    const val SUMMARY_TOKENS = 120

    const val RETRY_NOTE =
        "\n\nYour previous answer was not usable. Return JSON that matches the schema exactly. " +
            "Use 2-4 non-empty bullets, a non-empty title and a non-empty highlight."

    fun researchPlanSystem(): String =
        "You are a research planner. Plan how to research the user's topic on the internet and write short search queries. " +
            "Return JSON only. Fields: plan (2 to 5 short research steps in the user's language) and queries " +
            "(1 to 3 short search queries; use the topic's language and one English query if the topic is not English). " +
            "Write all text in the same language as the user's input."

    fun researchPlanUser(input: String): String =
        "Topic:\n${truncate(input, 900)}\n\nCreate the research plan and search queries."

    fun researchSummarySystem(): String =
        "You summarize web research into short factual notes for a presentation. " +
            "Keep key facts, names and numbers from the sources. Write in the same language as the topic. " +
            "Output plain text only, 4 to 7 short lines, no JSON, no markdown."

    fun researchSummaryUser(topic: String, sources: String): String =
        "Topic: $topic\n\nSources:\n$sources\n\nWrite the key facts."

    fun parseResearchPlan(raw: String): ResearchPlan? {
        return try {
            val obj = JSONObject(extractJson(raw) ?: return null)
            val planArr = obj.optJSONArray("plan") ?: return null
            val queryArr = obj.optJSONArray("queries") ?: return null
            val plan = (0 until planArr.length()).mapNotNull { i ->
                planArr.optString(i, "").trim().takeIf { it.isNotEmpty() }
            }.take(5)
            val queries = (0 until queryArr.length()).mapNotNull { i ->
                queryArr.optString(i, "").trim().takeIf { it.isNotEmpty() }
            }.take(3)
            if (plan.isEmpty() || queries.isEmpty()) null else ResearchPlan(plan, queries)
        } catch (_: Exception) {
            null
        }
    }

    fun fallbackResearchPlan(input: String): ResearchPlan {
        val line = input.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty().ifEmpty { input.trim() }
        val topic = truncate(line, 60)
        return ResearchPlan(
            plan = listOf(
                if (looksTurkish(input)) "Konu hakkında güvenilir kaynakları bul" else "Find reliable sources about the topic",
                if (looksTurkish(input)) "Temel bilgileri özetle" else "Summarize the key facts",
                if (looksTurkish(input)) "Konuya uygun fotoğraflar seç" else "Find relevant photos",
            ),
            queries = listOf(topic),
        )
    }

    fun outlineSystem(): String =
        "You are an expert presentation planner. Plan a short, clear slide deck from the user's topic or notes. " +
            "Return JSON only. Fields: title (presentation title) and slides (3 to 6 items, each with title and layout). " +
            "Layout is one of: baslik, iki_sutun, madde_listesi, ozet. " +
            "Write all text in the same language as the user's input. Keep slide titles short and specific. " +
            "Do not repeat the same idea across slides."

    fun outlineUser(input: String): String =
        "Topic or notes:\n$input\n\nCreate the presentation title and 3 to 6 slides."

    fun slideSystem(): String =
        "You are an expert presentation writer. Write the content of ONE slide as JSON. " +
            "Fields: title (short slide heading), bullets (2 to 4 short, specific bullets, no numbering), " +
            "highlight (one short takeaway sentence), layout (one of: baslik, iki_sutun, madde_listesi, ozet). " +
            "Write in the same language as the user's input. Stay on the slide's assigned topic. " +
            "Do not repeat titles of other slides."

    fun slideUser(
        presentationTitle: String,
        outline: Outline,
        index: Int,
        notes: String,
        previousTitles: List<String>,
    ): String {
        val target = outline.items[index]
        val sb = StringBuilder()
        sb.append("Presentation title: ").append(presentationTitle).append('\n')
        sb.append("Outline:\n")
        outline.items.forEachIndexed { i, item ->
            sb.append(i + 1).append(". ").append(item.title).append(" (").append(item.layout.wire).append(")\n")
        }
        sb.append("\nWrite slide ").append(index + 1).append(" of ").append(outline.items.size)
        sb.append(": \"").append(target.title).append("\" with layout ").append(target.layout.wire).append(".\n")
        if (previousTitles.isNotEmpty()) {
            sb.append("Already written slides: ").append(previousTitles.joinToString("; ")).append('\n')
        }
        if (notes.isNotBlank()) {
            sb.append("Notes:\n").append(notes).append('\n')
        }
        sb.append("\nReturn JSON only.")
        return sb.toString()
    }

    fun editSystem(): String =
        "You are an expert presentation editor. Rewrite ONE slide so that it follows the change request. " +
            "Return JSON only. Fields: title (short slide heading), bullets (2 to 4 short, specific bullets, no numbering), " +
            "highlight (one short takeaway sentence), layout (one of: baslik, iki_sutun, madde_listesi, ozet). " +
            "Apply the request exactly. Keep the same language as the slide and stay on its topic."

    fun editUser(presentationTitle: String, slide: Slide, instruction: String, notes: String): String =
        buildString {
            append("Presentation title: ").append(presentationTitle).append('\n')
            append("Current slide ").append(slide.number).append(":\n")
            append("title: ").append(slide.title).append('\n')
            append("bullets: ").append(slide.bullets.joinToString(" | ")).append('\n')
            append("highlight: ").append(slide.highlight).append('\n')
            append("layout: ").append(slide.layout.wire).append('\n')
            if (notes.isNotBlank()) append("Notes:\n").append(notes).append('\n')
            append("\nChange request: ").append(truncate(instruction, 400)).append('\n')
            append("Rewrite the slide with this change applied. Return JSON only.")
        }

    fun newSlideUser(presentationTitle: String, existingTitles: List<String>, topic: String): String =
        buildString {
            append("Presentation title: ").append(presentationTitle).append('\n')
            if (existingTitles.isNotEmpty()) {
                append("Existing slides: ").append(existingTitles.joinToString("; ")).append('\n')
            }
            append("Write a new slide about: ").append(truncate(topic, 200)).append('\n')
            append("Do not repeat existing slides. Return JSON only.")
        }

    fun summarySystem(): String =
        "You summarize text in 1-2 short sentences. Keep the key facts and names. " +
            "Write in the same language as the text. Output plain text only, no JSON and no lists."

    fun summaryUser(chunk: String): String =
        "Summarize this text:\n$chunk"

    /**
     * Uzun metni paragraf/cümle sınırlarından [maxChars] kadar parçalara böler.
     * İlk parça olduğu gibi kalır; diğerleri özetlenir.
     */
    fun chunkText(text: String, maxChars: Int = CHUNK_CHARS): List<String> {
        val clean = text.trim().replace("\r\n", "\n")
        if (clean.isEmpty()) return emptyList()
        if (clean.length <= maxChars) return listOf(clean)

        val sentences = Regex("[^\\n.!?]+[.!?]*\\n?").findAll(clean)
            .map { it.value.trim() }
            .filter { it.isNotEmpty() }
        val chunks = mutableListOf<String>()
        val current = StringBuilder()
        fun flush() {
            if (current.isNotEmpty()) {
                chunks.add(current.toString())
                current.clear()
            }
        }

        for (s in sentences) {
            if (s.length > maxChars) {
                // Uzun tek cümle: zorla böl
                flush()
                var start = 0
                while (start < s.length) {
                    val part = s.substring(start, minOf(start + maxChars, s.length)).trim()
                    if (part.isNotEmpty()) chunks.add(part)
                    start += maxChars
                }
            } else {
                if (current.isNotEmpty() && current.length + 1 + s.length > maxChars) flush()
                if (current.isNotEmpty()) current.append(' ')
                current.append(s)
            }
        }
        flush()
        return chunks.ifEmpty { listOf(clean) }
    }

    /** Ham model çıktısından JSON gövdesini çıkarır. */
    fun extractJson(raw: String): String? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return raw.substring(start, end + 1)
    }

    fun parseOutline(raw: String): Outline? {
        return try {
            val jsonText = extractJson(raw) ?: return null
            val obj = JSONObject(jsonText)
            val title = obj.optString("title", "").trim()
            val arr = obj.optJSONArray("slides") ?: return null
            val items = mutableListOf<OutlineItem>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val t = item.optString("title", "").trim()
                if (t.isEmpty()) continue
                items.add(OutlineItem(t, SlideLayout.fromWire(item.optString("layout", ""))))
            }
            if (title.isEmpty() || items.isEmpty()) return null
            Outline(title, items)
        } catch (_: Exception) {
            null
        }
    }

    fun parseSlide(raw: String, number: Int): Slide? {
        return try {
            val jsonText = extractJson(raw) ?: return null
            val obj = JSONObject(jsonText)
            val title = obj.optString("title", "").trim()
            val highlight = obj.optString("highlight", "").trim()
            val notes = obj.optString("notes", "").trim()
            val arr = obj.optJSONArray("bullets")
            val bullets = mutableListOf<String>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val b = arr.optString(i, "").trim().trimStart('•', '-', '*', ' ').trim()
                    if (b.isNotEmpty()) bullets.add(b)
                }
            }
            if (title.isEmpty() || highlight.isEmpty()) return null
            if (bullets.size < 2) return null
            val cleanBullets = bullets.take(4)
            Slide(
                number = number,
                title = title,
                bullets = cleanBullets,
                highlight = highlight,
                layout = SlideLayout.fromWire(obj.optString("layout", "")),
                notes = truncate(notes, 240),
            )
        } catch (_: Exception) {
            null
        }
    }

    /** Akış sırasında yarım kalan slayt JSON'undan şimdiye kadar yazılan başlık, maddeler ve vurguyu çıkarır. */
    fun parsePartialSlide(raw: String): PartialSlide {
        fun stringsAfter(key: String, stopAtBracket: Boolean): List<String> {
            val keyIdx = raw.indexOf("\"$key\"")
            if (keyIdx < 0) return emptyList()
            val colon = raw.indexOf(':', keyIdx + key.length + 2)
            if (colon < 0) return emptyList()
            var rest = raw.substring(colon + 1)
            if (stopAtBracket) {
                val end = rest.indexOf(']')
                if (end >= 0) rest = rest.substring(0, end)
            }
            return readJsonStrings(rest)
        }
        return PartialSlide(
            title = stringsAfter("title", stopAtBracket = false).firstOrNull()?.trim().orEmpty(),
            bullets = stringsAfter("bullets", stopAtBracket = true)
                .map { it.trim().trimStart('•', '-', '*', ' ').trim() }
                .filter { it.isNotEmpty() }
                .take(4),
            highlight = stringsAfter("highlight", stopAtBracket = false).firstOrNull()?.trim().orEmpty(),
        )
    }

    /** Metindeki JSON dizgilerini sırayla okur; kapanmamış son dizgiyi de döndürür. */
    private fun readJsonStrings(section: String): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < section.length) {
            if (section[i] != '"') {
                i++
                continue
            }
            i++
            val sb = StringBuilder()
            var closed = false
            while (i < section.length) {
                val c = section[i]
                if (c == '\\' && i + 1 < section.length) {
                    val e = section[i + 1]
                    when (e) {
                        'n', 't' -> sb.append(' ')
                        'r' -> {}
                        'u' -> {
                            if (i + 5 < section.length) {
                                val code = section.substring(i + 2, i + 6).toIntOrNull(16)
                                if (code != null) sb.append(code.toChar())
                                i += 4
                            }
                        }
                        else -> sb.append(e)
                    }
                    i += 2
                    continue
                }
                if (c == '"') {
                    closed = true
                    i++
                    break
                }
                sb.append(c)
                i++
            }
            out.add(sb.toString())
            if (!closed) break
        }
        return out
    }

    /** Taslak iki denemede de çözülemezse kullanılan basit yedek taslak. */
    fun fallbackOutline(input: String): Outline {
        val firstLine = input.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        val title = truncate(firstLine.ifEmpty { "Sunum" }, 60)
        val tr = looksTurkish(input)
        val labels = if (tr) {
            listOf("Giriş" to SlideLayout.BASLIK, "Ana noktalar" to SlideLayout.MADDE_LISTESI, "Sonuç" to SlideLayout.OZET)
        } else {
            listOf("Introduction" to SlideLayout.BASLIK, "Key points" to SlideLayout.MADDE_LISTESI, "Summary" to SlideLayout.OZET)
        }
        return Outline(title, labels.map { OutlineItem(it.first, it.second) })
    }

    /** Slayt iki denemede de çözülemezse kullanılan yedek slayt. */
    fun fallbackSlide(item: OutlineItem, number: Int, input: String): Slide {
        val firstLine = input.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        val bullet = truncate(firstLine.ifEmpty { item.title }, 80)
        return Slide(
            number = number,
            title = item.title,
            bullets = listOf(bullet),
            highlight = item.title,
            layout = item.layout,
        )
    }

    fun truncate(text: String, maxChars: Int): String {
        val t = text.trim()
        return if (t.length <= maxChars) t else t.take(maxChars).trimEnd() + "…"
    }

    fun looksTurkish(text: String): Boolean {
        if (text.any { it in "çğıöşüÇĞİÖŞÜ" }) return true
        val words = text.lowercase().split(Regex("[^a-zçğıöşü]+")).filter { it.isNotEmpty() }
        val trWords = setOf("ve", "bir", "için", "ile", "bu", "da", "de", "olarak", "nedir", "nasıl")
        return words.count { it in trWords } >= 2
    }
}
