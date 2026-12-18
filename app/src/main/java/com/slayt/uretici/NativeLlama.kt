package com.slayt.uretici

/** Tek bir üretilen parçayı (token metni) alır. Üretim iş parçacığından çağrılır. */
interface TokenCallback {
    fun onToken(piece: String)
}

/**
 * llama.cpp JNI köprüsü. Adım 1: yalnız CPU, arm64-v8a.
 * Arayüz: NativeLlama.kt -> slayt_jni.cpp
 */
object NativeLlama {
    init {
        System.loadLibrary("slayt")
    }

    /**
     * Modeli açık bir dosya tanımlayıcısından yükler. Dosya kopyalanmaz.
     * Tanımlayıcının sahipliği yerel koda geçer.
     * @return oturum tutamacı; hata olursa 0
     */
    external fun loadModel(fd: Int, threads: Int, contextSize: Int): Long

    /**
     * Tek bir istek üretir. [schemaJson] boş değilse çıktı bu JSON şemasına uymaya zorlanır.
     * metrics[0] ilk token (ms), [1] toplam (ms), [2] istem (ms), [3] üretilen token,
     * [4] durum: 0 tamam, 1 iptal, 2 hata
     */
    external fun generate(
        handle: Long,
        systemPrompt: String,
        userPrompt: String,
        schemaJson: String,
        maxTokens: Int,
        metrics: LongArray,
        callback: TokenCallback?,
    ): String?

    /** Süren üretimi durdurur. */
    external fun requestCancel()

    external fun freeModel(handle: Long)
}
