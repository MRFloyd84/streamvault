package de.streamvault.app

import org.junit.Assert.*
import org.junit.Test

class YoutubeTvFocusRulesTest {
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
