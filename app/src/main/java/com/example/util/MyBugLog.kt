package com.example.util

import android.util.Log
import com.example.BuildConfig

/**
 * MY_BUG_MARKER: Dedicated debug-only logger for diagnosing real-device issues in logcat.
 * Filter logcat with: adb logcat -s MY_BUG
 * To strip all debug markers later, delete this file and remove calls to MyBugLog.*.
 */
object MyBugLog {
    const val TAG = "MY_BUG"

    inline fun d(area: String, msg: () -> String) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "[$area] ${msg()}")
        }
    }

    inline fun w(area: String, msg: () -> String) {
        if (BuildConfig.DEBUG) {
            Log.w(TAG, "[$area] ${msg()}")
        }
    }
}
