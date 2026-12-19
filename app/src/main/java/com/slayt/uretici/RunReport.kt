package com.slayt.uretici

import android.content.Context
import android.util.Base64
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Bir üretimin düz metin ölçüm raporu. */
data class RunReport(val timestamp: Long, val text: String)

/** Son 10 üretim raporunun kalıcı kaydı ve rapor metninin üretimi. */
object RunReports {
    private const val PREFS = "slayt_reports"
    private const val KEY = "reports"
    private const val MAX = 10

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): List<RunReport> = decode(prefs(context).getString(KEY, null))

    fun add(context: Context, report: RunReport): List<RunReport> {
        val next = (listOf(report) + load(context)).take(MAX)
        val raw = next.joinToString("\n") { r ->
            r.timestamp.toString() + ":" +
                Base64.encodeToString(r.text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
        prefs(context).edit().putString(KEY, raw).apply()
        return next
    }

    private fun decode(raw: String?): List<RunReport> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence().mapNotNull { line ->
            val i = line.indexOf(':')
            if (i <= 0) return@mapNotNull null
            val ts = line.substring(0, i).toLongOrNull() ?: return@mapNotNull null
            val text = runCatching {
                String(Base64.decode(line.substring(i + 1), Base64.NO_WRAP), Charsets.UTF_8)
            }.getOrNull() ?: return@mapNotNull null
            RunReport(ts, text)
        }.take(MAX).toList()
    }

    /** Rapor metnini düz metin olarak üretir; okunamayan değerler "okunamadı" yazılır. */
    fun build(
        context: Context,
        device: DeviceProfile?,
        modelName: String?,
        settings: AppSettings,
        metrics: Map<AgentId, AgentMetric>,
        status: String,
        slidesDone: Int,
        slidesTotal: Int,
        totalMs: Long,
        start: HealthSnapshot?,
        end: HealthSnapshot?,
        timeMs: Long = System.currentTimeMillis(),
    ): String {
        val loc = Locale.getDefault()
        val sb = StringBuilder()
        val time = SimpleDateFormat("dd.MM.yyyy HH:mm", loc).format(Date(timeMs))
        sb.append("=== Slayt üretim ölçümü · ").append(time).append(" ===\n")
        sb.append("Durum: ").append(status).append(" (").append(slidesDone).append("/").append(slidesTotal)
            .append(" slayt)\n")
        sb.append("Cihaz: ").append(device?.deviceName ?: "okunamadı").append("\n")
        sb.append("Çip: ").append(DeviceHealth.socModel().ifBlank { "okunamadı" }).append("\n")
        sb.append("Android: ").append(device?.androidVersion ?: "okunamadı").append("\n")
        sb.append("Toplam RAM: ")
            .append(device?.let { String.format(loc, "%.1f GB", it.ramGb) } ?: "okunamadı").append("\n")
        sb.append("Model dosyası: ").append(modelName ?: "seçilmedi").append("\n")
        sb.append("Kuantizasyon: ").append(quantizationOf(modelName)).append("\n")
        val profile = AgentProfile.entries.firstOrNull { p ->
            settings.agents == (p.agents - AgentId.ANIMATION) && settings.animationEnabled == p.animation
        }?.let { context.getString(it.labelRes) } ?: "Özel"
        sb.append("Aktif profil: ").append(profile).append("\n")
        val open = AgentId.entries.filter { settings.agentOn(it) }
            .joinToString(", ") { context.getString(it.titleRes) }
        sb.append("Açık ajanlar: ").append(open.ifEmpty { "yok" }).append("\n")
        sb.append("Planı kuralla yap: ").append(if (settings.planWithRules) "evet" else "hayır").append("\n")
        sb.append("Toplam üretim süresi: ").append(sec(loc, totalMs)).append(" sn\n")
        sb.append("Başlangıç: ").append(health(loc, start)).append("\n")
        sb.append("Bitiş: ").append(health(loc, end)).append("\n")
        sb.append("Ajan ölçümleri:\n")
        for (id in AgentId.entries) {
            val m = metrics[id]
            val name = context.getString(id.titleRes)
            if (m == null) {
                sb.append("- ").append(name).append(": 0 çağrı (çalışmadı)\n")
                continue
            }
            sb.append("- ").append(name).append(": ")
                .append(m.calls).append(" çağrı · ")
                .append(sec(loc, m.ms)).append(" sn · ")
                .append(m.tokens).append(" token · ")
                .append(m.peakRamMb).append(" MB · ")
                .append(m.ok).append(" başarı / ").append(m.fail).append(" hata")
            when (id) {
                AgentId.ORCHESTRATOR -> sb.append(" (plan çağrısı: ").append(sec(loc, m.lastMs)).append(" sn)")
                AgentId.WRITER -> {
                    val avg = if (m.calls > 0) m.ms / 1000.0 / m.calls else 0.0
                    sb.append(" (slayt başına ort. ")
                        .append(String.format(loc, "%.1f", avg))
                        .append(" sn, son ")
                        .append(sec(loc, m.lastMs))
                        .append(" sn)")
                }
                else -> {}
            }
            sb.append("\n")
        }
        return sb.toString().trimEnd()
    }

    private fun sec(loc: Locale, ms: Long): String = String.format(loc, "%.1f", ms / 1000.0)

    private fun health(loc: Locale, h: HealthSnapshot?): String {
        val battery = h?.batteryPercent?.let { "%$it" } ?: "okunamadı"
        val temp = h?.tempC?.let { String.format(loc, "%.1f°C", it) } ?: "okunamadı"
        val thermal = h?.thermalName ?: "okunamadı"
        return "pil $battery · sıcaklık $temp · termal $thermal"
    }

    /** Model dosya adından kuantizasyonu çıkarır (ör. Q4_K_M). */
    fun quantizationOf(modelName: String?): String {
        if (modelName.isNullOrBlank()) return "bilinmiyor"
        val m = Regex("Q\\d(_[A-Z0-9]+)+", RegexOption.IGNORE_CASE).find(modelName) ?: return "bilinmiyor"
        return m.value.uppercase(Locale.ROOT)
    }
}
