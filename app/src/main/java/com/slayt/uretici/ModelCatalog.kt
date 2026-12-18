package com.slayt.uretici

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import androidx.annotation.StringRes
import java.util.Locale

/** Uygulama içinden indirilebilen GGUF modeli. Lisans ve bütünlük bilgisi katalogda tutulur. */
data class CatalogModel(
    val id: String,
    val name: String,
    val fileName: String,
    val url: String,
    val sizeBytes: Long,
    val sha256: String,
    val license: String,
    @StringRes val noteRes: Int,
)

/**
 * Model kataloğu. Yalnız lisansı Apache 2.0 olan Qwen2.5 modelleri listelenir;
 * boyut ve SHA-256 değerleri Hugging Face deposundan alınmıştır.
 */
object ModelCatalog {
    const val LICENSE_APACHE = "Apache 2.0"

    val models: List<CatalogModel> = listOf(
        CatalogModel(
            id = "qwen2.5-0.5b",
            name = "Qwen2.5-0.5B-Instruct · Q4_K_M",
            fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
            url = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf",
            sizeBytes = 491_400_032L,
            sha256 = "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db",
            license = LICENSE_APACHE,
            noteRes = R.string.catalog_05b_note,
        ),
        CatalogModel(
            id = "qwen2.5-1.5b",
            name = "Qwen2.5-1.5B-Instruct · Q4_K_M",
            fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            url = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
            sizeBytes = 1_117_320_736L,
            sha256 = "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e",
            license = LICENSE_APACHE,
            noteRes = R.string.catalog_15b_note,
        ),
    )

    fun byId(id: String?): CatalogModel? = models.firstOrNull { it.id == id }
}

/** Çalışma modu. GPU deneyseldir; bu derlemede çalışmazsa CPU'ya düşer. */
enum class RunMode { AUTO, CPU, GPU }

/** Model dosyasının cihaz belleğine göre uyumluluk rozeti. */
enum class ModelFit { COMPATIBLE, BORDERLINE, TOO_LARGE }

/** Cihazın donanım özeti ve model önerisi. */
data class DeviceProfile(
    val deviceName: String,
    val androidVersion: String,
    val abi: String,
    val cores: Int,
    val totalRamBytes: Long,
    val freeStorageBytes: Long,
) {
    val ramGb: Double get() = totalRamBytes / GB

    /** 5 GiB ve üzeri RAM'de 1.5B, altında 0.5B önerilir. */
    val recommendedModelId: String get() = if (ramGb >= 5.0) "qwen2.5-1.5b" else "qwen2.5-0.5b"

    /** Dosya boyutunun toplam RAM'e oranına göre uyumluluk rozeti. */
    fun fit(sizeBytes: Long): ModelFit {
        val ratio = sizeBytes.toDouble() / totalRamBytes.coerceAtLeast(1)
        return when {
            ratio <= 0.45 -> ModelFit.COMPATIBLE
            ratio <= 0.65 -> ModelFit.BORDERLINE
            else -> ModelFit.TOO_LARGE
        }
    }

    companion object {
        private const val GB = 1024.0 * 1024.0 * 1024.0

        fun read(context: Context): DeviceProfile {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            val free = try {
                StatFs(context.filesDir.path).availableBytes
            } catch (_: Exception) {
                0L
            }
            return DeviceProfile(
                deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                androidVersion = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
                abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "—",
                cores = Runtime.getRuntime().availableProcessors(),
                totalRamBytes = info.totalMem,
                freeStorageBytes = free,
            )
        }
    }
}

/** Baytı okunur boyuta çevirir (ör. "1,12 GB"). */
fun formatBytes(bytes: Long): String {
    val locale = Locale.getDefault()
    return when {
        bytes >= 1_000_000_000L -> String.format(locale, "%.2f GB", bytes / 1_000_000_000.0)
        else -> String.format(locale, "%.0f MB", bytes / 1_000_000.0)
    }
}
