package com.slayt.uretici

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.OutputStream

enum class Phase {
    IDLE,
    LOADING_MODEL,
    SUMMARIZING,
    DRAFTING,
    GENERATING_SLIDES,
    DONE,
    CANCELLED,
    LOAD_FAILED,
    ERROR,
}

/** Bir üretim oturumunun ölçümleri; tüm model çağrılarının toplamı. */
data class Metrics(
    val loadMs: Long? = null,
    val promptMs: Long? = null,
    val firstTokenMs: Long? = null,
    val totalMs: Long? = null,
    val genTokens: Int? = null,
    val tokensPerSec: Double? = null,
    val retries: Int = 0,
    val fallbacks: Int = 0,
    val threads: Int = 4,
)

data class PresentationUiState(
    val modelUri: String? = null,
    val modelName: String? = null,
    val input: String = "",
    val running: Boolean = false,
    val modelLoaded: Boolean = false,
    val phase: Phase = Phase.IDLE,
    val presentationTitle: String? = null,
    val slides: List<Slide> = emptyList(),
    val pages: List<FittedSlide> = emptyList(),
    val slideCurrent: Int = 0,
    val slideTotal: Int = 0,
    val liveOutput: String = "",
    val errorDetail: String? = null,
    val exporting: Boolean = false,
    val exportMessage: String? = null,
    val metrics: Metrics = Metrics(),
)

data class ChatMessage(val fromUser: Boolean, val text: String)

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val input: String = "",
    val running: Boolean = false,
    val liveOutput: String = "",
    val errorDetail: String? = null,
)

class PresentationViewModel(application: Application) : AndroidViewModel(application) {

    private val app: Application = application
    private val prefs = application.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val backend: InferenceBackend = LlamaCpuBackend()

    /** Şu an belleğe yüklü modelin URI'si; yüklü değilse null. */
    private var loadedUri: String? = null
    private var cancelRequested = false

    private val _state = MutableStateFlow(
        PresentationUiState(
            modelUri = prefs.getString(KEY_URI, null),
            modelName = prefs.getString(KEY_NAME, null),
            input = app.getString(R.string.input_default),
        )
    )
    val state: StateFlow<PresentationUiState> = _state.asStateFlow()

    private val _chat = MutableStateFlow(ChatUiState())
    val chat: StateFlow<ChatUiState> = _chat.asStateFlow()

    fun onInputChange(value: String) {
        _state.update { it.copy(input = value) }
    }

    /** Dosya seçiciden gelen model URI'sini kaydeder; kalıcı okuma izni alır. */
    fun selectModel(uri: Uri) {
        try {
            app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // Bazı sağlayıcılar kalıcı izin vermez; oturum boyunca çalışır.
        }
        val name = displayName(uri) ?: uri.lastPathSegment ?: "model.gguf"
        val uriStr = uri.toString()

        if (loadedUri != null && loadedUri != uriStr) {
            backend.close()
            loadedUri = null
        }
        prefs.edit().putString(KEY_URI, uriStr).putString(KEY_NAME, name).apply()

        _state.update {
            it.copy(
                modelUri = uriStr,
                modelName = name,
                modelLoaded = loadedUri == uriStr,
            ).clearedRun()
        }
    }

    /** Modeli yükler (gerekirse), taslak üretir, sonra slaytları tek tek üretir. */
    fun run() {
        val s = _state.value
        val uriStr = s.modelUri
        if (s.running || _chat.value.running) return
        if (uriStr == null) {
            _state.update { it.copy(phase = Phase.ERROR, errorDetail = "model seçilmedi") }
            return
        }
        val input = s.input.trim().ifEmpty { app.getString(R.string.input_default) }
        val threads = threads()

        _state.update {
            it.clearedRun().copy(
                running = true,
                phase = Phase.LOADING_MODEL,
                metrics = Metrics(threads = threads),
            )
        }
        cancelRequested = false

        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!ensureModelLoaded(uriStr, threads)) return@launch

                val usage = Usage()

