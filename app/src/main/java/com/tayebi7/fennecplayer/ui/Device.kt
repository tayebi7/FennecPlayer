package com.tayebi7.fennecplayer.ui

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration

/** هل الجهاز تلفزيون / Google TV / تيفي بوكس؟ بعض الأجهزة لا تُبلغ عن نمط التلفزيون، فنفحص عدة مؤشرات. */
fun isTvDevice(c: Context): Boolean {
    val ui = (c.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)?.currentModeType
    if (ui == Configuration.UI_MODE_TYPE_TELEVISION) return true
    val pm = c.packageManager
    return pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
        pm.hasSystemFeature("android.software.leanback_only") ||
        !pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
}
