package de.streamvault.app

import android.content.Context
import org.json.JSONObject

data class SavedVideo(val video: Video, val lastPlayed: Long, val favorite: Boolean)

class Library(context: Context) {
    private val catalog = context.getSharedPreferences("library", Context.MODE_PRIVATE)
    private val progress = context.getSharedPreferences("progress", Context.MODE_PRIVATE)
    private fun encode(v: Video, last: Long, favorite: Boolean) = JSONObject()
        .put("id",v.id).put("title",v.title).put("thumbnail",v.thumbnail)
        .put("playlist",v.playlist).put("seconds",v.seconds).put("game",v.game).put("archiveDate",v.archiveDate.ifBlank { find(v.id)?.video?.archiveDate.orEmpty() }).put("last",last).put("favorite",favorite)
    private fun decode(raw: String): SavedVideo? = runCatching {
        val j=JSONObject(raw)
        SavedVideo(Video(j.getString("id"),j.getString("title"),j.optString("thumbnail"),
            j.getString("playlist"),j.optLong("seconds"),j.optString("game"),j.optString("archiveDate")),j.optLong("last"),j.optBoolean("favorite"))
    }.getOrNull()
    fun find(id: String): SavedVideo? = catalog.getString(id,null)?.let { decode(it) }
    fun position(id: String): Long = progress.getLong(id,0)
    fun clearPosition(id:String) { progress.edit().remove(id).apply() }
    fun all(): List<SavedVideo> = catalog.all.values.mapNotNull { (it as? String)?.let { raw -> decode(raw) } }
        .sortedByDescending { it.lastPlayed }
    fun remember(v: Video) {
        val old=find(v.id)
        if(old != null || position(v.id)>0)
            catalog.edit().putString(v.id,encode(v,old?.lastPlayed ?: System.currentTimeMillis(),old?.favorite ?: false).toString()).apply()
    }
    fun played(v: Video) {
        catalog.edit().putString(v.id,encode(v,System.currentTimeMillis(),find(v.id)?.favorite ?: false).toString()).apply()
    }
    fun favorite(v: Video): Boolean {
        val old=find(v.id)
        val enabled=old?.favorite != true
        catalog.edit().putString(v.id,encode(v,old?.lastPlayed ?: 0,enabled).toString()).apply()
        return enabled
    }
    fun export(): String {
        val c=JSONObject(); catalog.all.forEach { (k,v) -> if(v is String) c.put(k,v) }
        val p=JSONObject(); progress.all.forEach { (k,v) -> if(v is Long) p.put(k,v) }
        return JSONObject().put("format",1).put("library",c).put("progress",p).toString()
    }
    fun restore(raw: String, replace:Boolean=false) {
        val root=JSONObject(raw)
        require(root.getInt("format")==1)
        val c=root.getJSONObject("library"); val p=root.getJSONObject("progress")
        val ce=catalog.edit(); val pe=progress.edit()
        if(replace) { ce.clear(); pe.clear() }
        c.keys().forEach { k -> val s=c.getString(k); if(decode(s)?.video?.id==k) ce.putString(k,s) }
        p.keys().forEach { k -> pe.putLong(k,p.getLong(k).coerceAtLeast(0)) }
        ce.apply(); pe.apply()
    }
}
