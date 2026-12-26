package de.streamvault.app

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

data class YtVideo(val id:String,val title:String,val thumbnail:String,val published:String)
data class YtPage(val videos:List<YtVideo>,val next:String?=null,val remote:Boolean=false)
data class YtPlaylist(val id:String,val title:String,val thumbnail:String,val itemCount:Int)
data class YtPlaylistPage(val playlists:List<YtPlaylist>,val next:String?=null)
object YtRules {
    const val CHANNEL="UCYJ61XIK64sp6ZFFS8sctxw"
    const val CHANNEL_URL="https://www.youtube.com/channel/"+CHANNEL
    const val PLAYLISTS_URL=CHANNEL_URL+"/playlists"
    const val FEED="https://www.youtube.com/feeds/videos.xml?channel_id="+CHANNEL
    const val PUSH_FEED="https://www.youtube.com/xml/feeds/videos.xml?channel_id="+CHANNEL
    fun validId(id:String)=id.matches(Regex("[A-Za-z0-9_-]{11}"))
    fun validPlaylistId(id:String)=id.matches(Regex("[A-Za-z0-9_-]{10,100}"))
    fun ownedPlaylist(id:String,owner:String)=validPlaylistId(id) && owner==CHANNEL
    fun ownedPlaylistVideo(id:String,playlistOwner:String,videoOwner:String)=validId(id) && playlistOwner==CHANNEL && videoOwner==CHANNEL
    fun safeThumbnail(raw:String):String {
        val uri=runCatching { URI(raw) }.getOrNull() ?: return ""
        val host=uri.host?.lowercase(java.util.Locale.ROOT) ?: return ""
        return if(uri.scheme=="https" && uri.rawUserInfo==null && uri.port in listOf(-1,443) &&
            (host=="ytimg.com" || host.endsWith(".ytimg.com"))) raw else ""
    }
    fun date(raw:String):String=runCatching { Instant.parse(raw).toString().substring(0,10) }.getOrDefault("")
    fun matches(v:YtVideo,query:String,year:Int)=v.title.contains(query.trim(),ignoreCase=true) &&
        (year==0 || v.published.startsWith(year.toString()+"-"))
    fun yearValid(year:Int)=year==0 || year in 2005..LocalDate.now().year
    fun parseFeed(bytes:ByteArray):List<YtVideo> {
        require(bytes.size<=2_000_000) { "YouTube-Feed zu groß" }
        val raw=bytes.toString(Charsets.UTF_8)
        require(!raw.contains("<!DOCTYPE",true) && !raw.contains("<!ENTITY",true) && !raw.contains('\u0000')) { "Ungültiger XML-Feed" }
        val factory=DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware=true
            isExpandEntityReferences=false
        }
        val doc=factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
        val atom="http://www.w3.org/2005/Atom"
        val yt="http://www.youtube.com/xml/schemas/2015"
        val media="http://search.yahoo.com/mrss/"
        require(doc.documentElement.localName=="feed" && doc.documentElement.namespaceURI==atom) { "Ungültiger YouTube-Feed" }
        val entries=doc.getElementsByTagNameNS(atom,"entry")
        val results=linkedMapOf<String,YtVideo>()
        for(i in 0 until entries.length) {
            val e=entries.item(i) as? Element ?: continue
            fun field(ns:String,name:String)=e.getElementsByTagNameNS(ns,name).item(0)?.textContent.orEmpty().trim()
            val id=field(yt,"videoId")
            if(field(yt,"channelId")!=CHANNEL || !validId(id)) continue
            val title=field(atom,"title")
            if(title.isBlank()) continue
            val thumb=(e.getElementsByTagNameNS(media,"thumbnail").item(0) as? Element)?.getAttribute("url").orEmpty()
            if(!results.containsKey(id)) results[id]=YtVideo(id,title,safeThumbnail(thumb),date(field(atom,"published")))
        }
        return results.values.sortedByDescending { it.published }
    }
}

