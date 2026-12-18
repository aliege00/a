package com.slayt.uretici

import android.os.SystemClock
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

    fun file(dir: File, model: CatalogModel): File = File(dir, model.fileName)

    fun partFile(dir: File, model: CatalogModel): File = File(dir, model.fileName + ".part")

    /**
     * [url] adresindeki dosyayı [target] yoluna indirir. Yarım kalan `.part` dosyası varsa
     * HTTP Range ile devam eder. Bitince SHA-256 karşılaştırılır; uymazsa dosya silinir.
     */
    fun download(
        url: String,
        target: File,
        expectedSha256: String,
        isCancelled: () -> Boolean,
        onConnection: (HttpURLConnection?) -> Unit,
        onProgress: (Long) -> Unit,
        onVerifying: () -> Unit,
    ) {
        val part = File(target.path + ".part")
        part.parentFile?.mkdirs()
        var existing = if (part.exists()) part.length() else 0L

        var conn = open(url, existing)
        onConnection(conn)
        try {
            var code = conn.responseCode
            if (code == 416) {
                // Kalan parça sunucudaki boyuttan büyük: baştan indir.
                conn.disconnect()
                part.delete()
                existing = 0
                conn = open(url, 0)
                onConnection(conn)
                code = conn.responseCode
            }
            if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                throw DownloadException("HTTP $code")
            }
            if (existing > 0 && code != HttpURLConnection.HTTP_PARTIAL) {
                // Sunucu aralık göndermiyor: dosyayı baştan yaz.
                existing = 0
                part.delete()
            }
            conn.inputStream.use { input ->
                FileOutputStream(part, existing > 0).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var done = existing
                    var lastReport = 0L
                    while (true) {
                        if (isCancelled()) throw CancelledException()
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        done += read
                        val now = SystemClock.elapsedRealtime()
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

        if (isCancelled()) throw CancelledException()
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

    private fun open(url: String, offset: Long): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "SlaytUretici/0.1")
            setRequestProperty("Accept", "*/*")
            if (offset > 0) setRequestProperty("Range", "bytes=$offset-")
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
