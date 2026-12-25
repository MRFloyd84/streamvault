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
            .put("playlist",v.playlist).put("seconds",v.seconds).put("game",v.game).put("archiveDate",v.archiveDate)
        fun decode(j:JSONObject)=Video(j.getString("id"),j.getString("title"),j.optString("thumbnail"),
            j.getString("playlist"),j.optLong("seconds"),j.optString("game"),j.optString("archiveDate"))
        fun intent(context:Context,v:Video)=Intent(context,PlayerActivity::class.java).putExtra("id",v.id)
            .putExtra("title",v.title).putExtra("thumbnail",v.thumbnail).putExtra("playlist",v.playlist)
            .putExtra("seconds",v.seconds).putExtra("game",v.game).putExtra("archiveDate",v.archiveDate)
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
    fun finish(v:Video)=setCompleted(v,true)
    private fun setCompleted(v:Video,completed:Boolean)=synchronized(lock) {
        val key="video:"+v.id
        val old=runCatching { JSONObject(stats.getString(key,"{}") ?: "{}") }.getOrDefault(JSONObject())
        old.put("title",v.title).put("game",v.game).put("completed",completed)
        stats.edit().putString(key,old.toString()).apply()
    }
    fun completed(id:String)=runCatching { JSONObject(stats.getString("video:"+id,"{}") ?: "{}").optBoolean("completed") }.getOrDefault(false)
    fun viewingMenu(activity:Activity,v:Video,refresh:()->Unit) {
        val library=Library(activity)
        val pos=library.position(v.id)
        val wasComplete=completed(v.id)
        val labels=mutableListOf<String>()
        val states=mutableListOf<Boolean>()
        if(!wasComplete || pos>0L) { labels.add("Als gesehen markieren"); states.add(true) }
        if(wasComplete || pos>0L) { labels.add("Als ungesehen markieren"); states.add(false) }
        AlertDialog.Builder(activity).setTitle("Wiedergabestatus • "+v.title)
            .setItems(labels.toTypedArray()) { _,i ->
                val seen=states[i]
                AlertDialog.Builder(activity).setTitle(labels[i]+"?")
                    .setMessage("Der gespeicherte Wiedergabefortschritt dieses Videos wird zurückgesetzt. Favoriten, Verlauf und bisherige Wiedergabezeit bleiben erhalten. Der Gesehen-Status wird lokal gespeichert.")
                    .setPositiveButton("Bestätigen") { _,_ ->
                        library.clearPosition(v.id)
                        setCompleted(v,seen)
                        TvWatchNext.update(activity,v,0L)
                        refresh()
                    }.setNegativeButton("Abbrechen",null).show()
            }.setNegativeButton("Schließen",null).show()
    }
    private fun playlists():JSONObject=runCatching { JSONObject(prefs.getString("playlists","{}") ?: "{}") }.getOrDefault(JSONObject())
    private fun writeLists(j:JSONObject) { prefs.edit().putString("playlists",j.toString()).apply() }
    private fun items(j:JSONObject,name:String):List<Video> {
        val a=j.optJSONArray(name) ?: return emptyList()
        return (0 until a.length()).mapNotNull { i -> runCatching { decode(a.getJSONObject(i)) }.getOrNull() }
    }
    private fun addToList(name:String,v:Video):Boolean=synchronized(lock) {
        val j=playlists(); val all=items(j,name)
        if(all.size>=200 || all.any { it.id==v.id }) return@synchronized false
        j.put(name,JSONArray((all+v).map { encode(it) })); writeLists(j); true
    }
    private fun createList(activity:Activity,done:(String)->Unit) {
        val input=android.widget.EditText(activity).apply { hint="Listenname"; setSingleLine() }
        AlertDialog.Builder(activity).setTitle("Neue Wiedergabeliste").setView(input).setPositiveButton("Erstellen") { _,_ ->
            val name=input.text.toString().trim().take(60)
            val ok=synchronized(lock) {
                val j=playlists()
                if(name.isBlank() || j.has(name) || j.length()>=40) false
                else { j.put(name,JSONArray()); writeLists(j); true }
            }
            if(ok) done(name) else Toast.makeText(activity,"Ungültiger oder bereits vorhandener Name / Listenlimit",Toast.LENGTH_SHORT).show()
        }.setNegativeButton("Abbrechen",null).show()
    }
    fun choosePlaylist(activity:Activity,v:Video) {
        val names=synchronized(lock) { playlists().keys().asSequence().toList().sorted() }
        fun add(name:String) { Toast.makeText(activity,if(addToList(name,v)) "Gespeichert in "+name else "Bereits enthalten oder Liste voll",Toast.LENGTH_SHORT).show() }
        AlertDialog.Builder(activity).setTitle("Video speichern").setItems((names+"Neue Liste …").toTypedArray()) { _,i ->
            if(i==names.size) createList(activity) { add(it) } else add(names[i])
        }.setNegativeButton("Abbrechen",null).show()
    }
    fun showPlaylists(activity:Activity,refresh:()->Unit) {
        val names=synchronized(lock) { playlists().keys().asSequence().toList().sorted() }
        AlertDialog.Builder(activity).setTitle("Persönliche Wiedergabelisten").setItems((names+"Neue Liste …").toTypedArray()) { _,i ->
            if(i==names.size) createList(activity) { showPlaylists(activity,refresh) }
            else showPlaylist(activity,names[i],refresh)
        }.setNegativeButton("Schließen",null).show()
    }
    private fun showPlaylist(activity:Activity,name:String,refresh:()->Unit) {
        val videos=synchronized(lock) { items(playlists(),name) }
        val builder=AlertDialog.Builder(activity).setTitle(name+" ("+videos.size+")")
        if(videos.isEmpty()) builder.setMessage("Über Video-Optionen kannst du Videos hinzufügen.")
        else builder.setItems(videos.map { it.title }.toTypedArray()) { _,i ->
            val v=videos[i]
            AlertDialog.Builder(activity).setTitle(v.title).setItems(arrayOf("Abspielen","In Warteschlange","Aus Liste entfernen")) { _,a ->
                when(a) {
                    0 -> { remove(v.id); activity.startActivity(intent(activity,v)) }
                    1 -> Toast.makeText(activity,if(add(v)) "Hinzugefügt" else "Bereits enthalten oder voll",Toast.LENGTH_SHORT).show()
                    2 -> { synchronized(lock) { val j=playlists(); j.put(name,JSONArray(items(j,name).filterNot { it.id==v.id }.map { encode(it) })); writeLists(j) }; refresh(); showPlaylist(activity,name,refresh) }
                }
            }.setNegativeButton("Schließen",null).show()
        }
        builder.setNeutralButton("Liste löschen") { _,_ ->
            AlertDialog.Builder(activity).setMessage("Liste »"+name+"« wirklich löschen?").setPositiveButton("Löschen") { _,_ ->
                synchronized(lock) { val j=playlists(); j.remove(name); writeLists(j) }; refresh()
            }.setNegativeButton("Abbrechen",null).show()
        }.setNegativeButton("Schließen",null).show()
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
    fun live(activity:Activity) { activity.startActivity(Intent(activity,TwitchActivity::class.java)) }
}
