package de.streamvault.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import java.util.concurrent.Executors

/** Explicit opt-in; TV launcher decides whether rows appear. No external URL accepted on launch. */
object TvWatchNext {
    private val worker=Executors.newSingleThreadExecutor()
    private const val scheme="streamvault"
    private const val host="continue"
    private fun prefs(c:Context)=c.getSharedPreferences("tvHome",Context.MODE_PRIVATE)
    fun intentVideo(activity:Activity):Video? {
        val data=activity.intent.data ?: return null
        if(data.scheme!=scheme || data.host!=host || data.pathSegments.size!=1) return null
        val id=data.pathSegments[0]
        if(id.length !in 1..160) return null
        return Library(activity).find(id)?.video
    }
    fun menu(activity:Activity) {
        val enabled=prefs(activity).getBoolean("enabled",false)
        AlertDialog.Builder(activity).setTitle("TV-Startbildschirm")
            .setMessage("Weiterschauen-Karten auf unterstützten Android-TV-Launchern. Dabei werden nur Titel, Vorschaubild und Fortschritt an den lokalen TV-Anbieter übergeben. Google TV kann diese Funktion ausblenden.")
            .setPositiveButton(if(enabled) "Deaktivieren" else "Aktivieren") { _,_ ->
                prefs(activity).edit().putBoolean("enabled",!enabled).apply()
                val c=activity.applicationContext
                worker.execute {
                    val ok=runCatching {
                        if(enabled) {
                            val p=prefs(c)
                            p.all.filterKeys { it.startsWith("id:") }.forEach { (key,value) ->
                                if(value is Long) c.contentResolver.delete(TvContractCompat.buildWatchNextProgramUri(value),null,null)
                                p.edit().remove(key).apply()
                            }
                        } else {
                            val l=Library(c); l.all().filter { l.position(it.video.id)>0 }.take(12).forEach { updateNow(c,it.video,l.position(it.video.id)) }
                        }
                    }.isSuccess
                    activity.runOnUiThread { if(!activity.isDestroyed) Toast.makeText(activity,if(ok) "TV-Einstellung gespeichert" else "Launcher unterstützt Watch Next nicht vollständig",Toast.LENGTH_LONG).show() }
                }
            }.setNegativeButton("Schließen",null).show()
    }
    fun update(context:Context,v:Video,pos:Long) {
        val c=context.applicationContext
        if(!Device.isTv(c) || !prefs(c).getBoolean("enabled",false)) return
        worker.execute { if(prefs(c).getBoolean("enabled",false)) runCatching { updateNow(c,v,pos) } }
    }
    private fun updateNow(c:Context,v:Video,pos:Long) {
        val p=prefs(c); val k="id:"+v.id; val existing=p.getLong(k,-1)
        if(pos<=0 || v.seconds<=0 || pos>=v.seconds*1000L-5000) {
            if(existing>=0) c.contentResolver.delete(TvContractCompat.buildWatchNextProgramUri(existing),null,null)
            p.edit().remove(k).apply()
            return
        }
        val uri=Uri.Builder().scheme(scheme).authority(host).appendPath(v.id).build()
        val launch=Intent(Intent.ACTION_VIEW,uri,c,TvActivity::class.java).toUri(Intent.URI_INTENT_SCHEME)
        val program=WatchNextProgram.Builder().setType(TvContractCompat.WatchNextPrograms.TYPE_CLIP)
            .setWatchNextType(TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE)
            .setTitle(v.title).setDescription(v.game).setInternalProviderId(v.id)
            .setLastEngagementTimeUtcMillis(System.currentTimeMillis())
            .setLastPlaybackPositionMillis(pos.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            .setDurationMillis((v.seconds*1000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            .setIntentUri(Uri.parse(launch))
        if(v.thumbnail.startsWith("https://")) program.setPosterArtUri(Uri.parse(v.thumbnail))
        val values=program.build().toContentValues()
        if(existing>=0 && c.contentResolver.update(TvContractCompat.buildWatchNextProgramUri(existing),values,null,null)>0) return
        val inserted=c.contentResolver.insert(TvContractCompat.WatchNextPrograms.CONTENT_URI,values) ?: return
        p.edit().putLong(k,ContentUris.parseId(inserted)).apply()
    }
}
