package com.tayebi7.fennecplayer

import android.app.Application
import java.io.File

/** يحفظ آخر خطأ يغلق التطبيق في ملف ليُعرض في التشغيل التالي (مفيد جداً على التلفزيون بدون سجلات). */
class FennecApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { File(filesDir, "crash.txt").writeText(android.util.Log.getStackTraceString(e).take(4000)) }
            previous?.uncaughtException(t, e)
        }
    }
}
