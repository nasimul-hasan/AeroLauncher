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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Queries installed user apps, manages a bounded density-optimized LRU icon cache
 * (minimizing CPU + GPU texture RAM footprint), and handles smooth app launches.
 */
class AppRepository(private val context: Context) {

    // Bounded LRU cache caps total resident icon bitmaps + GPU texture uploads (~3-4 MB max)
    // instead of keeping 120+ full-resolution icons resident forever.
    private val iconCache = LruCache<String, ImageBitmap>(MAX_CACHED_ICONS)

    // Capped at 104px (down from 144px): ~45% less bitmap + GPU texture RAM while staying crisp on 54dp slots.
    private val optimalIconPx: Int by lazy {
        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        (48f * density).toInt().coerceIn(72, 104)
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

    fun getCachedIcon(packageName: String): ImageBitmap? = iconCache.get(packageName)

    fun getAppIcon(packageName: String): ImageBitmap? {
        iconCache.get(packageName)?.let { return it }
        return loadAndCacheIcon(packageName)
    }

    fun loadAndCacheIcon(packageName: String): ImageBitmap? {
        iconCache.get(packageName)?.let { return it }
        return runCatching {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            val px = optimalIconPx
            val bitmap = drawable.toBitmap(
                width = px,
                height = px,
                config = Bitmap.Config.ARGB_8888
            ).asImageBitmap()
            iconCache.put(packageName, bitmap)
            bitmap
        }.getOrNull()
    }

    suspend fun preloadIcons(packageNames: Collection<String>): Int = withContext(Dispatchers.Default) {
        val pm = context.packageManager
        val px = optimalIconPx
        var loaded = 0
        for (pkg in packageNames) {
            if (iconCache.get(pkg) != null) continue
            runCatching {
                val drawable = pm.getApplicationIcon(pkg)
                val bitmap = drawable.toBitmap(
                    width = px,
                    height = px,
                    config = Bitmap.Config.ARGB_8888
                ).asImageBitmap()
                iconCache.put(pkg, bitmap)
                loaded++
            }
        }
        loaded
    }

    /**
     * Trims off-screen icons under memory pressure while keeping Page 0 + Dock icons warm
     * so returning to Home never re-decodes visible icons on the main thread.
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
        private const val MAX_CACHED_ICONS = 72
    }
}
