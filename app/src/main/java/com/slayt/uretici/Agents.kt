package com.slayt.uretici

import androidx.annotation.StringRes

/**
 * Çoklu ajan katmanı: ajan bir roldür (id, prompt, sahip olduğu alanlar, yetki).
 * Cihazda tek model örneği vardır; ajanlar sırayla çalışır.
 */
enum class AgentId(
    val key: String,
    @StringRes val titleRes: Int,
    val ownedFields: Set<String>,
    val core: Boolean = false,
) {
    ORCHESTRATOR("orchestrator", R.string.agent_orchestrator, emptySet(), core = true),
    RESEARCH("research", R.string.agent_research, setOf("facts", "sources")),
    WRITER("writer", R.string.agent_writer, setOf("title", "bullets", "highlight", "notes")),
    DESIGN("design", R.string.agent_design, setOf("layout", "theme_variant", "emphasis")),
    TYPOGRAPHY("typography", R.string.agent_typography, setOf("font_role", "size_pt", "spacing", "decorations")),
    ANIMATION("animation", R.string.agent_animation, setOf("transition", "element_animations")),
    ;

    companion object {
        fun fromKey(key: String): AgentId? = entries.firstOrNull { it.key == key }
    }
}

/** Hazır ajan profilleri. */
enum class AgentProfile(@StringRes val labelRes: Int, val agents: Set<AgentId>, val animation: Boolean) {
    FAST(R.string.agent_profile_fast, setOf(AgentId.WRITER, AgentId.TYPOGRAPHY), false),
    BALANCED(R.string.agent_profile_balanced, setOf(AgentId.WRITER, AgentId.DESIGN, AgentId.TYPOGRAPHY), false),
    FULL(
        R.string.agent_profile_full,
        setOf(AgentId.RESEARCH, AgentId.WRITER, AgentId.DESIGN, AgentId.TYPOGRAPHY, AgentId.ANIMATION),
        true,
    ),
}

/** Bir ajanın tek çalışmasının ölçümü. */
data class AgentMetric(
    val agent: AgentId,
    val calls: Int = 0,
    val ms: Long = 0L,
    val tokens: Int = 0,
    val ok: Int = 0,
    val fail: Int = 0,
    val peakRamMb: Int = 0,
    /** Son çağrının süresi (ms). */
    val lastMs: Long = 0L,
)

/** Alan sahipliği: ajan yalnızca kendi alanlarına yazan patch döndürebilir. */
object AgentOwnership {
    /** Patch'te kalan (reddedilen) izinsiz alanlar. */
    fun rejected(agent: AgentId, keys: Collection<String>): List<String> =
        keys.filter { it !in agent.ownedFields }
}

/** Uygulama içi ajan promptları (İngilizce talimat, çıktı kullanıcı dilinde). */
object AgentPrompts {
    fun outputLanguage(input: String): String = if (SlidePipeline.looksTurkish(input)) "Turkish" else "English"

    fun header(lang: String): String =
        "You are one role in a slide-generation pipeline running on a small on-device model.\n" +
            "Rules:\n" +
            "- Output ONLY valid JSON that matches the given schema. No explanations, no markdown.\n" +
            "- Change ONLY the fields you own. Leave every other field out of your output.\n" +
            "- Write all user-visible text in $lang.\n" +
            "- Be concise. Never invent facts, names, numbers or sources.\n" +
            "- If you are unsure, return the field unchanged or null."

    fun plannerSystem(lang: String): String = header(lang) + "\n\n" +
        "Role: Planner.\n" +
        "Task: Produce a slide outline. Each slide has title and layout (one of: baslik, iki_sutun, madde_listesi, ozet).\n" +
        "Rules:\n" +
        "- 3 to 6 slides. The first is a title slide, the last is a summary.\n" +
        "- Keep a logical flow: context, main points, conclusion.\n" +
        "- Keep slide titles short and specific. Do not repeat the same idea.\n" +
        "Output: JSON with keys title and slides (array of {title, layout})."

    fun researcherSystem(lang: String): String = header(lang) + "\n\n" +
        "Role: Researcher. Owned fields: facts, sources.\n" +
        "Task: Extract up to 3 key facts per slide that support the slide goal.\n" +
        "Rules:\n" +
        "- Use ONLY the provided notes and web results. Do not add knowledge from memory.\n" +
        "- Each fact has text (max 20 words), source_id (or null), and verification: verified only if directly stated in a source, otherwise unverified.\n" +
        "- Never fabricate a source_id. If nothing is relevant, return an empty facts list."

    fun writerSystem(lang: String): String = header(lang) + "\n\n" +
        "Role: Writer and editor. Owned fields: title, bullets, highlight, notes.\n" +
        "Task: Write or rewrite ONE slide.\n" +
        "Rules:\n" +
        "- title: at most 8 words.\n" +
        "- bullets: 2 to 4 items, each at most 12 words, parallel in structure, no numbering, no full paragraphs.\n" +
        "- highlight: one short takeaway, at most 15 words.\n" +
        "- notes: optional, 1 to 2 sentences the presenter could say.\n" +
        "- layout: one of baslik, iki_sutun, madde_listesi, ozet.\n" +
        "- When facts are given, use them; do not add new claims.\n" +
        "- Title and summary slides: no more than 3 bullets. Do not repeat the title inside the bullets."

    fun designSystem(lang: String): String = header(lang) + "\n\n" +
        "Role: Slide designer. Owned fields: layout, theme_variant, emphasis.\n" +
        "Task: Confirm or improve the rule suggestion for each slide.\n" +
        "Rules:\n" +
        "- layout is one of: baslik, iki_sutun, madde_listesi, ozet.\n" +
        "- theme_variant is one of: default, accent, minimal.\n" +
        "- Use iki_sutun only for 4 or more short bullets.\n" +
        "- emphasis is one of: none, title, highlight. Use highlight at most once per slide.\n" +
        "- Prefer the rule suggestion unless another choice is clearly better.\n" +
        "- You cannot change any text.\n" +
        "Output: JSON with key slides (array of {layout, emphasis, theme_variant}) in the same order and count as the slides."

    fun typographySystem(lang: String): String = header(lang) + "\n\n" +
        "Role: Typography and detail specialist. Owned fields: font_role, size_pt, spacing, decorations.\n" +
        "Task: Confirm or adjust the rule_based_suggestion.\n" +
        "Rules:\n" +
        "- Prefer the rule_based_suggestion unless it clearly causes poor readability.\n" +
        "- Size ranges: title 28 to 40 pt, body 16 to 24 pt, highlight 18 to 26 pt. Never below 16 pt for body text.\n" +
        "- If text does not fit, reduce size within the range first. Never shorten the text yourself.\n" +
        "- decorations: at most 2 from divider, accent_bar, highlight_box, numbered_badge, simple_icon."

    fun animationSystem(lang: String): String = header(lang) + "\n\n" +
        "Role: Animation specialist.\n" +
        "Allowed transitions: none, fade, push, wipe, zoom_subtle.\n" +
        "Allowed element presets: appear, fade_in, slide_in_left, slide_in_up, scale_in.\n" +
        "Rules:\n" +
        "- Choose only from the allowed lists. At most 2 different transitions in the whole deck.\n" +
        "- Title slide: fade only, no element animations. Summary slide: no element animations.\n" +
        "- Total animation time per slide must not exceed 3000 ms. Never animate every element."
}
