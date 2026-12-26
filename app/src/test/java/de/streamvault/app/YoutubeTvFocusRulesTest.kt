package de.streamvault.app

import org.junit.Assert.*
import android.view.KeyEvent
import de.streamvault.app.YoutubeTvFocusRules.FullscreenAction
import org.junit.Test

class YoutubeTvFocusRulesTest {
    @Test fun appFullscreenRemoteCanAlwaysLeaveOrPause() {
        for(key in listOf(KeyEvent.KEYCODE_BACK,KeyEvent.KEYCODE_MENU,KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN))
            assertEquals(FullscreenAction.EXIT,YoutubeTvFocusRules.appFullscreenAction(key))
        for(key in listOf(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_NUMPAD_ENTER))
            assertEquals(FullscreenAction.TOGGLE,YoutubeTvFocusRules.appFullscreenAction(key))
        assertEquals(FullscreenAction.NONE,YoutubeTvFocusRules.appFullscreenAction(KeyEvent.KEYCODE_VOLUME_UP))
    }
    @Test fun nativeModeRecoversFocusTrappedInIframeOrMissing() {
        assertTrue(YoutubeTvFocusRules.recoverPlay(true,false,false,false,true))
        assertTrue(YoutubeTvFocusRules.recoverPlay(true,false,false,true,false))
        assertFalse(YoutubeTvFocusRules.recoverPlay(true,false,false,false,false))
    }
    @Test fun doesNotInterceptOriginalPlayerFullScreenOrPhone() {
        assertFalse(YoutubeTvFocusRules.recoverPlay(true,true,false,false,true))
        assertFalse(YoutubeTvFocusRules.recoverPlay(true,false,true,false,true))
        assertFalse(YoutubeTvFocusRules.recoverPlay(false,false,false,true,true))
    }
    @Test fun backReturnsToNativeControlsWhenOriginalPlayerIsActive() {
        assertTrue(YoutubeTvFocusRules.returnToNative(true,true,false))
        assertTrue(YoutubeTvFocusRules.returnToNative(true,false,true))
        assertFalse(YoutubeTvFocusRules.returnToNative(true,false,false))
        assertFalse(YoutubeTvFocusRules.returnToNative(false,true,true))
    }
}

