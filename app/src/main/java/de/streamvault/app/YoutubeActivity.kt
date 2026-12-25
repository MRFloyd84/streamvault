package de.streamvault.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import coil.load
import java.time.LocalDate
import java.util.concurrent.Executors

object YoutubeOpen {
    fun external(activity:Activity,url:String) {
        // Only fixed main-channel and validated video links are constructed by callers.
        val uri=Uri.parse(url)
        val preferred=if(Device.isTv(activity)) "com.google.android.youtube.tv" else "com.google.android.youtube"
        if(runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW,uri).setPackage(preferred)) }.isSuccess) return
        if(runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW,uri)) }.isFailure)
            Toast.makeText(activity,"YouTube-App oder Browser nicht verfügbar.",Toast.LENGTH_LONG).show()
    }
    fun video(activity:Activity,id:String) {
        if(YtRules.validId(id)) external(activity,"https://www.youtube.com/watch?v="+id)
    }
}

class YoutubeActivity:Activity() {
    private val worker=Executors.newSingleThreadExecutor()
    private val library by lazy { YoutubeLibrary(this) }
    private val tv by lazy { Device.isTv(this) }
    private val loaded=linkedMapOf<String,YtVideo>()
    private val visible=mutableListOf<YtVideo>()
    private lateinit var grid:GridView
    private lateinit var adapter:BaseAdapter
    private lateinit var tabs:LinearLayout
    private lateinit var status:TextView
    private lateinit var more:TextView
    private var mode=0
    private var query=""
    private var year=0
    private var next:String?=null
    private var busy=false
    private var failed=false
    private var remote=false
    private var fetchedAt=0L
    private var generation=0
    private var requestedKey:String?=null
    private val names=listOf("Uploads","Weiter","Favoriten","Verlauf")
    private fun dp(n:Int)=Ui.dp(this,n)
    private fun row()=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
    private fun col()=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
    private fun label(t:String,s:Float=14f,c:Int=Color.WHITE,b:Boolean=false)=Ui.label(this,t,s,c,b)
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        val root=col().apply { setBackgroundColor(Ui.bg); setPadding(dp(if(tv) 26 else 12),dp(12),dp(if(tv) 26 else 12),dp(10)) }
        val head=row()
        head.addView(Ui.action(this,"Zurück") { finish() })
        val brand=col().apply {
            addView(label("Gronkh • YouTube",if(tv) 23f else 17f,0xFFFF6464.toInt(),true))
            addView(label("Nur Hauptkanal",12f,Ui.muted))
        }
        head.addView(brand,LinearLayout.LayoutParams(0,-2,1f).apply { leftMargin=dp(10) })
        head.addView(Ui.action(this,"Suche") { filters() })
        head.addView(Ui.action(this,"⚙") { settings() }.apply { contentDescription="YouTube-Einstellungen" })
        root.addView(head)
        tabs=row().apply { setPadding(0,dp(9),0,dp(6)) }
        root.addView(tabs)
        status=label("Uploads werden geladen …",13f,Ui.muted,true)
        root.addView(status)
        grid=GridView(this).apply {
            numColumns=if(tv) (if(resources.configuration.screenWidthDp>=1050) 4 else 3) else 2
            horizontalSpacing=dp(10); verticalSpacing=dp(10); stretchMode=GridView.STRETCH_COLUMN_WIDTH
            clipToPadding=false; setPadding(0,dp(8),0,dp(8)); isFocusable=true
            val focus=android.graphics.drawable.StateListDrawable().apply {
                fun outline(color:Int)=android.graphics.drawable.GradientDrawable().apply { setColor(Color.TRANSPARENT); cornerRadius=dp(10).toFloat(); setStroke(dp(3),color) }
                addState(intArrayOf(android.R.attr.state_pressed),outline(Color.WHITE))
                addState(intArrayOf(android.R.attr.state_selected),outline(Ui.gold))
                addState(intArrayOf(android.R.attr.state_focused),outline(Ui.gold))
                addState(intArrayOf(),outline(Color.TRANSPARENT))
            }
            setSelector(focus); setDrawSelectorOnTop(true)
        }
        adapter=object:BaseAdapter() {
            override fun getCount()=visible.size
            override fun getItem(position:Int)=visible[position]
            override fun getItemId(position:Int)=visible[position].id.hashCode().toLong()
            override fun hasStableIds()=true
            override fun getView(position:Int,convertView:View?,parent:ViewGroup)=card(visible[position])
        }
        grid.adapter=adapter
        grid.setOnItemClickListener { _,_,i,_ -> visible.getOrNull(i)?.let { open(it,false) } }
        grid.setOnItemLongClickListener { _,_,i,_ -> visible.getOrNull(i)?.let { options(it) }; true }
        root.addView(grid,LinearLayout.LayoutParams(-1,0,1f))
        val footer=row()
        more=Ui.action(this,"Weitere") { if(mode==0 && !busy) load(failed || next==null) }
        footer.addView(more,LinearLayout.LayoutParams(0,-2,1f))
        footer.addView(Ui.action(this,"Kanal auf YouTube") { YoutubeOpen.external(this,YtRules.CHANNEL_URL) },LinearLayout.LayoutParams(0,-2,1f).apply { leftMargin=dp(8) })
        root.addView(footer)
        setContentView(root)
        navigation(); refresh(); load(true)
        if(tv) tabs.getChildAt(0)?.requestFocus()
    }
    private fun navigation() {
        tabs.removeAllViews()
        val entries=listOf(0 to names[0],-1 to "Playlists",1 to names[1],2 to names[2],3 to names[3])
        entries.forEachIndexed { order,(index,name) ->
            val control=Ui.action(this,name,mode==index) {
                if(index==-1) startActivity(Intent(this,YoutubePlaylistActivity::class.java))
                else if(mode!=index) { mode=index; navigation(); refresh(); grid.setSelection(0); tabs.findViewWithTag<View>("tab:"+mode)?.requestFocus() }
            }.apply {
                tag="tab:"+index
                if(!tv) { textSize=12f; setPadding(dp(3),dp(6),dp(3),dp(6)); maxLines=1 }
            }
            tabs.addView(control,LinearLayout.LayoutParams(0,dp(48),1f).apply { if(order>0) leftMargin=dp(4) })
        }
    }
    private fun refresh() {
        val saved=library.all()
        visible.clear()
        visible.addAll(when(mode) {
            1 -> saved.filter { it.position>0 }.map { loaded[it.video.id] ?: it.video }
            2 -> saved.filter { it.favorite }.map { loaded[it.video.id] ?: it.video }
            3 -> saved.filter { it.lastPlayed>0 }.map { loaded[it.video.id] ?: it.video }
            else -> if(remote) loaded.values.toList() else loaded.values.filter { YtRules.matches(it,query,year) }
        })
        adapter.notifyDataSetChanged()
        if(mode==0) {
            status.text=when {
                busy -> "YouTube • Uploads werden geladen …"
                failed -> if(library.apiKey().isBlank()) "Feed liefert keine bestätigten Videos • Kanal öffnen oder API-Schlüssel in ⚙ hinterlegen" else "YouTube Data API nicht erreichbar • Schlüssel oder Kontingent prüfen"
                remote -> "Hauptkanal • "+visible.size+" Treffer"+(if(next!=null) " • weitere verfügbar" else "")+
                    (if(query.isNotBlank() || year!=0) " • API-Suche, ggf. begrenzt" else "")
                else -> "Aktuelle Uploads • "+visible.size+" Treffer im Feed (kein vollständiges Archiv)"
            }+(if(query.isNotBlank()) " • "+query else "")+(if(year!=0) " • "+year else "")
            more.visibility=View.VISIBLE
            more.text=when { busy -> "Lade …"; failed -> "Erneut versuchen"; next!=null -> "Weitere laden"; else -> "Aktualisieren" }
            more.isEnabled=!busy
        } else {
            status.text=names[mode]+" • "+visible.size+" Videos • lokal gespeichert"
            more.visibility=View.GONE
        }
    }
    private fun load(reset:Boolean) {
        if(!reset && (busy || next==null)) return
        val token=++generation
        if(reset) { loaded.clear(); next=null; fetchedAt=0L; remote=library.apiKey().isNotBlank() }
        val key=library.apiKey()
        requestedKey=key
        val q=query; val selectedYear=year; val pageToken=next
        busy=true; failed=false; refresh()
        worker.execute {
            val result=runCatching { if(key.isBlank()) YoutubeApi.feed() else YoutubeApi.archive(key,q,selectedYear,pageToken) }
            runOnUiThread {
                if(isDestroyed || token!=generation) return@runOnUiThread
                busy=false
                result.onSuccess { page ->
                    remote=page.remote; next=page.next; fetchedAt=System.currentTimeMillis()
                    page.videos.forEach { loaded[it.id]=it; library.updateMetadata(it) }
                }.onFailure { failed=true; Toast.makeText(this,if(key.isBlank()) "Öffentlicher Feed ohne bestätigte Videos. Kanal öffnen oder eigenen API-Schlüssel hinterlegen." else "YouTube Data API nicht erreichbar. Schlüssel oder Kontingent prüfen.",Toast.LENGTH_LONG).show() }
                refresh()
            }
        }
    }
    private fun card(v:YtVideo):View {
        val card=col().apply { background=Ui.shape(this@YoutubeActivity,Ui.panel,12); setPadding(dp(6),dp(6),dp(6),dp(6)); isFocusable=false }
        val count=grid.numColumns.coerceAtLeast(2)
        val available=resources.configuration.screenWidthDp-(if(tv) 52 else 24)-(count-1)*10
        val imageHeight=((available/count-12)*9/16).coerceIn(80,190)
        val img=ImageView(this).apply { scaleType=ImageView.ScaleType.CENTER_CROP; background=Ui.shape(this@YoutubeActivity,Ui.bg,8); clipToOutline=true }
        if(v.thumbnail.isNotBlank()) img.load(v.thumbnail) { crossfade(true); size(480,270) }
        card.addView(img,LinearLayout.LayoutParams(-1,dp(imageHeight)))
        card.addView(label(v.title,if(tv) 15f else 13f,Color.WHITE,true).apply { minLines=2; maxLines=2; ellipsize=TextUtils.TruncateAt.END; setPadding(0,dp(5),0,dp(2)) })
        val progress=BrowseRules.viewingLabel(library.position(v.id),false)
        val metadata=listOf(v.published,progress,if(library.favorite(v.id)) "★" else "").filter { it.isNotBlank() }.joinToString(" • ")
        card.addView(label(metadata,12f,Ui.muted).apply { minLines=2; maxLines=2; ellipsize=TextUtils.TruncateAt.END })
        card.contentDescription=listOf(v.title,metadata).filter { it.isNotBlank() }.joinToString(" • ")
        return card
    }
    private fun isFresh(v:YtVideo)=loaded.containsKey(v.id) && System.currentTimeMillis()-fetchedAt in 0..86400000L
    private fun open(v:YtVideo,external:Boolean) {
        if(!YtRules.validId(v.id)) return
        library.record(v,isFresh(v))
        if(external || library.preferExternal()) YoutubeOpen.video(this,v.id)
        else startActivity(Intent(this,YoutubePlayerActivity::class.java).putExtra("id",v.id).putExtra("title",v.title))
    }
    private fun options(v:YtVideo) {
        val part=SeriesRules.parse(v.title)
        val entries=mutableListOf("Abspielen",if(library.favorite(v.id)) "Favorit entfernen" else "Zu Favoriten hinzufügen","In YouTube-App öffnen")
        if(part!=null) entries.add("Nach diesem Serientitel suchen")
        AlertDialog.Builder(this).setTitle(v.title).setItems(entries.toTypedArray()) { _,i ->
            when(i) { 0 -> open(v,false); 1 -> { library.toggleFavorite(v,isFresh(v)); refresh() }; 2 -> open(v,true)
                3 -> { query=part?.name.orEmpty(); year=0; mode=0; navigation(); load(true) } }
        }.setNegativeButton("Schließen",null).show()
    }
    private fun filters() {
        val body=col().apply { setPadding(dp(18),dp(8),dp(18),dp(8)) }
        val input=EditText(this).apply { setSingleLine(); hint="Titel oder Serie"; setText(query) }
        body.addView(input)
        body.addView(label("Veröffentlichungsjahr",14f,Ui.muted))
        val years=listOf(0)+(LocalDate.now().year downTo 2005).toList()
        val picker=Spinner(this).apply {
            adapter=ArrayAdapter(this@YoutubeActivity,android.R.layout.simple_spinner_dropdown_item,years.map { if(it==0) "Alle Jahre" else it.toString() })
            setSelection(years.indexOf(year).coerceAtLeast(0))
        }
        body.addView(picker)
        body.addView(label(if(library.apiKey().isBlank()) "Ohne API-Schlüssel werden nur die aktuellen Feed-Videos gefiltert." else "Suche nur im offiziellen Gronkh-Hauptkanal. YouTube kann ältere Treffer begrenzen.",12f,Ui.muted))
        AlertDialog.Builder(this).setTitle("Gronkh • YouTube-Suche").setView(body)
            .setPositiveButton("Suchen") { _,_ -> query=input.text.toString().trim().take(200); year=years[picker.selectedItemPosition]; mode=0; navigation(); load(true) }
            .setNeutralButton("Zurücksetzen") { _,_ -> query=""; year=0; mode=0; navigation(); load(true) }
            .setNegativeButton("Abbrechen",null).show()
    }
    private fun settings() {
        val hasKey=library.apiKey().isNotBlank()
        val external=library.preferExternal()
        AlertDialog.Builder(this).setTitle("YouTube-Einstellungen")
            .setItems(arrayOf(if(hasKey) "Data-API-Schlüssel ändern" else "Älteres Archiv • API-Schlüssel einrichten",
                if(external) "Wiedergabe: offizielle YouTube-App (ändern)" else "Wiedergabe: eingebetteter Player (ändern)",
                "YouTube-Hauptkanal öffnen")) { _,i ->
                when(i) { 0 -> keyDialog(); 1 -> {
                    library.setPreferExternal(!external)
                    Toast.makeText(this,if(!external) "YouTube-App bevorzugt" else "Eingebetteter Player bevorzugt",Toast.LENGTH_SHORT).show()
                }; 2 -> YoutubeOpen.external(this,YtRules.CHANNEL_URL) }
            }.setNegativeButton("Schließen",null).show()
    }
    private fun keyDialog() {
        val input=EditText(this).apply { setSingleLine(); hint="Eigener YouTube Data API v3 Schlüssel"; inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        val body=col().apply { setPadding(dp(18),dp(8),dp(18),dp(8)); addView(label("Optional: eigenen Schlüssel in Google Cloud für YouTube Data API v3 erstellen. Nur lokal auf diesem Gerät gespeichert; niemals an StreamVault-Server gesendet. Ohne Schlüssel sind neue Uploads verfügbar; ältere Videos und echte Kanal-Playlists benötigen den Schlüssel. API-Suche hat Anbieterlimits.",13f,Ui.muted)); addView(input) }
        val d=AlertDialog.Builder(this).setTitle("YouTube-Archivschlüssel").setView(body)
            .setPositiveButton("Speichern",null).setNeutralButton("Schlüssel entfernen") { _,_ -> library.setApiKey(""); mode=0; navigation(); load(true) }.setNegativeButton("Abbrechen",null).create()
        d.setOnShowListener { d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val key=input.text.toString().trim()
            if(!key.matches(Regex("[A-Za-z0-9_-]{20,120}"))) { input.error="Ungültiger Schlüssel"; return@setOnClickListener }
            library.setApiKey(key); d.dismiss(); mode=0; navigation(); load(true)
        } }
        d.show()
    }
    override fun onResume() { super.onResume(); if(::adapter.isInitialized) { if(requestedKey!=null && requestedKey!=library.apiKey()) load(true) else refresh() } }
    override fun onDestroy() { generation++; worker.shutdownNow(); super.onDestroy() }
}