object YoutubeApi {
    private val http=OkHttpClient.Builder().connectTimeout(12,TimeUnit.SECONDS).readTimeout(20,TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()
    private fun get(url:String):ByteArray {
        val req=Request.Builder().url(url).header("User-Agent","StreamVault/1.3.2 (Android)").build()
        http.newCall(req).execute().use { r ->
            if(!r.isSuccessful) error("YouTube-Anfrage: HTTP "+r.code)
            val body=r.body ?: error("Leere YouTube-Antwort")
            if(body.contentLength()>2_000_000L) error("YouTube-Antwort zu groß")
            val out=ByteArrayOutputStream()
            body.byteStream().use { stream ->
                val buffer=ByteArray(8192)
                while(true) { val n=stream.read(buffer); if(n<0) break
                    if(out.size()+n>2_000_000) error("YouTube-Antwort zu groß")
                    out.write(buffer,0,n)
                }
            }
            return out.toByteArray()
        }
    }
    fun feed():YtPage {
        for(url in listOf(YtRules.FEED,YtRules.PUSH_FEED)) {
            val items=runCatching { YtRules.parseFeed(get(url)) }.getOrNull()
            if(!items.isNullOrEmpty()) return YtPage(items)
        }
        error("Der öffentliche YouTube-Feed liefert derzeit keine bestätigten Videos.")
    }
    fun validKeyFormat(key:String)=key.matches(Regex("[A-Za-z0-9_-]{20,120}"))
    fun validateKey(key:String) {
        val result=api(key,"playlists",mapOf("part" to "id","channelId" to YtRules.CHANNEL,"maxResults" to "1"))
        require(result.optJSONArray("items")!=null) { "Keine gültige Antwort von YouTube." }
    }
    private fun api(key:String,method:String,params:Map<String,String>):JSONObject {
        require(validKeyFormat(key)) { "Ungültiger API-Schlüssel" }
        val url=("https://www.googleapis.com/youtube/v3/"+method).toHttpUrl().newBuilder()
            .addQueryParameter("key",key).apply { params.forEach { (k,v) -> addQueryParameter(k,v) } }.build()
        // Never log the URL or exception text; it contains the local API key.
        return try { JSONObject(get(url.toString()).toString(Charsets.UTF_8)) }
        catch(e:Exception) {
            val code=Regex("HTTP (\\d{3})").find(e.message.orEmpty())?.groupValues?.getOrNull(1)
            error(when(code) {
                "400" -> "Schlüssel ungültig oder Anfrage abgelehnt (400). Bitte Schlüssel kopieren und erneut prüfen."
                "401" -> "Google hat den Schlüssel nicht akzeptiert (401)."
                "403" -> "Zugriff verweigert (403): YouTube Data API v3 aktivieren, Schlüsseleinschränkungen und Kontingent prüfen."
                "429" -> "Google-Kontingent vorübergehend erreicht (429)."
                null -> "YouTube Data API nicht erreichbar."
                else -> "YouTube Data API: HTTP "+code
            })
        }
    }
    private fun entries(j:JSONObject):List<JSONObject> {
        val items=j.optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { items.optJSONObject(it) }
    }
    private fun snippetVideo(id:String,s:JSONObject):YtVideo? {
        if(!YtRules.validId(id) || s.optString("channelId")!=YtRules.CHANNEL) return null
        val title=s.optString("title").takeIf { it.isNotBlank() } ?: return null
        val thumbs=s.optJSONObject("thumbnails")
        val thumb=listOf("high","medium","default").firstNotNullOfOrNull { name ->
            thumbs?.optJSONObject(name)?.optString("url")?.let { YtRules.safeThumbnail(it) }?.takeIf { it.isNotEmpty() }
        }.orEmpty()
        return YtVideo(id,title,thumb,YtRules.date(s.optString("publishedAt")))
    }
    private fun thumbnail(snippet:JSONObject):String {
        val thumbs=snippet.optJSONObject("thumbnails")
        return listOf("high","medium","default").firstNotNullOfOrNull { name ->
            thumbs?.optJSONObject(name)?.optString("url")?.let { YtRules.safeThumbnail(it) }?.takeIf { it.isNotEmpty() }
        }.orEmpty()
    }
    fun playlists(key:String,page:String?):YtPlaylistPage {
        val params=linkedMapOf("part" to "snippet,contentDetails","channelId" to YtRules.CHANNEL,"maxResults" to "50")
        page?.takeIf { it.isNotBlank() }?.let { params["pageToken"]=it }
        val result=api(key,"playlists",params)
        val items=entries(result).mapNotNull { item ->
            val snippet=item.optJSONObject("snippet") ?: return@mapNotNull null
            val id=item.optString("id")
            if(!YtRules.ownedPlaylist(id,snippet.optString("channelId"))) return@mapNotNull null
            val title=snippet.optString("title").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            YtPlaylist(id,title,thumbnail(snippet),item.optJSONObject("contentDetails")?.optInt("itemCount",0)?.coerceAtLeast(0) ?: 0)
        }
        return YtPlaylistPage(items.distinctBy { it.id },result.optString("nextPageToken").takeIf { it.isNotBlank() })
    }
    fun playlistVideos(key:String,playlistId:String,page:String?):YtPage {
        require(YtRules.validPlaylistId(playlistId)) { "Ungültige Playlist" }
        if(page==null) {
            val result=api(key,"playlists",mapOf("part" to "snippet","id" to playlistId))
            require(entries(result).any { it.optString("id")==playlistId && YtRules.ownedPlaylist(playlistId,it.optJSONObject("snippet")?.optString("channelId").orEmpty()) }) {
                "Playlist gehört nicht zum Gronkh-Hauptkanal oder ist nicht öffentlich."
            }
        }
        val params=linkedMapOf("part" to "snippet,contentDetails,status","playlistId" to playlistId,"maxResults" to "50")
        page?.takeIf { it.isNotBlank() }?.let { params["pageToken"]=it }
        val result=api(key,"playlistItems",params)
        val items=entries(result).mapNotNull { item ->
            val snippet=item.optJSONObject("snippet") ?: return@mapNotNull null
            val id=item.optJSONObject("contentDetails")?.optString("videoId").orEmpty()
            if(snippet.optString("playlistId")!=playlistId ||
                !YtRules.ownedPlaylistVideo(id,snippet.optString("channelId"),snippet.optString("videoOwnerChannelId")) ||
                item.optJSONObject("status")?.optString("privacyStatus")=="private") return@mapNotNull null
            val v=snippetVideo(id,snippet) ?: return@mapNotNull null
            // Preserve YouTube's playlist sequence; the date added to playlist is not the upload date.
            val date=YtRules.date(item.optJSONObject("contentDetails")?.optString("videoPublishedAt").orEmpty())
            v.copy(published=date)
        }
        return YtPage(items,result.optString("nextPageToken").takeIf { it.isNotBlank() },true)
    }
    fun archive(key:String,query:String,year:Int,page:String?):YtPage {
        require(YtRules.yearValid(year))
        val params=linkedMapOf("part" to "snippet","maxResults" to "50")
        page?.takeIf { it.isNotBlank() }?.let { params["pageToken"]=it }
        val result:JSONObject
        val videos:List<YtVideo>
        if(query.isNotBlank() || year!=0) {
            params["channelId"]=YtRules.CHANNEL; params["type"]="video"; params["order"]="date"
            if(query.isNotBlank()) params["q"]=query.take(200)
            if(year!=0) { params["publishedAfter"]="${year}-01-01T00:00:00Z"; params["publishedBefore"]="${year+1}-01-01T00:00:00Z" }
            result=api(key,"search",params)
            videos=entries(result).mapNotNull { item ->
                snippetVideo(item.optJSONObject("id")?.optString("videoId").orEmpty(),item.optJSONObject("snippet") ?: return@mapNotNull null)
            }
        } else {
            val channel=entries(api(key,"channels",mapOf("part" to "contentDetails","id" to YtRules.CHANNEL))).firstOrNull { it.optString("id")==YtRules.CHANNEL }
            val upload=channel?.optJSONObject("contentDetails")?.optJSONObject("relatedPlaylists")?.optString("uploads").orEmpty()
            require(upload.isNotBlank()) { "Upload-Liste des Hauptkanals nicht verfügbar." }
            params["part"]="snippet,contentDetails"; params["playlistId"]=upload
            result=api(key,"playlistItems",params)
            videos=entries(result).mapNotNull { item ->
                val s=item.optJSONObject("snippet") ?: return@mapNotNull null
                if(s.optString("videoOwnerChannelId")!=YtRules.CHANNEL) return@mapNotNull null
                // playlist-item snippet.channelId identifies the playlist owner; verify both.
                val id=item.optJSONObject("contentDetails")?.optString("videoId").orEmpty()
                val v=snippetVideo(id,s) ?: return@mapNotNull null
                val published=YtRules.date(item.optJSONObject("contentDetails")?.optString("videoPublishedAt").orEmpty())
                if(published.isNotEmpty()) v.copy(published=published) else v
            }
        }
        return YtPage(videos.distinctBy { it.id },result.optString("nextPageToken").takeIf { it.isNotBlank() },true)
    }
}

