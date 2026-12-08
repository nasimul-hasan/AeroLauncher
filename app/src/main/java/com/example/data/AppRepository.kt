package com.example.data

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.example.R
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Queries installed user apps, asynchronously pre-warms density-matched icon bitmaps
 * for silky 60/120fps scrolling without main-thread jank, and handles smooth app launches.
 */
class AppRepository(private val context: Context) {

    private val iconCache = ConcurrentHashMap<String, ImageBitmap>()

    private val optimalIconPx: Int by lazy {
        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        (56f * density).toInt().coerceIn(96, 168)
    }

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
     * Fast, zero-allocation cache hit lookup. Falls back to loading only if not yet cached.
     */
    fun getCachedIcon(packageName: String): ImageBitmap? = iconCache[packageName]

    fun getAppIcon(packageName: String): ImageBitmap? {
        iconCache[packageName]?.let { return it }
        return loadAndCacheIcon(packageName)
    }

    fun loadAndCacheIcon(packageName: String): ImageBitmap? {
        iconCache[packageName]?.let { return it }
        return runCatching {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            val px = optimalIconPx
            val bitmap = drawable.toBitmap(
                width = px,
                height = px,
                config = Bitmap.Config.ARGB_8888
            ).asImageBitmap()
            iconCache[packageName] = bitmap
            bitmap
        }.getOrNull()
    }

    suspend fun preloadIcons(packageNames: Collection<String>) = withContext(Dispatchers.Default) {
        val pm = context.packageManager
        val px = optimalIconPx
        for (pkg in packageNames) {
            if (iconCache.containsKey(pkg)) continue
            runCatching {
                val drawable = pm.getApplicationIcon(pkg)
                val bitmap = drawable.toBitmap(
                    width = px,
                    height = px,
                    config = Bitmap.Config.ARGB_8888
                ).asImageBitmap()
                iconCache[pkg] = bitmap
            }
        }
    }

    fun clearIconCache() {
        iconCache.clear()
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

    fun launchApp(packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
        if (intent == null) {
            Toast.makeText(context, "Unable to launch app", Toast.LENGTH_SHORT).show()
            return false
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return runCatching {
            // When Remove Animations is active, pass an explicit zero-stall transition bundle so
            // ColorOS/Realme UI WindowManager never hangs awaiting a remote animation callback.
            val options = if (areSystemAnimationsDisabled()) {
                ActivityOptions.makeCustomAnimation(context, 0, 0).toBundle()
            } else {
                ActivityOptions.makeCustomAnimation(
                    context,
                    R.anim.aero_app_enter,
                    R.anim.aero_home_exit
                ).toBundle()
            }
            context.startActivity(intent, options)
            true
        }.getOrElse {
            runCatching {
                context.startActivity(intent)
                true
            }.getOrElse {
                Toast.makeText(context, "Could not open app", Toast.LENGTH_SHORT).show()
                false
            }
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
}
