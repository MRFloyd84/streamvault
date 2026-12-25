package de.streamvault.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import coil.load
import java.util.concurrent.Executors

/** Real public playlists owned by the fixed main channel, and only its own videos. */
class YoutubePlaylistActivity:Activity() {
    private val worker=Executors.newSingleThreadExecutor()
    private val library by lazy { YoutubeLibrary(this) }
    private val tv by lazy { Device.isTv(this) }
    private val playlists=linkedMapOf<String,YtPlaylist>()
    private val videos=linkedMapOf<String,YtVideo>()
    private val visiblePlaylists=mutableListOf<YtPlaylist>()
    private val visibleVideos=mutableListOf<YtVideo>()
    private var selected:YtPlaylist?=null
    private var playlistPage:String?=null
    private var videoPage:String?=null
    private var listQuery=""
    private var videoQuery=""
    private var busy=false
    private var failed=false
    private var generation=0
    private var selectedPlaylistId:String?=null
    private var fetchedAt=0L
    private lateinit var list:ListView
    private lateinit var adapter:BaseAdapter
    private lateinit var title:TextView
    private lateinit var status:TextView
    private lateinit var more:TextView
    private lateinit var external:TextView
    private lateinit var search:TextView
    private fun dp(n:Int)=Ui.dp(this,n)
    private fun col()=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
    private fun row()=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
    private fun label(t:String,size:Float=14f,color:Int=Color.WHITE,bold:Boolean=false)=Ui.label(this,t,size,color,bold)
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        val root=col().apply { setBackgroundColor(Ui.bg); setPadding(dp(if(tv) 26 else 12),dp(10),dp(if(tv) 26 else 12),dp(10)) }
        val head=row()
        val back=Ui.action(this,"Zurück") { goBack() }
        head.addView(back)
        title=label("Gronkh • Playlists",if(tv) 23f else 17f,0xFFFF7676.toInt(),true).apply { maxLines=2; ellipsize=TextUtils.TruncateAt.END; setPadding(dp(8),0,dp(8),0) }
        head.addView(title,LinearLayout.LayoutParams(0,-2,1f))
        search=Ui.action(this,"Suche") { searchDialog() }
        head.addView(search)
        head.addView(Ui.action(this,"API") { keyDialog() }.apply { contentDescription="YouTube-API-Schlüssel einrichten" })
        root.addView(head)
        status=label("",14f,Ui.muted,true).apply { setPadding(0,dp(7),0,dp(7)) }
        root.addView(status)
        list=ListView(this).apply {
            divider=null; dividerHeight=dp(6); clipToPadding=false; setPadding(dp(2),dp(3),dp(2),dp(3))
            val selector=StateListDrawable().apply {
                fun outline(color:Int)=GradientDrawable().apply { setColor(Color.TRANSPARENT); cornerRadius=dp(11).toFloat(); setStroke(dp(3),color) }
                addState(intArrayOf(android.R.attr.state_pressed),outline(Color.WHITE))
                addState(intArrayOf(android.R.attr.state_focused),outline(Ui.gold))
                addState(intArrayOf(android.R.attr.state_selected),outline(Ui.gold))
                addState(intArrayOf(),outline(Color.TRANSPARENT))
            }
            setSelector(selector); setDrawSelectorOnTop(true); isFocusable=true
        }
        adapter=object:BaseAdapter() {
            override fun getCount()=if(selected==null) visiblePlaylists.size else visibleVideos.size
            override fun getItem(position:Int):Any=if(selected==null) visiblePlaylists[position] else visibleVideos[position]
            override fun getItemId(position:Int):Long=if(selected==null) visiblePlaylists[position].id.hashCode().toLong() else visibleVideos[position].id.hashCode().toLong()
            override fun hasStableIds()=true
            override fun getView(position:Int,convertView:View?,parent:ViewGroup):View {
                if(selected==null) {
                    val p=visiblePlaylists[position]
                    return card(p.title,p.thumbnail,p.itemCount.toString()+" Videos in der Playlist")
                }
                val v=visibleVideos[position]
                val progress=BrowseRules.viewingLabel(library.position(v.id),false)
                val details=listOf(v.published,progress,if(library.favorite(v.id)) "★" else "").filter { it.isNotBlank() }.joinToString(" • ")
                return card(v.title,v.thumbnail,details)
            }
        }
        list.adapter=adapter
        list.setOnItemClickListener { _,_,index,_ ->
            if(selected==null) visiblePlaylists.getOrNull(index)?.let { enter(it) }
            else visibleVideos.getOrNull(index)?.let { open(it,false) }
        }
        list.setOnItemLongClickListener { _,_,index,_ ->
            if(selected!=null) visibleVideos.getOrNull(index)?.let { videoOptions(it) }
            else visiblePlaylists.getOrNull(index)?.let { p -> enter(p) }
            true
        }
        root.addView(list,LinearLayout.LayoutParams(-1,0,1f))
        val footer=row()
        more=Ui.action(this,"Weitere laden") {
            if(library.apiKey().isBlank()) keyDialog()
            else if(!busy) load((if(selected==null) playlistPage else videoPage)==null)
        }
        footer.addView(more,LinearLayout.LayoutParams(0,-2,1f))
        external=Ui.action(this,"In YouTube öffnen") {
            val p=selected
            YoutubeOpen.external(this,if(p==null) YtRules.PLAYLISTS_URL else "https://www.youtube.com/playlist?list="+p.id)
        }
        footer.addView(external,LinearLayout.LayoutParams(0,-2,1f).apply { leftMargin=dp(8) })
        root.addView(footer)
        setContentView(root)
        refresh()
        if(library.apiKey().isNotBlank()) load(true) else if(tv) more.requestFocus()
    }
    private fun card(name:String,thumbnail:String,details:String):View {
        val card=row().apply {
            background=Ui.shape(this@YoutubePlaylistActivity,Ui.panel,11); setPadding(dp(7),dp(6),dp(8),dp(6)); isFocusable=false
        }
        val img=ImageView(this).apply { scaleType=ImageView.ScaleType.CENTER_CROP; background=Ui.shape(this@YoutubePlaylistActivity,Ui.bg,7); clipToOutline=true; importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        if(thumbnail.isNotBlank()) img.load(thumbnail) { size(320,180); crossfade(true) }
        card.addView(img,LinearLayout.LayoutParams(dp(if(tv) 144 else 128),dp(if(tv) 81 else 72)))
        val info=col().apply { setPadding(dp(12),0,0,0) }
        info.addView(label(name,if(tv) 17f else 14f,Color.WHITE,true).apply { maxLines=2; ellipsize=TextUtils.TruncateAt.END })
        if(details.isNotBlank()) info.addView(label(details,13f,Ui.muted))
        card.addView(info,LinearLayout.LayoutParams(0,-2,1f))
        card.contentDescription=listOf(name,details).filter { it.isNotBlank() }.joinToString(" • ")
        return card
    }
    private fun refresh() {
        val p=selected
        title.text=p?.title ?: "Gronkh • Playlists"
        visiblePlaylists.clear()
        visiblePlaylists.addAll(playlists.values.filter { it.title.contains(listQuery,ignoreCase=true) })
        visibleVideos.clear()
        visibleVideos.addAll(videos.values.filter { it.title.contains(videoQuery,ignoreCase=true) })
        adapter.notifyDataSetChanged()
        val noKey=library.apiKey().isBlank()
        val token=if(p==null) playlistPage else videoPage
        val count=if(p==null) visiblePlaylists.size else visibleVideos.size
        status.text=when {
            noKey -> "Für die vollständigen öffentlichen Playlists ist ein eigener YouTube-API-Schlüssel nötig. Ohne Schlüssel kannst du die Playlist-Seite direkt öffnen."
            busy -> if(p==null) "Gronkhs Playlists werden geladen …" else "Folgen werden geladen …"
            failed -> "YouTube Data API nicht erreichbar • Schlüssel oder Kontingent prüfen"
            p==null -> "$count Playlists"+(if(listQuery.isNotBlank()) " • Suche: "+listQuery else "")+
                (if(token!=null) " • weitere Seiten verfügbar" else "")
            else -> "$count Folgen vom Hauptkanal • YouTube-Reihenfolge"+(if(videoQuery.isNotBlank()) " • Suche: "+videoQuery else "")+
                (if(token!=null) " • weitere Seiten verfügbar" else "")
        }
        more.text=when { noKey -> "API-Schlüssel einrichten"; busy -> "Lade …"; failed -> "Erneut versuchen"; token!=null -> "Weitere laden"; else -> "Aktualisieren" }
        more.isEnabled=!busy
        external.text=if(p==null) "Kanal-Playlists öffnen" else "Playlist in YouTube"
        search.isEnabled=!noKey
    }
    private fun load(reset:Boolean) {
        val key=library.apiKey()
        if(key.isBlank()) { refresh(); return }
        val p=selected
        if(!reset && (busy || (if(p==null) playlistPage else videoPage)==null)) return
        val token=++generation
        if(reset) {
            if(p==null) { playlists.clear(); playlistPage=null } else { videos.clear(); videoPage=null }
        }
        val next=if(p==null) playlistPage else videoPage
        busy=true; failed=false; refresh()
        worker.execute {
            if(p==null) {
                val result=runCatching { YoutubeApi.playlists(key,next) }
                runOnUiThread {
                    if(isDestroyed || token!=generation) return@runOnUiThread
                    busy=false
                    result.onSuccess { page -> page.playlists.forEach { playlists.putIfAbsent(it.id,it) }; playlistPage=page.next }.onFailure { failed=true }
                    refresh()
                    if(tv && visiblePlaylists.isNotEmpty() && !list.hasFocus()) list.requestFocus()
                }
            } else {
                val result=runCatching { YoutubeApi.playlistVideos(key,p.id,next) }
                runOnUiThread {
                    if(isDestroyed || token!=generation) return@runOnUiThread
                    busy=false
                    result.onSuccess { page ->
                        fetchedAt=System.currentTimeMillis()
                        page.videos.forEach { videos.putIfAbsent(it.id,it); library.updateMetadata(it) }
                        videoPage=page.next
                    }.onFailure { failed=true }
                    refresh()
                    if(tv && visibleVideos.isNotEmpty() && !list.hasFocus()) list.requestFocus()
                }
            }
        }
    }
    private fun enter(playlist:YtPlaylist) {
        if(!YtRules.validPlaylistId(playlist.id)) return
        generation++; selectedPlaylistId=playlist.id; selected=playlist; fetchedAt=0L; videoQuery=""; videoPage=null; videos.clear(); busy=false; failed=false
        list.setSelection(0); load(true)
    }
    private fun goBack() {
        if(selected==null) { finish(); return }
        generation++; selected=null; busy=false; failed=false; videos.clear(); videoQuery=""; videoPage=null
        refresh()
        if(tv && visiblePlaylists.isNotEmpty()) {
            list.requestFocus()
            list.setSelection(visiblePlaylists.indexOfFirst { it.id==selectedPlaylistId }.coerceAtLeast(0))
        }
    }
    private fun open(v:YtVideo,forceExternal:Boolean) {
        if(!YtRules.validId(v.id)) return
        library.record(v,System.currentTimeMillis()-fetchedAt in 0..86400000L)
        if(forceExternal || library.preferExternal()) YoutubeOpen.video(this,v.id)
        else startActivity(Intent(this,YoutubePlayerActivity::class.java).putExtra("id",v.id).putExtra("title",v.title))
    }
    private fun videoOptions(v:YtVideo) {
        AlertDialog.Builder(this).setTitle(v.title).setItems(arrayOf("Abspielen",if(library.favorite(v.id)) "Favorit entfernen" else "Zu Favoriten hinzufügen","In YouTube öffnen")) { _,i ->
            when(i) { 0 -> open(v,false); 1 -> { library.toggleFavorite(v,System.currentTimeMillis()-fetchedAt in 0..86400000L); refresh() }; 2 -> open(v,true) }
        }.setNegativeButton("Schließen",null).show()
    }
    private fun searchDialog() {
        val input=EditText(this).apply { setSingleLine(); hint=if(selected==null) "Spiel oder Playlist" else "Folge"; setText(if(selected==null) listQuery else videoQuery) }
        AlertDialog.Builder(this).setTitle(if(selected==null) "Geladene Playlists durchsuchen" else "Geladene Folgen durchsuchen")
            .setView(input).setMessage("Weitere Seiten können nachgeladen werden.")
            .setPositiveButton("Suchen") { _,_ ->
                if(selected==null) listQuery=input.text.toString().trim() else videoQuery=input.text.toString().trim()
                refresh(); list.setSelection(0)
            }.setNeutralButton("Alle") { _,_ -> if(selected==null) listQuery="" else videoQuery=""; refresh() }
            .setNegativeButton("Abbrechen",null).show()
    }
    private fun keyDialog() {
        val input=EditText(this).apply { setSingleLine(); hint="Eigener YouTube Data API v3 Schlüssel"; inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        val container=col().apply {
            setPadding(dp(18),dp(8),dp(18),dp(8))
            addView(label("Der Schlüssel wird nur auf diesem Gerät gespeichert. Mit aktivierter YouTube Data API v3 können alle öffentlich abrufbaren Playlists des Gronkh-Hauptkanals geladen werden.",13f,Ui.muted))
            addView(input)
        }
        val d=AlertDialog.Builder(this).setTitle("YouTube-API-Schlüssel").setView(container)
            .setPositiveButton("Speichern",null).setNeutralButton("Entfernen") { _,_ ->
                library.setApiKey(""); generation++; selected=null; playlists.clear(); videos.clear(); playlistPage=null; videoPage=null; busy=false; failed=false; refresh()
            }.setNegativeButton("Abbrechen",null).create()
        d.setOnShowListener { d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val key=input.text.toString().trim()
            if(!key.matches(Regex("[A-Za-z0-9_-]{20,120}"))) { input.error="Ungültiger Schlüssel"; return@setOnClickListener }
            library.setApiKey(key); d.dismiss(); generation++; selected=null; playlistPage=null; videoPage=null; playlists.clear(); videos.clear(); listQuery=""; videoQuery=""; busy=false; failed=false
            load(true)
        } }
        d.show()
    }
    @Deprecated("Legacy back")
    override fun onBackPressed() { goBack() }
    override fun onResume() { super.onResume(); if(::adapter.isInitialized) refresh() }
    override fun onDestroy() { generation++; worker.shutdownNow(); super.onDestroy() }
}
