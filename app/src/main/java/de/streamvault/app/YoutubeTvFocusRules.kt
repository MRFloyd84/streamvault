package de.streamvault.app

/** Small pure rules shared with the TV Activity's remote-key routing. */
object YoutubeTvFocusRules {
    fun nativeMode(tv:Boolean,original:Boolean,fullscreen:Boolean)=tv && !original && !fullscreen
    fun recoverPlay(tv:Boolean,original:Boolean,fullscreen:Boolean,focusMissing:Boolean,iframeFocused:Boolean)=
        nativeMode(tv,original,fullscreen) && (focusMissing || iframeFocused)
    fun returnToNative(tv:Boolean,original:Boolean,fullscreen:Boolean)=tv && (original || fullscreen)
}
