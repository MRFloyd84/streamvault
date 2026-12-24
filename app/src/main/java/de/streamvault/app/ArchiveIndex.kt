package de.streamvault.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Locale

/** Only public metadata, never media bytes. One DB shared by both activities. */
class ArchiveIndex private constructor(context:Context):SQLiteOpenHelper(context,"archive-index.db",null,1) {
    companion object {
        @Volatile private var instance:ArchiveIndex?=null
        fun get(context:Context):ArchiveIndex=instance ?: synchronized(this) {
            instance ?: ArchiveIndex(context.applicationContext).also { instance=it }
        }
        fun escapeLike(text:String)=text.replace("\\","\\\\").replace("%","\\%").replace("_","\\_")
    }
    override fun onCreate(db:SQLiteDatabase) {
        db.execSQL("CREATE TABLE videos (id TEXT PRIMARY KEY NOT NULL,title TEXT NOT NULL,thumbnail TEXT NOT NULL,playlist TEXT NOT NULL,seconds INTEGER NOT NULL,game TEXT NOT NULL,archive_date TEXT NOT NULL)")
        db.execSQL("CREATE INDEX videos_date ON videos(archive_date)")
        db.execSQL("CREATE INDEX videos_game ON videos(game COLLATE NOCASE)")
    }
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int) {}
    fun put(videos:List<Video>) {
        if(videos.isEmpty()) return
        val db=writableDatabase
        db.beginTransaction()
        try {
            videos.forEach { v ->
                if(v.id.isBlank() || !v.playlist.startsWith("https://")) return@forEach
                val cv=ContentValues().apply {
                    put("id",v.id); put("title",v.title); put("thumbnail",v.thumbnail); put("playlist",v.playlist)
                    put("seconds",v.seconds); put("game",v.game)
                    val date=v.archiveDate.ifBlank {
                        db.rawQuery("SELECT archive_date FROM videos WHERE id=?",arrayOf(v.id)).use { c -> if(c.moveToFirst()) c.getString(0) else "" }
                    }
                    put("archive_date",date)
                }
                db.insertWithOnConflict("videos",null,cv,SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun count():Int=readableDatabase.rawQuery("SELECT COUNT(*) FROM videos",null).use { it.moveToFirst(); it.getInt(0) }
    fun search(query:String="",filter:ArchiveFilter=ArchiveFilter(),position:(String)->Long={0L},game:String?=null,limit:Int=500,offset:Int=0):List<Video> {
        val clauses=mutableListOf<String>(); val args=mutableListOf<String>()
        if(query.isNotBlank()) {
            val term="%"+escapeLike(query.trim())+"%"
            clauses.add("(title LIKE ? ESCAPE '\\' OR game LIKE ? ESCAPE '\\')"); args.add(term); args.add(term)
        }
        if(game!=null) { clauses.add("game = ? COLLATE NOCASE"); args.add(game) }
        if(filter.year!=0) { clauses.add("substr(archive_date,1,4)=?"); args.add(filter.year.toString()) }
        if(filter.month!=0) { clauses.add("substr(archive_date,6,2)=?"); args.add(filter.month.toString().padStart(2,'0')) }
        val selection=clauses.takeIf { it.isNotEmpty() }?.joinToString(" AND ")
        val sort=if(filter.oldest) "CASE WHEN archive_date='' THEN 1 ELSE 0 END,archive_date ASC,id ASC" else "archive_date DESC,id DESC"
        val result=ArrayList<Video>()
        var skipped=0
        readableDatabase.query("videos",null,selection,args.toTypedArray(),null,null,sort).use { c ->
            while(c.moveToNext() && result.size<limit) {
                val v=Video(c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getLong(4),c.getString(5),c.getString(6))
                if(filter.accepts(v,position(v.id))) {
                    if(skipped<offset) skipped++ else result.add(v)
                }
            }
        }
        return result
    }
    fun games():List<String> = readableDatabase.rawQuery("SELECT DISTINCT game FROM videos WHERE game<>'' ORDER BY game COLLATE NOCASE",null).use { c ->
        buildList { while(c.moveToNext()) add(c.getString(0)) }
    }
    fun nextEpisode(video:Video,position:(String)->Long):Video? {
        val part=SeriesRules.parse(video.title) ?: return null
        if(video.game.isBlank()) return null
        return search(game=video.game,limit=5000).asSequence()
            .filter { it.id!=video.id && position(it.id)==0L }
            .filter { SeriesRules.parse(it.title)==SeriesPart(part.name,part.number+1) }
            .toList().singleOrNull() // ambiguity: don't guess
    }
}

data class SeriesPart(val name:String,val number:Int)
object SeriesRules {
    private val marker=Regex("""(?i)(?:\s*[-–|:]\s*|\s+)(?:#\s*|(?:folge|episode|teil|part|ep\.?)\s*#?\s*)(\d{1,5})(?=\b|\s|$)""")
    fun parse(title:String):SeriesPart? {
        val match=marker.find(title) ?: return null
        val name=title.substring(0,match.range.first).trim().lowercase(Locale.ROOT)
        val number=match.groupValues[1].toIntOrNull() ?: return null
        return if(name.isNotEmpty()) SeriesPart(name,number) else null
    }
}
