package de.streamvault.app

/** Small pure rules shared with the TV Activity's remote-key routing. */
object YoutubeTvFocusRules {
    enum class FullscreenAction { NONE, EXIT, TOGGLE }
    fun appFullscreenAction(key:Int)=when(key) {
        android.view.KeyEvent.KEYCODE_BACK,android.view.KeyEvent.KEYCODE_MENU,
        android.view.KeyEvent.KEYCODE_DPAD_UP,android.view.KeyEvent.KEYCODE_DPAD_DOWN -> FullscreenAction.EXIT
        android.view.KeyEvent.KEYCODE_DPAD_CENTER,android.view.KeyEvent.KEYCODE_ENTER,
        android.view.KeyEvent.KEYCODE_NUMPAD_ENTER -> FullscreenAction.TOGGLE
        else -> FullscreenAction.NONE
    }
    fun nativeMode(tv:Boolean,original:Boolean,fullscreen:Boolean)=tv && !original && !fullscreen
    fun recoverPlay(tv:Boolean,original:Boolean,fullscreen:Boolean,focusMissing:Boolean,iframeFocused:Boolean)=
        nativeMode(tv,original,fullscreen) && (focusMissing || iframeFocused)
    fun returnToNative(tv:Boolean,original:Boolean,fullscreen:Boolean)=tv && (original || fullscreen)
}

