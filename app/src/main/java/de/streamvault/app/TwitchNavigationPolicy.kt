package de.streamvault.app

import java.net.URI
import java.util.Locale

/** Permit only Twitch-controlled HTTPS top-level destinations in the optional login window. */
object TwitchNavigationPolicy {
    fun official(url:String):Boolean {
        val uri=runCatching { URI(url) }.getOrNull() ?: return false
        if(!"https".equals(uri.scheme,true) || uri.rawUserInfo!=null || uri.port !in listOf(-1,443)) return false
        val host=uri.host?.lowercase(Locale.ROOT) ?: return false
        return host=="twitch.tv" || host.endsWith(".twitch.tv")
    }
    fun loginWindow(url:String):Boolean = url=="about:blank" || official(url)
}
