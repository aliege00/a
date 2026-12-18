package com.slayt.uretici

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** GGUF model dosyalarını indirir, kaldığı yerden sürdürür ve SHA-256 ile doğrular. */
object ModelDownloader {
    class CancelledException : Exception()
    class DownloadException(message: String) : Exception(message)

    private const val MAX_REDIRECTS = 5
    private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

    fun file(dir: File, model: CatalogModel): File = File(dir, model.fileName)

    fun partFile(dir: File, model: CatalogModel): File = File(dir, model.fileName + ".part")

    /**
     * [url] adresindeki dosyayı [target] yoluna indirir. Yarım kalan `.part` dosyası varsa
     * HTTP Range ile devam eder. Bitince boyut ve SHA-256 karşılaştırılır; uymazsa dosya silinir.
     * [expectedSize] 0'dan büyükse tamamlanmış `.part` dosyası yeniden ağdan istenmeden doğrulanır.
     */
    fun download(
        url: String,
        target: File,
        expectedSize: Long,
        expectedSha256: String,
        isCancelled: () -> Boolean,
        onConnection: (HttpURLConnection?) -> Unit,
        onProgress: (Long) -> Unit,
        onVerifying: () -> Unit,
    ) {
        val part = File(target.path + ".part")
        part.parentFile?.mkdirs()
        var existing = if (part.exists()) part.length() else 0L
        if (expectedSize > 0 && existing > expectedSize) {
            part.delete()
            existing = 0
        }

        // Tamamlanmış ama doğrulanmamış parça (ör. doğrulama sırasında iptal): ağa çıkmadan doğrula.
        if (expectedSize <= 0 || existing != expectedSize) {
            fetch(url, part, existing, expectedSize, isCancelled, onConnection, onProgress)
        }

        if (isCancelled()) throw CancelledException()
        val actualSize = part.length()
        if (expectedSize > 0 && actualSize != expectedSize) {
            part.delete()
            throw DownloadException("eksik indirme ($actualSize / $expectedSize bayt)")
        }
        onVerifying()
        val actual = sha256(part, isCancelled)
        if (!actual.equals(expectedSha256, ignoreCase = true)) {
            part.delete()
            throw DownloadException("bütünlük doğrulaması başarısız (SHA-256)")
        }
        if (target.exists()) target.delete()
        if (!part.renameTo(target)) {
            part.delete()
            throw DownloadException("dosya kaydedilemedi")
        }
    }

    private fun fetch(
        url: String,
        part: File,
        existing: Long,
        expectedSize: Long,
        isCancelled: () -> Boolean,
        onConnection: (HttpURLConnection?) -> Unit,
        onProgress: (Long) -> Unit,
    ) {
        var conn = open(url, existing)
        onConnection(conn)
        try {
            var code = conn.responseCode
            if (code == 416) {
                // Kalan parça sunucudaki boyuttan büyük: baştan indir.
                conn.disconnect()
                part.delete()
                conn = open(url, 0)
                onConnection(conn)
                code = conn.responseCode
            }
            if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                throw DownloadException("HTTP $code")
            }
            val start = if (existing > 0 && code == HttpURLConnection.HTTP_PARTIAL) existing else 0L
            if (start == 0L) part.delete()
            conn.inputStream.use { input ->
                FileOutputStream(part, start > 0).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var done = start
                    var lastReport = 0L
                    while (true) {
                        if (isCancelled()) throw CancelledException()
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        done += read
                        val now = System.nanoTime() / 1_000_000
                        if (now - lastReport >= 200) {
                            onProgress(done)
                            lastReport = now
                        }
                    }
                    onProgress(done)
                }
            }
        } catch (e: IOException) {
            if (isCancelled()) throw CancelledException()
            throw DownloadException(e.message ?: "ağ hatası")
        } finally {
            onConnection(null)
            conn.disconnect()
        }
    }

    /**
     * Yönlendirilen adresleri elle izler; böylece `Range` başlığı her istekte korunur.
     * Varsayılan yönlendirme takibi başlıkları kaybedip indirmeyi baştan başlatabilir.
     */
    private fun open(url: String, offset: Long): HttpURLConnection {
        var current = URL(url)
        repeat(MAX_REDIRECTS + 1) {
            val conn = (current.openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "SlaytUretici/0.4")
                setRequestProperty("Accept", "*/*")
                if (offset > 0) setRequestProperty("Range", "bytes=$offset-")
            }
            val code = conn.responseCode
            if (code !in REDIRECT_CODES) return conn
            val location = conn.getHeaderField("Location")
            conn.disconnect()
            if (location.isNullOrEmpty()) throw DownloadException("yönlendirme adresi yok")
            current = URL(current, location)
        }
        throw DownloadException("çok fazla yönlendirme")
    }

    private fun sha256(file: File, isCancelled: () -> Boolean): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                if (isCancelled()) throw CancelledException()
                val read = input.read(buffer)
                if (read < 0) break
                md.update(buffer, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
