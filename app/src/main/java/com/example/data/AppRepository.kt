package com.example.data

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import com.example.ui.theme.IconShapeGeometry
import com.example.util.MyBugLog
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

data class IconRenderConfig(
    val iconShape: IconShape = IconShape.REALME_SQUIRCLE,
    val iconPackPackage: String? = null,
    val themedIconsEnabled: Boolean = false
)

/**
 * Queries installed user apps & Android app shortcuts, manages a lock-free
 * ConcurrentHashMap<String, ImageBitmap> icon cache with unified adaptive shape masking,
 * third-party icon pack (`appfilter.xml`) support, and Android 13+ Material You Themed Icons.
 */
class AppRepository(private val context: Context) {

    // 2-Tier Memory-Optimal Icon Cache:
    // - Tier 1 (pinnedIconCache): Lock-free O(1) map for visible Home + Dock icons (never evicted during drawer scroll)
    // - Tier 2 (drawerIconCache): Hard-capped LruCache(96) for drawer/search icons, auto-trimmed on backgrounding
    private val pinnedIconCache = ConcurrentHashMap<String, ImageBitmap>(96)
    private val drawerIconCache = object : LruCache<String, ImageBitmap>(MAX_DRAWER_ICON_CACHE) {}
    @Volatile
    private var pinnedPackages: Set<String> = emptySet()
    private val shortcutIconCache = ConcurrentHashMap<String, ImageBitmap>(48)
    private val appShortcutsCache = object : LruCache<String, List<AppShortcutItem>>(MAX_SHORTCUT_LIST_CACHE) {}
    private val inFlightLoads = ConcurrentHashMap.newKeySet<String>()
    private val componentMap = ConcurrentHashMap<String, String>(192)

    @Volatile
    private var activeConfig: IconRenderConfig = IconRenderConfig()

    @Volatile
    private var activeIconPack: ParsedIconPack? = null

    // Balanced sharp icon resolution (84-112px on xxhdpi/xxxhdpi displays) for crisp 54dp icons
    // with ~32% lower texture upload bandwidth on Home return and lower icon RAM footprint.
    private val optimalIconPx: Int by lazy {
        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        (44f * density).toInt().coerceIn(84, 112)
    }

    fun cachedIconCount(): Int = pinnedIconCache.size + drawerIconCache.size()

    fun setPinnedPackages(packages: Set<String>) {
        pinnedPackages = packages
        // Promote already-cached drawer icons that are now pinned, and demote unpinned ones
        for (pkg in packages) {
            if (!pinnedIconCache.containsKey(pkg)) {
                val fromDrawer = synchronized(drawerIconCache) { drawerIconCache.remove(pkg) }
                if (fromDrawer != null) {
                    pinnedIconCache[pkg] = fromDrawer
                }
            }
        }
        val toDemote = pinnedIconCache.keys.filterNot { it in packages }
        for (pkg in toDemote) {
            val bmp = pinnedIconCache.remove(pkg) ?: continue
            synchronized(drawerIconCache) { drawerIconCache.put(pkg, bmp) }
        }
    }

    fun queryInstalledIconPacks(): List<IconPackInfo> = IconPackManager.queryInstalledIconPacks(context)