                // 1) Uzun notları parçala ve özetle
                val chunks = SlidePipeline.chunkText(input)
                var condensed = input
                if (chunks.size > 1) {
                    _state.update { it.copy(phase = Phase.SUMMARIZING) }
                    val sb = StringBuilder(chunks[0])
                    for (chunk in chunks.drop(1).take(SlidePipeline.MAX_CHUNKS - 1)) {
                        val res = call(
                            system = SlidePipeline.summarySystem(),
                            user = SlidePipeline.summaryUser(SlidePipeline.truncate(chunk, SlidePipeline.CHUNK_CHARS)),
                            schema = "",
                            maxTokens = SlidePipeline.SUMMARY_TOKENS,
                            usage = usage,
                        )
                        if (res.cancelled) break
                        val summary = res.text?.trim().orEmpty()
                        val text = if (summary.isNotEmpty()) SlidePipeline.truncate(summary, 260)
                        else SlidePipeline.truncate(chunk, 200)
                        sb.append("\n- ").append(text)
                    }
                    condensed = sb.toString()
                }

                // 2) Taslak (başlık + slayt başlıkları)
                if (!cancelRequested) _state.update { it.copy(phase = Phase.DRAFTING) }
                val outline = if (cancelRequested) SlidePipeline.fallbackOutline(condensed)
                else generateOutline(condensed, usage)

                // 3) Slayt slayt üretim
                val produced = mutableListOf<Slide>()
                if (!cancelRequested) {
                    _state.update {
                        it.copy(
                            phase = Phase.GENERATING_SLIDES,
                            presentationTitle = outline.title,
                            slideTotal = outline.items.size,
                        )
                    }
                    for ((index, item) in outline.items.withIndex()) {
                        if (cancelRequested) break
                        _state.update { it.copy(slideCurrent = index + 1) }
                        val slide = generateSlide(condensed, outline, index, produced.map { it.title }, usage)
                        if (cancelRequested) break
                        produced.add(slide)
                        val pages = SlideLayouter.layout(produced)
                        _state.update { it.copy(slides = produced.toList(), pages = pages) }
                    }
                }

