package de.streamvault.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import coil.load
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val worker=Executors.newSingleThreadExecutor()
    private val library by lazy { Library(this) }
    private val updater by lazy { Updater(this) }
    private val watch by lazy { WatchTools(this) }
    private val browse by lazy { BrowsePreferences(this) }
    private val sync by lazy { SyncTools(this) { refresh() } }
    private val archive=linkedMapOf<String,Video>()
    private val visible=mutableListOf<Video>()
    private lateinit var list:ListView
    private lateinit var adapter:BaseAdapter
    private lateinit var search:EditText
    private lateinit var status:TextView
    private lateinit var searchBar:LinearLayout
    private lateinit var nav:LinearLayout
    private lateinit var footer:TextView
    private lateinit var resumePanel:LinearLayout
    private lateinit var resumeTitle:TextView
    private var tab=0
    private var archiveRequested=false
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
    private val tabs=listOf("Archiv","Weiter","Favoriten","Verlauf")
    private fun dp(n:Int)=Ui.dp(this,n)
    private fun text(v:String,size:Float,c:Int=Color.WHITE,b:Boolean=false)=Ui.label(this,v,size,c,b)
    private fun column()=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
    private fun row()=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        if(Device.isTv(this)) { startActivity(Intent(this,TvActivity::class.java)); finish(); return }
        tab=(state?.getInt("tab") ?: 0).coerceIn(0,3)
        query=state?.getString("query").orEmpty()
        archiveFilter=BrowsePreferences.restoreFilter(state)
        val root=column().apply { setBackgroundColor(Ui.bg); setPadding(dp(14),dp(10),dp(14),dp(8)) }
        val header=row()
        val brand=column()
        brand.addView(text("STREAMVAULT",25f,Ui.gold,true))
        brand.addView(text("Gronkh-Mediathek • Inoffiziell",12f,Ui.muted))
        header.addView(brand,LinearLayout.LayoutParams(0,-2,1f))
        header.addView(Ui.action(this,"☰") { extras() })
        header.addView(Ui.action(this,"⚙") { settings() }.apply { contentDescription="Einstellungen" },LinearLayout.LayoutParams(dp(54),dp(48)))
        root.addView(header)
        val sources=row().apply { setPadding(0,dp(9),0,dp(2)) }
        sources.addView(Ui.action(this,"Gronkh.tv",true) { if(tab!=0) { tab=0; navigation(); refresh(); if(!archiveRequested) load(true) } },LinearLayout.LayoutParams(0,dp(45),1f))
        sources.addView(Ui.action(this,"Twitch") { startActivity(Intent(this,TwitchActivity::class.java)) }.apply { setTextColor(0xFFB88CFF.toInt()) },LinearLayout.LayoutParams(0,dp(45),1f).apply { leftMargin=dp(6) })
        sources.addView(Ui.action(this,"YouTube") { startActivity(Intent(this,YoutubeActivity::class.java)) }.apply { setTextColor(0xFFFF7676.toInt()) },LinearLayout.LayoutParams(0,dp(45),1f).apply { leftMargin=dp(6) })
        root.addView(sources)
        resumePanel=row().apply { background=Ui.shape(this@MainActivity,Ui.panel,12); setPadding(dp(9),dp(5),dp(6),dp(5)); visibility=View.GONE }
        val resumeCopy=column()
        resumeCopy.addView(text("WEITERSCHAUEN",11f,Ui.gold,true))
        resumeTitle=text("",14f,Color.WHITE,true).apply { maxLines=2; ellipsize=TextUtils.TruncateAt.END }
        resumeCopy.addView(resumeTitle)
        resumePanel.addView(resumeCopy,LinearLayout.LayoutParams(0,-2,1f))
        resumePanel.addView(Ui.action(this,"▶ Weiter",true) { library.all().firstOrNull { library.position(it.video.id)>0 }?.video?.let { open(it) } })
        root.addView(resumePanel,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(7) })
        searchBar=row().apply { setPadding(0,dp(14),0,dp(8)) }
        search=EditText(this).apply {
            hint="Streams suchen"; setHintTextColor(Ui.muted); setTextColor(Color.WHITE)
            textSize=16f; setSingleLine(); imeOptions=EditorInfo.IME_ACTION_SEARCH
            background=Ui.shape(this@MainActivity,Ui.panel); setPadding(dp(12),0,dp(12),0); setText(query)
        }
        searchBar.addView(search,LinearLayout.LayoutParams(0,dp(48),1f))
        searchBar.addView(Ui.action(this,"Suchen") { startSearch() }.apply {
            contentDescription="Suchen; lang drücken für letzte Suchanfragen"
            setOnLongClickListener { browse.showSearches(this@MainActivity) { changeQuery(it) }; true }
        },LinearLayout.LayoutParams(dp(88),dp(48)).apply { leftMargin=dp(8) })
        search.setOnEditorActionListener { _,action,_ -> if(action==EditorInfo.IME_ACTION_SEARCH) { startSearch(); true } else false }
        root.addView(searchBar)
        val section=row()
        status=text("Neueste Streams",15f,Ui.muted,true)
        section.addView(status,LinearLayout.LayoutParams(0,-2,1f))
        filterButton=Ui.action(this,"Filter") { ArchiveBrowser.dialog(this,archiveFilter) { f -> archiveFilter=f; load(true) } }
        section.addView(filterButton)
        section.addView(Ui.action(this,"↻") { if(tab==0) { query=""; search.setText(""); load(true) } else refresh() }.apply { contentDescription="Aktualisieren" })
        root.addView(section)
        list=ListView(this).apply { divider=null; dividerHeight=dp(10); isVerticalScrollBarEnabled=false; clipToPadding=false; setPadding(0,dp(8),0,dp(10)); descendantFocusability=ViewGroup.FOCUS_AFTER_DESCENDANTS }
        footer=Ui.action(this,"Weitere Videos") { if(tab==0 && !loading && hasNext) load(false) }
        list.addFooterView(footer,null,false)
        adapter=object:BaseAdapter() {
            override fun getCount()=visible.size
            override fun getItem(position:Int)=visible[position]
            override fun getItemId(position:Int)=position.toLong()
            override fun getView(position:Int,convertView:View?,parent:ViewGroup):View=card(visible[position])
        }
        list.adapter=adapter
        list.setOnScrollListener(object:AbsListView.OnScrollListener {
            override fun onScrollStateChanged(v:AbsListView?,s:Int) {}
            override fun onScroll(v:AbsListView?,first:Int,count:Int,total:Int) {
                if(tab==0 && !loading && !failed && !archiveFilter.filtered && hasNext && visible.isNotEmpty() && count>0 && first+count>=total-2)
                    list.post { if(tab==0 && !loading && !failed && hasNext) load(false) }
            }
        })
        root.addView(list,LinearLayout.LayoutParams(-1,0,1f))
        nav=row().apply { setPadding(0,dp(6),0,0) }
        root.addView(nav)
        setContentView(root)
        navigation()
        if(tab==0) load(true) else refresh()
    }
    private fun navigation() {
        nav.removeAllViews()
        tabs.forEachIndexed { index,name ->
            nav.addView(Ui.action(this,name,tab==index) {
                if(tab!=index) { tab=index; navigation(); refresh(); list.setSelection(0); if(tab==0 && !archiveRequested) load(true) }
            },LinearLayout.LayoutParams(0,dp(52),1f).apply { if(index>0) leftMargin=dp(5) })
        }
    }
    private fun refresh() {
        val resume=if(tab==0) library.all().firstOrNull { library.position(it.video.id)>0 }?.video else null
        resumePanel.visibility=if(resume!=null) View.VISIBLE else View.GONE
        if(resume!=null) resumeTitle.text=resume.title
        filterButton.visibility=if(tab==0) View.VISIBLE else View.GONE
        filterButton.text=if(archiveFilter.filtered || archiveFilter.oldest) "Filter • aktiv" else "Filter"
        visible.clear()
        visible.addAll(when(tab) {
            1 -> library.all().filter { library.position(it.video.id)>0 }.map { it.video }
            2 -> library.all().filter { it.favorite }.map { it.video }
            3 -> library.all().filter { it.lastPlayed>0 }.map { it.video }
            else -> archive.values.filter { archiveFilter.accepts(it,library.position(it.id)) }
        })
        searchBar.visibility=if(tab==0) View.VISIBLE else View.GONE
        footer.visibility=if(tab==0 && (hasNext || loading)) View.VISIBLE else View.GONE
        footer.text=when { loading -> "Lade weitere Streams …"; failed -> "Erneut versuchen"; else -> if(archiveFilter.filtered) "Weitere Archivseiten durchsuchen" else "Weitere Videos" }
        footer.isEnabled=!loading
        status.text=when {
            tab==0 && loading -> "Archiv wird durchsucht …"
            tab==0 && failed -> "Archiv nicht erreichbar • erneut versuchen"
            tab==0 -> (if(query.isBlank()) archiveFilter.label() else "Suche: "+query+" • "+archiveFilter.label())+" • "+(if(archiveFilter.filtered && visible.isEmpty() && hasNext) "Noch keine passenden Treffer" else visible.size.toString()+" Treffer")+(if(archiveFilter.filtered) " • "+scannedPages+" Seiten"+(if(undated>0 && (archiveFilter.year!=0 || archiveFilter.month!=0)) " • "+undated+" ohne Datum" else "")+(if(!hasNext) " • Ende" else " • Weitere möglich") else "")
            visible.isEmpty() -> tabs[tab]+" • Noch keine Videos"
            else -> tabs[tab]+"  •  "+visible.size
        }
        adapter.notifyDataSetChanged()
    }
    private fun startSearch() { changeQuery(search.text.toString()) }
    private fun changeQuery(term:String) {
        query=term.trim(); browse.remember(query); tab=0; search.setText(query); navigation()
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(search.windowToken,0)
        search.clearFocus(); load(true)
    }
    private fun load(reset:Boolean) {
        if(!reset && (loading || !hasNext)) return
        archiveRequested=true
        if(reset) { generation++; archive.clear(); page=1; hasNext=true; scannedPages=0; undated=0; list.setSelection(0) }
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
        val card=column().apply { background=Ui.shape(this@MainActivity,Ui.panel,16); clipToOutline=true; setPadding(dp(9),dp(9),dp(9),dp(8)) }
        val img=ImageView(this).apply {
            scaleType=ImageView.ScaleType.CENTER_CROP; background=Ui.shape(this@MainActivity,Ui.bg,12); clipToOutline=true
            contentDescription="Video abspielen"; setOnClickListener { open(v) }
        }
        img.load(v.thumbnail) { crossfade(true); size(720,405) }
        card.addView(img,LinearLayout.LayoutParams(-1,dp(188)))
        val title=text(v.title,16f,Color.WHITE,true).apply {
            maxLines=3; ellipsize=TextUtils.TruncateAt.END; setPadding(dp(5),dp(9),dp(5),0); setOnClickListener { open(v) }
        }
        card.addView(title)
        card.setOnLongClickListener { videoOptions(v); true }
        img.setOnLongClickListener { videoOptions(v); true }
        title.setOnLongClickListener { videoOptions(v); true }
        if(v.game.isNotBlank()) card.addView(text(v.game,12f,Ui.gold))
        val pos=library.position(v.id)
        if(pos>0 && v.seconds>0) {
            val bar=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply {
                max=1000; progress=((pos.toDouble()/1000/v.seconds)*1000).toInt().coerceIn(0,1000)
                progressTintList=android.content.res.ColorStateList.valueOf(Ui.gold)
            }
            card.addView(bar,LinearLayout.LayoutParams(-1,dp(8)).apply { topMargin=dp(8) })
        }
        val bottom=row()
        val mins=v.seconds/60
        val duration=if(mins>0) (mins/60).toString()+" h "+(mins%60)+" min" else "Video"
        val completed=watch.completed(v.id)
        val viewing=BrowseRules.viewingLabel(pos,completed)
        bottom.addView(text(listOf(duration,v.archiveDate,viewing).filter { it.isNotBlank() }.joinToString(" • "),12f,Ui.muted),LinearLayout.LayoutParams(0,-2,1f))
        val fav=library.find(v.id)?.favorite==true
        bottom.addView(Ui.action(this,if(fav) "★" else "☆") {
            val on=library.favorite(v); refresh()
            Toast.makeText(this,if(on) "Favorit gespeichert" else "Favorit entfernt",Toast.LENGTH_SHORT).show()
        }.apply { contentDescription=if(fav) "Favorit entfernen" else "Favorit hinzufügen" })
        bottom.addView(Ui.action(this,if(pos>0) "▶ Weiter" else if(completed) "▶ Erneut" else "▶ Play",true) { open(v) },LinearLayout.LayoutParams(-2,dp(48)).apply { leftMargin=dp(5) })
        card.addView(bottom)
        return card
    }
    private fun open(v:Video) {
        watch.remove(v.id)
        startActivity(WatchTools.intent(this,v))
    }
    private fun videoOptions(v:Video) {
        AlertDialog.Builder(this).setTitle(v.title).setItems(arrayOf("Abspielen","Zur Warteschlange hinzufügen","Nach diesem Spiel suchen","In persönliche Liste speichern","Wiedergabestatus ändern")) { _,i ->
            when(i) {
                0 -> open(v)
                1 -> Toast.makeText(this,if(watch.add(v)) "Hinzugefügt" else "Bereits enthalten oder Liste voll",Toast.LENGTH_SHORT).show()
                2 -> changeQuery(v.game.ifBlank { v.title })
                3 -> watch.choosePlaylist(this,v)
                4 -> watch.viewingMenu(this,v) { refresh() }
            }
        }.setNegativeButton("Schließen",null).show()
    }
    private fun extras() {
        AlertDialog.Builder(this).setTitle("StreamVault").setItems(arrayOf("Archivindex & Serien","Warteschlange","Live auf Twitch","Zuschauerstatistik","Gerätesynchronisation","Persönliche Wiedergabelisten","Gronkh live – Benachrichtigung","Letzte Suchanfragen")) { _,i ->
            when(i) {
                0 -> startActivity(Intent(this,CatalogActivity::class.java))
                1 -> watch.showQueue(this) { refresh() }
                2 -> watch.live(this)
                3 -> AlertDialog.Builder(this).setTitle("Zuschauerstatistik").setMessage(watch.summary()).setPositiveButton("OK",null).show()
                4 -> sync.menu()
                5 -> watch.showPlaylists(this) { refresh() }
                6 -> LiveAlerts.menu(this)
                7 -> browse.showSearches(this) { changeQuery(it) }
            }
        }.setNegativeButton("Schließen",null).show()
    }
    private fun games() {
        val games=archive.values.map { it.game }.filter { it.isNotBlank() }.distinct().sorted()
        if(games.isEmpty()) { Toast.makeText(this,"Keine Spiel-Metadaten im geladenen Archiv",Toast.LENGTH_LONG).show(); return }
        AlertDialog.Builder(this).setTitle("Spiele im Archiv").setItems(games.toTypedArray()) { _,i ->
            changeQuery(games[i])
        }.setNegativeButton("Schließen",null).show()
    }
    private fun settings() {
        val options=arrayOf("App-Updates prüfen","Vollständige Datensicherung","Bibliothek sichern (JSON)","Bibliothek wiederherstellen (JSON)","Über StreamVault")
        AlertDialog.Builder(this).setTitle("StreamVault 1.3.2").setItems(options) { _,which ->
            when(which) {
                0 -> updater.check()
                1 -> startActivity(Intent(this,SecureBackupActivity::class.java))
                2 -> startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"streamvault-backup.json"),101)
                3 -> startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE),102)
                4 -> AlertDialog.Builder(this).setTitle("StreamVault").setMessage("Inoffizieller Client • Version 1.3.2\n\nVideos bleiben beim Anbieter. Favoriten und Verlauf sind lokal. Updates über signierte GitHub Releases.").setPositiveButton("OK",null).show()
            }
        }.show()
    }
    @Deprecated("Legacy Android document picker")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(resultCode!=RESULT_OK) return
        val uri=data?.data ?: return
        if(requestCode!=101 && requestCode!=102) return
        val result=runCatching {
            if(requestCode==101) {
                val out=contentResolver.openOutputStream(uri) ?: error("Datei nicht verfügbar")
                out.use { it.write(library.export().toByteArray(Charsets.UTF_8)) }
            } else {
                val input=contentResolver.openInputStream(uri) ?: error("Datei nicht verfügbar")
                val raw=input.bufferedReader().use { it.readText() }
                library.restore(raw)
            }
        }
        Toast.makeText(this,if(result.isSuccess) "Erfolgreich" else "Fehler: "+result.exceptionOrNull()?.message,Toast.LENGTH_LONG).show()
        refresh()
    }
    override fun onResume() { super.onResume(); if(::adapter.isInitialized) { refresh(); updater.onResume(); sync.onResume() } }
    override fun onSaveInstanceState(outState:Bundle) {
        outState.putInt("tab",tab); outState.putString("query",query)
        BrowsePreferences.saveFilter(outState,archiveFilter)
        super.onSaveInstanceState(outState)
    }
    override fun onDestroy() { worker.shutdownNow(); super.onDestroy() }
}

