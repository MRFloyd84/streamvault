package de.streamvault.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.View
import android.widget.*
import java.util.concurrent.Executors

/** Local metadata browser, also works without internet. Network crawling is explicit and bounded. */
class CatalogActivity:Activity() {
    private val index by lazy { ArchiveIndex.get(this) }
    private val library by lazy { Library(this) }
    private val watch by lazy { WatchTools(this) }
    private val worker=Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("indexScan",MODE_PRIVATE) }
    private lateinit var list:ListView
    private lateinit var input:EditText
    private lateinit var status:TextView
    private lateinit var scan:TextView
    private lateinit var more:TextView
    private lateinit var onlinePeriod:TextView
    private var periodPage=1
    private var periodMore=true
    @Volatile private var periodGeneration=0
    private var filter=ArchiveFilter()
    private var game:String?=null
    private var series: String?=null
    private var offset=0
    private var generation=0
    private var scanning=false
    private var results=emptyList<Video>()
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setBackgroundColor(Ui.bg); setPadding(20,12,20,12) }
        root.addView(Ui.label(this,"Archivindex & Serien",24f,Ui.gold,true))
        val row=LinearLayout(this)
        input=EditText(this).apply { hint="Titel oder Spiel (lokal)"; setSingleLine() }
        row.addView(input,LinearLayout.LayoutParams(0,-2,1f))
        row.addView(Ui.action(this,"Suchen") { game=null; series=null; restartPeriod(); reload(true) })
        row.addView(Ui.action(this,"Filter") { ArchiveBrowser.dialog(this,filter) {
            filter=it; restartPeriod(); reload(true)
            if(filter.year!=0 || filter.month!=0) loadSelectedPeriod()
        } })
        row.addView(Ui.action(this,"Spiele") { chooseGame() })
        root.addView(row)
        val actions=LinearLayout(this)
        scan=Ui.action(this,"10 Seiten indexieren") { startScan(false) }
        actions.addView(scan,LinearLayout.LayoutParams(0,-2,1f))
        actions.addView(Ui.action(this,"Neueste prüfen") { startScan(true) },LinearLayout.LayoutParams(0,-2,1f))
        actions.addView(Ui.action(this,"Alle lokal") { game=null; series=null; filter=ArchiveFilter(); input.setText(""); restartPeriod(); reload(true) })
        root.addView(actions)
        onlinePeriod=Ui.action(this,"Zeitraum online laden") { loadSelectedPeriod() }
        onlinePeriod.visibility=View.GONE
        root.addView(onlinePeriod)
        status=Ui.label(this,"Lokaler Datenbestand",14f,Ui.muted)
        root.addView(status)
        list=ListView(this)
        list.setOnItemClickListener { _,_,i,_ -> results.getOrNull(i)?.let { options(it) } }
        root.addView(list,LinearLayout.LayoutParams(-1,0,1f))
        more=Ui.action(this,"Weitere 200 Treffer") { offset+=200; reload(false) }
        root.addView(more)
        setContentView(root)
        reload(true)
    }
    private fun reload(reset:Boolean) {
        if(reset) offset=0
        val token=++generation; val q=input.text.toString(); val f=filter; val g=game; val s=series; val skip=offset
        more.isEnabled=false
        onlinePeriod.visibility=if(filter.year!=0 || filter.month!=0) View.VISIBLE else View.GONE
        onlinePeriod.isEnabled=!scanning && periodMore
        onlinePeriod.text=if(scanning) "Archiv wird durchsucht …" else if(!periodMore) "Zeitraum geprüft" else if(periodPage==1) "Zeitraum online laden" else "Weitere Treffer online laden"
        worker.execute {
            val r=runCatching {
                val videos=if(s==null) index.search(q,f,{library.position(it)},g,201,skip)
                else index.search("",f,{library.position(it)},g,5000).filter { SeriesRules.parse(it.title)?.name==s }
                    .sortedBy { SeriesRules.parse(it.title)?.number }.drop(skip).take(201)
                index.count() to videos
            }
            runOnUiThread {
                if(isDestroyed || token!=generation) return@runOnUiThread
                r.onSuccess { (count,items) ->
                    results=items.take(200)
                    status.text="$count lokal indexiert • "+(g ?: "Alle Spiele")+(s?.let { " • $it" } ?: "")+" • "+f.label()+" • "+(if(results.isEmpty()) "Noch keine lokalen Treffer"+(if(periodMore && (f.year!=0 || f.month!=0)) " • Online-Suche verfügbar" else "") else "Treffer "+(skip+1)+"–"+(skip+results.size))
                    list.adapter=ArrayAdapter(this,android.R.layout.simple_list_item_1,results.map { v ->
                        val state=BrowseRules.viewingLabel(library.position(v.id),watch.completed(v.id))
                        v.title+"\n"+listOf(v.game,v.archiveDate,state).filter { it.isNotBlank() }.joinToString(" • ")
                    })
                    more.visibility=if(items.size>200) View.VISIBLE else View.GONE
                    more.isEnabled=true
                }.onFailure { status.text="Index nicht lesbar: "+(it.message ?: "Fehler") }
            }
        }
    }
    private fun chooseGame() {
        worker.execute {
            val games=runCatching { index.games() }.getOrDefault(emptyList())
            runOnUiThread {
                if(isDestroyed) return@runOnUiThread
                if(games.isEmpty()) { status.text="Noch keine Spiele indexiert"; return@runOnUiThread }
                AlertDialog.Builder(this).setTitle("Spiele im lokalen Index").setItems(games.toTypedArray()) { _,i ->
                    game=games[i]; series=null; input.setText(""); restartPeriod(); reload(true)
                }.setNegativeButton("Schließen",null).show()
            }
        }
    }
    private fun options(v:Video) {
        val part=SeriesRules.parse(v.title)
        val labels=mutableListOf("Abspielen","Zur Warteschlange hinzufügen",if(library.find(v.id)?.favorite==true) "Favorit entfernen" else "Favorit hinzufügen","In persönliche Liste speichern","Wiedergabestatus ändern")
        if(part!=null && v.game.isNotBlank()) labels.add("Erkannte Serie anzeigen")
        AlertDialog.Builder(this).setTitle(v.title).setItems(labels.toTypedArray()) { _,i ->
            when(i) {
                0 -> { watch.remove(v.id); startActivity(WatchTools.intent(this,v)) }
                1 -> Toast.makeText(this,if(watch.add(v)) "Hinzugefügt" else "Schon enthalten oder voll",Toast.LENGTH_SHORT).show()
                2 -> { library.favorite(v); reload(false) }
                3 -> watch.choosePlaylist(this,v)
                4 -> watch.viewingMenu(this,v) { reload(false) }
                5 -> { game=v.game; series=part?.name; input.setText(""); restartPeriod(); reload(true) }
            }
        }.setNegativeButton("Schließen",null).show()
    }
    private fun restartPeriod() { periodGeneration++; periodPage=1; periodMore=true }
    private fun loadSelectedPeriod() {
        if(scanning || !periodMore || (filter.year==0 && filter.month==0)) return
        val token=periodGeneration; val start=periodPage; val f=filter; val term=input.text.toString().trim()
        scanning=true; scan.isEnabled=false; onlinePeriod.isEnabled=false; onlinePeriod.text="Zeitraum wird online gesucht …"
        worker.execute {
            val result=runCatching {
                ArchiveBrowser.load(term,start,f,index,cancelled={ token!=periodGeneration },onProgress={ n,last ->
                    runOnUiThread { if(!isDestroyed && token==periodGeneration) status.text=f.label()+" • Onlinearchiv Seite "+n+(last?.let { "/"+it } ?: "") }
                }) { library.position(it) }
            }
            runOnUiThread {
                if(isDestroyed) return@runOnUiThread
                scanning=false; scan.isEnabled=true
                if(token==periodGeneration) result.onSuccess { batch ->
                    periodPage=batch.nextPage; periodMore=batch.hasNext
                    if(batch.videos.isEmpty() && !batch.hasNext) Toast.makeText(this,"Keine passenden Videos im geprüften Zeitraum",Toast.LENGTH_LONG).show()
                }.onFailure { Toast.makeText(this,"Online-Suche: "+(it.message ?: "Fehler"),Toast.LENGTH_LONG).show() }
                reload(true)
                if(token!=periodGeneration && (filter.year!=0 || filter.month!=0)) loadSelectedPeriod()
            }
        }
    }
    private fun startScan(latest:Boolean) {
        if(scanning) return
        scanning=true; scan.isEnabled=false
        val start=if(latest) 1 else prefs.getInt("nextPage",1)
        status.text="Archivindex: ab Seite $start …"
        worker.execute {
            var next=start
            val seen=hashSetOf<String>()
            val r=runCatching {
                repeat(if(latest) 2 else 10) {
                    if(Thread.currentThread().isInterrupted) throw InterruptedException()
                    val data=GronkhApi.archive("",next,false)
                    index.put(data.videos)
                    val fresh=data.videos.any { it.id !in seen }
                    seen.addAll(data.videos.map { it.id })
                    next++
                    if(!latest) prefs.edit().putInt("nextPage",if(data.hasNext && fresh) next else 1).apply()
                    if(!data.hasNext || !fresh) return@runCatching
                    Thread.sleep(800)
                }
            }
            runOnUiThread {
                if(isDestroyed) return@runOnUiThread
                scanning=false; scan.isEnabled=true
                Toast.makeText(this,if(r.isSuccess) "Index aktualisiert" else "Index teilweise aktualisiert: "+r.exceptionOrNull()?.message,Toast.LENGTH_LONG).show()
                reload(true)
            }
        }
    }
    override fun onResume() { super.onResume(); if(::list.isInitialized && !scanning) reload(false) }
    override fun onDestroy() { worker.shutdownNow(); super.onDestroy() }
}
