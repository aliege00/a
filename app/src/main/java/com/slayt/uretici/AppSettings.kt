package com.slayt.uretici

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class FontMode { SAMSUNG, DEVICE, CUSTOM }

data class AppSettings(
    val internetEnabled: Boolean = false,
    val themeId: String = "default",
    val customPrimary: Long = 0xFF2F7DF6,
    val customBackground: Long = 0xFF000000,
    val customSurface: Long = 0xFF0E2A52,
    val fontMode: FontMode = FontMode.SAMSUNG,
    val customFontPath: String? = null,
    val customFontName: String? = null,
    /** Açık ajanlar (Orkestratör her zaman açık). */
    val agents: Set<AgentId> = AgentProfile.BALANCED.agents,
    /** Animasyon ana anahtarı; kapalıyken Animasyon ajanı pasif. */
    val animationEnabled: Boolean = false,
    /** Plan çağrısını LLM yerine kuralla yap. */
    val planWithRules: Boolean = false,
) {
    /** Bir ajan şu an çalışır mı. */
    fun agentOn(id: AgentId): Boolean = when {
        id.core -> true
        id == AgentId.ANIMATION -> animationEnabled
        else -> id in agents
    }
}

/** Kalıcı ayarlar: internet erişimi, tema ve yazı tipi. */
object AppSettingsStore {
    private const val PREFS = "slayt_settings"
    private const val KEY_INTERNET = "internet"
    private const val KEY_THEME = "theme_id"
    private const val KEY_CUSTOM_PRIMARY = "custom_primary"
    private const val KEY_CUSTOM_BG = "custom_bg"
    private const val KEY_CUSTOM_SURFACE = "custom_surface"
    private const val KEY_FONT_MODE = "font_mode"
    private const val KEY_FONT_PATH = "font_path"
    private const val KEY_FONT_NAME = "font_name"
    private const val KEY_AGENTS = "agents"
    private const val KEY_ANIMATION = "animation"
    private const val KEY_PLAN_RULES = "plan_rules"
    private const val LOW_RAM_BYTES = 6L * 1024 * 1024 * 1024

    private var prefs: SharedPreferences? = null
    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs = p
            val mode = runCatching { FontMode.valueOf(p.getString(KEY_FONT_MODE, null) ?: "") }
                .getOrDefault(FontMode.SAMSUNG)
            // Düşük RAM'li cihazda varsayılan Hızlı profil, diğerlerinde Dengeli.
            val lowRam = runCatching {
                DeviceProfile.read(context.applicationContext).totalRamBytes < LOW_RAM_BYTES
            }.getOrDefault(false)
            val defaultProfile = if (lowRam) AgentProfile.FAST else AgentProfile.BALANCED
            val savedAgents = p.getString(KEY_AGENTS, null)
            val agents = if (savedAgents != null) {
                savedAgents.split(",").mapNotNull { AgentId.fromKey(it) }.toSet()
            } else defaultProfile.agents
            _settings.value = AppSettings(
                internetEnabled = p.getBoolean(KEY_INTERNET, false),
                themeId = p.getString(KEY_THEME, "default") ?: "default",
                customPrimary = p.getLong(KEY_CUSTOM_PRIMARY, 0xFF2F7DF6),
                customBackground = p.getLong(KEY_CUSTOM_BG, 0xFF000000),
                customSurface = p.getLong(KEY_CUSTOM_SURFACE, 0xFF0E2A52),
                fontMode = mode,
                customFontPath = p.getString(KEY_FONT_PATH, null),
                customFontName = p.getString(KEY_FONT_NAME, null),
                agents = agents,
                animationEnabled = p.getBoolean(KEY_ANIMATION, false),
                planWithRules = p.getBoolean(KEY_PLAN_RULES, false),
            )
        }
    }

    fun setInternet(enabled: Boolean) {
        val p = prefs ?: return
        p.edit().putBoolean(KEY_INTERNET, enabled).apply()
        _settings.value = _settings.value.copy(internetEnabled = enabled)
    }

    fun setTheme(id: String) {
        val p = prefs ?: return
        p.edit().putString(KEY_THEME, id).apply()
        _settings.value = _settings.value.copy(themeId = id)
    }

    fun setCustomTheme(primary: Long, background: Long, surface: Long) {
        val p = prefs ?: return
        p.edit()
            .putString(KEY_THEME, CUSTOM_THEME_ID)
            .putLong(KEY_CUSTOM_PRIMARY, primary)
            .putLong(KEY_CUSTOM_BG, background)
            .putLong(KEY_CUSTOM_SURFACE, surface)
            .apply()
        _settings.value = _settings.value.copy(
            themeId = CUSTOM_THEME_ID,
            customPrimary = primary,
            customBackground = background,
            customSurface = surface,
        )
    }

    /** Bir ajanı açar/kapatır. Orkestratör kapatılamaz; Animasyon ana anahtarı kullanır. */
    fun setAgentEnabled(id: AgentId, enabled: Boolean) {
        val p = prefs ?: return
        if (id.core) return
        if (id == AgentId.ANIMATION) {
            p.edit().putBoolean(KEY_ANIMATION, enabled).apply()
            _settings.value = _settings.value.copy(animationEnabled = enabled)
            return
        }
        val next = if (enabled) _settings.value.agents + id else _settings.value.agents - id
        p.edit().putString(KEY_AGENTS, next.joinToString(",") { it.key }).apply()
        _settings.value = _settings.value.copy(agents = next)
    }

    /** Profil seçer: ajanları ve animasyon ana anahtarını ayarlar. */
    fun setProfile(profile: AgentProfile) {
        val p = prefs ?: return
        val agents = profile.agents - AgentId.ANIMATION
        p.edit()
            .putString(KEY_AGENTS, agents.joinToString(",") { it.key })
            .putBoolean(KEY_ANIMATION, profile.animation)
            .apply()
        _settings.value = _settings.value.copy(agents = agents, animationEnabled = profile.animation)
    }

    fun setPlanWithRules(enabled: Boolean) {
        val p = prefs ?: return
        p.edit().putBoolean(KEY_PLAN_RULES, enabled).apply()
        _settings.value = _settings.value.copy(planWithRules = enabled)
    }

    fun setFontMode(mode: FontMode) {
        val p = prefs ?: return
        if (mode == FontMode.CUSTOM && _settings.value.customFontPath == null) return
        p.edit().putString(KEY_FONT_MODE, mode.name).apply()
        _settings.value = _settings.value.copy(fontMode = mode)
    }

    fun setCustomFont(path: String, name: String) {
        val p = prefs ?: return
        p.edit()
            .putString(KEY_FONT_PATH, path)
            .putString(KEY_FONT_NAME, name)
            .putString(KEY_FONT_MODE, FontMode.CUSTOM.name)
            .apply()
        _settings.value = _settings.value.copy(
            fontMode = FontMode.CUSTOM,
            customFontPath = path,
            customFontName = name,
        )
    }

    const val CUSTOM_THEME_ID = "custom"
}
