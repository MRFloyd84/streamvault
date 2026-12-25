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
    private val selectedByTab=arrayOfNulls<String>(4)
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
    private val tabs=listOf("Archiv","Weiterschauen","Favoriten","Verlauf")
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
        tab=(state?.getInt("tab") ?: browse.tvStartTab()).coerceIn(0,3)
        query=state?.getString("query").orEmpty()
        archiveFilter=BrowsePreferences.restoreFilter(state)
        for(i in selectedByTab.indices) selectedByTab[i]=state?.getString("selected_tab_"+i)
        selectedId=state?.getString("selected") ?: selectedByTab[tab]
        browse.rememberTvTab(tab)
        val root=col().apply { setBackgroundColor(Ui.bg); setPadding(dp(32),dp(20),dp(32),dp(16)) }
        val header=row()
        val brand=col()
        brand.addView(label("STREAMVAULT",27f,Ui.gold,true))
        brand.addView(label("TV EDITION  •  Gronkh.tv  •  Inoffiziell",12f,Ui.muted))
        header.addView(brand,LinearLayout.LayoutParams(0,-2,1f))
        header.addView(button("Suche") { search() },LinearLayout.LayoutParams(dp(100),dp(48)))
        header.addView(button("Twitch") { startActivity(Intent(this,TwitchActivity::class.java)) },LinearLayout.LayoutParams(dp(100),dp(48)).apply { leftMargin=dp(10) })
        header.addView(button("Extras") { extras() },LinearLayout.LayoutParams(dp(108),dp(48)).apply { leftMargin=dp(10) })
        header.addView(button("Info") { info() },LinearLayout.LayoutParams(dp(86),dp(48)).apply { leftMargin=dp(10) })
        root.addView(header)
        nav=row().apply { setPadding(0,dp(14),0,dp(10)) }
        root.addView(nav)
        val section=row()
        status=label("Archiv wird geladen …",16f,Ui.muted,true)
        section.addView(status,LinearLayout.LayoutParams(0,-2,1f))
        filterButton=button("Filter") { ArchiveBrowser.dialog(this,archiveFilter) { f -> archiveFilter=f; selectedId=null; load(true) } }
        section.addView(filterButton,LinearLayout.LayoutParams(dp(132),dp(44)))
        options=button("Video-Optionen") { selectedVideo()?.let { videoOptions(it) } ?: Toast.makeText(this,"Zuerst ein Video auswählen.",Toast.LENGTH_SHORT).show() }
        section.addView(options,LinearLayout.LayoutParams(dp(152),dp(44)))
        more=button("Weitere") {
            if(tab==1) visible.firstOrNull()?.let { open(it) }
            else if(tab==0 && !loading && hasNext) load(false) else if(tab==0 && !loading) load(true)
        }
        section.addView(more,LinearLayout.LayoutParams(dp(140),dp(44)).apply { leftMargin=dp(8) })
        root.addView(section)
        grid=GridView(this).apply {
            numColumns=if(resources.configuration.screenWidthDp>=960) 4 else 3
            horizontalSpacing=dp(14); verticalSpacing=dp(14)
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
        setContentView(root)
        navigation()
        refresh()
        nav.getChildAt(tab)?.requestFocus()
        if(tab==0) load(true)
        TvWatchNext.intentVideo(this)?.let { open(it) }
    }
    private fun navigation() {
        nav.removeAllViews()
        tabs.forEachIndexed { index,name ->
            nav.addView(button(name,index==tab) {
                if(tab!=index) switchTab(index)
            },LinearLayout.LayoutParams(0,dp(48),1f).apply { if(index>0) leftMargin=dp(10) })
        }
    }
    private fun switchTab(index:Int) {
        selectedByTab[tab]=selectedId
        tab=index; selectedId=selectedByTab[index]; browse.rememberTvTab(tab)
        navigation(); refresh(); nav.getChildAt(tab)?.requestFocus()
        if(tab==0 && !archiveRequested) load(true)
    }
    private fun refresh() {
        filterButton.visibility=if(tab==0) View.VISIBLE else View.GONE
        filterButton.text=if(archiveFilter.filtered || archiveFilter.oldest) "Filter • aktiv" else "Filter"
        val keep=selectedId
        visible.clear()
        visible.addAll(when(tab) {
            1 -> library.all().filter { library.position(it.video.id)>0 }.map { it.video }
            2 -> library.all().filter { it.favorite }.map { it.video }
            3 -> library.all().filter { it.lastPlayed>0 }.map { it.video }
            else -> archive.values.filter { archiveFilter.accepts(it,library.position(it.id)) }
        })
        status.text=when {
            tab==0 && failed -> "Archiv nicht erreichbar"
            tab==0 && loading -> "Archiv wird durchsucht …"
            tab==0 -> (if(query.isBlank()) archiveFilter.label() else "Suche: "+query+" • "+archiveFilter.label())+" • "+(if(archiveFilter.filtered && visible.isEmpty() && hasNext) "Noch keine passenden Treffer" else visible.size.toString()+" Treffer")+(if(archiveFilter.filtered) " • "+scannedPages+" Seiten"+(if(undated>0 && (archiveFilter.year!=0 || archiveFilter.month!=0)) " • "+undated+" ohne Datum" else "")+(if(!hasNext) " • Ende" else " • Weitere möglich") else "")
            visible.isEmpty() -> tabs[tab]+"  •  Noch keine Videos"
            else -> tabs[tab]+"  •  "+visible.size
        }
        more.visibility=if(tab==0 || (tab==1 && visible.isNotEmpty())) View.VISIBLE else View.GONE
        more.text=when { tab==1 -> "▶ Fortsetzen"; loading -> "Lade …"; failed -> "Erneut"; hasNext -> if(archiveFilter.filtered) "Weitersuchen" else "Weitere"; else -> "Aktualisieren" }
        more.contentDescription=if(tab==1) visible.firstOrNull()?.let { "Zuletzt angefangenes Video fortsetzen: "+it.title } ?: "Fortsetzen" else more.text
        more.isEnabled=if(tab==1) visible.isNotEmpty() else !loading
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
        val columns=if(resources.configuration.screenWidthDp>=960) 4 else 3
        val width=(resources.configuration.screenWidthDp-64-(columns-1)*14)/columns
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
        selectedId=null; selectedByTab[0]=null; navigation(); nav.getChildAt(0)?.requestFocus(); load(true)
    }
    private fun extras() {
        AlertDialog.Builder(this).setTitle("StreamVault Extras")
            .setItems(arrayOf("Archivindex & Serien","Warteschlange","Live auf Twitch","Zuschauerstatistik","Gerätesynchronisation","Bibliothek sichern","Bibliothek wiederherstellen","Persönliche Wiedergabelisten","Gronkh live – Benachrichtigung","TV-Startbildschirm","Startbereich der App")) { _,i ->
                when(i) {
                    0 -> startActivity(Intent(this,CatalogActivity::class.java))
                    1 -> watch.showQueue(this) { refresh() }
                    2 -> watch.live(this)
                    3 -> AlertDialog.Builder(this).setTitle("Zuschauerstatistik").setMessage(watch.summary()).setPositiveButton("OK",null).show()
                    4 -> sync.menu()
                    5 -> BackupTools.pick(this,false)
                    6 -> BackupTools.pick(this,true)
                    7 -> watch.showPlaylists(this) { refresh() }
                    8 -> LiveAlerts.menu(this)
                    9 -> TvWatchNext.menu(this)
                    10 -> browse.showTvStart(this)
                }
            }.setNegativeButton("Schließen",null).show()
    }
    @Deprecated("Legacy Android document picker")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        BackupTools.result(this,requestCode,resultCode,data) { refresh() }
    }
    private fun info() {
        AlertDialog.Builder(this).setTitle("StreamVault TV 1.1.0")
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
