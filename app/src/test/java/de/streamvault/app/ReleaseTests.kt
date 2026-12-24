package de.streamvault.app

import org.junit.Assert.*
import org.junit.Test

class ReleaseTests {
    @Test fun recognizesNumberedSeries() {
        assertEquals(SeriesPart("minecraft",12),SeriesRules.parse("Minecraft #12 – Unter Tage"))
        assertEquals(SeriesPart("the game",2),SeriesRules.parse("The Game - Folge 2"))
        assertNull(SeriesRules.parse("2026 Jahresrückblick"))
        assertNull(SeriesRules.parse("Anime #"))
    }
    @Test fun mergesIndependentChanges() {
        assertEquals(mapOf("a" to 3,"b" to 5),SyncMerge.map(mapOf("a" to 1,"b" to 2),mapOf("a" to 3,"b" to 2),mapOf("a" to 1,"b" to 5)))
    }
    @Test fun propagatesDeletionAndSameChange() {
        assertEquals(mapOf("b" to 8),SyncMerge.map(mapOf("a" to 1,"b" to 2),mapOf("b" to 8),mapOf("a" to 1,"b" to 8)))
    }
    @Test fun refusesConflictingProgress() {
        try {
            SyncMerge.map(mapOf("a" to 1),mapOf("a" to 2),mapOf("a" to 3))
            fail("Conflicting write must not win")
        } catch (_:IllegalStateException) {}
    }
    @Test fun refusesDeleteVsChange() {
        try {
            SyncMerge.map(mapOf("a" to 1),emptyMap(),mapOf("a" to 3))
            fail("Delete versus change must conflict")
        } catch (_:IllegalStateException) {}
    }
    @Test fun archiveLikeEscapesWildcards() {
        assertEquals("a\\%b\\_c\\\\d",ArchiveIndex.escapeLike("a%b_c\\d"))
    }
}
