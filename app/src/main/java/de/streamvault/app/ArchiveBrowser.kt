package de.streamvault.app

import android.app.Activity
import android.app.AlertDialog
import android.widget.*
import java.time.LocalDate

data class ArchiveFilter(val year:Int=0,val month:Int=0,val oldest:Boolean=false,val duration:Int=0,val viewing:Int=0) {
    val filtered:Boolean get()=year!=0 || month!=0 || duration!=0 || viewing!=0
    fun accepts(v:Video,position:Long):Boolean {
        val date=runCatching { LocalDate.parse(v.archiveDate) }.getOrNull()
        if(year!=0 && date?.year!=year) return false
        if(month!=0 && date?.monthValue!=month) return false
        if(duration!=0 && v.seconds<=0) return false
        if(duration==1 && v.seconds>=7200) return false
        if(duration==2 && v.seconds !in 7200 until 21600) return false
        if(duration==3 && v.seconds<21600) return false
        if(viewing==1 && position>0) return false
        if(viewing==2 && position<=0) return false
        return true
    }
    fun label():String=buildList {
        add(if(oldest) "Älteste zuerst" else "Neueste zuerst")
        if(year!=0) add(year.toString())
        if(month!=0) add("Monat "+month)
        if(duration!=0) add(listOf("","< 2 h","2–6 h","Ab 6 h")[duration])
        if(viewing!=0) add(if(viewing==1) "Kein gespeicherter Fortschritt" else "Angefangen")
    }.joinToString(" • ")
}
data class ArchiveBatch(val videos:List<Video>,val nextPage:Int,val hasNext:Boolean,val scanned:Int,val undated:Int)
object ArchiveBrowser {
    fun load(query:String,start:Int,filter:ArchiveFilter,index:ArchiveIndex,
             cancelled:()->Boolean={false},onProgress:(Int,Int?)->Unit={_,_->},position:(String)->Long):ArchiveBatch {
        var next=start
        var more=true
        var scanned=0
        var undated=0
        val seen=mutableSetOf<String>()
        val matches=linkedMapOf<String,Video>()
        val cache=linkedMapOf<Int,VideoPage>()
        val window=ArchiveDateWindow.from(filter)
        var ordered=window!=null
        fun fetch(number:Int):VideoPage {
            if(Thread.currentThread().isInterrupted || cancelled()) throw InterruptedException()
            cache[number]?.let { return it }
            if(scanned>0) Thread.sleep(300)
            if(cancelled()) throw InterruptedException()
            onProgress(number,cache.values.firstOrNull()?.lastPage)
            val page=GronkhApi.archive(query,number,filter.oldest)
            runCatching { index.put(page.videos) }
            scanned++
            undated+=page.videos.count { it.archiveDate.isBlank() }
            cache[number]=page
            // Cross-check server page numbering, per-page sort and probe boundaries.
            if(window!=null && ordered) {
                if(page.currentPage!=null && page.currentPage!=number || window.relation(page.videos,filter.oldest)==null)
                    ordered=false
                if(ordered) {
                    val sorted=cache.toSortedMap().values.toList()
                    if(sorted.zipWithNext().any { (a,b) ->
                        val end=a.videos.lastOrNull()?.archiveDate.orEmpty()
                        val first=b.videos.firstOrNull()?.archiveDate.orEmpty()
                        end.isBlank() || first.isBlank() || if(filter.oldest) end>first else end<first
                    }) ordered=false
                }
            }
            return page
        }
        val first=fetch(start)
        if(window!=null && start==1 && ordered && first.lastPage!=null && window.relation(first.videos,filter.oldest)==PageRelation.BEFORE) {
            val candidate=ArchivePageSeek.firstCandidate(first.lastPage) { n ->
                val data=fetch(n)
                if(ordered) window.relation(data.videos,filter.oldest) else null
            }
            if(candidate!=null && ordered) next=candidate
        }
        // A date filter without a trustworthy sort scans further automatically instead
        // of declaring no matches after the first eight pages. Keep the work bounded.
        val limit=when {
            !filter.filtered -> 1
            filter.year!=0 || filter.month!=0 -> 60
            else -> 8
        }
        var processed=0
        while(processed<limit) {
            val last=first.lastPage
            if(last!=null && next>last) { more=false; break }
            val page=fetch(next)
            if(window!=null && ordered && window.relation(page.videos,filter.oldest)==PageRelation.AFTER) {
                more=false
                break
            }
            val fresh=page.videos.filter { seen.add(it.id) }
            fresh.filter { filter.accepts(it,position(it.id)) }.forEach { matches[it.id]=it }
            processed++; next++
            more=page.hasNext && fresh.isNotEmpty()
            if(!more || matches.size>=20) break
        }
        return ArchiveBatch(matches.values.toList(),next,more,scanned,undated)
    }
    fun dialog(activity:Activity,current:ArchiveFilter,onApply:(ArchiveFilter)->Unit) {
        val layout=LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL; setPadding(24,12,24,12) }
        fun choice(title:String,items:List<String>,selected:Int):Spinner {
            layout.addView(TextView(activity).apply { text=title; textSize=15f; setPadding(0,8,0,4) })
            return Spinner(activity).apply {
                adapter=ArrayAdapter(activity,android.R.layout.simple_spinner_dropdown_item,items)
                setSelection(selected.coerceIn(0,items.lastIndex))
                layout.addView(this,LinearLayout.LayoutParams(-1,Ui.dp(activity,48)))
            }
        }
        val years=listOf(0)+(LocalDate.now().year downTo 2010).toList()
        val year=choice("Archivjahr",years.map { if(it==0) "Alle Jahre" else it.toString() },years.indexOf(current.year))
        val month=choice("Monat",listOf("Alle Monate","Januar","Februar","März","April","Mai","Juni","Juli","August","September","Oktober","November","Dezember"),current.month)
        val sort=choice("Sortierung",listOf("Neueste zuerst","Älteste zuerst"),if(current.oldest) 1 else 0)
        val duration=choice("Videolänge",listOf("Alle Längen","Unter 2 Stunden","2 bis unter 6 Stunden","Ab 6 Stunden"),current.duration)
        val viewing=choice("Wiedergabefortschritt",listOf("Alle Videos","Kein gespeicherter Fortschritt","Angefangen"),current.viewing)
        layout.addView(TextView(activity).apply {
            text="Archivdatum laut Anbieter; nicht zwingend das ursprüngliche Streamdatum. Bei Jahresfiltern wird der Zeitraum gezielt im Onlinearchiv gesucht. Im lokalen Index werden nur bereits gespeicherte Metadaten durchsucht."
            textSize=12f; setPadding(0,12,0,0)
        })
        val scroll=ScrollView(activity).apply { addView(layout) }
        AlertDialog.Builder(activity).setTitle("Gronkh.tv • Archivfilter").setView(scroll)
            .setPositiveButton("Anwenden") { _,_ -> onApply(ArchiveFilter(years[year.selectedItemPosition],month.selectedItemPosition,sort.selectedItemPosition==1,duration.selectedItemPosition,viewing.selectedItemPosition)) }
            .setNeutralButton("Zurücksetzen") { _,_ -> onApply(ArchiveFilter()) }
            .setNegativeButton("Abbrechen",null).show()
    }
}
