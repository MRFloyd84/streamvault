package de.streamvault.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import org.json.JSONArray
import java.time.LocalDate

/** Local UI preferences are independent of playback, sync and Twitch authentication. */
object BrowseRules {
    const val RECENT_LIMIT=8
    fun rememberSearch(previous:List<String>,raw:String):List<String> {
        val term=raw.trim().take(200)
        val clean=previous.map { it.trim().take(200) }.filter { it.isNotBlank() }.distinctBy { it.lowercase(java.util.Locale.ROOT) }
        return (if(term.isBlank()) clean else listOf(term)+clean.filterNot { it.equals(term,ignoreCase=true) }).take(RECENT_LIMIT)
    }
    fun startTab(mode:Int,last:Int):Int = when(mode) {
        1 -> 1
        2 -> last.coerceIn(0,4)
        3 -> 4
        else -> 0
    }
    fun viewingLabel(position:Long,completed:Boolean):String = when {
        position>=60000L -> "Weiter • "+(position/60000L)+" min"
        position>0L -> "Angefangen"
        completed -> "✓ Gesehen"
        else -> ""
    }
}

class BrowsePreferences(context:Context) {
    private val prefs=context.getSharedPreferences("browse_ui",Context.MODE_PRIVATE)
    fun searches():List<String> = runCatching {
        val a=JSONArray(prefs.getString("recent_searches","[]") ?: "[]")
        BrowseRules.rememberSearch((0 until a.length()).map { a.optString(it) },"")
    }.getOrDefault(emptyList())
    fun remember(term:String) {
        if(term.isBlank()) return
        prefs.edit().putString("recent_searches",JSONArray(BrowseRules.rememberSearch(searches(),term)).toString()).apply()
    }
    fun showSearches(activity:Activity,select:(String)->Unit) {
        val items=searches()
        val rows=items+listOf("Alle Streams")+(if(items.isNotEmpty()) listOf("Suchverlauf löschen") else emptyList())
        AlertDialog.Builder(activity).setTitle("Letzte Suchanfragen").setItems(rows.toTypedArray()) { _,i ->
            when {
                i<items.size -> select(items[i])
                i==items.size -> select("")
                else -> AlertDialog.Builder(activity).setTitle("Suchverlauf löschen?")
                    .setMessage("Nur die gespeicherten Suchbegriffe werden entfernt.")
                    .setPositiveButton("Löschen") { _,_ -> prefs.edit().remove("recent_searches").apply() }
                    .setNegativeButton("Abbrechen",null).show()
            }
        }.setNegativeButton("Schließen",null).show()
    }
    fun tvStartTab()=BrowseRules.startTab(prefs.getInt("tv_start_mode",3),prefs.getInt("tv_last_tab",4))
    fun rememberTvTab(tab:Int) { prefs.edit().putInt("tv_last_tab",tab.coerceIn(0,4)).apply() }
    fun showTvStart(activity:Activity) {
        val choices=arrayOf("Gronkh.tv-Archiv","Weiterschauen","Zuletzt geöffneter Bereich","Startseite (Standard)")
        AlertDialog.Builder(activity).setTitle("StreamVault beim Start")
            .setSingleChoiceItems(choices,prefs.getInt("tv_start_mode",3).coerceIn(0,3)) { d,i ->
                prefs.edit().putInt("tv_start_mode",i).apply()
                d.dismiss()
                android.widget.Toast.makeText(activity,"Startbereich für den nächsten App-Start gespeichert.",android.widget.Toast.LENGTH_SHORT).show()
            }.setNegativeButton("Schließen",null).show()
    }
    companion object {
        fun saveFilter(state:Bundle,filter:ArchiveFilter) {
            state.putInt("filter_year",filter.year); state.putInt("filter_month",filter.month)
            state.putBoolean("filter_oldest",filter.oldest); state.putInt("filter_duration",filter.duration)
            state.putInt("filter_viewing",filter.viewing)
        }
        fun restoreFilter(state:Bundle?):ArchiveFilter {
            if(state==null) return ArchiveFilter()
            val year=state.getInt("filter_year").takeIf { it==0 || it in 2010..LocalDate.now().year } ?: 0
            return ArchiveFilter(year,state.getInt("filter_month").coerceIn(0,12),state.getBoolean("filter_oldest"),
                state.getInt("filter_duration").coerceIn(0,3),state.getInt("filter_viewing").coerceIn(0,2))
        }
    }
}
