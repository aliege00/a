package com.slayt.uretici

/**
 * Model arka ucu sözleşmesi. Adım 1'de tek uygulama var: CPU.
 * GPU, NPU ve isteğe bağlı bulut sonraki adımlarda aynı arayüzle eklenir.
 */
interface InferenceBackend {
    val name: String

    /** Modeli yükler. fd bir GGUF dosyasını gösterir; dosya kopyalanmaz. */
    fun load(fd: Int, threads: Int, contextSize: Int): Boolean

    /**
     * Tek bir istek üretir. [schemaJson] boş değilse çıktı şemaya uymaya zorlanır.
     * Parçalar `onToken` ile gelir; ölçümler `metrics` dizisine yazılır.
     */
    fun generate(
        systemPrompt: String,
        userPrompt: String,
        schemaJson: String,
        maxTokens: Int,
        metrics: LongArray,
        onToken: (String) -> Unit,
    ): String?

    /** Süren üretimi durdurur; parçalı sonuç korunur. */
    fun cancel()

    /** Modeli ve bağlamı bellekten kaldırır. */
    fun close()
}

/** Bu derlemede bulunan hızlandırıcılar. CPU her zaman var; GPU deneyseldir ve bu derlemede yoktur. */
object BackendSupport {
    const val GPU_AVAILABLE = false
}

/** llama.cpp üzerinde yalnız CPU ile çalışan arka uç. */
class LlamaCpuBackend : InferenceBackend {
    override val name: String = "llama.cpp · CPU"

    private var handle: Long = 0L

    private val callback = object : TokenCallback {
        var sink: ((String) -> Unit)? = null
        override fun onToken(piece: String) {
            sink?.invoke(piece)
        }
    }

    override fun load(fd: Int, threads: Int, contextSize: Int): Boolean {
        close()
        handle = NativeLlama.loadModel(fd, threads, contextSize)
        return handle != 0L
    }

    override fun generate(
        systemPrompt: String,
        userPrompt: String,
        schemaJson: String,
        maxTokens: Int,
        metrics: LongArray,
        onToken: (String) -> Unit,
    ): String? {
        if (handle == 0L) return null
        callback.sink = onToken
        return try {
            NativeLlama.generate(handle, systemPrompt, userPrompt, schemaJson, maxTokens, metrics, callback)
        } finally {
            callback.sink = null
        }
    }

    override fun cancel() {
        NativeLlama.requestCancel()
    }

    override fun close() {
        if (handle != 0L) {
            NativeLlama.freeModel(handle)
            handle = 0L
        }
    }
}