    /**
     * Updates active icon shape / pack / Material You themed icons off-thread, parsing `appfilter.xml`
     * filtered to installed apps if a third-party icon pack is selected, and cleanly invalidating the cache.
     */
    suspend fun configureIconPipeline(
        config: IconRenderConfig,
        installedPackages: Set<String>? = null
    ): Boolean = withContext(Dispatchers.Default) {
        val packChanged = activeConfig.iconPackPackage != config.iconPackPackage
        val configChanged = activeConfig != config
        if (!configChanged && (config.iconPackPackage == null || activeIconPack?.packageName == config.iconPackPackage)) {
            return@withContext false
        }
        activeConfig = config
        if (packChanged || (config.iconPackPackage != null && activeIconPack?.packageName != config.iconPackPackage)) {
            val allowed = installedPackages?.takeIf { it.isNotEmpty() } ?: componentMap.keys.takeIf { it.isNotEmpty() }
            activeIconPack = config.iconPackPackage?.let { packPkg ->
                IconPackManager.loadIconPack(context, packPkg, allowed)
            }
        }
        pinnedIconCache.clear()
        synchronized(drawerIconCache) { drawerIconCache.evictAll() }
        shortcutIconCache.clear()
        inFlightLoads.clear()
        MyBugLog.d("ICON") {
            "configureIconPipeline shape=${config.iconShape} pack=${config.iconPackPackage} themed=${config.themedIconsEnabled}"
        }
        true
    }

