package com.slayt.uretici

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

/** Pil ve sıcaklık anlık görüntüsü. Sıcaklık pil sensöründendir (°C). */
data class ThermalInfo(
    val tempC: Double?,
    val batteryPercent: Int?,
    val charging: Boolean,
) {
    val lowBattery: Boolean
        get() = batteryPercent != null && batteryPercent <= DeviceHealth.LOW_BATTERY_PERCENT && !charging
}

/** Üretim başında/sonunda alınan pil, sıcaklık ve termal durum anlık görüntüsü. */
data class HealthSnapshot(
    val tempC: Double?,
    val batteryPercent: Int?,
    val thermalName: String?,
)

/** Isı ve pil izleme. Sıcak cihazda slaytlar arasında bekleme eklenir, düşük pilde uyarılır. */
object DeviceHealth {
    const val WARM_TEMP_C = 45.0
    const val HOT_TEMP_C = 48.0
    const val LOW_BATTERY_PERCENT = 15

    private const val EXTRA_LEVEL = "level"
    private const val EXTRA_SCALE = "scale"
    private const val EXTRA_TEMPERATURE = "temperature"
    private const val EXTRA_STATUS = "status"
    private const val EXTRA_PLUGGED = "plugged"

    /** Bu sıcaklıkta sonraki slayt öncesi beklenecek süre (ms). */
    fun cooldownMs(tempC: Double?): Long = when {
        tempC == null -> 0L
        tempC >= HOT_TEMP_C -> 10_000L
        tempC >= WARM_TEMP_C -> 5_000L
        else -> 0L
    }

    /** Bellek bilgisi: [0] boş bellek, [1] toplam bellek (bayt). Okunamazsa null. */
    fun memory(context: Context): LongArray? {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return null
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            longArrayOf(info.availMem, info.totalMem)
        } catch (_: Exception) {
            null
        }
    }

    /** Cihazın çip (SoC) adı; bilinmiyorsa boş döner. */
    fun socModel(): String {
        val soc = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else null
        val unknown = Build.UNKNOWN
        return soc?.takeIf { it.isNotBlank() && it != unknown }
            ?: Build.HARDWARE?.takeIf { it.isNotBlank() && it != unknown }
            ?: Build.BOARD.orEmpty()
    }

    /** Termal API durum adı; API 29 altında veya okunamazsa null. */
    private fun thermalName(context: Context): String? {
        if (Build.VERSION.SDK_INT < 29) return null
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return null
            when (pm.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "yok"
                PowerManager.THERMAL_STATUS_LIGHT -> "hafif"
                PowerManager.THERMAL_STATUS_MODERATE -> "orta"
                PowerManager.THERMAL_STATUS_SEVERE -> "ciddi"
                PowerManager.THERMAL_STATUS_CRITICAL -> "kritik"
                PowerManager.THERMAL_STATUS_EMERGENCY -> "acil"
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "kapanma"
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Ölçüm raporu için pil, pil sıcaklığı ve termal durumu tek seferde okur. */
    fun snapshot(context: Context): HealthSnapshot {
        val info = read(context)
        return HealthSnapshot(info.tempC, info.batteryPercent, thermalName(context))
    }

    /** Pil ve sıcaklık bilgisini okur; okunamazsa boş değer döner. */
    fun read(context: Context): ThermalInfo {
        return try {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (intent == null) return ThermalInfo(null, null, false)
            val tempRaw = intent.getIntExtra(EXTRA_TEMPERATURE, Int.MIN_VALUE)
            val tempC = if (tempRaw == Int.MIN_VALUE || tempRaw <= 0) null else tempRaw / 10.0
            val level = intent.getIntExtra(EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(EXTRA_SCALE, -1)
            val percent = if (level >= 0 && scale > 0) level * 100 / scale else null
            val plugged = intent.getIntExtra(EXTRA_PLUGGED, 0) != 0
            val status = intent.getIntExtra(EXTRA_STATUS, -1)
            val charging = plugged ||
                status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            ThermalInfo(tempC, percent, charging)
        } catch (_: Exception) {
            ThermalInfo(null, null, false)
        }
    }
}
