package de.streamvault.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class WatchTools(private val context:Context) {
    private val prefs=context.getSharedPreferences("watchtools",Context.MODE_PRIVATE)
    private val stats=context.getSharedPreferences("watchstats",Context.MODE_PRIVATE)
    private val lock=Companion
    companion object {
        fun encode(v:Video)=JSONObject().put("id",v.id).put("title",v.title).put("thumbnail",v.thumbnail)
            .put("playlist",v.playlist).put("seconds",v.seconds).put("game",v.game)
        fun decode(j:JSONObject)=Video(j.getString("id"),j.getString("title"),j.optString("thumbnail"),
            j.getString("playlist"),j.optLong("seconds"),j.optString("game"))
        fun intent(context:Context,v:Video)=Intent(context,PlayerActivity::class.java).putExtra("id",v.id)
            .putExtra("title",v.title).putExtra("thumbnail",v.thumbnail).putExtra("playlist",v.playlist)
            .putExtra("seconds",v.seconds).putExtra("game",v.game)
    }
    fun queue():List<Video> = synchronized(lock) {
        runCatching {
            val a=JSONArray(prefs.getString("queue","[]")); (0 until a.length()).map { decode(a.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }
    private fun store(q:List<Video>) { prefs.edit().putString("queue",JSONArray(q.map { encode(it) }).toString()).apply() }
    fun add(v:Video):Boolean = synchronized(lock) {
        val q=queue()
        if(q.any { it.id==v.id } || q.size>=100) return@synchronized false
        store(q+v); true
    }
    fun remove(id:String)=synchronized(lock) { store(queue().filterNot { it.id==id }) }
    fun moveFirst(id:String)=synchronized(lock) { val q=queue(); q.firstOrNull { it.id==id }?.let { store(listOf(it)+q.filterNot { x -> x.id==id }) }; Unit }
    fun auto()=prefs.getBoolean("autoplay",false)
    fun setAuto(on:Boolean) { prefs.edit().putBoolean("autoplay",on).apply() }
    fun addTime(v:Video,millis:Long)=synchronized(lock) {
        if(millis<=0 || millis>15000) return@synchronized
        val month=SimpleDateFormat("yyyy-MM",Locale.US).format(Date())
        val key="video:"+v.id
        val old=runCatching { JSONObject(stats.getString(key,"{}") ?: "{}") }.getOrDefault(JSONObject())
        old.put("title",v.title).put("game",v.game).put("ms",old.optLong("ms")+millis)
        stats.edit().putString(key,old.toString()).putLong("month:"+month,stats.getLong("month:"+month,0)+millis).apply()
    }
    fun finish(v:Video)=synchronized(lock) {
        val key="video:"+v.id
        val old=runCatching { JSONObject(stats.getString(key,"{}") ?: "{}") }.getOrDefault(JSONObject())
        old.put("title",v.title).put("game",v.game).put("completed",true)
        stats.edit().putString(key,old.toString()).apply()
    }
    private fun duration(ms:Long):String {
        val min=ms/60000
        return (min/60).toString()+" h "+(min%60)+" min"
    }
    fun summary():String {
        val data=stats.all
        val entries=data.filterKeys { it.startsWith("video:") }.values.mapNotNull { raw ->
            runCatching { JSONObject(raw as String) }.getOrNull()
        }
        val games=entries.filter { it.optString("game").isNotBlank() }.groupBy { it.optString("game") }
            .mapValues { (_,items) -> items.sumOf { it.optLong("ms") } }.entries.sortedByDescending { it.value }.take(5)
        val months=data.filterKeys { it.startsWith("month:") }.entries.sortedByDescending { it.key }.take(6)
        return buildString {
            append("Wiedergabezeit: "+duration(entries.sumOf { it.optLong("ms") }))
            append("\nAngesehene Videos: "+entries.count { it.optLong("ms")>0 })
            append("\nBis zum Ende gespielt: "+entries.count { it.optBoolean("completed") })
            if(games.isNotEmpty()) { append("\n\nSpiele nach Wiedergabezeit"); games.forEach { append("\n"+it.key+": "+duration(it.value)) } }
            if(months.isNotEmpty()) { append("\n\nMonate"); months.forEach { append("\n"+it.key.removePrefix("month:")+": "+duration((it.value as? Long) ?: 0L)) } }
            append("\n\nNur lokale Messungen ab Version 0.5.0. Vorspulen zählt nicht.")
        }
    }
    fun showQueue(activity:Activity,refresh:()->Unit) {
        val q=queue()
        val builder=AlertDialog.Builder(activity).setTitle("Warteschlange ("+q.size+")")
        if(q.isEmpty()) builder.setMessage("Über Video-Optionen kannst du Streams hinzufügen.")
        else builder.setItems(q.map { it.title }.toTypedArray()) { _,i ->
            val v=q[i]
            AlertDialog.Builder(activity).setTitle(v.title).setItems(arrayOf("Abspielen","An erste Stelle","Entfernen")) { _,action ->
                when(action) {
                    0 -> { remove(v.id); activity.startActivity(intent(activity,v)) }
                    1 -> { moveFirst(v.id); refresh(); showQueue(activity,refresh) }
                    2 -> { remove(v.id); refresh(); showQueue(activity,refresh) }
                }
            }.setNegativeButton("Schließen",null).show()
        }
        builder.setNeutralButton(if(auto()) "Autoplay aus" else "Autoplay an") { _,_ -> setAuto(!auto()); showQueue(activity,refresh) }
            .setNegativeButton("Schließen",null).show()
    }
    fun live(activity:Activity) {
        AlertDialog.Builder(activity).setTitle("Live auf Twitch")
            .setMessage("Der aktuelle Live-Status ist im offiziellen Twitch-Client sichtbar. StreamVault verwendet keine privaten Twitch-Schlüssel.")
            .setItems(arrayOf("Gronkh","GronkhTV 24/7")) { _,i ->
                val uri=Uri.parse(if(i==0) "https://www.twitch.tv/gronkh" else "https://www.twitch.tv/gronkhtv")
                runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW,uri)) }.onFailure {
                    Toast.makeText(activity,"Keine geeignete Twitch-App oder Browser installiert.",Toast.LENGTH_LONG).show()
                }
            }.setNegativeButton("Schließen",null).show()
    }
}
