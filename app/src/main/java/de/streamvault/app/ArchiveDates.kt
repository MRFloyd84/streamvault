package de.streamvault.app

import java.time.LocalDate

/** The API reports archivization/creation dates, not necessarily original broadcast dates. */
object ArchiveDates {
    fun normalize(vararg candidates:String):String {
        for(raw in candidates) {
            val text=raw.trim()
            if(text.length<10) continue
            val date=runCatching { LocalDate.parse(text.take(10)) }.getOrNull() ?: continue
            if(date.year in 1900..2100) return date.toString()
        }
        return ""
    }
}

enum class PageRelation { BEFORE, INTERSECTS, AFTER }
data class ArchiveDateWindow(val from:LocalDate,val until:LocalDate) {
    companion object {
        fun from(filter:ArchiveFilter):ArchiveDateWindow? {
            if(filter.year==0) return null // a month across all years is not one continuous interval
            val start=LocalDate.of(filter.year,filter.month.takeIf { it in 1..12 } ?: 1,1)
            return ArchiveDateWindow(start,if(filter.month==0) start.plusYears(1) else start.plusMonths(1))
        }
    }
    fun relation(videos:List<Video>,oldest:Boolean):PageRelation? {
        if(videos.isEmpty()) return null
        val dates=videos.map { runCatching { LocalDate.parse(it.archiveDate) }.getOrNull() ?: return null }
        // Never skip pages if the backend did not honour the requested ordering.
        if(dates.zipWithNext().any { (a,b) -> if(oldest) a>b else a<b }) return null
        val min=dates.minOrNull() ?: return null
        val max=dates.maxOrNull() ?: return null
        return when {
            min>=until -> if(oldest) PageRelation.AFTER else PageRelation.BEFORE
            max<from -> if(oldest) PageRelation.BEFORE else PageRelation.AFTER
            else -> PageRelation.INTERSECTS
        }
    }
}

/** Find the first possibly matching page; null means fall back to a normal scan. */
object ArchivePageSeek {
    fun firstCandidate(lastPage:Int,relation:(Int)->PageRelation?):Int? {
        if(lastPage !in 1..10000) return null
        var low=1
        var high=lastPage+1
        while(low<high) {
            val mid=low+(high-low)/2
            val r=relation(mid) ?: return null
            if(r==PageRelation.BEFORE) low=mid+1 else high=mid
        }
        return low
    }
}
