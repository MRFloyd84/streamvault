package de.streamvault.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.widget.*
import android.text.InputType
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class SyncTools(private val activity:Activity,private val refresh:()->Unit) {
    companion object {
        private val executor=Executors.newSingleThreadExecutor()
        private val http=OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).readTimeout(20,TimeUnit.SECONDS)
            .callTimeout(30,TimeUnit.SECONDS).followRedirects(false).build()
        private const val limit=4*1024*1024
        private val busy=java.util.concurrent.atomic.AtomicBoolean(false)
        fun syncInProgress()=busy.get()
        private var lastAuto=0L
    }
    private val prefs=activity.getSharedPreferences("sync",Context.MODE_PRIVATE)
    private val library=Library(activity)
    private fun toast(t:String) { if(!activity.isFinishing && !activity.isDestroyed) Toast.makeText(activity,t,Toast.LENGTH_LONG).show() }
    fun menu() {
        AlertDialog.Builder(activity).setTitle("Bibliothek synchronisieren")
            .setItems(arrayOf("Server einrichten","Sicher zusammenführen",if(prefs.getBoolean("auto",false)) "Auto-Abgleich ausschalten" else "Auto-Abgleich einschalten","Bibliothek an Server senden (ersetzen)","Bibliothek vom Server übernehmen (ersetzen)","Verbindung löschen")) { _,i ->
                when(i) {
                    0 -> configure()
                    1 -> merge(false)
                    2 -> {
                        if(prefs.getString("url","").isNullOrBlank()) configure()
                        else { val enabled=!prefs.getBoolean("auto",false); prefs.edit().putBoolean("auto",enabled).apply(); toast(if(enabled) "Auto-Abgleich beim Öffnen aktiv" else "Auto-Abgleich aus"); if(enabled) merge(false) }
                    }
                    3 -> confirm(true)
                    4 -> confirm(false)
                    5 -> { if(busy.get()) toast("Abgleich läuft") else { prefs.edit().clear().apply(); toast("Verbindung entfernt") } }
                }
            }.setNegativeButton("Schließen",null).show()
    }
    private fun configure() {
        val box=LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL; setPadding(24,8,24,8) }
        val url=EditText(activity).apply { hint="https://server.example/snapshot"; setSingleLine(); inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI; setText(prefs.getString("url","")) }
        val token=EditText(activity).apply { hint="Server-Token"; setSingleLine(); inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; setText(prefs.getString("token","")) }
        box.addView(url); box.addView(token)
        AlertDialog.Builder(activity).setTitle("Eigener HTTPS-Sync-Server").setView(box)
            .setPositiveButton("Speichern") { _,_ ->
                val u=url.text.toString().trim().toHttpUrlOrNull()
                val t=token.text.toString().trim()
                if(u==null || !u.isHttps || u.username.isNotEmpty() || u.password.isNotEmpty() || u.query!=null || u.fragment!=null || t.length<32 || !t.matches(Regex("[A-Za-z0-9_-]+"))) toast("Gültige HTTPS-Adresse und Token (mindestens 32 Zeichen) erforderlich.")
                else if(busy.get()) toast("Abgleich läuft")
                else { val e=prefs.edit(); if(prefs.getString("url","")!=u.toString() || prefs.getString("token","")!=t) e.remove("baseline").remove("auto")
                    e.putString("url",u.toString()).putString("token",t).apply(); toast("Server gespeichert") }
            }.setNegativeButton("Abbrechen",null).show()
    }
    fun onResume() {
        if(!prefs.getBoolean("auto",false)) return
        val now=android.os.SystemClock.elapsedRealtime()
        if(now-lastAuto<15000 && lastAuto!=0L) return
        lastAuto=now
        merge(true)
    }
    private fun readBody(r:Response):String {
        val b=r.body ?: throw IOException("Leere Antwort")
        return b.byteStream().use { stream ->
            val out=java.io.ByteArrayOutputStream(); val bytes=ByteArray(8192)
            while(true) { val n=stream.read(bytes); if(n<0) break; out.write(bytes,0,n); require(out.size()<=limit) }
            out.toString("UTF-8")
        }
    }
    private data class Snapshot(val videos:Map<String,String>,val progress:Map<String,Long>) {
        fun encode():String=JSONObject().put("format",1).put("library",JSONObject(videos)).put("progress",JSONObject(progress)).toString()
    }
    private fun parse(raw:String):Snapshot {
        require(raw.toByteArray().size<=limit)
        val j=JSONObject(raw); require(j.getInt("format")==1)
        val c=j.getJSONObject("library"); val p=j.getJSONObject("progress")
        return Snapshot(c.keys().asSequence().associateWith { k ->
            val item=JSONObject(c.getString(k))
            require(item.getString("id")==k && item.getString("playlist").startsWith("https://"))
            // Canonicalize relevant fields so JSON key ordering doesn't cause conflicts.
            JSONObject().put("id",k).put("title",item.getString("title")).put("thumbnail",item.optString("thumbnail"))
                .put("playlist",item.getString("playlist")).put("seconds",item.optLong("seconds")).put("game",item.optString("game"))
                .put("archiveDate",item.optString("archiveDate")).put("last",item.optLong("last")).put("favorite",item.optBoolean("favorite")).toString()
        },p.keys().asSequence().associateWith { k -> p.getLong(k).also { require(it>=0) } })
    }
    private fun merge(silent:Boolean) {
        val url=prefs.getString("url","").orEmpty(); val token=prefs.getString("token","").orEmpty()
        if(url.isBlank()) { if(!silent) configure(); return }
        if(!busy.compareAndSet(false,true)) { if(!silent) toast("Abgleich läuft bereits"); return }
        val original=library.export()
        val base=prefs.getString("baseline",null)
        if(!silent) toast("Sicherer Abgleich …")
        executor.execute {
            val result=runCatching {
                val local=parse(original)
                val previous=base?.let { parse(it) } ?: Snapshot(emptyMap(),emptyMap())
                val (etag,remote)=http.newCall(Request.Builder().url(url).header("Authorization","Bearer "+token).build()).execute().use { r ->
                    if(!r.isSuccessful) throw IOException("Server: HTTP "+r.code)
                    (r.header("ETag") ?: throw IOException("Server-Version fehlt")) to parse(readBody(r))
                }
                val merged=Snapshot(SyncMerge.map(previous.videos,local.videos,remote.videos),SyncMerge.map(previous.progress,local.progress,remote.progress))
                val raw=merged.encode()
                require(raw.toByteArray().size<=limit)
                if(merged!=remote) {
                    val req=Request.Builder().url(url).header("Authorization","Bearer "+token).header("If-Match",etag)
                        .put(raw.toRequestBody("application/json".toMediaType())).build()
                    http.newCall(req).execute().use { r -> if(!r.isSuccessful) throw IOException(if(r.code==412) "Server zwischenzeitlich geändert – erneut prüfen" else "Server: HTTP "+r.code) }
                }
                raw
            }
            activity.runOnUiThread {
                busy.set(false)
                if(activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                result.onSuccess { raw ->
                    val applied=runCatching {
                        // Never overwrite progress changed while the HTTP request was in flight.
                        check(parse(library.export())==parse(original)) { "Lokale Bibliothek wurde geändert – erneut abgleichen." }
                        library.restore(raw,true)
                        prefs.edit().putString("baseline",raw).apply()
                    }
                    if(applied.isSuccess) { refresh(); if(!silent) toast("Bibliotheken sicher zusammengeführt") }
                    else toast(applied.exceptionOrNull()?.message ?: "Abgleich nicht übernommen")
                }.onFailure { if(!silent || it is IllegalStateException) toast(it.message ?: "Abgleich fehlgeschlagen") }
            }
        }
    }
    private fun confirm(push:Boolean) {
        if(prefs.getString("url","").isNullOrBlank()) { configure(); return }
        AlertDialog.Builder(activity).setTitle(if(push) "An Server senden" else "Vom Server übernehmen")
            .setMessage(if(push) "Der aktuelle Stand dieses Geräts ersetzt den Server-Stand. Bei gleichzeitigen Änderungen wird der Upload abgebrochen." else "Der Server-Stand ersetzt Favoriten und Wiedergabepositionen auf diesem Gerät. Nicht synchronisierte lokale Änderungen können verloren gehen. Sichere bei Bedarf zuerst die Bibliothek.")
            .setPositiveButton("Bestätigen") { _,_ -> transfer(push) }.setNegativeButton("Abbrechen",null).show()
    }
    private fun transfer(push:Boolean) {
        val url=prefs.getString("url","").orEmpty()
        val token=prefs.getString("token","").orEmpty()
        val snapshot=if(push) library.export() else ""
        if(snapshot.toByteArray().size>limit) { toast("Bibliothek zu groß"); return }
        if(!busy.compareAndSet(false,true)) { toast("Abgleich läuft bereits"); return }
        toast("Synchronisiere …")
        executor.execute {
            val result=runCatching {
                val req=Request.Builder().url(url).header("Authorization","Bearer "+token)
                val revision=http.newCall(req.get().build()).execute().use { r ->
                    if(!r.isSuccessful) throw IOException("Server: HTTP "+r.code)
                    val rev=r.header("ETag") ?: throw IOException("Server-Version fehlt")
                    if(!push) {
                        val body=r.body ?: throw IOException("Leere Antwort")
                        val bytes=body.byteStream().use { stream ->
                            val out=java.io.ByteArrayOutputStream(); val b=ByteArray(8192)
                            while(true) { val n=stream.read(b); if(n<0) break; out.write(b,0,n); require(out.size()<=limit) }
                            out.toByteArray()
                        }
                        val raw=bytes.toString(Charsets.UTF_8)
                        val json=JSONObject(raw)
                        require(json.getInt("format")==1)
                        if(r.header("X-StreamVault-Empty")=="1") throw IOException("Noch kein Geräte-Stand auf dem Server")
                        return@runCatching raw
                    }
                    rev
                }
                val put=Request.Builder().url(url).header("Authorization","Bearer "+token).header("If-Match",revision)
                    .put(snapshot.toRequestBody("application/json".toMediaType())).build()
                http.newCall(put).execute().use { r ->
                    if(!r.isSuccessful) throw IOException(if(r.code==412) "Server wurde zwischenzeitlich geändert. Erneut prüfen." else "Server: HTTP "+r.code)
                }
                ""
            }
            activity.runOnUiThread {
                busy.set(false)
                if(activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                result.onSuccess { raw ->
                    val applied=runCatching { if(!push) library.restore(raw,true); prefs.edit().putString("baseline",if(push) snapshot else raw).apply() }
                    if(applied.isSuccess) { refresh(); toast(if(push) "Stand auf Server gespeichert" else "Stand übernommen") }
                    else toast("Import fehlgeschlagen: "+applied.exceptionOrNull()?.message)
                }.onFailure { toast(it.message ?: "Synchronisation fehlgeschlagen") }
            }
        }
    }
}

