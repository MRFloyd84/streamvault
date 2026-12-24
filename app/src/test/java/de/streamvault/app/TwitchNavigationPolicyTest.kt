package de.streamvault.app

import org.junit.Assert.*
import org.junit.Test

class TwitchNavigationPolicyTest {
    @Test fun permitsOfficialHttpsOnly() {
        for(url in listOf("https://twitch.tv", "https://www.twitch.tv/login",
            "https://id.twitch.tv:443/", "https://player.twitch.tv/?channel=gronkh",
            "https://TWITCH.TV/login")) assertTrue(url,TwitchNavigationPolicy.official(url))
        for(url in listOf("http://www.twitch.tv/login", "https://twitch.tv.evil.example/",
            "https://eviltwitch.tv/", "https://evil.example/twitch.tv", "https://user@twitch.tv/",
            "https://twitch.tv@evil.example/", "https://twitch.tv:444/", "javascript:alert(1)",
            "file:///tmp/login.html", "https://", "about:blank", "https://twitch.tv./"))
            assertFalse(url,TwitchNavigationPolicy.official(url))
    }
    @Test fun permitsBlankPopupBeforeOfficialNavigation() {
        assertTrue(TwitchNavigationPolicy.loginWindow("about:blank"))
        assertTrue(TwitchNavigationPolicy.loginWindow("https://www.twitch.tv/login"))
        assertFalse(TwitchNavigationPolicy.loginWindow("https://example.com/"))
        assertFalse(TwitchNavigationPolicy.loginWindow("about:blank#other"))
    }
}
