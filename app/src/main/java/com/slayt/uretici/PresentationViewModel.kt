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
    /** Diske kaydedilmiş yarım kalan üretim; devam ettirilebilir. */
    val resume: Checkpoint? = null,
    /** Pil ve pil sıcaklığı anlık görüntüsü. */
    val thermal: ThermalInfo? = null,
    val activity: List<ActivityEntry> = emptyList(),
    val metrics: Metrics = Metrics(),
)

data class ChatMessage(val fromUser: Boolean, val text: String)

enum class ActivityStatus { RUNNING, DONE, NOTE, WARN }

enum class ActivityKind { INFO, OUTLINE, SLIDE }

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
        startWork(app.getString(R.string.notif_downloading, model.name))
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
                            updateWork(app.getString(R.string.notif_downloading_progress, model.name, bucket * 5))
                        }
                    },
                    onVerifying = {
                        _state.update { s ->
                            if (s.download?.modelId == modelId) {
                                s.copy(download = DownloadState(modelId, model.sizeBytes, DownloadPhase.VERIFYING))
                            } else s
                        }
                        updateWork(app.getString(R.string.notif_verifying, model.name))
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

    /** Modeli yükler (gerekirse), taslak üretir, sonra slaytları tek tek üretir. */
    fun run() {
        val s = _state.value
        val uriStr = s.modelUri
        if (s.running || _chat.value.running || s.download != null || s.regeneratingIndex != null) return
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
                thermal = DeviceHealth.read(app),
            )
        }
        cancelRequested = false
        startWork(app.getString(R.string.notif_preparing))

        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!prepareModel(uriStr, threads)) return@launch

                val usage = Usage()

                // 1) Uzun notları parçala ve özetle
                val chunks = SlidePipeline.chunkText(input)
                var condensed = input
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
                val outline = if (cancelRequested) SlidePipeline.fallbackOutline(condensed)
                else generateOutline(condensed, usage)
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
                val produced = produceSlides(outline, condensed, emptyList(), usage)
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
    ): List<Slide> {
        val produced = initial.toMutableList()
        if (cancelRequested) return produced
        _state.update {
            it.copy(
                phase = Phase.GENERATING_SLIDES,
                presentationTitle = outline.title,
                slideTotal = outline.items.size,
                slideCurrent = produced.size,
            )
        }
        updateWork(app.getString(R.string.notif_generating, outline.title))
        for ((index, item) in outline.items.withIndex()) {
            if (index < produced.size) continue
            if (cancelRequested) break

            applyThermalPolicy()
            if (cancelRequested) break

            _state.update { it.copy(slideCurrent = index + 1) }
            updateWork(app.getString(R.string.notif_slide, index + 1, outline.items.size))
            val step = begin(app.getString(R.string.activity_slide_writing, index + 1, item.title), ActivityKind.SLIDE)
            val retriesBefore = usage.retries
            val fallbacksBefore = usage.fallbacks
            val slide = generateSlide(condensed, outline, index, produced.map { it.title }, usage)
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
            val pages = SlideLayouter.layout(produced)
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
            updateWork(app.getString(R.string.notif_slide_done, produced.size, outline.items.size))
        }
        return produced
    }

    /** Sıcaklık ve pili okur; sıcaksa iptal edilebilir bekleme ekler, düşük pilde uyarır. */
    private suspend fun applyThermalPolicy() {
        val info = DeviceHealth.read(app)
        _state.update { it.copy(thermal = info) }
        val waitMs = DeviceHealth.cooldownMs(info.tempC)
        if (waitMs > 0) {
            note(
                app.getString(R.string.activity_thermal_slow, info.tempC?.roundToInt() ?: 0, waitMs / 1000),
                ActivityStatus.WARN,
            )
            val until = SystemClock.elapsedRealtime() + waitMs
            while (!cancelRequested && SystemClock.elapsedRealtime() < until) {
                delay(250)
            }
        }
        if (info.lowBattery) {
            note(app.getString(R.string.activity_battery_low, info.batteryPercent ?: 0), ActivityStatus.WARN)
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
                metrics = Metrics(threads = threads),
                thermal = DeviceHealth.read(app),
            )
        }
        cancelRequested = false
        startWork(app.getString(R.string.notif_resuming))

        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!prepareModel(uriStr, threads)) return@launch
                note(
                    app.getString(R.string.activity_resumed, cp.slides.size, cp.outline.items.size),
                    ActivityStatus.NOTE,
                )
                val usage = Usage()
                val produced = produceSlides(cp.outline, cp.notes, cp.slides, usage)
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
        updateWork(app.getString(R.string.status_loading))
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
        _state.update {
            it.copy(
                running = false,
                phase = Phase.ERROR,
                errorDetail = t.message ?: t.javaClass.simpleName,
                thermal = DeviceHealth.read(app),
            )
        }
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

    private fun startWork(text: String) {
        WorkNotificationService.setLatestText(text)
        workActive = true
        try {
            app.startForegroundService(workIntent(WorkNotificationService.ACTION_START))
        } catch (_: Exception) {
            // Ön plan servisi başlatılamazsa üretim yine de sürer.
            workActive = false
        }
    }

    private fun updateWork(text: String) {
        if (!workActive) return
        WorkNotificationService.setLatestText(text)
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
        if (phase == Phase.DONE) CheckpointStore.clear(app.filesDir)
        stopWork()
        _state.update {
            it.copy(
                running = false,
                phase = phase,
                slides = slides,
                pages = SlideLayouter.layout(slides),
                slideCurrent = slides.size,
                liveOutput = "",
                resume = if (phase == Phase.CANCELLED) it.resume else null,
                metrics = it.metrics.copy(retries = usage.retries, fallbacks = usage.fallbacks),
                thermal = DeviceHealth.read(app),
            )
        }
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

    // ---- Slayt düzenleme ----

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
                    system = SlidePipeline.slideSystem(),
                    user = SlidePipeline.slideUser(outline.title, outline, index, notes, others),
                    schema = SlideSchemas.SLIDE,
                    maxTokens = SlidePipeline.SLIDE_TOKENS,
                    usage = usage,
                    fallback = { old },
                    parse = { SlidePipeline.parseSlide(it, index + 1) },
                )
                val current = _state.value.slides
                when {
                    cancelRequested ->
                        end(step, app.getString(R.string.activity_slide_regen_cancelled, index + 1), ActivityStatus.NOTE)
                    usage.fallbacks > 0 ->
                        end(step, app.getString(R.string.activity_slide_regen_failed, index + 1), ActivityStatus.WARN)
                    else -> {
                        if (index in current.indices) {
                            setSlides(current.toMutableList().also { it[index] = fresh.copy(number = index + 1) })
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
                resume = updated,
            )
        }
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
        if (text.isEmpty() || _chat.value.running || _state.value.running || _state.value.download != null) return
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
    resume = null,
    activity = emptyList(),
    metrics = Metrics(),
)