    fun loadInstalledApps(): List<AppEntry> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val selfPackage = context.packageName
        val resolved = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)

        val entries = resolved
            .asSequence()
            .filter { it.activityInfo != null && it.activityInfo.packageName != selfPackage }
            .distinctBy { it.activityInfo.packageName }
            .map { info ->
                val pkg = info.activityInfo.packageName
                val comp = "$pkg/${info.activityInfo.name}"
                val label = info.loadLabel(pm).toString().trim().ifBlank { pkg }
                componentMap[pkg] = comp
                AppEntry(
                    packageName = pkg,
                    componentName = comp,
                    label = label
                )
            }
            .sortedBy { it.label.lowercase() }
            .toList()
        return entries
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
     * Strict O(1) memory lookup. NEVER calls PackageManager on the main thread.
     */
    fun getCachedIcon(packageName: String): ImageBitmap? {
        pinnedIconCache[packageName]?.let { return it }
        return synchronized(drawerIconCache) { drawerIconCache.get(packageName) }
    }

    fun getAppIcon(packageName: String): ImageBitmap? = getCachedIcon(packageName)

    private fun putCachedIcon(packageName: String, image: ImageBitmap) {
        if (packageName in pinnedPackages) {
            pinnedIconCache[packageName] = image
        } else {
            synchronized(drawerIconCache) { drawerIconCache.put(packageName, image) }
        }
    }

    fun shortcutCacheKey(packageName: String, shortcutId: String): String = "$packageName::$shortcutId"

    fun getCachedShortcutIcon(packageName: String, shortcutId: String): ImageBitmap? =
        shortcutIconCache[shortcutCacheKey(packageName, shortcutId)]

    suspend fun preloadIcons(packageNames: Collection<String>): Int = withContext(Dispatchers.Default) {
        var loaded = 0
        var processed = 0
        for (pkg in packageNames) {
            if (getCachedIcon(pkg) != null) continue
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
        if (getCachedIcon(packageName) != null) return false
        val cfg = activeConfig
        val pack = activeIconPack
        return runCatching {
            val comp = componentMap[packageName]
            val packDrawable = pack?.loadDrawable(comp, packageName)
            val isFromPack = packDrawable != null
            val bitmap: Bitmap = if (packDrawable != null) {
                renderMaskedIconBitmap(
                    drawable = packDrawable,
                    px = optimalIconPx,
                    shape = cfg.iconShape,
                    useThemedMonochrome = false
                )
            } else {
                val systemDrawable = context.packageManager.getApplicationIcon(packageName)
                val compositedPackFallback = if (pack != null && pack.maskSpec.hasMasking) {
                    pack.compositeFallbackIcon(systemDrawable, packageName, optimalIconPx)
                } else {
                    null
                }
                if (compositedPackFallback != null) {
                    if (cfg.iconShape == IconShape.SYSTEM_DEFAULT) {
                        compositedPackFallback
                    } else {
                        val masked = renderMaskedIconBitmap(
                            drawable = BitmapDrawable(context.resources, compositedPackFallback),
                            px = optimalIconPx,
                            shape = cfg.iconShape,
                            useThemedMonochrome = false
                        )
                        compositedPackFallback.recycle()
                        masked
                    }
                } else {
                    renderMaskedIconBitmap(
                        drawable = systemDrawable,
                        px = optimalIconPx,
                        shape = cfg.iconShape,
                        useThemedMonochrome = cfg.themedIconsEnabled
                    )
                }
            }
            putCachedIcon(packageName, bitmap.asImageBitmap())
            true
        }.getOrDefault(false)
    }

    /**
     * Unified bitmap pipeline:
     * 1. On Android 13+ (API 33+) with Material You Themed Icons enabled, renders `AdaptiveIconDrawable.monochrome`
     *    over a dynamic Material You container color with tinted foreground, falling back gracefully if unsupported.
     * 2. Properly expands AdaptiveIconDrawable layers (1.08x inside the safe zone) so there are zero
     *    ugly white borders or squished icons on any shape (Squircle, Circle, Teardrop, Rounded Square).
     * 3. Clips cleanly to the selected [IconShape] path off the main thread.
     */
    private fun renderMaskedIconBitmap(
        drawable: Drawable,
        px: Int,
        shape: IconShape,
        useThemedMonochrome: Boolean
    ): Bitmap {
        val output = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val maskPath = IconShapeGeometry.buildAndroidMaskPath(shape, px.toFloat())
        val saveCount = canvas.save()
        if (maskPath != null) {
            canvas.clipPath(maskPath)
        }

        val isAdaptive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && drawable is AdaptiveIconDrawable
        if (isAdaptive) {
            val adaptive = drawable as AdaptiveIconDrawable
            val monochrome = if (useThemedMonochrome && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                adaptive.monochrome
            } else {
                null
            }

            if (monochrome != null) {
                // Material You dynamic container + foreground tint
                val (bgColor, fgColor) = resolveMaterialYouIconColors()
                canvas.drawColor(bgColor)
                val inset = (px * 0.25f).toInt()
                val fgDrawable = monochrome.mutate()
                fgDrawable.colorFilter = PorterDuffColorFilter(fgColor, PorterDuff.Mode.SRC_IN)
                fgDrawable.setBounds(-inset, -inset, px + inset, px + inset)
                fgDrawable.draw(canvas)
            } else if (maskPath != null) {
                // Draw AdaptiveIconDrawable background + foreground expanded beyond the 108dp->72dp
                // safe inset so our custom Squircle / Circle / Teardrop mask frames it edge-to-edge!
                val bleed = (px * 0.25f).toInt()
                adaptive.background?.let { bg ->
                    bg.setBounds(-bleed, -bleed, px + bleed, px + bleed)
                    bg.draw(canvas)
                }
                adaptive.foreground?.let { fg ->
                    fg.setBounds(-bleed, -bleed, px + bleed, px + bleed)
                    fg.draw(canvas)
                }
            } else {
                // System Default shape: render native AdaptiveIconDrawable directly
                adaptive.setBounds(0, 0, px, px)
                adaptive.draw(canvas)
            }
        } else {
            drawable.setBounds(0, 0, px, px)
            drawable.draw(canvas)
        }

        canvas.restoreToCount(saveCount)
        return output
    }

    private fun resolveMaterialYouIconColors(): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val bg = runCatching {
                ContextCompat.getColor(context, android.R.color.system_accent1_800)
            }.getOrDefault(Color.parseColor("#1D3557"))
            val fg = runCatching {
                ContextCompat.getColor(context, android.R.color.system_accent1_100)
            }.getOrDefault(Color.parseColor("#D6E4FF"))
            return bg to fg
        }
        return Color.parseColor("#1D3557") to Color.parseColor("#D6E4FF")
    }

    // -------------------------------------------------------------------------
    // App Shortcuts (Long-Press Dynamic/Static Shortcuts & Pinned Web Apps / Shortcuts)
    // -------------------------------------------------------------------------

    /**
     * Queries up to 4 dynamic/manifest/pinned app shortcuts for [packageName] off the main thread
     * (e.g., Gmail "Compose", Chrome "New incognito tab", WhatsApp chats, YouTube "Search").
     * Note: Android requires AeroLauncher to be the default Home launcher to read other apps' shortcuts;
     * gracefully returns an empty list if SecurityException occurs when not default home.
     */
    fun getCachedAppShortcuts(packageName: String): List<AppShortcutItem>? =
        synchronized(appShortcutsCache) { appShortcutsCache.get(packageName) }

    suspend fun loadAppShortcuts(packageName: String): List<AppShortcutItem> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return@withContext emptyList()
        synchronized(appShortcutsCache) { appShortcutsCache.get(packageName) }?.let { cached ->
            return@withContext cached
        }
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
            ?: return@withContext emptyList()
        val loaded = runCatching {
            val query = LauncherApps.ShortcutQuery().apply {
                setPackage(packageName)
                setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                )
            }
            val raw = launcherApps.getShortcuts(query, Process.myUserHandle()).orEmpty()
            val chosen = raw
                .filter { it.isEnabled }
                .distinctBy { it.id }
                .sortedWith(
                    compareByDescending<ShortcutInfo> { it.isDeclaredInManifest }
                        .thenByDescending { it.isDynamic }
                        .thenBy { it.rank }
                )
                .take(4)

            val densityDpi = context.resources.displayMetrics.densityDpi
            val popupIconPx = minOf(optimalIconPx, 72)
            chosen.map { info ->
                val label = (info.shortLabel ?: info.longLabel ?: info.id).toString().trim()
                val key = shortcutCacheKey(packageName, info.id)
                if (!shortcutIconCache.containsKey(key)) {
                    runCatching {
                        val iconDrawable = launcherApps.getShortcutIconDrawable(info, densityDpi)
                        if (iconDrawable != null) {
                            val bmp = renderMaskedIconBitmap(
                                drawable = iconDrawable,
                                px = popupIconPx,
                                shape = activeConfig.iconShape,
                                useThemedMonochrome = false
                            )
                            putBoundedShortcutIcon(key, bmp.asImageBitmap())
                        }
                    }
                }
                AppShortcutItem(
                    packageName = packageName,
                    shortcutId = info.id,
                    label = label.ifBlank { "Shortcut" }
                )
            }
        }.getOrNull() ?: return@withContext emptyList()

        synchronized(appShortcutsCache) {
            appShortcutsCache.put(packageName, loaded)
        }
        loaded
    }

    /**
     * Preloads icons for DesktopItem.PinnedShortcut items (browser web apps, PWAs, pinned actions)
     * off the main thread so Home Grid tiles display their crisp real shortcut artwork.
     */
    suspend fun preloadPinnedShortcutIcons(shortcuts: Collection<DesktopItem.PinnedShortcut>): Int =
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1 || shortcuts.isEmpty()) {
                return@withContext 0
            }
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                ?: return@withContext 0
            val densityDpi = context.resources.displayMetrics.densityDpi
            var loaded = 0
            val byPackage = shortcuts.groupBy { it.packageName }
            for ((pkg, list) in byPackage) {
                val missingIds = list.map { it.shortcutId }
                    .filterNot { shortcutIconCache.containsKey(shortcutCacheKey(pkg, it)) }
                if (missingIds.isEmpty()) continue
                runCatching {
                    val query = LauncherApps.ShortcutQuery().apply {
                        setPackage(pkg)
                        setShortcutIds(missingIds)
                        setQueryFlags(
                            LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED or
                                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                                LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                        )
                    }
                    val infos = launcherApps.getShortcuts(query, Process.myUserHandle()).orEmpty()
                    for (info in infos) {
                        val drawable = launcherApps.getShortcutIconDrawable(info, densityDpi) ?: continue
                        val bmp = renderMaskedIconBitmap(
                            drawable = drawable,
                            px = optimalIconPx,
                            shape = activeConfig.iconShape,
                            useThemedMonochrome = false
                        )
                        shortcutIconCache[shortcutCacheKey(pkg, info.id)] = bmp.asImageBitmap()
                        loaded++
                    }
                }
            }
            loaded
        }

    fun cacheShortcutIconFromInfo(info: ShortcutInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps ?: return
        val densityDpi = context.resources.displayMetrics.densityDpi
        runCatching {
            val drawable = launcherApps.getShortcutIconDrawable(info, densityDpi) ?: return
            val bmp = renderMaskedIconBitmap(
                drawable = drawable,
                px = optimalIconPx,
                shape = activeConfig.iconShape,
                useThemedMonochrome = false
            )
            shortcutIconCache[shortcutCacheKey(info.`package`, info.id)] = bmp.asImageBitmap()
        }
    }

    fun launchShortcut(
        packageName: String,
        shortcutId: String,
        sourceBounds: Rect? = null,
        anchorView: View? = null
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return false
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
            ?: return false
        val (screenBounds, opts) = buildClipRevealLaunchOptions(sourceBounds, anchorView)
        return runCatching {
            launcherApps.startShortcut(packageName, shortcutId, screenBounds, opts, Process.myUserHandle())
            true
        }.getOrElse { err ->
            MyBugLog.w("SHORTCUT") { "startShortcut failed pkg=$packageName id=$shortcutId err=${err.message}" }
            Toast.makeText(context, "Shortcut unavailable", Toast.LENGTH_SHORT).show()
            false
        }
    }

    /**
     * Notifies Android LauncherApps of pinned shortcut IDs for a package so the system keeps them pinned.
     */
    fun syncPinnedShortcutsForPackage(packageName: String, pinnedIds: List<String>) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps ?: return
        runCatching {
            launcherApps.pinShortcuts(packageName, pinnedIds, Process.myUserHandle())
        }
    }

    private fun putBoundedShortcutIcon(key: String, bitmap: ImageBitmap) {
        if (shortcutIconCache.size >= 48 && !shortcutIconCache.containsKey(key)) {
            val evictKey = shortcutIconCache.keys.firstOrNull()
            if (evictKey != null) shortcutIconCache.remove(evictKey)
        }
        shortcutIconCache[key] = bitmap
    }

    fun trimDrawerIconCache() {
        val before = drawerIconCache.size()
        if (before > 0) {
            synchronized(drawerIconCache) { drawerIconCache.evictAll() }
            MyBugLog.d("MEM") { "trimDrawerIconCache evicted=$before pinned=${pinnedIconCache.size}" }
        }
    }

    fun trimIconCache(
        keepPackages: Set<String>,
        keepShortcutKeys: Set<String> = emptySet()
    ) {
        synchronized(drawerIconCache) { drawerIconCache.evictAll() }
        val before = pinnedIconCache.size
        var evicted = 0
        if (before > keepPackages.size) {
            for (pkg in pinnedIconCache.keys) {
                if (pkg !in keepPackages) {
                    pinnedIconCache.remove(pkg)
                    evicted++
                }
            }
        }
        var evictedShortcuts = 0
        for (scKey in shortcutIconCache.keys) {
            if (scKey !in keepShortcutKeys) {
                shortcutIconCache.remove(scKey)
                evictedShortcuts++
            }
        }
        MyBugLog.d("MEM") {
            "trimIconCache evicted=$evicted remaining=${pinnedIconCache.size} evictedShortcuts=$evictedShortcuts"
        }
    }

    fun invalidateIcon(packageName: String) {
        pinnedIconCache.remove(packageName)
        synchronized(drawerIconCache) { drawerIconCache.remove(packageName) }
        synchronized(appShortcutsCache) { appShortcutsCache.remove(packageName) }
    }

    fun clearIconCache() {
        pinnedIconCache.clear()
        synchronized(drawerIconCache) { drawerIconCache.evictAll() }
        synchronized(appShortcutsCache) { appShortcutsCache.evictAll() }
        shortcutIconCache.clear()
    }

    companion object {
        private const val MAX_DRAWER_ICON_CACHE = 96
        private const val MAX_SHORTCUT_LIST_CACHE = 24
    }

    fun launchApp(
        packageName: String,
        sourceBounds: Rect? = null,
        anchorView: View? = null
    ): Boolean {
        return runCatching {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
            val userHandle = Process.myUserHandle()
            val (screenBounds, opts) = buildClipRevealLaunchOptions(sourceBounds, anchorView)

            // Zero-IPC fast path: reuse cached ComponentName from loadInstalledApps()
            // instead of calling launcherApps.getActivityList() on the Main thread every tap.
            val cachedComp = componentMap[packageName]?.let { ComponentName.unflattenFromString(it) }
            if (launcherApps != null && cachedComp != null) {
                val started = runCatching {
                    MyBugLog.d("LAUNCH") {
                        "startMainActivity(cached) pkg=$packageName cmp=$cachedComp bounds=$screenBounds clip=${opts != null}"
                    }
                    launcherApps.startMainActivity(cachedComp, userHandle, screenBounds, opts)
                    true
                }.getOrDefault(false)
                if (started) return true
            }

            val activities = launcherApps?.getActivityList(packageName, userHandle)
            val mainActivity = activities?.firstOrNull()
            if (launcherApps != null && mainActivity != null) {
                componentMap[packageName] = mainActivity.componentName.flattenToString()
                MyBugLog.d("LAUNCH") {
                    "startMainActivity pkg=$packageName cmp=${mainActivity.componentName} bounds=$screenBounds clip=${opts != null}"
                }
                launcherApps.startMainActivity(mainActivity.componentName, userHandle, screenBounds, opts)
                return true
            }
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (intent == null) {
                MyBugLog.w("LAUNCH") { "No launch intent for pkg=$packageName" }
                Toast.makeText(context, "Unable to launch app", Toast.LENGTH_SHORT).show()
                return false
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            if (screenBounds != null) {
                intent.sourceBounds = screenBounds
            }
            MyBugLog.d("LAUNCH") { "startActivity fallback pkg=$packageName bounds=$screenBounds" }
            if (opts != null) {
                context.startActivity(intent, opts)
            } else {
                context.startActivity(intent)
            }
            true
        }.getOrElse { err ->
            MyBugLog.w("LAUNCH") { "launchApp failed pkg=$packageName err=${err.message}" }
            Toast.makeText(context, "Could not open app", Toast.LENGTH_SHORT).show()
            false
        }
    }

    /**
     * Builds Pixel/Lawnchair-style RenderThread ClipReveal launch options anchored to the exact
     * icon bounds so apps smoothly expand out of the tapped icon instead of flat fade transitions.
     */
    private fun buildClipRevealLaunchOptions(
        localBoundsInView: Rect?,
        anchorView: View?
    ): Pair<Rect?, Bundle?> {
        if (localBoundsInView == null || anchorView == null || !anchorView.isAttachedToWindow) {
            return localBoundsInView to null
        }
        val w = localBoundsInView.width().coerceAtLeast(1)
        val h = localBoundsInView.height().coerceAtLeast(1)
        val loc = IntArray(2)
        anchorView.getLocationOnScreen(loc)
        val screenRect = Rect(
            localBoundsInView.left + loc[0],
            localBoundsInView.top + loc[1],
            localBoundsInView.right + loc[0],
            localBoundsInView.bottom + loc[1]
        )
        val bundle = runCatching {
            ActivityOptions.makeClipRevealAnimation(
                anchorView,
                localBoundsInView.left,
                localBoundsInView.top,
                w,
                h
            ).toBundle()
        }.getOrNull()
        return screenRect to bundle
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
