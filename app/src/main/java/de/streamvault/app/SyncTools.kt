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
    }
    private val prefs=activity.getSharedPreferences("sync",Context.MODE_PRIVATE)
    private val library=Library(activity)
    private fun toast(t:String) { if(!activity.isFinishing && !activity.isDestroyed) Toast.makeText(activity,t,Toast.LENGTH_LONG).show() }
    fun menu() {
        AlertDialog.Builder(activity).setTitle("Bibliothek synchronisieren")
            .setItems(arrayOf("Server einrichten","Bibliothek an Server senden","Bibliothek vom Server übernehmen","Verbindung löschen")) { _,i ->
                when(i) {
                    0 -> configure()
                    1 -> confirm(true)
                    2 -> confirm(false)
                    3 -> { prefs.edit().clear().apply(); toast("Verbindung entfernt") }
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
                else { prefs.edit().putString("url",u.toString()).putString("token",t).apply(); toast("Server gespeichert") }
            }.setNegativeButton("Abbrechen",null).show()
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
                if(activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                result.onSuccess { raw ->
                    val applied=runCatching { if(!push) library.restore(raw,true) }
                    if(applied.isSuccess) { refresh(); toast(if(push) "Stand auf Server gespeichert" else "Stand übernommen") }
                    else toast("Import fehlgeschlagen: "+applied.exceptionOrNull()?.message)
                }.onFailure { toast(it.message ?: "Synchronisation fehlgeschlagen") }
            }
        }
    }
}
