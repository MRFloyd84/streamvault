package de.streamvault.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Explicit allowlist, not a dump of shared_prefs. No sessions, account credentials,
 * sync URL/token/baseline, device IDs, update state, or opt-in permissions.
 */
object BackupSnapshot {
    val sections=listOf("library","progress","youtube_library","youtube_settings","watchtools","watchstats","browse_ui","twitch_player")
    private val videoId=Regex("[A-Za-z0-9_-]{11}")
    private val ytKey=Regex("[A-Za-z0-9_-]{20,120}")
    private fun identifier(key:String)=key.length in 1..160 && key.none { it.isISOControl() }
    private fun allowed(section:String,key:String)=when(section) {
        "library","progress" -> identifier(key)
        "youtube_library" -> videoId.matches(key)
        "youtube_settings" -> key in setOf("api_key","external")
        "watchtools" -> key in setOf("queue","playlists","autoplay")
        "watchstats" -> (key.startsWith("video:") && identifier(key.removePrefix("video:"))) || key.matches(Regex("month:[0-9]{4}-[0-9]{2}"))
        "browse_ui" -> key in setOf("recent_searches","tv_start_mode","tv_last_tab")
        "twitch_player" -> key=="chat_width"
        else -> false
    }
    private fun str(v:Any):String {
        require(v is String && v.length<=8*1024*1024)
        return v
    }
    private fun long(v:Any):Long {
        require(v is Int || v is Long)
        return (v as Number).toLong().also { require(it>=0) }
    }
    private fun bool(v:Any):Boolean { require(v is Boolean); return v }
    private fun small(v:Any,range:IntRange):Int {
        val n=long(v)
        require(n>=range.first && n<=range.last)
        return n.toInt()
    }
    private fun video(j:JSONObject):String {
        val id=str(j.get("id")); require(identifier(id))
        require(str(j.get("title")).length<=20000)
        // The playback layer independently verifies provider URLs before use.
        str(j.get("playlist")); return id
    }
    private fun videoArray(a:JSONArray,max:Int) {
        require(a.length()<=max)
        for(i in 0 until a.length()) video(a.getJSONObject(i))
    }
    private fun youtube(raw:String,now:Long):String {
        val j=JSONObject(raw)
        val clean=JSONObject()
        if(j.has("favorite")) clean.put("favorite",bool(j.get("favorite")))
        for(field in listOf("position","lastPlayed")) if(j.has(field)) clean.put(field,long(j.get(field)))
        val fetched=j.optLong("metadataAt",0)
        // Keep original metadata age. Never refresh dates by exporting/importing.
        if(fetched>0 && fetched<=now && now-fetched<29L*24*60*60*1000) {
            for(field in listOf("title","published")) if(j.has(field)) clean.put(field,str(j.get(field)))
            if(j.has("thumbnail")) clean.put("thumbnail",YtRules.safeThumbnail(str(j.get("thumbnail"))))
            clean.put("metadataAt",fetched)
        }
        return clean.toString()
    }
    private fun value(section:String,key:String,v:Any,now:Long):Any=when(section) {
        "library" -> str(v).also { raw -> require(video(JSONObject(raw))==key) }
        "progress" -> long(v)
        "youtube_library" -> youtube(str(v),now)
        "youtube_settings" -> if(key=="external") bool(v) else str(v).also { require(ytKey.matches(it)) }
        "watchtools" -> when(key) {
            "queue" -> str(v).also { videoArray(JSONArray(it),100) }
            "playlists" -> str(v).also {
                val j=JSONObject(it); require(j.length()<=40)
                j.keys().forEach { name -> require(name.length in 1..60); videoArray(j.getJSONArray(name),200) }
            }
            else -> bool(v)
        }
        "watchstats" -> if(key.startsWith("month:")) long(v) else str(v).also { raw ->
            val j=JSONObject(raw)
            if(j.has("ms")) long(j.get("ms"))
            if(j.has("completed")) bool(j.get("completed"))
        }
        "browse_ui" -> when(key) {
            "recent_searches" -> str(v).also { raw ->
                val j=JSONArray(raw); require(j.length()<=8)
                for(i in 0 until j.length()) require(str(j.get(i)).length<=200)
            }
            "tv_start_mode" -> small(v,0..3)
            else -> small(v,0..4)
        }
        "twitch_player" -> small(v,22..33).also { require(it in listOf(22,27,33)) }
        else -> error("Unbekannter Sicherungsbereich")
    }
    /** For export, ignore unknown future preference keys rather than silently exporting secrets. */
    fun capture(context:Context,now:Long=System.currentTimeMillis()):ByteArray {
        val content=JSONObject()
        sections.forEach { section ->
            val part=JSONObject()
            context.getSharedPreferences(section,Context.MODE_PRIVATE).all.forEach { (key,v) ->
                if(v!=null && allowed(section,key) && !(section=="youtube_settings" && key=="api_key" && v==""))
                    part.put(key,value(section,key,v,now))
            }
            content.put(section,part)
        }
        return JSONObject().put("format",1).put("sections",content).toString().toByteArray(Charsets.UTF_8)
    }
    /** Fully parse and validate before touching any preferences. */
    fun parse(plain:ByteArray,now:Long=System.currentTimeMillis()):Map<String,Map<String,Any>> {
        require(plain.size in 1..BackupCrypto.MAX_PLAIN)
        val root=JSONObject(plain.toString(Charsets.UTF_8))
        require(root.getInt("format")==1)
        val groups=root.getJSONObject("sections")
        require(groups.keys().asSequence().toSet()==sections.toSet())
        return sections.associateWith { section ->
            val group=groups.getJSONObject(section)
            require(group.length()<=100000)
            group.keys().asSequence().associateWith { key ->
                require(allowed(section,key)) { "Unbekanntes Sicherungsfeld." }
                value(section,key,group.get(key),now)
            }
        }
    }
    @Synchronized fun restore(context:Context,snapshot:Map<String,Map<String,Any>>) {
        val previous=sections.associateWith { section ->
            context.getSharedPreferences(section,Context.MODE_PRIVATE).all.filterKeys { allowed(section,it) }
        }
        fun write(section:String,data:Map<String,*>) {
            val p=context.getSharedPreferences(section,Context.MODE_PRIVATE)
            val e=p.edit()
            p.all.keys.filter { allowed(section,it) }.forEach { e.remove(it) }
            data.forEach { (k,v) ->
                require(allowed(section,k))
                when(v) {
                    is String -> e.putString(k,v)
                    is Long -> e.putLong(k,v)
                    is Int -> e.putInt(k,v)
                    is Boolean -> e.putBoolean(k,v)
                    null -> Unit
                    else -> error("Ungültiges Feld")
                }
            }
            check(e.commit()) { "Speichern fehlgeschlagen." }
        }
        try {
            sections.forEach { write(it,snapshot.getValue(it)) }
        } catch(e:Exception) {
            // SharedPreferences has no multi-file transaction. Best-effort rollback on I/O failure.
            sections.forEach { runCatching { write(it,previous.getValue(it)) } }
            throw e
        }
    }
}
