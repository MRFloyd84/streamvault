package de.streamvault.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.*
import coil.load
import java.util.concurrent.Executors

class TvActivity : Activity() {
    private val worker=Executors.newSingleThreadExecutor()
    private val library by lazy { Library(this) }
    private val updater by lazy { Updater(this) }
    private val watch by lazy { WatchTools(this) }
    private val browse by lazy { BrowsePreferences(this) }
    private val sync by lazy { SyncTools(this) { refresh() } }
    private val archive=linkedMapOf<String,Video>()
    private val visible=mutableListOf<Video>()
    private lateinit var grid:GridView
    private lateinit var adapter:BaseAdapter
    private lateinit var nav:LinearLayout
    private lateinit var status:TextView
    private lateinit var more:TextView
    private lateinit var options:TextView
    private var selectedId:String?=null
    private val selectedByTab=arrayOfNulls<String>(5)
    private var archiveRequested=false
    private var tab=0
    private var page=1
    private var query=""
    private var loading=false
    private var hasNext=true
    private var failed=false
    @Volatile private var generation=0
    private var archiveFilter=ArchiveFilter()
    private var scannedPages=0
    private var undated=0
    private lateinit var filterButton:TextView
    private val tabs=listOf("Gronkh.tv","Weiterschauen","Favoriten","Verlauf","Startseite")
    private val homeLatest=mutableListOf<Video>()
    private var homeRequested=false
    private var homeLoading=false
    private var homeFailed=false
    private lateinit var heading:TextView
    private lateinit var hero:LinearLayout
    private lateinit var heroImage:ImageView
    private lateinit var heroTitle:TextView
    private lateinit var heroMeta:TextView
    private val railDp get()=if(resources.configuration.screenWidthDp<850) 148 else 184
    private val contentDp get()=(resources.configuration.screenWidthDp-railDp-52).coerceAtLeast(300)
    private val columns get()=if(contentDp>=980) 4 else if(contentDp>=610) 3 else 2
    private fun latestResume()=library.all().firstOrNull { library.position(it.video.id)>0 }?.video
    private fun focusTab() { nav.findViewWithTag<View>("tab:"+tab)?.requestFocus() }
    private fun dp(n:Int)=Ui.dp(this,n)
    private fun row()=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
    private fun col()=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
    private fun label(t:String,s:Float,c:Int=Color.WHITE,b:Boolean=false)=Ui.label(this,t,s,c,b)
    private fun button(t:String,selected:Boolean=false,action:()->Unit)=Ui.action(this,t,selected,action).apply { textSize=16f }
    private fun selector()=StateListDrawable().apply {
        fun border(color:Int)=GradientDrawable().apply {
            setColor(Color.TRANSPARENT); cornerRadius=dp(12).toFloat(); setStroke(dp(3),color)
        }
        addState(intArrayOf(android.R.attr.state_pressed),border(Color.WHITE))
        addState(intArrayOf(android.R.attr.state_focused),border(Ui.gold))
        addState(intArrayOf(android.R.attr.state_selected),border(Ui.gold))
        addState(intArrayOf(),border(Color.TRANSPARENT))
    }
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        tab=(state?.getInt("tab") ?: browse.tvStartTab()).coerceIn(0,4)
        query=state?.getString("query").orEmpty()
        archiveFilter=BrowsePreferences.restoreFilter(state)
        for(i in selectedByTab.indices) selectedByTab[i]=state?.getString("selected_tab_"+i)
        selectedId=state?.getString("selected") ?: selectedByTab[tab]
        browse.rememberTvTab(tab)
        val shell=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; setBackgroundColor(Ui.bg); setPadding(dp(12),dp(12),dp(12),dp(10)) }
        val rail=col().apply { background=Ui.shape(this@TvActivity,0xFF151C27.toInt(),14); setPadding(dp(9),dp(11),dp(9),dp(10)) }
        rail.addView(label("STREAMVAULT",if(railDp<160) 15f else 19f,Ui.gold,true))
        rail.addView(label("Gronkh-Mediathek",11f,Ui.muted))
        val navScroll=ScrollView(this).apply { isFillViewport=false; isVerticalScrollBarEnabled=false }
        nav=col().apply { setPadding(0,dp(9),0,dp(4)) }
        navScroll.addView(nav,FrameLayout.LayoutParams(-1,-2))
        rail.addView(navScroll,LinearLayout.LayoutParams(-1,0,1f))
        rail.addView(label("Inoffizieller Client",11f,Ui.muted))
        shell.addView(rail,LinearLayout.LayoutParams(dp(railDp),-1))
        val root=col().apply { setPadding(dp(14),0,dp(2),0) }
        shell.addView(root,LinearLayout.LayoutParams(0,-1,1f))
        val header=row()
        heading=label(tabs[tab],26f,Color.WHITE,true).apply { maxLines=1; ellipsize=TextUtils.TruncateAt.END }
        header.addView(heading,LinearLayout.LayoutParams(0,-2,1f))
        header.addView(button("Suche") { search() },LinearLayout.LayoutParams(dp(85),dp(45)))
        header.addView(button("Extras") { extras() },LinearLayout.LayoutParams(dp(90),dp(45)).apply { leftMargin=dp(6) })
        header.addView(button("Info") { info() },LinearLayout.LayoutParams(dp(70),dp(45)).apply { leftMargin=dp(6) })
        root.addView(header)
        hero=row().apply {
            background=Ui.shape(this@TvActivity,Ui.panel,14); setPadding(dp(7),dp(7),dp(7),dp(7)); visibility=View.GONE
        }
        heroImage=ImageView(this).apply { scaleType=ImageView.ScaleType.CENTER_CROP; background=Ui.shape(this@TvActivity,Ui.bg,8); clipToOutline=true }
        hero.addView(heroImage,LinearLayout.LayoutParams(dp(128),dp(76)))
        val heroCopy=col().apply { setPadding(dp(10),0,dp(10),0) }
        heroCopy.addView(label("WEITERSCHAUEN • GRONKH.TV",11f,Ui.gold,true))
        heroTitle=label("",16f,Color.WHITE,true).apply { maxLines=2; ellipsize=TextUtils.TruncateAt.END }
        heroMeta=label("",12f,Ui.muted)
        heroCopy.addView(heroTitle); heroCopy.addView(heroMeta)
        hero.addView(heroCopy,LinearLayout.LayoutParams(0,-2,1f))
        hero.addView(button("▶ Weiter",true) { latestResume()?.let { open(it) } },LinearLayout.LayoutParams(dp(110),dp(48)))
        root.addView(hero,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(8) })
        status=label("Archiv wird geladen …",15f,Ui.muted,true).apply { maxLines=2; ellipsize=TextUtils.TruncateAt.END; setPadding(0,dp(8),0,dp(3)) }
        root.addView(status)
        val section=row().apply { gravity=Gravity.END }
        filterButton=button("Filter") { ArchiveBrowser.dialog(this,archiveFilter) { f -> archiveFilter=f; selectedId=null; load(true) } }
        section.addView(filterButton,LinearLayout.LayoutParams(dp(110),dp(44)))
        options=button("Video-Optionen") { selectedVideo()?.let { videoOptions(it) } ?: Toast.makeText(this,"Zuerst ein Video auswählen.",Toast.LENGTH_SHORT).show() }
        section.addView(options,LinearLayout.LayoutParams(dp(145),dp(44)).apply { leftMargin=dp(6) })
        more=button("Weitere") {
            if(tab==4) loadHome(true)
            else if(tab==1) visible.firstOrNull()?.let { open(it) }
            else if(tab==0 && !loading && hasNext) load(false) else if(tab==0 && !loading) load(true)
        }
        section.addView(more,LinearLayout.LayoutParams(dp(128),dp(44)).apply { leftMargin=dp(6) })
        root.addView(section)
        grid=GridView(this).apply {
            numColumns=columns
            horizontalSpacing=dp(12); verticalSpacing=dp(12)
            stretchMode=GridView.STRETCH_COLUMN_WIDTH
            gravity=Gravity.CENTER
            setSelector(selector()); setDrawSelectorOnTop(true)
            isFocusable=true; isFocusableInTouchMode=false
            clipToPadding=false; setPadding(dp(3),dp(8),dp(3),dp(10))
        }
        adapter=object:BaseAdapter() {
            override fun getCount()=visible.size
            override fun getItem(position:Int)=visible[position]
            override fun getItemId(position:Int)=visible[position].id.hashCode().toLong()
            override fun hasStableIds()=true
            override fun getView(position:Int,convertView:View?,parent:ViewGroup):View=card(visible[position])
        }
        grid.adapter=adapter
        grid.setOnItemClickListener { _,_,position,_ -> visible.getOrNull(position)?.let { selectedId=it.id; open(it) } }
        grid.setOnItemLongClickListener { _,_,position,_ ->
            visible.getOrNull(position)?.let { selectedId=it.id; videoOptions(it) }; true
        }
        grid.onItemSelectedListener=object:android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent:android.widget.AdapterView<*>?,view:View?,position:Int,itemId:Long) {
                visible.getOrNull(position)?.let { selectedId=it.id }
            }
            override fun onNothingSelected(parent:android.widget.AdapterView<*>?) {}
        }
        grid.setOnScrollListener(object:AbsListView.OnScrollListener {
            override fun onScrollStateChanged(v:AbsListView?,s:Int) {}
            override fun onScroll(v:AbsListView?,first:Int,count:Int,total:Int) {
                if(grid.hasFocus() && tab==0 && !loading && !failed && !archiveFilter.filtered && hasNext && total>0 && count>0 && first+count>=total-4)
                    grid.post { if(tab==0 && !loading && !failed && hasNext) load(false) }
            }
        })
        root.addView(grid,LinearLayout.LayoutParams(-1,0,1f))
        root.addView(label("Steuerkreuz: auswählen   •   OK: abspielen   •   OK halten: Video-Optionen",12f,Ui.muted))
        setContentView(shell)
        navigation()
        refresh()
        focusTab()
        if(tab==0) load(true) else if(tab==4) loadHome(false)
        TvWatchNext.intentVideo(this)?.let { open(it) }
    }
    private fun navigation() {
        nav.removeAllViews()
        fun entry(title:String,index:Int?=null,color:Int?=null,action:()->Unit) {
            val item=button(title,index==tab,action).apply {
                textSize=if(railDp<160) 14f else 15f
                gravity=Gravity.CENTER_VERTICAL or Gravity.START
                setPadding(dp(11),dp(5),dp(5),dp(5))
                maxLines=1; ellipsize=TextUtils.TruncateAt.END
                if(index!=null) tag="tab:"+index
                if(color!=null && index!=tab) setTextColor(color)
            }
            nav.addView(item,LinearLayout.LayoutParams(-1,dp(45)).apply { bottomMargin=dp(6) })
        }
        entry("Startseite",4) { if(tab!=4) switchTab(4) }
        entry("Gronkh.tv",0,Ui.gold) { if(tab!=0) switchTab(0) }
        entry("Twitch",color=0xFFB88CFF.toInt()) { startActivity(Intent(this,TwitchActivity::class.java)) }
        entry("YouTube",color=0xFFFF7676.toInt()) { startActivity(Intent(this,YoutubeActivity::class.java)) }
        val divider=View(this).apply { setBackgroundColor(0xFF303A49.toInt()) }
        nav.addView(divider,LinearLayout.LayoutParams(-1,dp(1)).apply { topMargin=dp(4); bottomMargin=dp(10) })
        entry("Weiterschauen",1) { if(tab!=1) switchTab(1) }
        entry("Favoriten",2) { if(tab!=2) switchTab(2) }
        entry("Verlauf",3) { if(tab!=3) switchTab(3) }
    }
    private fun switchTab(index:Int) {
        selectedByTab[tab]=selectedId
        tab=index; selectedId=selectedByTab[index]; browse.rememberTvTab(tab)
        navigation(); refresh(); focusTab()
        if(tab==0 && !archiveRequested) load(true)
        else if(tab==4 && !homeRequested) loadHome(false)
    }
    private fun loadHome(force:Boolean) {
        if(homeLoading || (!force && homeRequested)) return
        homeRequested=true; homeLoading=true; homeFailed=false; refresh()
        worker.execute {
            val result=runCatching {
                val page=GronkhApi.archive("",1,false)
                runCatching { ArchiveIndex.get(this).put(page.videos) }
                page.videos.take(16)
            }
            runOnUiThread {
                if(isDestroyed) return@runOnUiThread
                homeLoading=false
                result.onSuccess { list -> homeLatest.clear(); homeLatest.addAll(list); list.forEach { library.remember(it) } }.onFailure { homeFailed=true }
                if(tab==4) refresh()
            }
        }
    }
    private fun refresh() {
        heading.text=tabs[tab]
        val resume=if(tab==4) latestResume() else null
        hero.visibility=if(resume!=null) View.VISIBLE else View.GONE
        if(resume!=null) {
            heroTitle.text=resume.title
            heroMeta.text=BrowseRules.viewingLabel(library.position(resume.id),false)
            heroImage.load(resume.thumbnail) { crossfade(true); size(320,180) }
        }
        filterButton.visibility=if(tab==0) View.VISIBLE else View.GONE
        filterButton.text=if(archiveFilter.filtered || archiveFilter.oldest) "Filter • aktiv" else "Filter"
        val keep=selectedId
        visible.clear()
        visible.addAll(when(tab) {
            1 -> library.all().filter { library.position(it.video.id)>0 }.map { it.video }
            2 -> library.all().filter { it.favorite }.map { it.video }
            3 -> library.all().filter { it.lastPlayed>0 }.map { it.video }
            4 -> homeLatest.toList()
            else -> archive.values.filter { archiveFilter.accepts(it,library.position(it.id)) }
        })
        status.text=when {
            tab==4 && homeLoading -> "Neu auf Gronkh.tv • lädt …"
            tab==4 && homeFailed -> "Neu auf Gronkh.tv • nicht erreichbar"
            tab==4 -> "Neu auf Gronkh.tv"
            tab==0 && failed -> "Archiv nicht erreichbar"
            tab==0 && loading -> "Archiv wird durchsucht …"
            tab==0 -> (if(query.isBlank()) archiveFilter.label() else "Suche: "+query+" • "+archiveFilter.label())+" • "+(if(archiveFilter.filtered && visible.isEmpty() && hasNext) "Noch keine passenden Treffer" else visible.size.toString()+" Treffer")+(if(archiveFilter.filtered) " • "+scannedPages+" Seiten"+(if(undated>0 && (archiveFilter.year!=0 || archiveFilter.month!=0)) " • "+undated+" ohne Datum" else "")+(if(!hasNext) " • Ende" else " • Weitere möglich") else "")
            visible.isEmpty() -> tabs[tab]+"  •  Noch keine Videos"
            else -> tabs[tab]+"  •  "+visible.size
        }
        more.visibility=if(tab==0 || tab==4 || (tab==1 && visible.isNotEmpty())) View.VISIBLE else View.GONE
        more.text=when { tab==4 -> if(homeLoading) "Lade …" else "Aktualisieren"; tab==1 -> "▶ Fortsetzen"; loading -> "Lade …"; failed -> "Erneut"; hasNext -> if(archiveFilter.filtered) "Weitersuchen" else "Weitere"; else -> "Aktualisieren" }
        more.contentDescription=if(tab==1) visible.firstOrNull()?.let { "Zuletzt angefangenes Video fortsetzen: "+it.title } ?: "Fortsetzen" else more.text
        more.isEnabled=when(tab) { 4 -> !homeLoading; 1 -> visible.isNotEmpty(); else -> !loading }
        options.isEnabled=visible.isNotEmpty()
        adapter.notifyDataSetChanged()
        val position=visible.indexOfFirst { it.id==keep }.coerceAtLeast(0)
        if(visible.isNotEmpty()) {
            selectedId=visible[position].id
            selectedByTab[tab]=selectedId
            if(grid.selectedItemPosition!=position) grid.setSelection(position)
        }
    }
    private fun load(reset:Boolean) {
        if(!reset && (loading || !hasNext)) return
        archiveRequested=true
        if(reset) { generation++; archive.clear(); page=1; hasNext=true; scannedPages=0; undated=0 }
        val token=generation; val requested=page; val term=query; val filter=archiveFilter
        loading=true; failed=false; refresh()
        worker.execute {
            val result=runCatching {
                ArchiveBrowser.load(term,requested,filter,ArchiveIndex.get(this),cancelled={ token!=generation },onProgress={ number,last ->
                    runOnUiThread {
                        if(!isDestroyed && token==generation && tab==0) status.text=filter.label()+" • Seite "+number+(last?.let { "/"+it } ?: "")+" wird geprüft …"
                    }
                }) { library.position(it) }
            }
            runOnUiThread {
                if(isDestroyed || token!=generation) return@runOnUiThread
                loading=false
                result.onSuccess { data ->
                    data.videos.forEach { archive[it.id]=it; library.remember(it) }
                    hasNext=data.hasNext
                    page=data.nextPage; scannedPages+=data.scanned; undated+=data.undated
                }.onFailure { error ->
                    failed=true
                    if(tab==0) Toast.makeText(this,error.message ?: "Netzwerkfehler",Toast.LENGTH_LONG).show()
                }
                refresh()
            }
        }
    }
    private fun card(v:Video):View {
        val card=col().apply { background=Ui.shape(this@TvActivity,Ui.panel,12); setPadding(dp(7),dp(7),dp(7),dp(7)); isFocusable=false }
        val img=ImageView(this).apply {
            scaleType=ImageView.ScaleType.CENTER_CROP; background=Ui.shape(this@TvActivity,Ui.bg,8); clipToOutline=true
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        img.load(v.thumbnail) { crossfade(true); size(480,270) }
        val width=(contentDp-(columns-1)*12)/columns
        card.addView(img,LinearLayout.LayoutParams(-1,dp(((width-14)*9/16).coerceIn(88,150))))
        val name=label(v.title,15f,Color.WHITE,true).apply { maxLines=2; minLines=2; ellipsize=TextUtils.TruncateAt.END; setPadding(0,dp(5),0,0) }
        card.addView(name)
        val pos=library.position(v.id)
        val mins=v.seconds/60
        val meta=if(mins>0) (mins/60).toString()+" h "+(mins%60)+" min" else "Video"
        val fav=if(library.find(v.id)?.favorite==true) "  ★" else ""
        val viewing=BrowseRules.viewingLabel(pos,watch.completed(v.id))
        card.addView(label(listOf(meta,v.archiveDate,viewing).filter { it.isNotBlank() }.joinToString(" • ")+fav,12f,Ui.gold).apply { maxLines=2; minLines=2; ellipsize=TextUtils.TruncateAt.END })
        val bar=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply {
            max=1000; progress=if(v.seconds>0) ((pos.toDouble()/1000/v.seconds)*1000).toInt().coerceIn(0,1000) else 0
            progressTintList=ColorStateList.valueOf(Ui.gold); visibility=if(pos>0) View.VISIBLE else View.INVISIBLE
        }
        card.addView(bar,LinearLayout.LayoutParams(-1,dp(5)))
        card.contentDescription=listOf(v.title,meta,viewing).filter { it.isNotBlank() }.joinToString(" • ")
        return card
    }
    private fun selectedVideo()=visible.firstOrNull { it.id==selectedId } ?: visible.firstOrNull()
    private fun videoOptions(v:Video) {
        val fav=library.find(v.id)?.favorite==true
        AlertDialog.Builder(this).setTitle(v.title).setItems(arrayOf("Abspielen",if(fav) "Favorit entfernen" else "Zu Favoriten hinzufügen","Zur Warteschlange hinzufügen","Nach diesem Spiel suchen","In persönliche Liste speichern","Wiedergabestatus ändern")) { _,i ->
            when(i) { 0 -> open(v); 1 -> { library.favorite(v); refresh() }; 2 -> Toast.makeText(this,if(watch.add(v)) "Hinzugefügt" else "Bereits enthalten oder Liste voll",Toast.LENGTH_SHORT).show(); 3 -> changeQuery(v.game.ifBlank { v.title }); 4 -> watch.choosePlaylist(this,v); 5 -> watch.viewingMenu(this,v) { refresh() } }
        }.setNegativeButton("Schließen",null).show()
    }
    private fun open(v:Video) {
        watch.remove(v.id)
        startActivity(WatchTools.intent(this,v))
    }
    private fun search() {
        val input=EditText(this).apply { setSingleLine(); hint="Titel oder Spiel"; setText(query); selectAll() }
        val d=AlertDialog.Builder(this).setTitle("Streams suchen").setView(input)
            .setPositiveButton("Suchen") { _,_ -> changeQuery(input.text.toString().trim()) }
            .setNeutralButton("Letzte Suchen") { _,_ -> browse.showSearches(this) { changeQuery(it) } }
            .setNegativeButton("Abbrechen",null).create()
        input.setOnEditorActionListener { _,action,_ ->
            if(action==android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                changeQuery(input.text.toString().trim()); d.dismiss(); true
            } else false
        }
        input.imeOptions=android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        d.show(); input.requestFocus()
        d.window?.setSoftInputMode(if(browse.searches().isEmpty()) android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE else android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
    }
    private fun changeQuery(term:String) {
        if(tab!=0) selectedByTab[tab]=selectedId
        query=term.trim(); browse.remember(query); tab=0; browse.rememberTvTab(tab)
        selectedId=null; selectedByTab[0]=null; navigation(); focusTab(); load(true)
    }
    private fun extras() {
        AlertDialog.Builder(this).setTitle("StreamVault Extras")
            .setItems(arrayOf("Archivindex & Serien","Warteschlange","Live auf Twitch","Zuschauerstatistik","Gerätesynchronisation","Vollständige Datensicherung","Bibliothek sichern (JSON)","Bibliothek wiederherstellen (JSON)","Persönliche Wiedergabelisten","Gronkh live – Benachrichtigung","TV-Startbildschirm","Startbereich der App")) { _,i ->
                when(i) {
                    0 -> startActivity(Intent(this,CatalogActivity::class.java))
                    1 -> watch.showQueue(this) { refresh() }
                    2 -> watch.live(this)
                    3 -> AlertDialog.Builder(this).setTitle("Zuschauerstatistik").setMessage(watch.summary()).setPositiveButton("OK",null).show()
                    4 -> sync.menu()
                    5 -> startActivity(Intent(this,SecureBackupActivity::class.java))
                    6 -> BackupTools.pick(this,false)
                    7 -> BackupTools.pick(this,true)
                    8 -> watch.showPlaylists(this) { refresh() }
                    9 -> LiveAlerts.menu(this)
                    10 -> TvWatchNext.menu(this)
                    11 -> browse.showTvStart(this)
                }
            }.setNegativeButton("Schließen",null).show()
    }
    @Deprecated("Legacy Android document picker")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        BackupTools.result(this,requestCode,resultCode,data) { refresh() }
    }
    private fun info() {
        AlertDialog.Builder(this).setTitle("StreamVault TV 1.3.2")
            .setMessage("Inoffizieller Gronkh.tv-Client\n\nOK: Video starten\nOK halten: Video-Optionen\nIm Player: Steuerkreuz oben oder Menü für Kapitel, Qualität, Tempo und Timer.\n\nVerlauf und Favoriten werden auf diesem Gerät gespeichert. Updates: signierte GitHub Releases.")
            .setPositiveButton("OK",null).setNeutralButton("Updates prüfen") { _,_ -> updater.check() }.show()
    }
    override fun onResume() { super.onResume(); if(::adapter.isInitialized) { refresh(); updater.onResume(); sync.onResume() } }
    override fun onSaveInstanceState(outState:Bundle) {
        outState.putInt("tab",tab); outState.putString("query",query); outState.putString("selected",selectedId)
        selectedByTab[tab]=selectedId
        for(i in selectedByTab.indices) outState.putString("selected_tab_"+i,selectedByTab[i])
        BrowsePreferences.saveFilter(outState,archiveFilter)
        super.onSaveInstanceState(outState)
    }
    override fun onDestroy() { worker.shutdownNow(); super.onDestroy() }
}

