package de.streamvault.app

import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.*
import java.io.IOException
import java.net.URLDecoder
import java.util.concurrent.TimeUnit

data class Video(val id: String, val title: String, val thumbnail: String, val playlist: String, val seconds: Long, val game: String = "", val archiveDate: String = "")
data class VideoPage(val videos: List<Video>, val hasNext: Boolean)

object GronkhApi {
    private const val base = "https://backend.gronkh.tv/v3/"
    private val jar = object : CookieJar {
        private val cookies = mutableListOf<Cookie>()
        @Synchronized override fun saveFromResponse(url: HttpUrl, incoming: List<Cookie>) {
            incoming.forEach { c ->
                cookies.removeAll { it.name == c.name && it.domain == c.domain && it.path == c.path }
                if (c.expiresAt > System.currentTimeMillis()) cookies.add(c)
            }
        }
        @Synchronized override fun loadForRequest(url: HttpUrl): List<Cookie> {
            cookies.removeAll { it.expiresAt <= System.currentTimeMillis() }
            return cookies.filter { it.matches(url) }
        }
    }
    val client: OkHttpClient = OkHttpClient.Builder().cookieJar(jar)
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .addInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header("User-Agent", "StreamVault/0.1 (Android; unofficial client)")
                .header("Origin", "https://gronkh.tv")
                .header("Referer", "https://gronkh.tv/").build()
            chain.proceed(request)
        }.build()
    private var initialized = false
    @Synchronized private fun session() {
        if (initialized) return
        client.newCall(Request.Builder().url(base + "csrf-cookie").build()).execute().use {
            if (!it.isSuccessful) throw IOException("Sitzung: HTTP ${it.code}")
        }
        initialized = true
    }
    private fun safeUrl(value: String): String {
        val url = value.toHttpUrlOrNull() ?: return ""
        return if (url.isHttps) url.toString() else ""
    }
    private fun JSONObject.text(key: String) = if (isNull(key)) "" else optString(key, "")
    fun archive(query: String, page: Int, oldest:Boolean=false): VideoPage {
        session()
        val path = if (query.isBlank()) "videos/search/stream" else "videos/search"
        val payload = JSONObject().put("order","uploaded").put("dir",if(oldest) "asc" else "desc").put("page",page)
        if (query.isNotBlank()) payload.put("query",query)
        val url = (base + path).toHttpUrlOrNull()!!
        val req = Request.Builder().url(url).header("Accept","application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
        jar.loadForRequest(url).firstOrNull { it.name == "XSRF-TOKEN" }?.let {
            req.header("X-XSRF-TOKEN", URLDecoder.decode(it.value.replace("+","%2B"), "UTF-8"))
        }
        val root = client.newCall(req.build()).execute().use {
            if (!it.isSuccessful) throw IOException("Archiv: HTTP ${it.code}")
            JSONObject(it.body?.string() ?: throw IOException("Leere Antwort"))
        }
        val items = root.optJSONArray("data") ?: root.optJSONObject("results")?.optJSONArray("videos")
            ?: root.optJSONObject("discovery")?.optJSONArray("videos") ?: throw IOException("Unbekanntes Archivformat")
        val results = (0 until items.length()).mapNotNull { i ->
            val item = items.optJSONObject(i) ?: return@mapNotNull null
            val id = item.text("id")
            if (id.isBlank()) return@mapNotNull null
            val urls = item.optJSONObject("urls")
            val title = item.text("title").ifBlank { "Stream " + item.text("episode") }
            val image = safeUrl(urls?.text("thumbnail").orEmpty().ifBlank { item.text("preview_url") })
            val playlist = safeUrl(urls?.text("playlist").orEmpty().ifBlank { base + "videos/" + id + "/playlist" })
            Video(id,title,image,playlist,item.optLong("video_length",item.optJSONObject("meta")?.optLong("duration") ?: 0),item.optJSONObject("category")?.text("title").orEmpty().ifBlank { item.optJSONObject("game")?.text("name").orEmpty() },runCatching { java.time.LocalDate.parse(item.text("created_at").take(10)).toString() }.getOrDefault(""))
        }
        val meta = root.optJSONObject("meta")
        return VideoPage(results, meta?.let { it.optInt("current_page",page) < it.optInt("last_page",page) } ?: (items.length() >= 20))
    }
    private fun jsonUrl(node: Any?): String {
        if (node is JSONObject) {
            for (key in listOf("playlist_url","playlist","url","src","hls")) {
                val value = safeUrl(node.text(key))
                if (value.isNotEmpty()) return value
            }
            return jsonUrl(node.opt("data"))
        }
        if (node is JSONArray) for (i in 0 until node.length()) {
            val value = jsonUrl(node.opt(i)); if (value.isNotEmpty()) return value
        }
        return ""
    }
    fun resolve(endpoint: String): String {
        var url = safeUrl(endpoint)
        val seen = mutableSetOf<String>()
        repeat(4) {
            if (url.isBlank() || !seen.add(url)) throw IOException("Ungültige Playlist")
            val request = Request.Builder().url(url).header("Accept","application/vnd.apple.mpegurl, application/json, text/plain, */*").build()
            val next = client.newCall(request).execute().use { r ->
                if (!r.isSuccessful) throw IOException("Wiedergabe: HTTP ${r.code}")
                val body = r.body ?: throw IOException("Leere Playlist")
                val text = body.string().trim()
                if (text.startsWith("#EXTM3U")) return r.request.url.toString()
                if (text.startsWith("{") || text.startsWith("[")) jsonUrl(JSONTokener(text).nextValue()) else safeUrl(text)
            }
            url = next
        }
        throw IOException("Playlist nicht auflösbar")
    }
}
