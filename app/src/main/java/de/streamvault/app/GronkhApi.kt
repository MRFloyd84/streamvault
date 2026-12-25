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
data class VideoPage(val videos: List<Video>, val hasNext: Boolean, val currentPage:Int?=null, val lastPage:Int?=null)

object GronkhApi {
    private const val base = "https://backend.gronkh.tv/v3/"
    private val jar = object : CookieJar {
        private val cookies = mutableListOf<Cookie>()
        @Synchronized fun clearSession(url:HttpUrl,csrfUrl:HttpUrl) {
            cookies.removeAll { it.matches(url) || it.matches(csrfUrl) }
        }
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
                .header("User-Agent", "StreamVault/1.1.0 (Android; unofficial client)")
                .header("Origin", "https://gronkh.tv")
                .header("Referer", "https://gronkh.tv/").build()
            chain.proceed(request)
        }.build()
    private var initialized = false
    private val csrfUrl = (base + "csrf-cookie").toHttpUrlOrNull()!!
    private fun xsrf(url:HttpUrl):Cookie? = jar.loadForRequest(url)
        .filter { it.name == "XSRF-TOKEN" && it.value.isNotBlank() }
        .maxByOrNull { it.path.length }
    private fun session(url:HttpUrl, force:Boolean=false) {
        if (!force && initialized && xsrf(url)!=null) return
        initialized = false
        jar.clearSession(url,csrfUrl)
        client.newCall(Request.Builder().url(csrfUrl).header("Accept","application/json")
            .header("Cache-Control","no-cache").build()).execute().use {
            if (!it.isSuccessful) throw IOException("Archiv-Sitzung: HTTP "+it.code)
        }
        if(xsrf(url)==null) throw IOException("Archiv-Sitzung: Kein gültiges CSRF-Cookie erhalten.")
        initialized = true
    }
    // Serialize bootstrap and archive POST; avoid concurrent token refreshes.
    @Synchronized private fun archiveRequest(url:HttpUrl,payload:JSONObject):JSONObject {
        for(attempt in 0..1) {
            session(url,force=attempt==1)
            val cookie=xsrf(url) ?: throw IOException("Archiv-Sitzung: CSRF-Cookie fehlt.")
            val req=Request.Builder().url(url).header("Accept","application/json")
                .header("X-XSRF-TOKEN",URLDecoder.decode(cookie.value.replace("+","%2B"),"UTF-8"))
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
            client.newCall(req.build()).execute().use { response ->
                if(response.isSuccessful)
                    return JSONObject(response.body?.string() ?: throw IOException("Leere Antwort"))
                if(response.code!=419) throw IOException("Archiv: HTTP "+response.code)
                initialized=false
                if(attempt==1) throw IOException("Archiv-Sitzung abgelehnt (HTTP 419) trotz Erneuerung. Bitte später erneut versuchen.")
            }
        }
        throw IOException("Archiv-Sitzung konnte nicht erneuert werden.")
    }
    private fun safeUrl(value: String): String {
        val url = value.toHttpUrlOrNull() ?: return ""
        return if (url.isHttps) url.toString() else ""
    }
    private fun JSONObject.text(key: String) = if (isNull(key)) "" else optString(key, "")
    fun archive(query: String, page: Int, oldest:Boolean=false): VideoPage {
        val path = if (query.isBlank()) "videos/search/stream" else "videos/search"
        val payload = JSONObject().put("order","uploaded").put("dir",if(oldest) "asc" else "desc").put("page",page)
        if (query.isNotBlank()) payload.put("query",query)
        val url = (base + path).toHttpUrlOrNull()!!
        val root = archiveRequest(url,payload)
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
            Video(id,title,image,playlist,item.optLong("video_length",item.optJSONObject("meta")?.optLong("duration") ?: 0),item.optJSONObject("category")?.text("title").orEmpty().ifBlank { item.optJSONObject("game")?.text("name").orEmpty() },ArchiveDates.normalize(item.text("created_at"),item.text("public_release_on")))
        }
        val meta = root.optJSONObject("meta")
        val current=meta?.optInt("current_page",0)?.takeIf { it>0 }
        val last=meta?.optInt("last_page",0)?.takeIf { it>0 }
        val hasNext=if(current!=null && last!=null) current<last else items.length()>=20
        return VideoPage(results,hasNext,current,last)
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
