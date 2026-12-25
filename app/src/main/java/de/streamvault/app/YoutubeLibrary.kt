package de.streamvault.app

import android.content.Context
import org.json.JSONObject

data class YtSaved(val video:YtVideo,val favorite:Boolean,val position:Long,val lastPlayed:Long)

/** Separate from Gronkh.tv's library/progress keys. Metadata is never kept indefinitely. */
class YoutubeLibrary(context:Context) {
    private val prefs=context.getSharedPreferences("youtube_library",Context.MODE_PRIVATE)
    private val settings=context.getSharedPreferences("youtube_settings",Context.MODE_PRIVATE)
    private val ttl=29L*24*60*60*1000
    private fun read(id:String)=runCatching { JSONObject(prefs.getString(id,"{}") ?: "{}") }.getOrDefault(JSONObject())
    private fun save(id:String,j:JSONObject) {
        if(YtRules.validId(id)) prefs.edit().putString(id,j.toString()).apply()
    }
    private fun fresh(j:JSONObject):Boolean {
        val whenFetched=j.optLong("metadataAt")
        val age=System.currentTimeMillis()-whenFetched
        return whenFetched>0 && age in 0 until ttl
    }
    private fun removeExpired(id:String,j:JSONObject) {
        if(j.has("metadataAt") && !fresh(j)) {
            for(key in listOf("title","thumbnail","published","metadataAt")) j.remove(key)
            save(id,j)
        }
    }
    private fun enrich(j:JSONObject,v:YtVideo) {
        // Only a genuine freshly fetched title is passed to updateMetadata().
        j.put("title",v.title).put("thumbnail",YtRules.safeThumbnail(v.thumbnail)).put("published",v.published)
            .put("metadataAt",System.currentTimeMillis())
    }
    fun updateMetadata(v:YtVideo) {
        if(!YtRules.validId(v.id) || !prefs.contains(v.id)) return
        val j=read(v.id); enrich(j,v); save(v.id,j)
    }
    fun record(v:YtVideo,freshMetadata:Boolean) {
        val j=read(v.id)
        if(freshMetadata) enrich(j,v) else removeExpired(v.id,j)
        j.put("lastPlayed",System.currentTimeMillis()); save(v.id,j)
    }
    fun toggleFavorite(v:YtVideo,freshMetadata:Boolean):Boolean {
        val j=read(v.id)
        if(freshMetadata) enrich(j,v) else removeExpired(v.id,j)
        val enabled=!j.optBoolean("favorite")
        j.put("favorite",enabled); save(v.id,j); return enabled
    }
    fun favorite(id:String)=read(id).optBoolean("favorite")
    fun position(id:String)=read(id).optLong("position").coerceAtLeast(0)
    fun progress(id:String,position:Long) {
        if(!YtRules.validId(id) || !prefs.contains(id)) return
        val j=read(id); removeExpired(id,j)
        j.put("position",position.coerceAtLeast(0)); save(id,j)
    }
    fun all():List<YtSaved> = prefs.all.keys.filter { YtRules.validId(it) }.map { id ->
        val j=read(id); removeExpired(id,j)
        val video=YtVideo(id,j.optString("title").ifBlank { "YouTube-Video • "+id },YtRules.safeThumbnail(j.optString("thumbnail")),j.optString("published"))
        YtSaved(video,j.optBoolean("favorite"),j.optLong("position").coerceAtLeast(0),j.optLong("lastPlayed"))
    }.sortedByDescending { it.lastPlayed }
    fun apiKey()=settings.getString("api_key","").orEmpty()
    fun setApiKey(key:String) { if(key.isBlank()) settings.edit().remove("api_key").apply() else settings.edit().putString("api_key",key).apply() }
    fun preferExternal()=settings.getBoolean("external",false)
    fun setPreferExternal(value:Boolean) { settings.edit().putBoolean("external",value).apply() }
}
