package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import com.example.util.MyBugLog

/**
 * Lightweight Application class for AeroLauncher.
 * Logs critical memory pressure events cleanly without evicting warm desktop icons
 * on normal app switches (TRIM_MEMORY_UI_HIDDEN).
 */
class AeroLauncherApp : Application() {

    override fun onCreate() {
        super.onCreate()
        MyBugLog.d("APP") { "AeroLauncherApp.onCreate" }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        ) {
            val rt = Runtime.getRuntime()
            val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
            MyBugLog.d("MEM") { "AeroLauncherApp.onTrimMemory critical level=$level heapUsed=${usedMb}MB" }
        }
    }
}
