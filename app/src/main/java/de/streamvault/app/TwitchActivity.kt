package de.streamvault.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.graphics.Color
import android.widget.*
import java.util.concurrent.Executors

class TwitchActivity:Activity() {
    private val worker=Executors.newSingleThreadExecutor()
    private val handler=Handler(Looper.getMainLooper())
    private val api by lazy { TwitchApi(this) }
    private lateinit var list:ListView
    private lateinit var status:TextView
    private lateinit var account:TextView
    private lateinit var connect:android.view.View
    private var generation=0
    private var busy=false
    private var authDialog:AlertDialog?=null
    private var channels=emptyList<TwitchChannel>()
    private fun alive()=!isFinishing && !isDestroyed
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setBackgroundColor(Ui.bg); setPadding(16,12,16,12) }
        val head=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        head.addView(Ui.action(this,"Zurück") { finish() })
        head.addView(Ui.label(this,"TWITCH",24f,Color.rgb(185,147,255),true),LinearLayout.LayoutParams(0,-2,1f))
        head.addView(Ui.action(this,"Konto") { settings() })
        root.addView(head)
        account=Ui.label(this,"",14f,Ui.muted); root.addView(account)
        connect=Ui.action(this,"Mit Twitch verbinden") { login() }
        root.addView(connect)
        val nav=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        nav.addView(Ui.action(this,"Gefolgt") { followed() },LinearLayout.LayoutParams(0,-2,1f))
        nav.addView(Ui.action(this,"Suche") { search() },LinearLayout.LayoutParams(0,-2,1f))
        nav.addView(Ui.action(this,"Direkt") { direct() },LinearLayout.LayoutParams(0,-2,1f))
        root.addView(nav)
        status=Ui.label(this,"",15f,Ui.muted); root.addView(status)
        list=ListView(this)
        list.adapter=object:BaseAdapter() {
            override fun getCount()=channels.size
            override fun getItem(i:Int)=channels[i]
            override fun getItemId(i:Int)=i.toLong()
            override fun getView(i:Int,old:android.view.View?,parent:android.view.ViewGroup):android.view.View {
                val c=channels[i]
                return LinearLayout(this@TwitchActivity).apply {
                    orientation=LinearLayout.VERTICAL; setPadding(18,14,18,14)
                    addView(Ui.label(this@TwitchActivity,c.name+"   "+if(c.live) "● LIVE" else "OFFLINE",18f,if(c.live) Color.rgb(215,160,255) else Color.WHITE,true))
                    val detail=listOf(c.game,c.title,if(c.viewers>=0) c.viewers.toString()+" Zuschauer" else "").filter { it.isNotBlank() }.joinToString(" • ")
                    if(detail.isNotBlank()) addView(Ui.label(this@TwitchActivity,detail,14f,Ui.muted))
                }
            }
        }
        list.setOnItemClickListener { _,_,i,_ -> play(channels[i].login) }
        list.setOnItemLongClickListener { _,_,i,_ -> options(channels[i].login); true }
        root.addView(list,LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root)
        state()
        if(api.connected()) followed() else status.text="Mit Twitch verbinden oder einen Kanal direkt öffnen."
    }
    private fun state() {
        account.text=if(api.connected()) "Twitch-Konto verbunden" else "Nicht angemeldet"
        connect.visibility=if(api.connected()) android.view.View.GONE else android.view.View.VISIBLE
    }
    private fun <T> task(block:()->T,done:(T)->Unit) {
        if(busy) return
        busy=true
        status.text="Twitch wird geladen …"
        val g=generation
        worker.execute {
            val result=runCatching(block)
            runOnUiThread {
                busy=false
                if(!alive() || g!=generation) return@runOnUiThread
                state()
                result.onSuccess(done).onFailure { status.text=it.message ?: "Twitch nicht erreichbar" }
            }
        }
    }
    private fun settings() {
        AlertDialog.Builder(this).setTitle("Twitch-Konto")
            .setItems(arrayOf("Client-ID einrichten","Mit Gerätecode anmelden","Abmelden","Entwickler-Dashboard")) { _,i ->
                when(i) {
                    0 -> configure()
                    1 -> login()
                    2 -> task({api.logout()}) { channels=emptyList(); (list.adapter as BaseAdapter).notifyDataSetChanged(); state(); status.text="Abgemeldet" }
                    3 -> external("https://dev.twitch.tv/console/apps")
                }
            }.setNegativeButton("Schließen",null).show()
    }
    private fun configure() {
        val input=EditText(this).apply { setSingleLine(); hint="Öffentliche Twitch Client-ID"; setText(api.clientId()) }
        AlertDialog.Builder(this).setTitle("Twitch Client-ID").setView(input)
            .setMessage("Im Twitch Developer Dashboard eine App vom Typ Public erstellen. Keine Client Secrets eingeben.")
            .setPositiveButton("Speichern") { _,_ ->
                val id=input.text.toString().trim()
                task({api.configure(id)}) { state(); status.text="Client-ID gespeichert. Jetzt anmelden." }
            }.setNegativeButton("Abbrechen",null).show()
    }
    private fun login() {
        if(!api.configured()) { configure(); return }
        if(authDialog?.isShowing==true) return
        task({api.begin()}) { d ->
            val g=++generation
            val dialog=AlertDialog.Builder(this).setTitle("Twitch verbinden")
                .setMessage("Öffne auf deinem Smartphone https://www.twitch.tv/activate\n\nCode: "+d.userCode+"\n\nWarte auf Bestätigung …")
                .setNegativeButton("Abbrechen",null).create()
            authDialog=dialog
            dialog.setOnDismissListener { generation++; authDialog=null }
            dialog.show()
            fun poll(delay:Int) {
                handler.postDelayed({
                    if(!alive() || generation!=g || !dialog.isShowing) return@postDelayed
                    if(android.os.SystemClock.elapsedRealtime()>=d.expiresAt) { dialog.dismiss(); status.text="Gerätecode abgelaufen"; return@postDelayed }
                    worker.execute {
                        val r=runCatching { api.poll(d) }
                        runOnUiThread {
                            if(!alive() || generation!=g || !dialog.isShowing) return@runOnUiThread
                            r.onSuccess { result ->
                                if(result==0) { dialog.dismiss(); state(); followed() }
                                else poll(if(result==-1) (delay+5).coerceAtMost(60) else delay)
                            }.onFailure { dialog.dismiss(); status.text=it.message ?: "Anmeldung fehlgeschlagen" }
                        }
                    }
                },delay*1000L)
            }
            poll(d.interval)
        }
    }
    private fun show(items:List<TwitchChannel>) {
        channels=items.filter { it.login.matches(Regex("[A-Za-z0-9_]{1,25}")) }
        (list.adapter as BaseAdapter).notifyDataSetChanged()
        status.text=channels.size.toString()+" Kanäle • "+channels.count { it.live }+" live"
    }
    private fun followed() {
        if(!api.connected()) { login(); return }
        task({api.followed()}) { show(it) }
    }
    private fun search() {
        if(!api.connected()) { login(); return }
        val input=EditText(this).apply { setSingleLine(); hint="Kanalname" }
        AlertDialog.Builder(this).setTitle("Twitch-Kanäle suchen").setView(input)
            .setPositiveButton("Suchen") { _,_ ->
                val q=input.text.toString().trim().take(100)
                if(q.isNotBlank()) task({api.search(q)}) { show(it) }
            }.setNegativeButton("Abbrechen",null).show()
    }
    private fun direct() {
        val input=EditText(this).apply { setSingleLine(); hint="Kanalname, z. B. gronkh" }
        AlertDialog.Builder(this).setTitle("Kanal öffnen").setView(input)
            .setPositiveButton("Öffnen") { _,_ ->
                val name=input.text.toString().trim()
                if(name.matches(Regex("[A-Za-z0-9_]{1,25}"))) options(name) else status.text="Ungültiger Kanalname"
            }.setNeutralButton("Gronkh") { _,_ -> options("gronkh") }.setNegativeButton("Abbrechen",null).show()
    }
    private fun play(login:String) {
        startActivity(Intent(this,TwitchPlayerActivity::class.java).putExtra("channel",login))
    }
    private fun options(login:String) {
        AlertDialog.Builder(this).setTitle(login).setItems(arrayOf("Livestream in StreamVault","Videos / VODs öffnen","Clips öffnen","Extern auf Twitch öffnen")) { _,i ->
            if(i==0) play(login) else external("https://www.twitch.tv/"+login+when(i) {1 -> "/videos"; 2 -> "/clips"; else -> ""})
        }.setNegativeButton("Schließen",null).show()
    }
    private fun external(url:String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url))) }
            .onFailure { status.text="Keine geeignete Twitch-App oder Browser verfügbar." }
    }
    override fun onDestroy() { generation++; handler.removeCallbacksAndMessages(null); authDialog?.dismiss(); worker.shutdownNow(); super.onDestroy() }
}
