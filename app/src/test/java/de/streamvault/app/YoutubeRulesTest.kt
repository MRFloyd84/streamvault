package de.streamvault.app

import org.junit.Assert.*
import org.junit.Test

class YoutubeRulesTest {
    private fun entry(id:String,channel:String,title:String,published:String="2026-12-24T10:00:00Z") =
        """<entry><yt:videoId>$id</yt:videoId><yt:channelId>$channel</yt:channelId><title>$title</title><published>$published</published><media:group><media:thumbnail url="https://i.ytimg.com/vi/$id/hqdefault.jpg"/></media:group></entry>"""
    private fun feed(items:String)=("""<feed xmlns="http://www.w3.org/2005/Atom" xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns:media="http://search.yahoo.com/mrss/">"""+items+"</feed>").toByteArray()
    @Test fun validatesKeyFormatBeforeAnyNetworkCall() {
        assertTrue(YoutubeApi.validKeyFormat("TEST_only_not_a_google_key_1234567890"))
        assertFalse(YoutubeApi.validKeyFormat(""))
        assertFalse(YoutubeApi.validKeyFormat("too-short"))
        assertFalse(YoutubeApi.validKeyFormat("invalid&key=secret123456789012345"))
    }
    @Test fun strictlyFiltersToMainChannel() {
        val videos=YtRules.parseFeed(feed(entry("AbcdEF_1234",YtRules.CHANNEL,"Spiel &amp; Folgen")+
            entry("Zyxwvut9876","UCother","Anderer Kanal")+
            entry("bad",YtRules.CHANNEL,"Ungültige ID")+
            entry("AbcdEF_1234",YtRules.CHANNEL,"Duplikat")))
        assertEquals(1,videos.size)
        assertEquals("AbcdEF_1234",videos.first().id)
        assertEquals("Spiel & Folgen",videos.first().title)
        assertEquals("2026-12-24",videos.first().published)
    }
    @Test fun filtersByYearAndTitle() {
        val video=YtVideo("AbcdEF_1234","Minecraft Folge 12","","2015-03-10")
        assertTrue(YtRules.matches(video,"minecraft",2015))
        assertFalse(YtRules.matches(video,"minecraft",2018))
        assertFalse(YtRules.matches(video,"Gothic",2015))
    }
    @Test fun rejectsUnsafeMetadataAndIdentifiers() {
        assertTrue(YtRules.validId("AbcdEF_1234"))
        assertFalse(YtRules.validId("abcdefghijk?x"))
        assertEquals("",YtRules.safeThumbnail("http://i.ytimg.com/vi/abc.jpg"))
        assertEquals("",YtRules.safeThumbnail("https://i.ytimg.com.evil.example/a.jpg"))
        assertEquals("",YtRules.safeThumbnail("https://evil@i.ytimg.com/a.jpg"))
        assertEquals("https://i.ytimg.com/vi/a/hqdefault.jpg",YtRules.safeThumbnail("https://i.ytimg.com/vi/a/hqdefault.jpg"))
    }
    @Test fun playlistAndEveryVideoMustBelongToMainChannel() {
        val playlist="PLabcdefghijk123456"
        val id="AbcdEF_1234"
        assertTrue(YtRules.ownedPlaylist(playlist,YtRules.CHANNEL))
        assertFalse(YtRules.ownedPlaylist(playlist,"UCother"))
        assertFalse(YtRules.ownedPlaylist("bad?list=x",YtRules.CHANNEL))
        assertTrue(YtRules.ownedPlaylistVideo(id,YtRules.CHANNEL,YtRules.CHANNEL))
        assertFalse(YtRules.ownedPlaylistVideo(id,YtRules.CHANNEL,"UCother"))
        assertFalse(YtRules.ownedPlaylistVideo(id,"UCother",YtRules.CHANNEL))
        assertFalse(YtRules.ownedPlaylistVideo("bad",YtRules.CHANNEL,YtRules.CHANNEL))
    }
    @Test fun rejectsDoctypeBeforeParsing() {
        try {
            YtRules.parseFeed("""<!DOCTYPE feed [<!ENTITY x SYSTEM "file:///etc/passwd">]><feed/>""".toByteArray())
            fail("DTD must be rejected")
        } catch (_:IllegalArgumentException) {}
    }
}

