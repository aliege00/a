package com.slayt.uretici

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import java.io.OutputStream
import java.net.HttpURLConnection
import kotlin.math.roundToInt

enum class Phase {
    IDLE,
    LOADING_MODEL,
    RESEARCHING,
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

enum class DownloadPhase { DOWNLOADING, VERIFYING }

/** Süren model indirmesi. */
data class DownloadState(
    val modelId: String,
    val doneBytes: Long,
    val phase: DownloadPhase,
)

data class PresentationUiState(
    val modelUri: String? = null,
    val modelName: String? = null,
    val modelSizeBytes: Long? = null,
    val device: DeviceProfile? = null,
    val mode: RunMode = RunMode.AUTO,
    val backendName: String = "",
    val modeNotice: String? = null,
    val downloadedIds: Set<String> = emptySet(),
    val download: DownloadState? = null,
    val modelMessage: String? = null,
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
    val regeneratingIndex: Int? = null,
    /** Önizleme ve düzenleme sayfası açık mı. */
    val editorOpen: Boolean = false,
    /** AI düzenlemesi sürerken gösterilen kısa durum yazısı. */
    val aiBusyLabel: String? = null,
    /** Tek ajan çalıştırmasının sonuç yazısı (düzenleyicide gösterilir). */
    val agentResult: String? = null,
    /** Diske kaydedilmiş yarım kalan üretim; devam ettirilebilir. */
    val resume: Checkpoint? = null,
    /** Pil ve pil sıcaklığı anlık görüntüsü. */
    val thermal: ThermalInfo? = null,
    val activity: List<ActivityEntry> = emptyList(),
    val metrics: Metrics = Metrics(),
    /** İnternet araştırması: plan, kaynaklar ve indirilen fotoğraflar. */
    val researchPlan: List<String> = emptyList(),
    val researchSources: List<ResearchSource> = emptyList(),
    val researchImages: List<String> = emptyList(),
    val fontMessage: String? = null,
    /** Ajan başına çalışma, token, süre ve RAM ölçümleri. */
    val agentMetrics: Map<AgentId, AgentMetric> = emptyMap(),
    /** Son üretimlerin ölçüm raporları; en yeni başta, en çok 10 kayıt. */
    val reports: List<RunReport> = emptyList(),
    /** Son üretimin toplam süresi (ms). */
    val lastRunMs: Long? = null,
    /** Son üretimin başlangıç pil/sıcaklık anlık görüntüsü. */
    val startHealth: HealthSnapshot? = null,
)

data class ChatMessage(val fromUser: Boolean, val text: String)

enum class ActivityStatus { RUNNING, DONE, NOTE, WARN }

enum class ActivityKind { INFO, RESEARCH, OUTLINE, SLIDE }

/** Canlı çalışma akışındaki tek adım. */
data class ActivityEntry(
    val id: Int,
    val text: String,
    val status: ActivityStatus,
    val kind: ActivityKind = ActivityKind.INFO,
)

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
    private var lastNotes: String = ""
    private var activityId = 0
    private val modelsDir: File = File(app.filesDir, MODELS_DIR)
    private var downloadJob: Job? = null
    @Volatile private var downloadCancelled = false
    @Volatile private var downloadConnection: HttpURLConnection? = null
    @Volatile private var workActive = false
    private var lowBatteryNoted = false
    private var runStartElapsed = 0L
    private var runStartHealth: HealthSnapshot? = null

    private val _state = MutableStateFlow(
        PresentationUiState(
            modelUri = prefs.getString(KEY_URI, null),
            modelName = prefs.getString(KEY_NAME, null),
            modelSizeBytes = prefs.getLong(KEY_SIZE, -1L).takeIf { it > 0 },
            device = DeviceProfile.read(app),
            mode = savedMode(),
            backendName = backend.name,
            downloadedIds = scanDownloaded(),
            thermal = DeviceHealth.read(app),
            input = app.getString(R.string.input_default),
            reports = RunReports.load(app),
        )
    )
    val state: StateFlow<PresentationUiState> = _state.asStateFlow()

    private val _chat = MutableStateFlow(ChatUiState())
    val chat: StateFlow<ChatUiState> = _chat.asStateFlow()

    init {
        // Silinmiş indirilmiş model kayıtlıysa seçimi temizle.
        val uri = _state.value.modelUri
        if (uri != null && uri.startsWith("file:")) {
            val path = Uri.parse(uri).path
            if (path == null || !File(path).exists()) {
                prefs.edit().remove(KEY_URI).remove(KEY_NAME).remove(KEY_SIZE).apply()
                _state.update { it.copy(modelUri = null, modelName = null, modelSizeBytes = null) }
            }
        }

        // Önceki oturumdan yarım kalan üretim varsa slaytları geri yükle.
        val cp = CheckpointStore.load(app.filesDir)
        if (cp != null && cp.resumable) {
            _state.update {
                it.copy(
                    presentationTitle = cp.outline.title,
                    slides = cp.slides,
                    pages = SlideLayouter.layout(cp.slides),
                    slideCurrent = cp.slides.size,
                    slideTotal = cp.outline.items.size,
                    resume = cp,
                )
            }
        } else {
            CheckpointStore.clear(app.filesDir)
        }
    }

    fun onInputChange(value: String) {
        _state.update { it.copy(input = value) }
    }

    /** Dosya seçiciden gelen model URI'sini kaydeder; kalıcı okuma izni alır. */
    fun selectModel(uri: Uri) {
        if (busy()) return
        if (uri.scheme == "content") {
            try {
                app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // Bazı sağlayıcılar kalıcı izin vermez; oturum boyunca çalışır.
            }
        }
        val name = displayName(uri) ?: uri.lastPathSegment ?: "model.gguf"
        applySelection(uri.toString(), name, fileSize(uri))
    }

    /** Model seçimini kaydeder ve önceki üretim sonuçlarını temizler. */
    private fun applySelection(uriStr: String, name: String, sizeBytes: Long?) {
        if (busy()) return
        if (loadedUri != null && loadedUri != uriStr) {
            backend.close()
            loadedUri = null
        }
        prefs.edit().putString(KEY_URI, uriStr).putString(KEY_NAME, name).putLong(KEY_SIZE, sizeBytes ?: -1L).apply()
        CheckpointStore.clear(app.filesDir)

        _state.update {
            it.copy(
                modelUri = uriStr,
                modelName = name,
                modelSizeBytes = sizeBytes,
                modelLoaded = loadedUri == uriStr,
                modelMessage = null,
            ).clearedRun()
        }
    }

    /** Çalışma modunu kaydeder; yeni arka uç bir sonraki model yüklemesinde devreye girer. */
    fun setMode(mode: RunMode) {
        if (_state.value.mode == mode || busy()) return
        prefs.edit().putString(KEY_MODE, mode.name).apply()
        backend.close()
        loadedUri = null
        _state.update { it.copy(mode = mode, modelLoaded = false, modeNotice = null) }
    }

    /** Katalogdan indirilmiş bir modeli seçer. */
    fun selectCatalogModel(modelId: String) {
        val model = ModelCatalog.byId(modelId) ?: return
        val file = ModelDownloader.file(modelsDir, model)
        if (!file.exists() || file.length() != model.sizeBytes) return
        applySelection(Uri.fromFile(file).toString(), model.fileName, model.sizeBytes)
    }

    /** Katalog modelini indirir; bitince SHA-256 doğrulanır ve model seçilir. */
    fun downloadModel(modelId: String) {
        val model = ModelCatalog.byId(modelId) ?: return
        if (_state.value.download != null || busy()) return
        val target = ModelDownloader.file(modelsDir, model)
        if (target.exists() && target.length() == model.sizeBytes) {
            _state.update { it.copy(downloadedIds = it.downloadedIds + modelId) }
            selectCatalogModel(modelId)
            return
        }

        val part = ModelDownloader.partFile(modelsDir, model)
        val existing = if (part.exists()) part.length() else 0L
        val needed = (model.sizeBytes - existing).coerceAtLeast(0) + STORAGE_MARGIN
        val profile = DeviceProfile.read(app)
        if (profile.freeStorageBytes < needed) {
            _state.update {
                it.copy(
                    device = profile,
                    modelMessage = app.getString(
                        R.string.download_storage_error,
                        formatBytes(needed),
                        formatBytes(profile.freeStorageBytes),
                    ),
                )
            }
            return
        }

        downloadCancelled = false
        _state.update {
            it.copy(
                device = profile,
                download = DownloadState(modelId, existing, DownloadPhase.DOWNLOADING),
                modelMessage = null,
            )
        }
        startWork(app.getString(R.string.notif_downloading, model.name), 0)
        downloadJob = viewModelScope.launch(Dispatchers.IO) {
            var succeeded = false
            var lastBucket = -1
            try {
                ModelDownloader.download(
                    url = model.url,
                    target = target,
                    expectedSize = model.sizeBytes,
                    expectedSha256 = model.sha256,
                    isCancelled = { downloadCancelled },
                    onConnection = { downloadConnection = it },
                    onProgress = { bytes ->
                        _state.update { s ->
                            if (s.download?.modelId == modelId) {
                                s.copy(download = DownloadState(modelId, bytes, DownloadPhase.DOWNLOADING))
                            } else s
                        }
                        val bucket = ((bytes * 100) / model.sizeBytes.coerceAtLeast(1)).toInt() / 5
                        if (bucket != lastBucket) {
                            lastBucket = bucket
                            updateWork(app.getString(R.string.notif_downloading_progress, model.name, bucket * 5), bucket * 5)
                        }
                    },
                    onVerifying = {
                        _state.update { s ->
                            if (s.download?.modelId == modelId) {
                                s.copy(download = DownloadState(modelId, model.sizeBytes, DownloadPhase.VERIFYING))
                            } else s
                        }
                        updateWork(app.getString(R.string.notif_verifying, model.name), 100)
                    },
                )
                succeeded = true
            } catch (_: ModelDownloader.CancelledException) {
                // İptal: kalan parça korunur, sonraki deneme kaldığı yerden sürer.
            } catch (t: Throwable) {
                if (!downloadCancelled) {
                    _state.update {
                        it.copy(modelMessage = app.getString(R.string.download_failed, t.message ?: t.javaClass.simpleName))
                    }
                }
            } finally {
                downloadConnection = null
                downloadJob = null
                stopWork()
                _state.update { s ->
                    if (s.download?.modelId != modelId) s
                    else s.copy(
                        download = null,
                        downloadedIds = if (succeeded) s.downloadedIds + modelId else s.downloadedIds,
                        device = DeviceProfile.read(app),
                    )
                }
            }
            if (succeeded) selectCatalogModel(modelId)
        }
    }

