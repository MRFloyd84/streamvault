package de.streamvault.app

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.content.pm.PackageManager

object Device {
    fun isTv(context:Context):Boolean {
        val manager=context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        return manager?.currentModeType==Configuration.UI_MODE_TYPE_TELEVISION || context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }
}