                finish(if (cancelRequested) Phase.CANCELLED else Phase.DONE, usage, produced)
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        running = false,
                        phase = Phase.ERROR,
                        errorDetail = t.message ?: t.javaClass.simpleName,
                    )
                }
            }
        }
    }

    /** Model bellekte değilse yükler. Yükleme başarısızsa durumu yazar ve false döner. */
    private fun ensureModelLoaded(uriStr: String, threads: Int): Boolean {
        if (loadedUri == uriStr) return true

        val pfd = app.contentResolver.openFileDescriptor(Uri.parse(uriStr), "r")
            ?: throw IllegalStateException("Dosya açılamadı")
        val fd = pfd.detachFd()

        val t0 = SystemClock.elapsedRealtime()
        val ok = backend.load(fd, threads, CONTEXT_SIZE)
        val loadMs = SystemClock.elapsedRealtime() - t0

        if (!ok) {
            _state.update {
                it.copy(
                    running = false,
                    phase = Phase.LOAD_FAILED,
                    metrics = it.metrics.copy(loadMs = loadMs),
                )
            }
            return false
        }
        loadedUri = uriStr
        _state.update {
            it.copy(
                modelLoaded = true,
                metrics = it.metrics.copy(loadMs = loadMs),
            )
        }
        return true
    }

    private suspend fun generateOutline(input: String, usage: Usage): Outline =
        generateWithRetry(
            system = SlidePipeline.outlineSystem(),
            user = SlidePipeline.outlineUser(input),
            schema = SlideSchemas.OUTLINE,
            maxTokens = SlidePipeline.OUTLINE_TOKENS,
            usage = usage,
            fallback = { SlidePipeline.fallbackOutline(input) },
            parse = { SlidePipeline.parseOutline(it) },
        )

    private suspend fun generateSlide(
        input: String,
        outline: Outline,
        index: Int,
        previousTitles: List<String>,
        usage: Usage,
    ): Slide {
        val item = outline.items[index]
        val number = index + 1
        val notes = SlidePipeline.truncate(input, 1400)
        return generateWithRetry(
            system = SlidePipeline.slideSystem(),
            user = SlidePipeline.slideUser(outline.title, outline, index, notes, previousTitles),
            schema = SlideSchemas.SLIDE,
            maxTokens = SlidePipeline.SLIDE_TOKENS,
            usage = usage,
            fallback = { SlidePipeline.fallbackSlide(item, number, input) },
            parse = { SlidePipeline.parseSlide(it, number) },
        )
    }

    /**
     * Şemalı bir istek üretir ve [parse] ile çözümler. Sonuç geçersizse bir kez daha dener;
     * yine olmazsa [fallback] döner. Deneme ve yedek sayıları ölçüme yazılır.
     */
    private suspend fun <T> generateWithRetry(
        system: String,
        user: String,
        schema: String,
        maxTokens: Int,
        usage: Usage,
        fallback: () -> T,
        parse: (String) -> T?,
    ): T {
        for (attempt in 0 until 2) {
            val res = call(
                system = system,
                user = if (attempt == 0) user else user + SlidePipeline.RETRY_NOTE,
                schema = schema,
                maxTokens = maxTokens,
                usage = usage,
            )
            if (res.cancelled) return fallback()
            val parsed = res.text?.let(parse)
            if (parsed != null) return parsed
            usage.retries++
            _state.update { it.copy(metrics = it.metrics.copy(retries = usage.retries)) }
        }
        usage.fallbacks++
        _state.update { it.copy(metrics = it.metrics.copy(fallbacks = usage.fallbacks)) }
        return fallback()
    }

    private data class CallResult(val text: String?, val cancelled: Boolean)

    private class Usage {
        var promptMs = 0L
        var totalMs = 0L
        var genTokens = 0
        var firstTokenMs: Long? = null
        var evalMs = 0L
        var retries = 0
        var fallbacks = 0
    }

    /** Tek bir model çağrısı yapar ve ölçümleri biriktirir. */
    private fun call(
        system: String,
        user: String,
        schema: String,
        maxTokens: Int,
        usage: Usage,
    ): CallResult {
        _state.update { it.copy(liveOutput = "") }
        val metrics = LongArray(5)
        val text = backend.generate(system, user, schema, maxTokens, metrics) { piece ->
            _state.update { it.copy(liveOutput = it.liveOutput + piece) }
        }
        val code = metrics[4].toInt()
        if (metrics[1] > 0) {
            usage.promptMs += metrics[2]
            usage.totalMs += metrics[1]
            usage.genTokens += metrics[3].toInt()
            val first = metrics[0]
            if (first > 0 && usage.firstTokenMs == null) usage.firstTokenMs = first
            usage.evalMs += (metrics[1] - first).coerceAtLeast(0)
            _state.update {
                it.copy(
                    metrics = it.metrics.copy(
                        promptMs = usage.promptMs,
                        totalMs = usage.totalMs,
                        genTokens = usage.genTokens,
                        firstTokenMs = usage.firstTokenMs,
                        tokensPerSec = if (usage.genTokens > 1 && usage.evalMs > 0) {
                            usage.genTokens * 1000.0 / usage.evalMs
                        } else it.metrics.tokensPerSec,
                    )
                )
            }
        }
        return when (code) {
            2 -> throw IllegalStateException("üretim sırasında hata oluştu")
            1 -> {
                cancelRequested = true
                CallResult(null, true)
            }
            else -> {
                if (cancelRequested) CallResult(null, true) else CallResult(text, false)
            }
        }
    }

    private fun finish(phase: Phase, usage: Usage, slides: List<Slide>) {
        _state.update {
            it.copy(
                running = false,
                phase = phase,
                slides = slides,
                pages = SlideLayouter.layout(slides),
                liveOutput = "",
                metrics = it.metrics.copy(retries = usage.retries, fallbacks = usage.fallbacks),
            )
        }
    }

    fun cancel() {
        cancelRequested = true
        backend.cancel()
    }

    // ---- Dışa aktarma ----

    fun exportPdf(uri: Uri) = export(uri) { out, pages -> PdfExporter.write(pages, out) }

    fun exportPptx(uri: Uri) = export(uri) { out, pages -> PptxExporter.write(pages, out) }

    private fun export(uri: Uri, writer: (OutputStream, List<FittedSlide>) -> Unit) {
        val pages = _state.value.pages
        if (pages.isEmpty() || _state.value.exporting) return
        _state.update { it.copy(exporting = true, exportMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val message = try {
                val out = app.contentResolver.openOutputStream(uri) ?: error("dosya açılamadı")
                out.use { writer(it, pages) }
                app.getString(R.string.export_done)
            } catch (t: Throwable) {
                app.getString(R.string.export_failed, t.message ?: t.javaClass.simpleName)
            }
            _state.update { it.copy(exporting = false, exportMessage = message) }
        }
    }

    // ---- Sohbet ----

    fun onChatInputChange(value: String) {
        _chat.update { it.copy(input = value) }
    }

    fun sendChat() {
        val text = _chat.value.input.trim()
        val uriStr = _state.value.modelUri
        if (text.isEmpty() || _chat.value.running || _state.value.running) return
        if (uriStr == null) {
            _chat.update { it.copy(errorDetail = "model seçilmedi") }
            return
        }
        cancelRequested = false
        _chat.update {
            it.copy(
                input = "",
                running = true,
                liveOutput = "",
                errorDetail = null,
                messages = it.messages + ChatMessage(fromUser = true, text = text),
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!ensureModelLoaded(uriStr, threads())) {
                    _chat.update {
                        it.copy(running = false, errorDetail = app.getString(R.string.status_load_failed))
                    }
                    return@launch
                }
                val transcript = chatTranscript(_chat.value.messages)
                val metrics = LongArray(5)
                val reply = backend.generate(CHAT_SYSTEM, transcript, "", CHAT_TOKENS, metrics) { piece ->
                    _chat.update { it.copy(liveOutput = it.liveOutput + piece) }
                }
                val code = metrics[4].toInt()
                val partial = _chat.value.liveOutput.trim()
                if (code == 2) throw IllegalStateException("üretim sırasında hata oluştu")
                val answer = (reply?.trim().orEmpty()).ifEmpty { partial }
                _chat.update {
                    it.copy(
                        running = false,
                        liveOutput = "",
                        messages = if (answer.isNotEmpty()) it.messages + ChatMessage(false, answer) else it.messages,
                    )
                }
            } catch (t: Throwable) {
                _chat.update {
                    it.copy(
                        running = false,
                        liveOutput = "",
                        errorDetail = t.message ?: t.javaClass.simpleName,
                    )
                }
            }
        }
    }

    fun cancelChat() {
        cancelRequested = true
        backend.cancel()
    }

    /** Bütçeye sığan son mesajları tek bir sohbet metnine yazar. Sığmayan mesajın tamamı atlanır. */
    private fun chatTranscript(messages: List<ChatMessage>): String {
        val kept = mutableListOf<String>()
        var chars = "Conversation:\n".length
        for (m in messages.asReversed()) {
            val line = (if (m.fromUser) "User: " else "Assistant: ") + m.text.trim() + "\n"
            if (chars + line.length > CHAT_BUDGET_CHARS) continue
            kept.add(line)
            chars += line.length
        }
        kept.reverse()
        return buildString {
            append("Conversation:\n")
            kept.forEach { append(it) }
            append("Assistant:")
        }
    }

    private fun threads(): Int = minOf(4, Runtime.getRuntime().availableProcessors()).coerceAtLeast(1)

    private fun displayName(uri: Uri): String? {
        return try {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun onCleared() {
        backend.close()
        super.onCleared()
    }

    private companion object {
        const val PREFS = "slayt_proto"
        const val KEY_URI = "model_uri"
        const val KEY_NAME = "model_name"
        const val CONTEXT_SIZE = 2048
        const val CHAT_TOKENS = 320
        const val CHAT_BUDGET_CHARS = 3000
        const val CHAT_SYSTEM =
            "You are a helpful, concise assistant in a chat. Answer in the same language as the user's message. " +
                "Keep answers short and direct, at most 3 short sentences. Do not use markdown."
    }
}

/** Üretim sonuçlarını ve hatayı sıfırlar; model seçimi ve girdi korunur. */
private fun PresentationUiState.clearedRun(): PresentationUiState = copy(
    running = false,
    phase = Phase.IDLE,
    presentationTitle = null,
    slides = emptyList(),
    pages = emptyList(),
    slideCurrent = 0,
    slideTotal = 0,
    liveOutput = "",
    errorDetail = null,
    exporting = false,
    exportMessage = null,
    metrics = Metrics(),
)