    /** Sürdürülebilir indirmeyi durdurur; yarım dosya sonraki deneme için kalır. */
    fun cancelDownload() {
        downloadCancelled = true
        downloadConnection?.disconnect()
        downloadJob?.cancel()
    }

    /** İndirilmiş modeli ve yarım parçayı siler; seçiliyse seçimi temizler. */
    fun deleteModel(modelId: String) {
        val model = ModelCatalog.byId(modelId) ?: return
        if (busy() || _state.value.download != null) return
        val file = ModelDownloader.file(modelsDir, model)
        val uri = Uri.fromFile(file).toString()
        file.delete()
        ModelDownloader.partFile(modelsDir, model).delete()
        if (_state.value.modelUri == uri) {
            backend.close()
            loadedUri = null
            prefs.edit().remove(KEY_URI).remove(KEY_NAME).remove(KEY_SIZE).apply()
            CheckpointStore.clear(app.filesDir)
            _state.update {
                it.copy(
                    modelUri = null,
                    modelName = null,
                    modelSizeBytes = null,
                    modelLoaded = false,
                    modelMessage = null,
                ).clearedRun()
            }
        }
        _state.update {
            it.copy(
                downloadedIds = it.downloadedIds - modelId,
                device = DeviceProfile.read(app),
            )
        }
    }

    /** Modeli yükler (gerekirse), istenirse internetten araştırır, taslak üretir, sonra slaytları tek tek üretir. */
    fun run(research: Boolean = false) {
        val s = _state.value
        val uriStr = s.modelUri
        if (s.running || _chat.value.running || s.download != null || s.regeneratingIndex != null) return
        if (uriStr == null) {
            _state.update { it.copy(phase = Phase.ERROR, errorDetail = "model seçilmedi") }
            return
        }
        val input = s.input.trim().ifEmpty { app.getString(R.string.input_default) }
        val threads = threads()

        val startHealth = DeviceHealth.snapshot(app)
        runStartHealth = startHealth
        runStartElapsed = SystemClock.elapsedRealtime()
        _state.update {
            it.clearedRun().copy(
                running = true,
                phase = Phase.LOADING_MODEL,
                metrics = Metrics(threads = threads),
                thermal = DeviceHealth.read(app),
                startHealth = startHealth,
            )
        }
        cancelRequested = false
        lowBatteryNoted = false
        startWork(app.getString(R.string.notif_preparing))

        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!prepareModel(uriStr, threads)) return@launch

                val usage = Usage()
                var sourceText = input
                var images: List<String> = emptyList()
                var sources: List<ResearchSource> = emptyList()

                // 0) İnternet açıksa: plan yap, güvenilir bilgi topla, fotoğraf indir.
                if (research) {
                    if (!agentOn(AgentId.RESEARCH)) {
                        note(app.getString(R.string.agent_research_off), ActivityStatus.WARN)
                    } else if (!AppSettingsStore.settings.value.internetEnabled) {
                        note(app.getString(R.string.activity_internet_closed), ActivityStatus.WARN)
                    } else if (!WebResearch.isOnline(app)) {
                        note(app.getString(R.string.activity_research_offline), ActivityStatus.WARN)
                    } else {
                        val researchStart = SystemClock.elapsedRealtime()
                        val researchTokens = usage.genTokens
                        val outcome = runResearch(input, usage)
                        images = outcome.images
                        sources = outcome.sources
                        recordAgent(
                            AgentId.RESEARCH,
                            SystemClock.elapsedRealtime() - researchStart,
                            usage.genTokens - researchTokens,
                            ok = !cancelRequested,
                        )
                        if (outcome.notes.isNotBlank()) {
                            sourceText = input + "\n\n" + app.getString(R.string.research_notes_label) + "\n" + outcome.notes
                        }
                        if (cancelRequested) {
                            finishFrom(usage, emptyList())
                            return@launch
                        }
                    }
                } else if (!AppSettingsStore.settings.value.internetEnabled) {
                    note(app.getString(R.string.activity_ai_only), ActivityStatus.NOTE)
                }

