package com.slayt.uretici

import android.content.Context
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** İnternetten bulunan tek kaynak. */
data class ResearchSource(val title: String, val url: String, val snippet: String)

/** İnternet araştırması: Wikipedia ve DuckDuckGo'dan bilgi, Wikimedia Commons'tan fotoğraf. */
object WebResearch {
    private const val USER_AGENT = "MobilSlaytUretici/1.0 (Android)"
    private const val MAX_IMAGE_BYTES = 4L * 1024 * 1024

    fun isOnline(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            false
        }
    }

    /** Bir arama sorusu için güvenilir kaynaklar toplar: Wikipedia (tr, sonra en) ve DuckDuckGo özeti. */
    fun search(query: String, limit: Int = 4): List<ResearchSource> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val out = mutableListOf<ResearchSource>()
        fun add(s: ResearchSource) {
            if (out.size >= limit) return
            if (out.none { it.url == s.url } && s.snippet.isNotBlank()) out.add(s)
        }
        wikipedia(q, "tr").forEach(::add)
        if (out.isEmpty()) wikipedia(q, "en").forEach(::add)
        if (out.size < limit) duckDuckGo(q)?.let(::add)
        return out
    }

    private fun wikipedia(query: String, lang: String): List<ResearchSource> {
        val url = "https://$lang.wikipedia.org/w/api.php?action=query&generator=search" +
            "&gsrsearch=${enc(query)}&gsrlimit=3&prop=extracts|info&inprop=url" +
            "&explaintext=1&exintro=1&exlimit=3&format=json&utf8=1"
        val body = httpGet(url) ?: return emptyList()
        return try {
            val root = JSONObject(body)
            val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
            val list = mutableListOf<Pair<Int, ResearchSource>>()
            val keys = pages.keys()
            while (keys.hasNext()) {
                val page = pages.optJSONObject(keys.next()) ?: continue
                val title = page.optString("title").trim()
                val extract = page.optString("extract").replace(Regex("\\s+"), " ").trim()
                if (title.isEmpty() || extract.isEmpty()) continue
                list.add(
                    page.optInt("index", 99) to ResearchSource(
                        title = title,
                        url = page.optString("fullurl"),
                        snippet = SlidePipeline.truncate(extract, 700),
                    )
                )
            }
            list.sortedBy { it.first }.map { it.second }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun duckDuckGo(query: String): ResearchSource? {
        val url = "https://api.duckduckgo.com/?q=${enc(query)}&format=json&no_html=1&skip_disambig=1"
        val body = httpGet(url) ?: return null
        return try {
            val root = JSONObject(body)
            val text = root.optString("AbstractText").trim()
            if (text.isNotEmpty()) {
                return ResearchSource(
                    title = root.optString("Heading").ifBlank { query },
                    url = root.optString("AbstractURL"),
                    snippet = SlidePipeline.truncate(text, 700),
                )
            }
            val topics = root.optJSONArray("RelatedTopics") ?: return null
            for (i in 0 until topics.length()) {
                val t = topics.optJSONObject(i) ?: continue
                val tText = t.optString("Text").trim()
                if (tText.isNotEmpty()) {
                    return ResearchSource(
                        title = tText.substringBefore(" - ").ifBlank { query },
                        url = t.optString("FirstURL"),
                        snippet = SlidePipeline.truncate(tText, 400),
                    )
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    /** Wikimedia Commons'tan konuya uygun fotoğraflar bulur ve [dir] klasörüne indirir. */
    fun downloadImages(queries: List<String>, dir: File, max: Int = 3): List<String> {
        try {
            dir.mkdirs()
            dir.listFiles()?.forEach { it.delete() }
        } catch (_: Exception) {
        }
        val saved = mutableListOf<String>()
        for (query in queries) {
            if (saved.size >= max) break
            val q = query.trim()
            if (q.isEmpty()) continue
            val candidates = commonsCandidates(q)
            for (url in candidates) {
                if (saved.size >= max) break
                val ext = if (url.lowercase().contains(".png")) "png" else "jpg"
                val file = File(dir, "img_${saved.size + 1}.$ext")
                if (downloadFile(url, file)) {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.absolutePath, bounds)
                    if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                        saved.add(file.absolutePath)
                    } else {
                        file.delete()
                    }
                } else {
                    file.delete()
                }
            }
        }
        return saved
    }

    private fun commonsCandidates(query: String): List<String> {
        val search = "$query filetype:bitmap"
        val url = "https://commons.wikimedia.org/w/api.php?action=query&generator=search" +
            "&gsrsearch=${enc(search)}&gsrnamespace=6&gsrlimit=6&prop=imageinfo" +
            "&iiprop=url|mime&iiurlwidth=1024&format=json&utf8=1"
        val body = httpGet(url) ?: return emptyList()
        return try {
            val root = JSONObject(body)
            val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
            val list = mutableListOf<Pair<Int, String>>()
            val keys = pages.keys()
            while (keys.hasNext()) {
                val page = pages.optJSONObject(keys.next()) ?: continue
                val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                val mime = info.optString("mime")
                if (mime != "image/jpeg" && mime != "image/png") continue
                val link = info.optString("thumburl").ifBlank { info.optString("url") }
                if (link.startsWith("https://")) {
                    list.add(page.optInt("index", 99) to link)
                }
            }
            list.sortedBy { it.first }.map { it.second }.take(4)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun downloadFile(url: String, target: File): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 12000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
            }
            if (conn.responseCode !in 200..299) return false
            conn.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_IMAGE_BYTES) return false
                        output.write(buf, 0, n)
                    }
                }
            }
            true
        } catch (_: Exception) {
            false
        } finally {
            conn?.disconnect()
        }
    }

    private fun httpGet(url: String, timeoutMs: Int = 8000): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json,text/plain")
            }
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}
