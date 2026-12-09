package com.example.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.provider.Settings
import android.util.LruCache
import android.widget.Toast
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.example.util.MyBugLog
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/**
 * Queries installed user apps, manages a zero-main-thread-decode density-optimized LRU icon cache,
 * and handles smooth app launches with sourceBounds support.
 */
class AppRepository(private val context: Context) {

    // 180-slot LRU cache keeps all desktop + folder icons warm (~4-6 MB at 96x96 ARGB_8888)
    // so page swipes and Home returns NEVER thrash the cache or trigger main-thread re-decodes.
    private val iconCache = LruCache<String, ImageBitmap>(MAX_CACHED_ICONS)
    private val inFlightLoads = ConcurrentHashMap.newKeySet<String>()

    // 96px max (~36 KB per icon): crisp on 54dp tiles while cutting bitmap + GPU RAM by ~56% vs 144px.
    private val optimalIconPx: Int by lazy {
        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        (44f * density).toInt().coerceIn(72, 96)
    }

    fun cachedIconCount(): Int = iconCache.size()

    fun loadInstalledApps(): List<AppEntry> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val selfPackage = context.packageName
        val resolved = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)

        return resolved
            .asSequence()
            .filter { it.activityInfo != null && it.activityInfo.packageName != selfPackage }
            .distinctBy { it.activityInfo.packageName }
            .map { info ->
                val pkg = info.activityInfo.packageName
                val comp = "${pkg}/${info.activityInfo.name}"
                val label = info.loadLabel(pm).toString().trim().ifBlank { pkg }
                AppEntry(
                    packageName = pkg,
                    componentName = comp,
                    label = label
                )
            }
            .sortedBy { it.label.lowercase() }
            .toList()
    }

    fun pickDefaultDockApps(installedApps: List<AppEntry>): List<String> {
        val preferredKeywords = listOf("dialer", "phone", "messaging", "mms", "browser", "chrome", "firefox", "camera", "settings")
        val picked = mutableListOf<String>()
        for (keyword in preferredKeywords) {
            if (picked.size >= MAX_DOCK_APPS) break
            val match = installedApps.firstOrNull { app ->
                app.packageName !in picked &&
                    (app.packageName.lowercase().contains(keyword) ||
                        app.label.lowercase().contains(keyword))
            }
            if (match != null) {
                picked.add(match.packageName)
            }
        }
        if (picked.size < MAX_DOCK_APPS) {
            for (app in installedApps) {
                if (picked.size >= MAX_DOCK_APPS) break
                if (app.packageName !in picked) {
                    picked.add(app.packageName)
                }
            }
        }
        return picked
    }

    /**
     * Strict O(1) memory-only lookup. NEVER calls PackageManager on the main thread.
     */
    fun getCachedIcon(packageName: String): ImageBitmap? = iconCache.get(packageName)

    /**
     * Alias to strict O(1) memory-only lookup so Compose draw/composition passes can never hitch.
     */
    fun getAppIcon(packageName: String): ImageBitmap? = iconCache.get(packageName)

    /**
     * Decodes a single icon off the main thread with deduplication so concurrent requests
     * for the same package never waste CPU or PackageManager binder IPC.
     */
    suspend fun loadIconOffThread(packageName: String): Boolean = withContext(Dispatchers.Default) {
        if (iconCache.get(packageName) != null) return@withContext false
        if (!inFlightLoads.add(packageName)) return@withContext false
        try {
            decodeAndCacheIcon(packageName)
        } finally {
            inFlightLoads.remove(packageName)
        }
    }

    /**
     * Pre-warms missing icons on Dispatchers.Default, yielding periodically so background
     * decoding never competes with UI/render threads during swipes or Home return.
     */
    suspend fun preloadIcons(packageNames: Collection<String>): Int = withContext(Dispatchers.Default) {
        var loaded = 0
        var processed = 0
        for (pkg in packageNames) {
            if (iconCache.get(pkg) != null) continue
            if (!inFlightLoads.add(pkg)) continue
            try {
                if (decodeAndCacheIcon(pkg)) {
                    loaded++
                }
            } finally {
                inFlightLoads.remove(pkg)
            }
            processed++
            if (processed % 6 == 0) {
                yield()
            }
        }
        loaded
    }

    private fun decodeAndCacheIcon(packageName: String): Boolean {
        if (iconCache.get(packageName) != null) return false
        return runCatching {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            val px = optimalIconPx
            val bitmap = drawable.toBitmap(
                width = px,
                height = px,
                config = Bitmap.Config.ARGB_8888
            ).asImageBitmap()
            iconCache.put(packageName, bitmap)
            true
        }.getOrDefault(false)
    }

    /**
     * Trims off-screen icons ONLY under severe/critical memory pressure while keeping
     * Page 0 + Dock icons warm so returning Home never blocks or flashes placeholders.
     */
    fun trimIconCache(keepPackages: Set<String>) {
        val before = iconCache.size()
        if (before <= keepPackages.size) return
        val snapshot = iconCache.snapshot()
        var evicted = 0
        for (pkg in snapshot.keys) {
            if (pkg !in keepPackages) {
                iconCache.remove(pkg)
                evicted++
            }
        }
        MyBugLog.d("MEM") { "trimIconCache evicted=$evicted remaining=${iconCache.size()} (was $before)" }
    }

    fun invalidateIcon(packageName: String) {
        iconCache.remove(packageName)
    }

    fun clearIconCache() {
        iconCache.evictAll()
    }

    fun areSystemAnimationsDisabled(): Boolean {
        return runCatching {
            val cr = context.contentResolver
            val windowScale = Settings.Global.getFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE, 1f)
            val transitionScale = Settings.Global.getFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f)
            val animatorScale = Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            windowScale == 0f || transitionScale == 0f || animatorScale == 0f
        }.getOrDefault(false)
    }

    fun launchApp(packageName: String, sourceBounds: Rect? = null): Boolean {
        return runCatching {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? android.content.pm.LauncherApps
            val userHandle = android.os.Process.myUserHandle()
            val activities = launcherApps?.getActivityList(packageName, userHandle)
            val mainActivity = activities?.firstOrNull()
            if (launcherApps != null && mainActivity != null) {
                MyBugLog.d("LAUNCH") {
                    "startMainActivity pkg=$packageName cmp=${mainActivity.componentName} bounds=$sourceBounds"
                }
                launcherApps.startMainActivity(mainActivity.componentName, userHandle, sourceBounds, null)
                return true
            }
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (intent == null) {
                MyBugLog.w("LAUNCH") { "No launch intent for pkg=$packageName" }
                Toast.makeText(context, "Unable to launch app", Toast.LENGTH_SHORT).show()
                return false
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            if (sourceBounds != null) {
                intent.sourceBounds = sourceBounds
            }
            MyBugLog.d("LAUNCH") { "startActivity fallback pkg=$packageName bounds=$sourceBounds" }
            context.startActivity(intent)
            true
        }.getOrElse { err ->
            MyBugLog.w("LAUNCH") { "launchApp failed pkg=$packageName err=${err.message}" }
            Toast.makeText(context, "Could not open app", Toast.LENGTH_SHORT).show()
            false
        }
    }

    fun openAppInfo(packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun uninstallApp(packageName: String) {
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    companion object {
        private const val MAX_CACHED_ICONS = 180
    }
}