                // 1) Uzun notları parçala ve özetle
                val chunks = SlidePipeline.chunkText(sourceText)
                var condensed = sourceText
                if (chunks.size > 1) {
                    _state.update { it.copy(phase = Phase.SUMMARIZING) }
                    updateWork(app.getString(R.string.status_summarizing))
                    val sb = StringBuilder(chunks[0])
                    val rest = chunks.drop(1).take(SlidePipeline.MAX_CHUNKS - 1)
                    val sumStep = begin(app.getString(R.string.activity_summarizing, rest.size))
                    for (chunk in rest) {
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
                    end(sumStep, app.getString(R.string.activity_summarized, rest.size))
                    condensed = sb.toString()
                }

                lastNotes = condensed

                // 2) Taslak (başlık + slayt başlıkları)
                if (!cancelRequested) _state.update { it.copy(phase = Phase.DRAFTING) }
                updateWork(app.getString(R.string.status_drafting))
                val outlineStep = begin(app.getString(R.string.activity_outline), ActivityKind.OUTLINE)
                val retriesBeforeOutline = usage.retries
                val lang = AgentPrompts.outputLanguage(input)
                val outlineStart = SystemClock.elapsedRealtime()
                val outlineTokens = usage.genTokens
                val planByRules = AppSettingsStore.settings.value.planWithRules
                val outline = if (cancelRequested || planByRules) SlidePipeline.fallbackOutline(condensed)
                else generateOutline(condensed, usage, lang)
                if (planByRules) note(app.getString(R.string.activity_plan_rules), ActivityStatus.NOTE)
                recordAgent(
                    AgentId.ORCHESTRATOR,
                    SystemClock.elapsedRealtime() - outlineStart,
                    usage.genTokens - outlineTokens,
                    ok = !cancelRequested,
                )
                end(outlineStep, app.getString(R.string.activity_outline_done, outline.title, outline.items.size))
                if (usage.retries > retriesBeforeOutline) {
                    note(app.getString(R.string.activity_outline_retry), ActivityStatus.NOTE)
                }
                for ((i, item) in outline.items.withIndex()) {
                    note(app.getString(R.string.activity_outline_item, i + 1, item.title))
                }

                // 3) Slayt slayt üretim; taslak hemen diske kaydedilir.
                val initialCheckpoint = Checkpoint(outline, condensed, emptyList())
                CheckpointStore.save(app.filesDir, initialCheckpoint)
                if (!cancelRequested) _state.update { it.copy(resume = initialCheckpoint) }
                val produced = produceSlides(outline, condensed, emptyList(), usage, images, lang, sources)
                finishFrom(usage, produced)
            } catch (t: Throwable) {
                failRun(t)
            }
        }
    }

    /**
     * [initial] slaytlardan devam ederek kalan slaytları üretir. Her slayttan sonra kayıt diske yazılır.
     * Isı yükselirse sonraki slayttan önce bekleme eklenir; düşük pilde uyarı verilir.
     */
    private suspend fun produceSlides(
        outline: Outline,
        condensed: String,
        initial: List<Slide>,
        usage: Usage,
        images: List<String> = emptyList(),
        lang: String = AgentPrompts.outputLanguage(condensed),
        sources: List<ResearchSource> = emptyList(),
    ): List<Slide> {
        val produced = initial.toMutableList()
        if (cancelRequested) return produced
        var writerOffNoted = false
        val designOn = agentOn(AgentId.DESIGN)
        val animationOn = agentOn(AgentId.ANIMATION)
        _state.update {
            it.copy(
                phase = Phase.GENERATING_SLIDES,
                presentationTitle = outline.title,
                slideTotal = outline.items.size,
                slideCurrent = produced.size,
            )
        }
        val total = outline.items.size
        updateWork(app.getString(R.string.notif_generating, outline.title), 0)
        for ((index, item) in outline.items.withIndex()) {
            if (index < produced.size) continue
            if (cancelRequested) break

            applyThermalPolicy(index, total)
            if (cancelRequested) break

            _state.update { it.copy(slideCurrent = index + 1) }
            updateWork(app.getString(R.string.notif_slide, index + 1, total), index * 100 / total)
            val step = begin(app.getString(R.string.activity_slide_writing, index + 1, item.title), ActivityKind.SLIDE)
            val retriesBefore = usage.retries
            val fallbacksBefore = usage.fallbacks
            val writerOn = agentOn(AgentId.WRITER)
            if (!writerOn && !writerOffNoted) {
                writerOffNoted = true
                note(app.getString(R.string.agent_writer_off), ActivityStatus.WARN)
            }
            val writeStart = SystemClock.elapsedRealtime()
            val writeTokens = usage.genTokens
            val rawSlide = if (writerOn) generateSlide(condensed, outline, index, produced.map { it.title }, usage, lang)
            else SlidePipeline.fallbackSlide(item, index + 1, condensed)
            recordAgent(
                AgentId.WRITER,
                SystemClock.elapsedRealtime() - writeStart,
                usage.genTokens - writeTokens,
                ok = writerOn && usage.fallbacks == fallbacksBefore,
            )
            val withImage = if (rawSlide.image == null) rawSlide.copy(image = images.getOrNull(index)) else rawSlide
            // Tasarım ve animasyon ajanları açıksa önce kural önerisi uygulanır; model onayı slaytlar bitince alınır.
            var slide = if (designOn) DesignAgent.applyRule(withImage, index, total) else withImage
            if (animationOn) slide = AnimationAgent.applyRule(slide, index, total)
            if (cancelRequested) {
                end(step, app.getString(R.string.activity_slide_stopped, index + 1), ActivityStatus.NOTE)
                break
            }
            val usedFallback = usage.fallbacks > fallbacksBefore
            val retried = usage.retries > retriesBefore
            if (usedFallback) {
                end(step, app.getString(R.string.activity_slide_fallback, index + 1, slide.title), ActivityStatus.WARN)
            } else {
                end(step, app.getString(R.string.activity_slide_added, index + 1, slide.title))
                if (retried) note(app.getString(R.string.activity_slide_retried, index + 1), ActivityStatus.NOTE)
            }
            produced.add(slide)
            val pages = TypographyAgent.layout(produced) { ms ->
                recordAgent(AgentId.TYPOGRAPHY, ms, 0, ok = true)
            }
            val ownPages = SlideLayouter.layout(listOf(slide)).size
            if (ownPages > 1) {
                note(app.getString(R.string.activity_slide_split, index + 1, ownPages), ActivityStatus.NOTE)
            }
            val checkpoint = Checkpoint(outline, condensed, produced.toList())
            CheckpointStore.save(app.filesDir, checkpoint)
            _state.update {
                it.copy(
                    slides = produced.toList(),
                    pages = pages,
                    slideCurrent = produced.size,
                    resume = checkpoint,
                    thermal = DeviceHealth.read(app),
                )
            }
            updateWork(app.getString(R.string.notif_slide_done, produced.size, total), produced.size * 100 / total)
        }
        // Araştırma ajanı kaynak bulduysa kaynakça slaytı sona eklenir.
        if (!cancelRequested && sources.isNotEmpty() && produced.none { it.title == sourcesTitle(lang) }) {
            var refsSlide = buildSourcesSlide(sources, lang, produced.size + 1)
            if (animationOn) {
                refsSlide = AnimationAgent.applyRule(refsSlide, produced.size, produced.size + 1)
            }
            produced.add(refsSlide)
            val pages = TypographyAgent.layout(produced) { ms ->
                recordAgent(AgentId.TYPOGRAPHY, ms, 0, ok = true)
            }
            val checkpoint = Checkpoint(outline, condensed, produced.toList())
            CheckpointStore.save(app.filesDir, checkpoint)
            _state.update {
                it.copy(
                    slides = produced.toList(),
                    pages = pages,
                    slideCurrent = produced.size,
                    resume = checkpoint,
                    thermal = DeviceHealth.read(app),
                )
            }
            note(app.getString(R.string.activity_sources_added, sources.size), ActivityStatus.DONE)
        }
        if (designOn && !cancelRequested && produced.isNotEmpty()) {
            runDesignPass(outline, condensed, produced, usage, lang)
        }
        if (animationOn && !cancelRequested && produced.isNotEmpty()) {
            runAnimationPass(outline, condensed, produced, usage, lang)
        }
        return produced
    }

    /**
     * Tasarım ajanının model çağrısı: tüm slaytlar için düzen, vurgu ve tema çeşidi ister.
     * Sonuç geçersizse kural önerisi kalır. Yalnızca tasarım alanları değişir; metin korunur.
     */
    private suspend fun runDesignPass(
        outline: Outline,
        condensed: String,
        produced: MutableList<Slide>,
        usage: Usage,
        lang: String,
    ) {
        val step = begin(app.getString(R.string.activity_design), ActivityKind.SLIDE)
        val start = SystemClock.elapsedRealtime()
        val tokensBefore = usage.genTokens
        val fallbacksBefore = usage.fallbacks
        val pass = generateWithRetry<DesignPass?>(
            system = AgentPrompts.designSystem(lang),
            user = DesignAgent.userPrompt(outline.title, produced),
            schema = SlideSchemas.DESIGN,
            maxTokens = 260,
            usage = usage,
            fallback = { null },
            parse = { DesignAgent.parse(it, produced.size)?.let(::DesignPass) },
        )
        val choices = pass?.choices
        val ok = choices != null && usage.fallbacks == fallbacksBefore && !cancelRequested
        recordAgent(
            AgentId.DESIGN,
            SystemClock.elapsedRealtime() - start,
            usage.genTokens - tokensBefore,
            ok = ok,
        )
        if (choices != null && !cancelRequested) {
            for (i in produced.indices) produced[i] = DesignAgent.apply(produced[i], choices[i])
            val pages = TypographyAgent.layout(produced) { ms ->
                recordAgent(AgentId.TYPOGRAPHY, ms, 0, ok = true)
            }
            val checkpoint = Checkpoint(outline, condensed, produced.toList())
            CheckpointStore.save(app.filesDir, checkpoint)
            _state.update {
                it.copy(
                    slides = produced.toList(),
                    pages = pages,
                    resume = checkpoint,
                    thermal = DeviceHealth.read(app),
                )
            }
            end(step, app.getString(R.string.activity_design_done, produced.size))
        } else {
            end(step, app.getString(R.string.activity_design_failed), ActivityStatus.WARN)
        }
    }

    /**
     * Animasyon ajanının model çağrısı: tüm slaytlar için geçiş ve öğe animasyonları ister.
     * Sonuç geçersizse kural önerisi kalır. Yalnızca animasyon alanları değişir; metin ve düzen korunur.
     */
    private suspend fun runAnimationPass(
        outline: Outline,
        condensed: String,
        produced: MutableList<Slide>,
        usage: Usage,
        lang: String,
    ) {
        val step = begin(app.getString(R.string.activity_animation), ActivityKind.SLIDE)
        val start = SystemClock.elapsedRealtime()
        val tokensBefore = usage.genTokens
        val fallbacksBefore = usage.fallbacks
        val pass = generateWithRetry<AnimationPass?>(
            system = AgentPrompts.animationSystem(lang),
            user = AnimationAgent.userPrompt(outline.title, produced),
            schema = SlideSchemas.ANIMATION,
            maxTokens = 320,
            usage = usage,
            fallback = { null },
            parse = { AnimationAgent.parse(it, produced.size)?.let(::AnimationPass) },
        )
        val choices = pass?.choices
        val ok = choices != null && usage.fallbacks == fallbacksBefore && !cancelRequested
        recordAgent(
            AgentId.ANIMATION,
            SystemClock.elapsedRealtime() - start,
            usage.genTokens - tokensBefore,
            ok = ok,
        )
        if (choices != null && !cancelRequested) {
            val updated = AnimationAgent.normalizeDeck(produced, choices)
            updated.forEachIndexed { i, s -> produced[i] = s }
            val pages = TypographyAgent.layout(produced) { ms ->
                recordAgent(AgentId.TYPOGRAPHY, ms, 0, ok = true)
            }
            val checkpoint = Checkpoint(outline, condensed, produced.toList())
            CheckpointStore.save(app.filesDir, checkpoint)
            _state.update {
                it.copy(
                    slides = produced.toList(),
                    pages = pages,
                    resume = checkpoint,
                    thermal = DeviceHealth.read(app),
                )
            }
            end(step, app.getString(R.string.activity_animation_done, produced.size))
        } else {
            end(step, app.getString(R.string.activity_animation_failed), ActivityStatus.WARN)
        }
    }

    /** Sıcaklık ve pili okur; sıcaksa iptal edilebilir bekleme ekler, düşük pilde uyarır. */
    private suspend fun applyThermalPolicy(index: Int, total: Int) {
        val info = DeviceHealth.read(app)
        _state.update { it.copy(thermal = info) }
        val waitMs = DeviceHealth.cooldownMs(info.tempC)
        val percent = if (total > 0) index * 100 / total else 0
        if (waitMs > 0) {
            val message = app.getString(
                R.string.activity_thermal_slow,
                info.tempC?.roundToInt() ?: 0,
                waitMs / 1000,
            )
            note(message, ActivityStatus.WARN)
            updateWork(message, percent)
            val until = SystemClock.elapsedRealtime() + waitMs
            while (!cancelRequested && SystemClock.elapsedRealtime() < until) {
                delay(250)
            }
        }
        if (info.lowBattery && !lowBatteryNoted) {
            lowBatteryNoted = true
            note(app.getString(R.string.activity_battery_low, info.batteryPercent ?: 0), ActivityStatus.WARN)
        }
    }

    private class ResearchOutcome(
        val notes: String,
        val images: List<String>,
        val sources: List<ResearchSource> = emptyList(),
    )

    private fun sourcesTitle(lang: String): String = app.getString(
        if (lang == "Turkish") R.string.sources_slide_title else R.string.sources_slide_title_en,
    )

    /** Araştırma kaynaklarından kaynakça slaytı üretir; bağlantılar slayt notuna da yazılır. */
    private fun buildSourcesSlide(sources: List<ResearchSource>, lang: String, number: Int): Slide {
        val bullets = sources.take(5).map { s ->
            val link = s.url.removePrefix("https://").removePrefix("http://").trimEnd('/')
            if (link.isBlank()) s.title else app.getString(R.string.sources_slide_item, s.title, link)
        }
        return Slide(
            number = number,
            title = sourcesTitle(lang),
            bullets = bullets,
            highlight = "",
            layout = SlideLayout.MADDE_LISTESI,
            notes = sources.joinToString("\n") { "${it.title}: ${it.url}" },
        )
    }

    /** İnternet araştırması: önce plan, sonra güvenilir kaynaklar, özet ve fotoğraflar. */
    private suspend fun runResearch(input: String, usage: Usage): ResearchOutcome {
        _state.update {
            it.copy(
                phase = Phase.RESEARCHING,
                researchPlan = emptyList(),
                researchSources = emptyList(),
                researchImages = emptyList(),
            )
        }

        // 1) Araştırma planı
        updateWork(app.getString(R.string.notif_research_plan), null)
        val planStep = begin(app.getString(R.string.activity_research_plan), ActivityKind.RESEARCH)
        val plan = generateWithRetry(
            system = SlidePipeline.researchPlanSystem(),
            user = SlidePipeline.researchPlanUser(input),
            schema = SlideSchemas.RESEARCH,
            maxTokens = 200,
            usage = usage,
            fallback = { SlidePipeline.fallbackResearchPlan(input) },
            parse = { SlidePipeline.parseResearchPlan(it) },
        )
        end(planStep, app.getString(R.string.activity_research_plan_done))
        plan.plan.forEach { note(app.getString(R.string.activity_research_item, it), ActivityStatus.NOTE) }
        _state.update { it.copy(researchPlan = plan.plan) }
        if (cancelRequested) return ResearchOutcome("", emptyList())

        // 2) Güvenilir kaynaklardan bilgi topla
        updateWork(app.getString(R.string.notif_research_search), null)
        val searchStep = begin(app.getString(R.string.activity_research_search), ActivityKind.RESEARCH)
        val sources = mutableListOf<ResearchSource>()
        for (q in plan.queries) {
            if (cancelRequested) break
            val found = runCatching { WebResearch.search(q, 3) }.getOrDefault(emptyList())
            for (s in found) {
                if (sources.size >= 6) break
                if (sources.none { it.url == s.url && it.title == s.title }) sources.add(s)
            }
        }
        if (sources.isEmpty()) {
            end(searchStep, app.getString(R.string.activity_research_none), ActivityStatus.WARN)
        } else {
            end(searchStep, app.getString(R.string.activity_research_found, sources.size))
            sources.take(4).forEach { note(app.getString(R.string.activity_research_source, it.title), ActivityStatus.NOTE) }
        }
        _state.update { it.copy(researchSources = sources) }

        // 3) Kaynakları kısa notlara indir
        var notesText = ""
        if (sources.isNotEmpty() && !cancelRequested) {
            updateWork(app.getString(R.string.notif_research_summary), null)
            val sumStep = begin(app.getString(R.string.activity_research_summarize), ActivityKind.RESEARCH)
            val joined = sources.joinToString("\n") { "- ${it.title}: ${it.snippet}" }
            val res = call(
                system = SlidePipeline.researchSummarySystem(),
                user = SlidePipeline.researchSummaryUser(
                    SlidePipeline.truncate(input, 200),
                    SlidePipeline.truncate(joined, 1800),
                ),
                schema = "",
                maxTokens = 220,
                usage = usage,
            )
            val summary = res.text?.trim().orEmpty()
            notesText = SlidePipeline.truncate(if (summary.isNotEmpty()) summary else joined, 700)
            end(sumStep, app.getString(R.string.activity_research_summarized))
        }

        // 4) Konuya uygun fotoğraflar
        var images: List<String> = emptyList()
        if (!cancelRequested) {
            updateWork(app.getString(R.string.notif_research_images), null)
            val imgStep = begin(app.getString(R.string.activity_research_images), ActivityKind.RESEARCH)
            val dir = File(app.filesDir, "research_images")
            images = runCatching { WebResearch.downloadImages(plan.queries.take(2), dir, 3) }
                .getOrDefault(emptyList())
            if (images.isEmpty()) {
                end(imgStep, app.getString(R.string.activity_research_images_none), ActivityStatus.NOTE)
            } else {
                end(imgStep, app.getString(R.string.activity_research_images_found, images.size))
            }
            _state.update { it.copy(researchImages = images) }
        }
        return ResearchOutcome(notesText, images, sources)
    }

    /** Canlı izleme sayfası için pil/sıcaklık bilgisini tazeler. */
    fun refreshHealth() {
        _state.update { it.copy(thermal = DeviceHealth.read(app)) }
    }

    /** Kullanıcının seçtiği font dosyasını uygulama klasörüne kopyalar ve yazı tipini değiştirir. */
    fun selectCustomFont(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val name = displayName(uri) ?: "font.ttf"
                val ext = name.substringAfterLast('.', "ttf").lowercase().let { if (it == "otf") "otf" else "ttf" }
                val dir = File(app.filesDir, "fonts").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }
                val target = File(dir, "custom.$ext")
                val input = app.contentResolver.openInputStream(uri) ?: error("font open failed")
                input.use { src -> target.outputStream().use { dst -> src.copyTo(dst) } }
                if (target.length() <= 0L) error("empty font file")
                AppSettingsStore.setCustomFont(target.absolutePath, name)
                _state.update { it.copy(fontMessage = app.getString(R.string.font_loaded, name)) }
            } catch (t: Throwable) {
                _state.update {
                    it.copy(fontMessage = app.getString(R.string.font_load_failed, t.message ?: t.javaClass.simpleName))
                }
            }
        }
    }

    /** Diskteki yarım kalan üretimi kaldığı slayttan devam ettirir. */
    fun resume() {
        val s = _state.value
        val cp = s.resume?.takeIf { it.resumable } ?: return
        val uriStr = s.modelUri
        if (s.running || s.regeneratingIndex != null || _chat.value.running || s.download != null) return
        if (uriStr == null) {
            _state.update { it.copy(phase = Phase.ERROR, errorDetail = "model seçilmedi") }
            return
        }
        val threads = threads()
        val startHealth = DeviceHealth.snapshot(app)
        runStartHealth = startHealth
        runStartElapsed = SystemClock.elapsedRealtime()
        _state.update {
            it.clearedRun().copy(
                running = true,
                phase = Phase.LOADING_MODEL,
                presentationTitle = cp.outline.title,
                slides = cp.slides,
                pages = SlideLayouter.layout(cp.slides),
                slideCurrent = cp.slides.size,
                slideTotal = cp.outline.items.size,
                resume = cp,
                researchImages = cp.slides.mapNotNull { it.image }.distinct(),
                metrics = Metrics(threads = threads),
                thermal = DeviceHealth.read(app),
                startHealth = startHealth,
            )
        }
        cancelRequested = false
        lowBatteryNoted = false
        startWork(app.getString(R.string.notif_resuming))

        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!prepareModel(uriStr, threads)) return@launch
                note(
                    app.getString(R.string.activity_resumed, cp.slides.size, cp.outline.items.size),
                    ActivityStatus.NOTE,
                )
                val usage = Usage()
                val images = _state.value.researchImages.ifEmpty { cp.slides.mapNotNull { it.image }.distinct() }
                val produced = produceSlides(
                    cp.outline,
                    cp.notes,
                    cp.slides,
                    usage,
                    images,
                    sources = _state.value.researchSources,
                )
                finishFrom(usage, produced)
            } catch (t: Throwable) {
                failRun(t)
            }
        }
    }

    /** Yarım kalan kaydı ve ilgili slaytları siler. */
    fun discardResume() {
        if (busy()) return
        CheckpointStore.clear(app.filesDir)
        _state.update { it.clearedRun() }
    }

    /** Modeli yükler ve başlangıç adımını yazar; başarısızsa çalışma durumunu kapatır. */
    private suspend fun prepareModel(uriStr: String, threads: Int): Boolean {
        updateWork(app.getString(R.string.status_loading), null)
        val loadStep = begin(app.getString(R.string.activity_loading_model))
        if (!ensureModelLoaded(uriStr, threads)) {
            end(loadStep, app.getString(R.string.activity_model_failed), ActivityStatus.WARN)
            stopWork()
            restoreCheckpoint()
            return false
        }
        end(loadStep, app.getString(R.string.activity_model_ready))
        _state.value.modeNotice?.let { note(it, ActivityStatus.NOTE) }
        return true
    }

    private fun finishFrom(usage: Usage, produced: List<Slide>) {
        if (cancelRequested) {
            note(app.getString(R.string.activity_stopped), ActivityStatus.NOTE)
            finish(Phase.CANCELLED, usage, produced)
        } else {
            note(app.getString(R.string.activity_finished, produced.size), ActivityStatus.DONE)
            finish(Phase.DONE, usage, produced)
        }
    }

    /** Beklenmeyen hatada çalışmayı durdurur, hatayı yazar ve diskteki yarım kaydı korur. */
    private fun failRun(t: Throwable) {
        stopWork()
        note(app.getString(R.string.activity_error, t.message ?: t.javaClass.simpleName), ActivityStatus.WARN)
        val elapsed = elapsedRunMs()
        _state.update {
            it.copy(
                running = false,
                phase = Phase.ERROR,
                errorDetail = t.message ?: t.javaClass.simpleName,
                thermal = DeviceHealth.read(app),
                lastRunMs = elapsed,
            )
        }
        saveReport(Phase.ERROR, elapsed)
        restoreCheckpoint()
    }

    /** Diskteki yarım kalan kaydı duruma geri yükler; kayıt yoksa dokunmaz. */
    private fun restoreCheckpoint() {
        val cp = _state.value.resume?.takeIf { it.resumable }
            ?: CheckpointStore.load(app.filesDir)?.takeIf { it.resumable }
            ?: return
        _state.update { s ->
            val slides = if (s.slides.isEmpty()) cp.slides else s.slides
            s.copy(
                resume = cp,
                slides = slides,
                pages = SlideLayouter.layout(slides),
                presentationTitle = s.presentationTitle ?: cp.outline.title,
            )
        }
    }

    private fun workIntent(action: String): Intent =
        Intent(app, WorkNotificationService::class.java)
            .setAction(action)
            .putExtra(WorkNotificationService.EXTRA_TITLE, app.getString(R.string.app_name))

    private fun startWork(text: String, progress: Int? = null) {
        WorkNotificationService.setLatestText(text, progress)
        workActive = true
        try {
            app.startForegroundService(workIntent(WorkNotificationService.ACTION_START))
        } catch (_: Exception) {
            // Ön plan servisi başlatılamazsa üretim yine de sürer.
            workActive = false
        }
    }

    private fun updateWork(text: String, progress: Int? = null) {
        if (!workActive) return
        WorkNotificationService.setLatestText(text, progress)
        try {
            app.startService(workIntent(WorkNotificationService.ACTION_UPDATE))
        } catch (_: Exception) {
        }
    }

    private fun stopWork() {
        if (!workActive) return
        workActive = false
        try {
            app.stopService(Intent(app, WorkNotificationService::class.java))
        } catch (_: Exception) {
        }
    }

    /** Model bellekte değilse yükler. Yükleme başarısızsa durumu yazar ve false döner. */
    private fun ensureModelLoaded(uriStr: String, threads: Int): Boolean {
        if (loadedUri == uriStr) return true

        // GPU bu derlemede yok; GPU seçiliyse CPU'ya düşülür ve kullanıcıya bildirilir.
        val notice = if (_state.value.mode == RunMode.GPU && !BackendSupport.GPU_AVAILABLE) {
            app.getString(R.string.mode_gpu_fallback)
        } else null
        _state.update { it.copy(modeNotice = notice) }

        val uri = Uri.parse(uriStr)
        val pfd = if (uri.scheme == "file") {
            ParcelFileDescriptor.open(File(uri.path ?: ""), ParcelFileDescriptor.MODE_READ_ONLY)
        } else {
            app.contentResolver.openFileDescriptor(uri, "r")
        } ?: throw IllegalStateException("Dosya açılamadı")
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
                backendName = backend.name,
                metrics = it.metrics.copy(loadMs = loadMs),
            )
        }
        return true
    }

    private suspend fun generateOutline(input: String, usage: Usage, lang: String): Outline =
        generateWithRetry(
            system = AgentPrompts.plannerSystem(lang),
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
        lang: String = AgentPrompts.outputLanguage(input),
    ): Slide {
        val item = outline.items[index]
        val number = index + 1
        val notes = SlidePipeline.truncate(input, 1400)
        return generateWithRetry(
            system = AgentPrompts.writerSystem(lang),
            user = SlidePipeline.slideUser(outline.title, outline, index, notes, previousTitles),
            schema = SlideSchemas.SLIDE,
            maxTokens = SlidePipeline.SLIDE_TOKENS,
            usage = usage,
            fallback = { SlidePipeline.fallbackSlide(item, number, input) },
            // Yazar layout'u değiştiremez; düzen taslaktan gelir.
            parse = { raw -> SlidePipeline.parseSlide(raw, number)?.copy(layout = item.layout) },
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

    /** Ajan açık mı; Orkestratör her zaman açık, Animasyon ana anahtara bağlı. */
    private fun agentOn(id: AgentId): Boolean = AppSettingsStore.settings.value.agentOn(id)

    /** Bir ajan çalışmasını ölçüme ekler: süre, token, RAM ve başarı sayısı. */
    private fun recordAgent(id: AgentId, ms: Long, tokens: Int, ok: Boolean) {
        val prev = _state.value.agentMetrics[id] ?: AgentMetric(id)
        val rt = Runtime.getRuntime()
        val usedMb = ((rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)).toInt()
        val next = prev.copy(
            calls = prev.calls + 1,
            ms = prev.ms + ms,
            tokens = prev.tokens + tokens,
            ok = prev.ok + if (ok) 1 else 0,
            fail = prev.fail + if (ok) 0 else 1,
            peakRamMb = maxOf(prev.peakRamMb, usedMb),
            lastMs = ms,
        )
        _state.update { it.copy(agentMetrics = it.agentMetrics + (id to next)) }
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
        if (phase == Phase.DONE) CheckpointStore.clear(app.filesDir)
        stopWork()
        val elapsed = elapsedRunMs()
        _state.update {
            it.copy(
                running = false,
                phase = phase,
                slides = slides,
                pages = SlideLayouter.layout(slides),
                slideCurrent = slides.size,
                liveOutput = "",
                resume = if (phase == Phase.CANCELLED) it.resume else null,
                editorOpen = if (phase == Phase.DONE && slides.isNotEmpty()) true else it.editorOpen,
                regeneratingIndex = null,
                aiBusyLabel = null,
                metrics = it.metrics.copy(retries = usage.retries, fallbacks = usage.fallbacks),
                thermal = DeviceHealth.read(app),
                lastRunMs = elapsed,
            )
        }
        // İptal edilse de o ana kadarki ölçüm kayda geçer.
        saveReport(phase, elapsed)
    }

    private fun elapsedRunMs(): Long =
        if (runStartElapsed > 0) (SystemClock.elapsedRealtime() - runStartElapsed).coerceAtLeast(0)
        else _state.value.lastRunMs ?: 0L

    /** Süren ya da biten üretimin ölçüm raporunu düz metin olarak döndürür (panoya kopyalama için). */
    fun currentReportText(): String {
        val s = _state.value
        val status = when (s.phase) {
            Phase.DONE -> "tamamlandı"
            Phase.CANCELLED -> "iptal edildi"
            Phase.ERROR, Phase.LOAD_FAILED -> "hata"
            Phase.IDLE -> "ölçüm yok"
            else -> if (s.running) "sürüyor" else s.phase.name.lowercase()
        }
        return RunReports.build(
            context = app,
            device = s.device,
            modelName = s.modelName,
            settings = AppSettingsStore.settings.value,
            metrics = s.agentMetrics,
            status = status,
            slidesDone = s.slides.size,
            slidesTotal = maxOf(s.slideTotal, s.slides.size),
            totalMs = elapsedRunMs(),
            start = runStartHealth ?: s.startHealth,
            end = DeviceHealth.snapshot(app),
        )
    }

    /** Üretim raporunu geçmişe ekler (en çok 10 kayıt) ve duruma yazar. */
    private fun saveReport(phase: Phase, elapsed: Long) {
        val status = when (phase) {
            Phase.DONE -> "tamamlandı"
            Phase.CANCELLED -> "iptal edildi"
            Phase.ERROR -> "hata"
            else -> phase.name.lowercase()
        }
        val s = _state.value
        val text = RunReports.build(
            context = app,
            device = s.device,
            modelName = s.modelName,
            settings = AppSettingsStore.settings.value,
            metrics = s.agentMetrics,
            status = status,
            slidesDone = s.slides.size,
            slidesTotal = maxOf(s.slideTotal, s.slides.size),
            totalMs = elapsed,
            start = runStartHealth ?: s.startHealth,
            end = DeviceHealth.snapshot(app),
        )
        val list = RunReports.add(app, RunReport(System.currentTimeMillis(), text))
        _state.update { it.copy(reports = list) }
        runStartElapsed = 0L
        runStartHealth = null
    }

    fun cancel() {
        cancelRequested = true
        backend.cancel()
    }

    private fun begin(text: String, kind: ActivityKind = ActivityKind.INFO): Int {
        val id = ++activityId
        _state.update {
            it.copy(activity = (it.activity + ActivityEntry(id, text, ActivityStatus.RUNNING, kind)).takeLast(MAX_ACTIVITY))
        }
        return id
    }

    private fun end(id: Int, text: String, status: ActivityStatus = ActivityStatus.DONE) {
        _state.update { s ->
            s.copy(activity = s.activity.map { if (it.id == id) it.copy(text = text, status = status) else it })
        }
    }

    private fun note(text: String, status: ActivityStatus = ActivityStatus.DONE) {
        val id = ++activityId
        _state.update {
            it.copy(activity = (it.activity + ActivityEntry(id, text, status)).takeLast(MAX_ACTIVITY))
        }
    }

    /** Önizleme ve düzenleme sayfasını açar. */
    fun openEditor() {
        if (_state.value.slides.isNotEmpty()) _state.update { it.copy(editorOpen = true) }
    }

    /** Önizleme ve düzenleme sayfasını kapatır. */
    fun closeEditor() {
        _state.update { it.copy(editorOpen = false) }
    }

    // ---- Slayt düzenleme ----

    /** Elle yeni slayt ekler; slayt listenin sonuna eklenir. */
    fun addSlide(title: String, bullets: List<String>, highlight: String) {
        val s = _state.value
        if (busy()) return
        val cleanBullets = bullets.map { it.trim() }.filter { it.isNotEmpty() }.take(6)
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty() || cleanBullets.isEmpty()) return
        val added = Slide(
            number = s.slides.size + 1,
            title = cleanTitle,
            bullets = cleanBullets,
            highlight = highlight.trim(),
            layout = SlideLayout.MADDE_LISTESI,
        )
        setSlides(s.slides + added)
        note(app.getString(R.string.slide_added, s.slides.size + 1, added.title), ActivityStatus.NOTE)
    }

    /** Seçili slaytı AI ile kullanıcı isteğine göre yeniden yazar. */
    fun aiEditSlide(index: Int, instruction: String) {
        val s = _state.value
        val uriStr = s.modelUri ?: return
        val request = instruction.trim()
        if (request.isEmpty() || s.running || s.regeneratingIndex != null || _chat.value.running || s.download != null) return
        val slides = s.slides
        val old = slides.getOrNull(index) ?: return
        if (!agentOn(AgentId.WRITER)) {
            note(app.getString(R.string.agent_writer_off), ActivityStatus.WARN)
            return
        }
        val title = s.presentationTitle ?: old.title
        val notes = SlidePipeline.truncate(lastNotes.ifBlank { s.input }, 900)
        val threads = threads()
        val step = begin(app.getString(R.string.activity_ai_edit, index + 1), ActivityKind.SLIDE)
        _state.update {
            it.copy(
                regeneratingIndex = index,
                aiBusyLabel = app.getString(R.string.ai_busy_edit),
                exportMessage = null,
                errorDetail = null,
            )
        }
        cancelRequested = false

        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!ensureModelLoaded(uriStr, threads)) {
                    end(step, app.getString(R.string.activity_model_failed), ActivityStatus.WARN)
                    _state.update { it.copy(regeneratingIndex = null, aiBusyLabel = null) }
                    return@launch
                }
                val usage = Usage()
                val fresh = generateWithRetry(
                    system = AgentPrompts.writerSystem(AgentPrompts.outputLanguage(request)),
                    user = SlidePipeline.editUser(title, old, request, notes),
                    schema = SlideSchemas.SLIDE,
                    maxTokens = SlidePipeline.SLIDE_TOKENS,
                    usage = usage,
                    fallback = { old },
                    parse = { SlidePipeline.parseSlide(it, index + 1)?.copy(layout = old.layout) },
                )
                val current = _state.value.slides
                when {
                    cancelRequested ->
                        end(step, app.getString(R.string.activity_ai_edit_cancelled, index + 1), ActivityStatus.NOTE)
                    usage.fallbacks > 0 ->
                        end(step, app.getString(R.string.activity_ai_edit_failed), ActivityStatus.WARN)
                    else -> {
                        if (index in current.indices) {
                            setSlides(current.toMutableList().also { it[index] = fresh.copy(number = index + 1, image = old.image) })
                        }
                        end(step, app.getString(R.string.activity_ai_edited, index + 1, fresh.title))
                    }
                }
                _state.update { it.copy(regeneratingIndex = null, aiBusyLabel = null, liveOutput = "") }
            } catch (t: Throwable) {
                end(step, app.getString(R.string.activity_error, t.message ?: t.javaClass.simpleName), ActivityStatus.WARN)
                _state.update {
                    it.copy(
                        regeneratingIndex = null,
                        aiBusyLabel = null,
                        liveOutput = "",
                        errorDetail = t.message ?: t.javaClass.simpleName,
                    )
                }
            }
        }
    }

    /** Verilen konu hakkında AI ile yeni slayt yazar ve listenin sonuna ekler. */
    fun aiAddSlide(topic: String) {
        val s = _state.value
        val uriStr = s.modelUri ?: return
        val subject = topic.trim()
        if (subject.isEmpty() || s.running || s.regeneratingIndex != null || _chat.value.running || s.download != null) return
        if (!agentOn(AgentId.WRITER)) {
            note(app.getString(R.string.agent_writer_off), ActivityStatus.WARN)
            return
        }
        val slides = s.slides
        val number = slides.size + 1
        val title = s.presentationTitle ?: subject
        val notes = SlidePipeline.truncate(lastNotes.ifBlank { s.input }, 900)
        val threads = threads()
        val step = begin(app.getString(R.string.activity_ai_add, subject), ActivityKind.SLIDE)
        _state.update {
            it.copy(
                regeneratingIndex = slides.size,
                aiBusyLabel = app.getString(R.string.ai_busy_add),
                exportMessage = null,
                errorDetail = null,
            )
        }
        cancelRequested = false

        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!ensureModelLoaded(uriStr, threads)) {
                    end(step, app.getString(R.string.activity_model_failed), ActivityStatus.WARN)
                    _state.update { it.copy(regeneratingIndex = null, aiBusyLabel = null) }
                    return@launch
                }
                val usage = Usage()
                val fresh: Slide? = generateWithRetry<Slide?>(
                    system = AgentPrompts.writerSystem(AgentPrompts.outputLanguage(subject)),
                    user = SlidePipeline.newSlideUser(title, slides.map { it.title }, subject) + "\n" + notes.takeIf { it.isNotBlank() }?.let { "Notes:\n$it\n" }.orEmpty(),
                    schema = SlideSchemas.SLIDE,
                    maxTokens = SlidePipeline.SLIDE_TOKENS,
                    usage = usage,
                    fallback = { null },
                    parse = { SlidePipeline.parseSlide(it, number) },
                )
                when {
                    cancelRequested ->
                        end(step, app.getString(R.string.activity_ai_edit_cancelled, number), ActivityStatus.NOTE)
                    fresh == null ->
                        end(step, app.getString(R.string.activity_ai_add_failed), ActivityStatus.WARN)
                    else -> {
                        val current = _state.value.slides
                        val added = fresh.copy(number = current.size + 1)
                        setSlides(current + added)
                        end(step, app.getString(R.string.activity_ai_added, added.number, added.title))
                    }
                }
                _state.update { it.copy(regeneratingIndex = null, aiBusyLabel = null, liveOutput = "") }
            } catch (t: Throwable) {
                end(step, app.getString(R.string.activity_error, t.message ?: t.javaClass.simpleName), ActivityStatus.WARN)
                _state.update {
                    it.copy(
                        regeneratingIndex = null,
                        aiBusyLabel = null,
                        liveOutput = "",
                        errorDetail = t.message ?: t.javaClass.simpleName,
                    )
                }
            }
        }
    }

    /** Slaytın metnini değiştirir; sayfalar yeniden yerleştirilir. */
    fun editSlide(index: Int, title: String, bullets: List<String>, highlight: String) {
        val old = _state.value.slides.getOrNull(index) ?: return
        val cleanBullets = bullets.map { it.trim() }.filter { it.isNotEmpty() }.take(6)
        if (cleanBullets.isEmpty()) return
        val updated = old.copy(
            title = title.trim().ifEmpty { old.title },
            bullets = cleanBullets,
            highlight = highlight.trim(),
        )
        setSlides(_state.value.slides.toMutableList().also { it[index] = updated })
        val changed = buildList {
            if (updated.title != old.title) add(app.getString(R.string.field_title))
            if (updated.bullets != old.bullets) add(app.getString(R.string.field_bullets))
            if (updated.highlight != old.highlight) add(app.getString(R.string.field_highlight))
        }
        if (changed.isNotEmpty()) {
            note(app.getString(R.string.activity_slide_edited, index + 1, changed.joinToString(", ")))
        }
    }

    /** Slaytı siler; son slayt silinmez. */
    fun deleteSlide(index: Int) {
        val slides = _state.value.slides
        if (index !in slides.indices || slides.size <= 1) return
        if (_state.value.running || _state.value.regeneratingIndex != null) return
        val removed = slides[index]
        setSlides(slides.toMutableList().also { it.removeAt(index) })
        note(app.getString(R.string.activity_slide_deleted, index + 1, removed.title), ActivityStatus.NOTE)
    }

    /** Slaytı [delta] kadar yukarı (-1) veya aşağı (+1) taşır. */
    fun moveSlide(index: Int, delta: Int) {
        val slides = _state.value.slides
        val target = index + delta
        if (index !in slides.indices || target !in slides.indices) return
        if (_state.value.running || _state.value.regeneratingIndex != null) return
        val list = slides.toMutableList()
        val moved = list.removeAt(index)
        list.add(target, moved)
        setSlides(list)
        val dir = app.getString(if (delta < 0) R.string.move_up else R.string.move_down)
        note(app.getString(R.string.activity_slide_moved, index + 1, dir, moved.title), ActivityStatus.NOTE)
    }

    /** Tek slaytı model ile yeniden üretir; sonuç geçersizse eski slayt kalır. */
    fun regenerateSlide(index: Int) {
        val s = _state.value
        val uriStr = s.modelUri ?: return
        if (s.running || s.regeneratingIndex != null || _chat.value.running || s.download != null) return
        val slides = s.slides
        val old = slides.getOrNull(index) ?: return
        if (!agentOn(AgentId.WRITER)) {
            note(app.getString(R.string.agent_writer_off), ActivityStatus.WARN)
            return
        }
        val outline = Outline(
            title = s.presentationTitle ?: old.title,
            items = slides.map { OutlineItem(it.title, it.layout) },
        )
        val notes = SlidePipeline.truncate(lastNotes.ifBlank { s.input }, 1400)
        val threads = threads()
        val step = begin(app.getString(R.string.activity_slide_regenerating, index + 1, old.title), ActivityKind.SLIDE)
        _state.update { it.copy(regeneratingIndex = index, errorDetail = null) }
        cancelRequested = false

        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!ensureModelLoaded(uriStr, threads)) {
                    end(step, app.getString(R.string.activity_model_failed), ActivityStatus.WARN)
                    _state.update { it.copy(regeneratingIndex = null) }
                    return@launch
                }
                val usage = Usage()
                val others = slides.mapIndexedNotNull { i, sl -> if (i == index) null else sl.title }
                val fresh = generateWithRetry(
                    system = AgentPrompts.writerSystem(AgentPrompts.outputLanguage(notes)),
                    user = SlidePipeline.slideUser(outline.title, outline, index, notes, others),
                    schema = SlideSchemas.SLIDE,
                    maxTokens = SlidePipeline.SLIDE_TOKENS,
                    usage = usage,
                    fallback = { old },
                    parse = { SlidePipeline.parseSlide(it, index + 1)?.copy(layout = old.layout) },
                )
                val current = _state.value.slides
                when {
                    cancelRequested ->
                        end(step, app.getString(R.string.activity_slide_regen_cancelled, index + 1), ActivityStatus.NOTE)
                    usage.fallbacks > 0 ->
                        end(step, app.getString(R.string.activity_slide_regen_failed, index + 1), ActivityStatus.WARN)
                    else -> {
                        if (index in current.indices) {
                            setSlides(current.toMutableList().also { it[index] = fresh.copy(number = index + 1, image = old.image) })
                        }
                        end(step, app.getString(R.string.activity_slide_regenerated, index + 1, fresh.title))
                    }
                }
                _state.update { it.copy(regeneratingIndex = null, liveOutput = "") }
            } catch (t: Throwable) {
                end(step, app.getString(R.string.activity_error, t.message ?: t.javaClass.simpleName), ActivityStatus.WARN)
                _state.update {
                    it.copy(
                        regeneratingIndex = null,
                        liveOutput = "",
                        errorDetail = t.message ?: t.javaClass.simpleName,
                    )
                }
            }
        }
    }

    /**
     * Seçili slayta yalnızca [agent] ajanını çalıştırır (Tasarım veya Tipografi).
     * Diğer slaytların verisine dokunulmaz; sonuç [PresentationUiState.agentResult] içinde gösterilir.
     */
    fun runAgentOnSlide(index: Int, agent: AgentId) {
        when (agent) {
            AgentId.DESIGN -> runDesignOnSlide(index)
            AgentId.TYPOGRAPHY -> runTypographyOnSlide(index)
            AgentId.ANIMATION -> runAnimationOnSlide(index)
            else -> Unit
        }
    }

    /** Tasarım ajanını yalnızca seçili slaytta çalıştırır; düzen, vurgu ve tema çeşidi güncellenir. */
    private fun runDesignOnSlide(index: Int) {
        val s = _state.value
        if (s.running || s.regeneratingIndex != null || s.exporting || _chat.value.running || s.download != null) return
        val slides = s.slides
        val old = slides.getOrNull(index) ?: return
        if (!agentOn(AgentId.DESIGN)) {
            _state.update { it.copy(agentResult = app.getString(R.string.agent_off_note, app.getString(R.string.agent_design))) }
            return
        }
        val uriStr = s.modelUri
        if (uriStr == null) {
            _state.update { it.copy(agentResult = app.getString(R.string.agent_need_model, app.getString(R.string.agent_design))) }
            return
        }
        val topic = s.presentationTitle ?: old.title
        val threads = threads()
        val step = begin(app.getString(R.string.activity_agent_design_single, index + 1), ActivityKind.SLIDE)
        _state.update {
            it.copy(
                regeneratingIndex = index,
                aiBusyLabel = app.getString(R.string.ai_busy_design),
                agentResult = null,
                liveOutput = "",
                errorDetail = null,
            )
        }
        cancelRequested = false

        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!ensureModelLoaded(uriStr, threads)) {
                    end(step, app.getString(R.string.activity_model_failed), ActivityStatus.WARN)
                    _state.update {
                        it.copy(
                            regeneratingIndex = null,
                            aiBusyLabel = null,
                            agentResult = app.getString(R.string.agent_need_model, app.getString(R.string.agent_design)),
                        )
                    }
                    return@launch
                }
                val usage = Usage()
                val start = SystemClock.elapsedRealtime()
                val tokensBefore = usage.genTokens
                val fallbacksBefore = usage.fallbacks
                val lang = AgentPrompts.outputLanguage(lastNotes.ifBlank { s.input })
                val pass = generateWithRetry<DesignPass?>(
                    system = AgentPrompts.designSystem(lang),
                    user = DesignAgent.userPromptOne(topic, old, index, slides.size),
                    schema = SlideSchemas.DESIGN,
                    maxTokens = 140,
                    usage = usage,
                    fallback = { null },
                    parse = { DesignAgent.parse(it, 1)?.let(::DesignPass) },
                )
                val choice = pass?.choices?.firstOrNull()
                val ok = choice != null && usage.fallbacks == fallbacksBefore && !cancelRequested
                recordAgent(
                    AgentId.DESIGN,
                    SystemClock.elapsedRealtime() - start,
                    usage.genTokens - tokensBefore,
                    ok = ok,
                )
                val current = _state.value.slides
                when {
                    cancelRequested ->
                        end(step, app.getString(R.string.activity_agent_design_cancelled, index + 1), ActivityStatus.NOTE)
                    choice == null -> {
                        end(step, app.getString(R.string.agent_design_failed, index + 1), ActivityStatus.WARN)
                        _state.update { it.copy(agentResult = app.getString(R.string.agent_design_failed, index + 1)) }
                    }
                    index !in current.indices ->
                        end(step, app.getString(R.string.activity_slide_regen_failed, index + 1), ActivityStatus.WARN)
                    else -> {
                        val updated = DesignAgent.apply(current[index], choice)
                        setSlides(current.toMutableList().also { it[index] = updated })
                        val layout = app.getString(layoutLabelRes(updated.layout))
                        val emphasis = app.getString(emphasisLabelRes(updated.emphasis))
                        val variant = app.getString(variantLabelRes(updated.variant))
                        val msg = app.getString(R.string.agent_design_result, index + 1, layout, emphasis, variant)
                        _state.update { it.copy(agentResult = msg) }
                        end(step, app.getString(R.string.activity_agent_design_single_done, index + 1, layout, emphasis, variant))
                    }
                }
                _state.update { it.copy(regeneratingIndex = null, aiBusyLabel = null, liveOutput = "") }
            } catch (t: Throwable) {
                end(step, app.getString(R.string.activity_error, t.message ?: t.javaClass.simpleName), ActivityStatus.WARN)
                _state.update {
                    it.copy(
                        regeneratingIndex = null,
                        aiBusyLabel = null,
                        liveOutput = "",
                        agentResult = app.getString(R.string.agent_design_failed, index + 1),
                        errorDetail = t.message ?: t.javaClass.simpleName,
                    )
                }
            }
        }
    }

    /** Tipografi ajanını yalnızca seçili slaytta çalıştırır: kural tabanlı yerleştirme sonucunu gösterir. */
    private fun runTypographyOnSlide(index: Int) {
        val s = _state.value
        if (s.running || s.regeneratingIndex != null || s.exporting || _chat.value.running || s.download != null) return
        val slides = s.slides
        val old = slides.getOrNull(index) ?: return
        if (!agentOn(AgentId.TYPOGRAPHY)) {
            _state.update { it.copy(agentResult = app.getString(R.string.agent_off_note, app.getString(R.string.agent_typography))) }
            return
        }
        val step = begin(app.getString(R.string.activity_agent_typography_single, index + 1), ActivityKind.SLIDE)
        var layoutMs = 0L
        val own = TypographyAgent.layout(listOf(old)) { ms -> layoutMs = ms }
        recordAgent(AgentId.TYPOGRAPHY, layoutMs, 0, ok = true)
        val blocks = own.firstOrNull()?.blocks.orEmpty()
        val titleSize = blocks.firstOrNull()?.fontSize?.toInt() ?: 0
        val highlightSize = if (blocks.size >= 2) blocks[blocks.size - 2].fontSize.toInt() else 0
        val bodySizes = if (blocks.size > 3) {
            blocks.subList(1, blocks.size - 2).map { it.fontSize.toInt() }.distinct()
        } else emptyList()
        val bodyText = if (bodySizes.isEmpty()) "—" else bodySizes.joinToString("/") { "$it pt" }
        var msg = app.getString(R.string.agent_typography_result, index + 1, titleSize, bodyText, highlightSize, own.size)
        if (own.size > 1) msg += " " + app.getString(R.string.agent_typography_split, index + 1, own.size)
        // Diğer slaytların verisi değişmeden sayfalar tazelenir.
        setSlides(slides)
        _state.update { it.copy(agentResult = msg) }
        end(
            step,
            app.getString(R.string.activity_agent_typography_single_done, index + 1, own.size),
            if (own.size > 1) ActivityStatus.WARN else ActivityStatus.DONE,
        )
    }

    /** Animasyon ajanını yalnızca seçili slaytta çalıştırır; geçiş ve öğe animasyonları güncellenir. */
    private fun runAnimationOnSlide(index: Int) {
        val s = _state.value
        if (s.running || s.regeneratingIndex != null || s.exporting || _chat.value.running || s.download != null) return
        val slides = s.slides
        val old = slides.getOrNull(index) ?: return
        if (!agentOn(AgentId.ANIMATION)) {
            _state.update { it.copy(agentResult = app.getString(R.string.agent_off_note, app.getString(R.string.agent_animation))) }
            return
        }
        val uriStr = s.modelUri
        if (uriStr == null) {
            _state.update { it.copy(agentResult = app.getString(R.string.agent_need_model, app.getString(R.string.agent_animation))) }
            return
        }
        val topic = s.presentationTitle ?: old.title
        val threads = threads()
        val step = begin(app.getString(R.string.activity_agent_animation_single, index + 1), ActivityKind.SLIDE)
        _state.update {
            it.copy(
                regeneratingIndex = index,
                aiBusyLabel = app.getString(R.string.ai_busy_animation),
                agentResult = null,
                liveOutput = "",
                errorDetail = null,
            )
        }
        cancelRequested = false

        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!ensureModelLoaded(uriStr, threads)) {
                    end(step, app.getString(R.string.activity_model_failed), ActivityStatus.WARN)
                    _state.update {
                        it.copy(
                            regeneratingIndex = null,
                            aiBusyLabel = null,
                            agentResult = app.getString(R.string.agent_need_model, app.getString(R.string.agent_animation)),
                        )
                    }
                    return@launch
                }
                val usage = Usage()
                val start = SystemClock.elapsedRealtime()
                val tokensBefore = usage.genTokens
                val fallbacksBefore = usage.fallbacks
                val lang = AgentPrompts.outputLanguage(lastNotes.ifBlank { s.input })
                val pass = generateWithRetry<AnimationPass?>(
                    system = AgentPrompts.animationSystem(lang),
                    user = AnimationAgent.userPromptOne(topic, old, index, slides.size),
                    schema = SlideSchemas.ANIMATION,
                    maxTokens = 140,
                    usage = usage,
                    fallback = { null },
                    parse = { AnimationAgent.parse(it, 1)?.let(::AnimationPass) },
                )
                val choice = pass?.choices?.firstOrNull()
                val ok = choice != null && usage.fallbacks == fallbacksBefore && !cancelRequested
                recordAgent(
                    AgentId.ANIMATION,
                    SystemClock.elapsedRealtime() - start,
                    usage.genTokens - tokensBefore,
                    ok = ok,
                )
                val current = _state.value.slides
                when {
                    cancelRequested ->
                        end(step, app.getString(R.string.activity_agent_animation_cancelled, index + 1), ActivityStatus.NOTE)
                    choice == null -> {
                        end(step, app.getString(R.string.agent_animation_failed, index + 1), ActivityStatus.WARN)
                        _state.update { it.copy(agentResult = app.getString(R.string.agent_animation_failed, index + 1)) }
                    }
                    index !in current.indices ->
                        end(step, app.getString(R.string.activity_slide_regen_failed, index + 1), ActivityStatus.WARN)
                    else -> {
                        val updated = AnimationAgent.apply(current[index], choice, index, current.size)
                        setSlides(current.toMutableList().also { it[index] = updated })
                        val transition = app.getString(transitionLabelRes(updated.transition))
                        val msg = app.getString(R.string.agent_animation_result, index + 1, transition, updated.animations.size)
                        _state.update { it.copy(agentResult = msg) }
                        end(step, app.getString(R.string.activity_agent_animation_single_done, index + 1, transition, updated.animations.size))
                    }
                }
                _state.update { it.copy(regeneratingIndex = null, aiBusyLabel = null, liveOutput = "") }
            } catch (t: Throwable) {
                end(step, app.getString(R.string.activity_error, t.message ?: t.javaClass.simpleName), ActivityStatus.WARN)
                _state.update {
                    it.copy(
                        regeneratingIndex = null,
                        aiBusyLabel = null,
                        liveOutput = "",
                        agentResult = app.getString(R.string.agent_animation_failed, index + 1),
                        errorDetail = t.message ?: t.javaClass.simpleName,
                    )
                }
            }
        }
    }

    /** Slaytları numaralandırır ve önizleme sayfalarını yeniden hesaplar. */
    private fun setSlides(slides: List<Slide>) {
        val renumbered = slides.mapIndexed { i, s -> s.copy(number = i + 1) }
        val updated = _state.value.resume?.let { it.copy(slides = renumbered) }
        if (updated != null) CheckpointStore.save(app.filesDir, updated)
        _state.update {
            it.copy(
                slides = renumbered,
                pages = SlideLayouter.layout(renumbered),
                exportMessage = null,
                agentResult = null,
                resume = updated,
            )
        }
    }

    private fun layoutLabelRes(layout: SlideLayout): Int = when (layout) {
        SlideLayout.BASLIK -> R.string.layout_baslik
        SlideLayout.IKI_SUTUN -> R.string.layout_iki_sutun
        SlideLayout.MADDE_LISTESI -> R.string.layout_madde_listesi
        SlideLayout.OZET -> R.string.layout_ozet
    }

    private fun emphasisLabelRes(emphasis: Emphasis): Int = when (emphasis) {
        Emphasis.NONE -> R.string.emphasis_none
        Emphasis.TITLE -> R.string.emphasis_title
        Emphasis.HIGHLIGHT -> R.string.emphasis_highlight
    }

    private fun variantLabelRes(variant: ThemeVariant): Int = when (variant) {
        ThemeVariant.DEFAULT -> R.string.variant_default
        ThemeVariant.ACCENT -> R.string.variant_accent
        ThemeVariant.MINIMAL -> R.string.variant_minimal
    }

    private fun transitionLabelRes(transition: SlideTransition): Int = when (transition) {
        SlideTransition.NONE -> R.string.transition_none
        SlideTransition.FADE -> R.string.transition_fade
        SlideTransition.PUSH -> R.string.transition_push
        SlideTransition.WIPE -> R.string.transition_wipe
        SlideTransition.ZOOM_SUBTLE -> R.string.transition_zoom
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
        val st = _state.value
        if (text.isEmpty() || _chat.value.running || st.running || st.regeneratingIndex != null || st.download != null) return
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

    /** Üretim veya sohbet sürüyorsa model ayarları kilitlenir. */
    private fun busy(): Boolean {
        val s = _state.value
        return s.running || s.regeneratingIndex != null || _chat.value.running || s.download != null
    }

    private fun savedMode(): RunMode {
        val saved = prefs.getString(KEY_MODE, RunMode.AUTO.name)
        return RunMode.entries.firstOrNull { it.name == saved } ?: RunMode.AUTO
    }

    private fun scanDownloaded(): Set<String> =
        ModelCatalog.models.filter { model ->
            val file = ModelDownloader.file(modelsDir, model)
            file.exists() && file.length() == model.sizeBytes
        }.map { it.id }.toSet()

    /** Seçilen dosyanın boyutunu öğrenir; bilinmiyorsa null döner. */
    private fun fileSize(uri: Uri): Long? {
        if (uri.scheme == "file") {
            val file = uri.path?.let(::File) ?: return null
            return file.length().takeIf { it > 0 }
        }
        return try {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getLong(0).takeIf { it > 0 } else null
            }
        } catch (_: Exception) {
            null
        }
    }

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
        downloadCancelled = true
        downloadConnection?.disconnect()
        downloadJob?.cancel()
        stopWork()
        backend.close()
        super.onCleared()
    }

    private companion object {
        const val PREFS = "slayt_proto"
        const val KEY_URI = "model_uri"
        const val KEY_NAME = "model_name"
        const val KEY_SIZE = "model_size"
        const val KEY_MODE = "run_mode"
        const val MODELS_DIR = "models"
        const val STORAGE_MARGIN = 200L * 1024 * 1024
        const val CONTEXT_SIZE = 2048
        const val CHAT_TOKENS = 320
        const val CHAT_BUDGET_CHARS = 3000
        const val MAX_ACTIVITY = 40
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
    regeneratingIndex = null,
    editorOpen = false,
    aiBusyLabel = null,
    agentResult = null,
    resume = null,
    activity = emptyList(),
    metrics = Metrics(),
    researchPlan = emptyList(),
    researchSources = emptyList(),
    researchImages = emptyList(),
)
