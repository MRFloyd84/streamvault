package de.streamvault.app

import org.junit.Assert.*
import org.junit.Test

class ArchiveDateTests {
    private fun video(date:String)=Video(date,"metadata","","https://example.test/playlist",0,"",date)
    @Test fun normalizedProviderDate() {
        assertEquals("2026-12-20",ArchiveDates.normalize("2026-12-20T17:31:52.000000Z"))
        assertEquals("2014-12-10",ArchiveDates.normalize("","2014-12-10T17:00:00Z"))
        assertEquals("",ArchiveDates.normalize("null","invalid","2026-02-31"))
    }
    @Test fun correctlyFiltersYearAndMonth() {
        val filter=ArchiveFilter(year=2022,month=7)
        assertTrue(filter.accepts(video("2022-07-14"),0L))
        assertFalse(filter.accepts(video("2022-08-01"),0L))
        assertFalse(filter.accepts(video("2023-07-14"),0L))
        assertFalse(filter.accepts(video(""),0L))
    }
    @Test fun preservesOtherConditions() {
        val filter=ArchiveFilter(year=2022,duration=1,viewing=1)
        val v=video("2022-07-01").copy(seconds=3500)
        assertTrue(filter.accepts(v,0))
        assertFalse(filter.accepts(v,60000))
        assertFalse(filter.accepts(v.copy(seconds=7300),0))
    }
    @Test fun descSeekFindsOldYearBeyondEightPages() {
        // Simulates 40 archive pages; first matching page is 23, outside old scan limit.
        val relation={ n:Int -> when { n<23 -> PageRelation.BEFORE; n<=27 -> PageRelation.INTERSECTS; else -> PageRelation.AFTER } }
        var calls=0
        assertEquals(23,ArchivePageSeek.firstCandidate(40) { n -> calls++; relation(n) })
        assertTrue(calls<=6)
    }
    @Test fun seeksFirstAndDetectsOutOfRange() {
        assertEquals(1,ArchivePageSeek.firstCandidate(40) { PageRelation.INTERSECTS })
        assertEquals(41,ArchivePageSeek.firstCandidate(40) { PageRelation.BEFORE })
        assertNull(ArchivePageSeek.firstCandidate(40) { null })
    }
    @Test fun validatesPageOrderingAndBounds() {
        val w=ArchiveDateWindow.from(ArchiveFilter(year=2022))!!
        assertEquals(PageRelation.BEFORE,w.relation(listOf(video("2026-12-20"),video("2023-01-01")),false))
        assertEquals(PageRelation.INTERSECTS,w.relation(listOf(video("2023-01-02"),video("2022-12-20")),false))
        assertEquals(PageRelation.AFTER,w.relation(listOf(video("2021-12-31"),video("2020-01-01")),false))
        assertEquals(PageRelation.BEFORE,w.relation(listOf(video("2014-12-10"),video("2021-12-31")),true))
        assertEquals(PageRelation.INTERSECTS,w.relation(listOf(video("2021-12-31"),video("2022-01-02")),true))
        assertEquals(PageRelation.AFTER,w.relation(listOf(video("2023-01-01"),video("2026-12-20")),true))
        assertNull(w.relation(listOf(video("2021-01-01"),video("2026-12-20")),false))
        assertNull(w.relation(listOf(video("2022-01-01"),video("")),false))
        assertNull(ArchiveDateWindow.from(ArchiveFilter(month=7)))
    }
}
