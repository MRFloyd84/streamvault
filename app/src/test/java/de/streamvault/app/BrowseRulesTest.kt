package de.streamvault.app

import org.junit.Assert.*
import org.junit.Test

class BrowseRulesTest {
    @Test fun recentSearchesMoveToFrontIgnoreCaseAndTrim() {
        assertEquals(listOf("Minecraft","Gothic","Subnautica"),
            BrowseRules.rememberSearch(listOf("Gothic","minecraft","Subnautica"," MINECRAFT ","")," Minecraft "))
    }
    @Test fun recentSearchesStayBoundedAndBlankIsNotAdded() {
        val history=(1..20).map { "Spiel $it" }
        val updated=BrowseRules.rememberSearch(history,"Neues Spiel")
        assertEquals(BrowseRules.RECENT_LIMIT,updated.size)
        assertEquals("Neues Spiel",updated.first())
        assertEquals(updated,BrowseRules.rememberSearch(updated,"   "))
        assertEquals(200,BrowseRules.rememberSearch(emptyList(),"x".repeat(300)).first().length)
    }
    @Test fun startTabRespectsExplicitChoiceAndValidLastTab() {
        assertEquals(0,BrowseRules.startTab(0,3))
        assertEquals(1,BrowseRules.startTab(1,3))
        assertEquals(2,BrowseRules.startTab(2,2))
        assertEquals(0,BrowseRules.startTab(9,3))
        assertEquals(0,BrowseRules.startTab(2,-1))
        assertEquals(4,BrowseRules.startTab(2,50))
        assertEquals(4,BrowseRules.startTab(3,0))
        assertEquals(4,BrowseRules.startTab(2,4))
    }
    @Test fun resumedRewatchTakesPrecedenceOverCompletedStatus() {
        assertEquals("",BrowseRules.viewingLabel(0L,false))
        assertEquals("✓ Gesehen",BrowseRules.viewingLabel(0L,true))
        assertEquals("Angefangen",BrowseRules.viewingLabel(1000L,true))
        assertEquals("Weiter • 2 min",BrowseRules.viewingLabel(125000L,true))
        assertEquals("Weiter • 2 min",BrowseRules.viewingLabel(125000L,false))
    }
}
