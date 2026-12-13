package com.example

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.UserHandle
import android.provider.Settings
import android.view.Choreographer
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.HomeScreen
import com.example.ui.components.LocalIconLoadTick
import com.example.ui.components.LocalWallpaperIsLight
import com.example.ui.theme.AeroLauncherTheme
import com.example.util.MyBugLog
import com.example.viewmodel.LauncherViewModel
import com.example.widgets.WidgetController

class MainActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels()
    private lateinit var widgetController: WidgetController
    private var lastShowStatusBar: Boolean? = null
    private var lastShowNavigationBar: Boolean? = null
    private var lastUseDarkBarIcons: Boolean? = null
    private var widgetHostListening: Boolean = false

    // MY_BUG_MARKER: Track Home return latency from onStart -> first drawn frame
    private var lastStartElapsedMs: Long = 0L
    private var wasStopped: Boolean = false
    private var isActivityResumed: Boolean = false
    private val homeButtonTick = mutableIntStateOf(0)
    private val isLightWallpaperState = mutableStateOf(false)
    private var wallpaperManagerRef: WallpaperManager? = null
    private var wallpaperColorsListener: WallpaperManager.OnColorsChangedListener? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private var launcherAppsService: LauncherApps? = null
    private val pendingChangedPackages = LinkedHashSet<String>()
    private val debouncedRefreshRunnable = Runnable {
        val pkgs = synchronized(pendingChangedPackages) {
            pendingChangedPackages.toList().also { pendingChangedPackages.clear() }
        }
        MyBugLog.d("LIFECYCLE") { "LauncherApps.Callback -> debounced onPackagesChanged(${pkgs.size})" }
        viewModel.onPackagesChanged(pkgs)
    }

    // Ported from forkyhome-launcher & FossifyOrg/Launcher:
    // LauncherApps.Callback replaces legacy BroadcastReceiver for clean, debounced package updates.
    private val launcherAppsCallback = object : LauncherApps.Callback() {
        private fun scheduleRefresh(reason: String, pkgs: Collection<String>) {
            MyBugLog.d("PKG") { "LauncherApps.Callback $reason count=${pkgs.size} first=${pkgs.firstOrNull()}" }
            synchronized(pendingChangedPackages) {
                pendingChangedPackages.addAll(pkgs)
            }
            mainHandler.removeCallbacks(debouncedRefreshRunnable)
            mainHandler.postDelayed(debouncedRefreshRunnable, 400L)
        }

        override fun onPackageRemoved(packageName: String, user: UserHandle) =
            scheduleRefresh("removed", listOf(packageName))

        override fun onPackageAdded(packageName: String, user: UserHandle) =
            scheduleRefresh("added", listOf(packageName))

        override fun onPackageChanged(packageName: String, user: UserHandle) =
            scheduleRefresh("changed", listOf(packageName))

        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
            scheduleRefresh("available", packageNames.toList())

        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
            scheduleRefresh("unavailable", packageNames.toList())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MyBugLog.d("LIFECYCLE") { "MainActivity.onCreate sdk=${Build.VERSION.SDK_INT} ${animScaleSummary()} ${memorySummary()}" }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        // Eliminates AutofillManager: requestHideFillUi(null) spam on every desktop touch
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            findViewById<View>(android.R.id.content)?.importantForAutofill =
                View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        lockNativeHighRefreshRateIfSupported()
        registerLauncherAppsCallback()
        registerWallpaperColorsObserver()

        widgetController = WidgetController(this) { appWidgetId, info ->
            val d = resources.displayMetrics.density.coerceAtLeast(1f)
            val activeCols = viewModel.uiState.value.settings.gridColumns
            val activeRows = viewModel.uiState.value.settings.gridRows
            val colSpan = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.targetCellWidth > 0) {
                info.targetCellWidth.coerceIn(1, activeCols)
            } else {
                ((info.minWidth / d + 30f) / 70f).toInt().coerceIn(1, activeCols)
            }
            val rowSpan = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.targetCellHeight > 0) {
                info.targetCellHeight.coerceIn(1, activeRows)
            } else {
                ((info.minHeight / d + 30f) / 70f).toInt().coerceIn(1, activeRows)
            }
            val label = runCatching { info.loadLabel(packageManager) }.getOrNull().orEmpty().ifBlank {
                info.provider.packageName
            }
            MyBugLog.d("WIDGET") { "Widget added id=$appWidgetId pkg=${info.provider.packageName} span=${colSpan}x$rowSpan" }
            viewModel.addWidgetToHome(
                appWidgetId = appWidgetId,
                providerPackage = info.provider.packageName,
                label = label,
                colSpan = colSpan,
                rowSpan = rowSpan,
                preferredPage = 0
            )
            if (!widgetHostListening) {
                widgetHostListening = true
                widgetController.startListeningAsync()
            }
        }

        setContent {
            val composeView = LocalView.current
            SideEffect {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    composeView.importantForAutofill != View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                ) {
                    composeView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                }
            }
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val isLightWallpaper = isLightWallpaperState.value
            val anyDarkOverlayOpen = state.isDrawerOpen ||
                state.isT9SearchOpen ||
                state.isSettingsOpen ||
                state.expandedFolderId != null

            AeroLauncherTheme(dynamicColorEnabled = state.settings.dynamicColorEnabled) {
                LaunchedEffect(state.settings.showStatusBar, state.settings.showNavigationBar) {
                    applySystemBarVisibilityIfChanged(
                        showStatusBar = state.settings.showStatusBar,
                        showNavigationBar = state.settings.showNavigationBar
                    )
                }

                // Automatically switch status/nav bar icon polarity for light vs dark wallpapers
                // (reverts to crisp light icons whenever a dark overlay such as Drawer/Search opens).
                LaunchedEffect(isLightWallpaper, anyDarkOverlayOpen) {
                    val useDarkBarIcons = isLightWallpaper && !anyDarkOverlayOpen
                    if (lastUseDarkBarIcons == useDarkBarIcons) return@LaunchedEffect
                    lastUseDarkBarIcons = useDarkBarIcons
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    controller.isAppearanceLightStatusBars = useDarkBarIcons
                    controller.isAppearanceLightNavigationBars = useDarkBarIcons
                }

                // A Home launcher absorbs root Back presses cleanly instead of exiting
                BackHandler(
                    enabled = !state.isSettingsOpen &&
                        !state.isDrawerOpen &&
                        !state.isT9SearchOpen &&
                        state.expandedFolderId == null
                ) {
                    // Stay on Home desktop
                }

                CompositionLocalProvider(
                    LocalWallpaperIsLight provides isLightWallpaper,
                    LocalIconLoadTick provides viewModel.iconLoadTick
                ) {
                    HomeScreen(
                        state = state,
                        popupShortcutsFlow = viewModel.popupShortcutsState,
                        homeButtonTick = homeButtonTick.intValue,
                        iconProvider = viewModel::getAppIcon,
                        shortcutIconProvider = viewModel::getShortcutIcon,
                        widgetController = widgetController,
                        onPageChanged = viewModel::preloadAroundPage,
                        onDoubleTapEmptySpace = viewModel::lockScreenOnDoubleTap,
                        onLaunchApp = viewModel::launchApp,
                        onLaunchShortcut = viewModel::launchShortcut,
                        onLoadShortcutsForApp = viewModel::loadShortcutsForApp,
                        onClearPopupShortcuts = viewModel::clearPopupShortcuts,
                        onPinShortcutToHome = viewModel::pinAppShortcutToHome,
                        onPinShortcutAtCell = viewModel::pinAppShortcutAtCell,
                        onRemovePinnedShortcut = viewModel::removePinnedShortcut,
                        onRemoveAppFromHome = viewModel::removeAppFromHome,
                        onLaunchAppFloating = viewModel::launchAppFloating,
                        onOpenAppInfo = viewModel::openAppInfo,
                        onUninstallApp = viewModel::uninstallApp,
                        onToggleDock = viewModel::toggleDock,
                        onCreateFolder = viewModel::createFolder,
                        onAddAppToFolder = viewModel::addAppToFolder,
                        onAddAppShortcutToHome = viewModel::addAppShortcutToHome,
                        onOpenFolder = viewModel::openFolder,
                        onCloseFolder = viewModel::closeFolder,
                        onToggleFolderSize = viewModel::toggleFolderSize,
                        onRenameFolder = viewModel::renameFolder,
                        onReorderAppInFolder = viewModel::reorderAppInFolder,
                        onUpdateFolderApps = viewModel::updateFolderApps,
                        onRemoveFolder = viewModel::removeFolder,
                        onMoveItemToPage = viewModel::moveItemToPage,
                        onBatchMoveItemsToPage = viewModel::batchMoveItemsToPage,
                        onBatchCreateFolder = viewModel::batchCreateFolderFromItems,
                        onBatchRemoveItemsFromHome = viewModel::batchRemoveItemsFromHome,
                        onDropGridItemOnCell = viewModel::onDropGridItemOnCell,
                        onDropExternalAppOnGrid = viewModel::onDropExternalAppOnGrid,
                        onMergeAppsIntoFolder = viewModel::onMergeAppsIntoFolder,
                        onDropAppIntoFolder = viewModel::onDropAppIntoFolder,
                        onDropAppOnDock = viewModel::onDropAppOnDock,
                        onResizeWidget = viewModel::resizeWidget,
                        onRemoveWidget = viewModel::removeWidget,
                        onToggleHideApp = viewModel::toggleHideApp,
                        onRenameApp = viewModel::renameApp,
                        onExportBackupJson = viewModel::exportBackupJson,
                        onImportBackupJson = viewModel::importBackupJson,
                        onSetDrawerOpen = viewModel::setDrawerOpen,
                        onSetT9SearchOpen = viewModel::setT9SearchOpen,
                        onUpdateDrawerQuery = viewModel::updateDrawerQuery,
                        onDrawerScrollingChanged = viewModel::setDrawerScrolling,
                        onSetSettingsOpen = viewModel::setSettingsOpen,
                        onUpdateSettings = viewModel::updateSettings,
                        onResetLayout = viewModel::resetLayoutToDefault,
                        onOpenOverlaySettings = viewModel::openOverlaySettings,
                        onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
                        onOpenNotificationListenerSettings = viewModel::openNotificationListenerSettings,
                        onOpenDefaultHomeSettings = viewModel::openDefaultHomeSettings,
                        onOpenDeveloperOptions = viewModel::openDeveloperOptions,
                        onPreviewTapDot = viewModel::previewTapDotOnScreen,
                        onRefreshPermissions = viewModel::refreshPermissions,
                        onClearToast = viewModel::clearStatusToast
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val alreadyOnHome = isActivityResumed && !wasStopped
        MyBugLog.d("LIFECYCLE") {
            "MainActivity.onNewIntent action=${intent.action} isHome=${intent.hasCategory(Intent.CATEGORY_HOME)} alreadyOnHome=$alreadyOnHome"
        }
        if (intent.hasCategory(Intent.CATEGORY_HOME) || Intent.ACTION_MAIN == intent.action) {
            viewModel.closeOverlaysIfOpen()
            // Only jump back to Page 0 when the user taps Home while ALREADY on Home.
            // Returning from another app keeps the exact page the user launched from (no snap/jump!).
            if (alreadyOnHome) {
                homeButtonTick.intValue += 1
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (::widgetController.isInitialized) {
            widgetController.onActivityResult(requestCode, resultCode)
        }
    }

    /**
     * Only locks preferredDisplayModeId if the panel actually exposes a strictly higher refresh
     * rate (> current + 1Hz), avoiding unnecessary SurfaceFlinger renegotiations on 60Hz displays.
     */
    private fun lockNativeHighRefreshRateIfSupported() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val d = display ?: return
            val cur = d.mode
            val best = d.supportedModes
                .filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
                .maxByOrNull { it.refreshRate }
            if (best != null && best.refreshRate > cur.refreshRate + 1f) {
                val attrs = window.attributes
                if (attrs.preferredDisplayModeId != best.modeId) {
                    attrs.preferredDisplayModeId = best.modeId
                    window.attributes = attrs
                    MyBugLog.d("DISPLAY") { "Locked peak refresh mode=${best.modeId} (${best.refreshRate}Hz)" }
                }
            } else {
                MyBugLog.d("DISPLAY") { "Native refresh=${cur.refreshRate}Hz (no higher mode, keeping default)" }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        wasStopped = false
        if (BuildConfig.DEBUG) {
            lastStartElapsedMs = SystemClock.elapsedRealtime()
            MyBugLog.d("LIFECYCLE") { "MainActivity.onStart ${animScaleSummary()} ${memorySummary()}" }
            window.decorView.doOnPreDraw {
                val delta = SystemClock.elapsedRealtime() - lastStartElapsedMs
                MyBugLog.d("HOME_RETURN") { "preDraw after onStart took ${delta}ms" }
            }
            val choreographer = Choreographer.getInstance()
            choreographer.postFrameCallback {
                val f1 = SystemClock.elapsedRealtime() - lastStartElapsedMs
                MyBugLog.d("HOME_RETURN") { "Choreographer Frame1 after onStart took ${f1}ms" }
                choreographer.postFrameCallback {
                    val f2 = SystemClock.elapsedRealtime() - lastStartElapsedMs
                    MyBugLog.d("HOME_RETURN") { "Choreographer Frame2 after onStart took ${f2}ms (delta=${f2 - f1}ms)" }
                }
            }
        }
        if (::widgetController.isInitialized && viewModel.hasAnyWidgets() && !widgetHostListening) {
            widgetHostListening = true
            widgetController.startListeningAsync()
        }
    }

    override fun onResume() {
        super.onResume()
        isActivityResumed = true
        com.example.service.FloatingWindowAccessibilityService.notifyHomeVisibility(true)
        if (BuildConfig.DEBUG) {
            val delta = SystemClock.elapsedRealtime() - lastStartElapsedMs
            MyBugLog.d("LIFECYCLE") { "MainActivity.onResume (+${delta}ms from onStart)" }
        }
    }

    override fun onPause() {
        isActivityResumed = false
        com.example.service.FloatingWindowAccessibilityService.notifyHomeVisibility(false)
        super.onPause()
    }

    override fun onStop() {
        isActivityResumed = false
        wasStopped = true
        viewModel.flushPendingWrites()
        if (::widgetController.isInitialized && widgetHostListening) {
            widgetHostListening = false
            widgetController.stopListeningAsync()
        }
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (BuildConfig.DEBUG) {
            val delta = if (lastStartElapsedMs > 0L) SystemClock.elapsedRealtime() - lastStartElapsedMs else -1L
            MyBugLog.d("LIFECYCLE") { "MainActivity.onWindowFocusChanged hasFocus=$hasFocus (+${delta}ms from onStart)" }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level == ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        ) {
            viewModel.onTrimMemory(level)
        }
        if (BuildConfig.DEBUG) {
            MyBugLog.d("MEM") { "onTrimMemory level=$level ${memorySummary()}" }
        }
    }

    private fun animScaleSummary(): String {
        val cr = contentResolver
        val w = runCatching { Settings.Global.getFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE, 1f) }.getOrDefault(-1f)
        val t = runCatching { Settings.Global.getFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) }.getOrDefault(-1f)
        val a = runCatching { Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(-1f)
        return "animScale(w=$w,t=$t,a=$a)"
    }

    private fun memorySummary(): String {
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
        val totalMb = rt.totalMemory() / (1024L * 1024L)
        val maxMb = rt.maxMemory() / (1024L * 1024L)
        return "heap=${usedMb}MB/${totalMb}MB(max=${maxMb}MB)"
    }

    private fun applySystemBarVisibilityIfChanged(showStatusBar: Boolean, showNavigationBar: Boolean) {
        if (lastShowStatusBar == showStatusBar && lastShowNavigationBar == showNavigationBar) return
        val isInitialDefault = lastShowStatusBar == null && showStatusBar && showNavigationBar
        lastShowStatusBar = showStatusBar
        lastShowNavigationBar = showNavigationBar
        // Avoid poking ColorOS WindowInsetsController / systemBarsBehavior on startup when
        // both system bars are already visible by default.
        if (isInitialDefault) return

        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (showStatusBar) {
            controller.show(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.hide(WindowInsetsCompat.Type.statusBars())
        }
        if (showNavigationBar) {
            controller.show(WindowInsetsCompat.Type.navigationBars())
        } else {
            controller.hide(WindowInsetsCompat.Type.navigationBars())
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(debouncedRefreshRunnable)
        runCatching { launcherAppsService?.unregisterCallback(launcherAppsCallback) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            wallpaperColorsListener?.let { listener ->
                runCatching { wallpaperManagerRef?.removeOnColorsChangedListener(listener) }
            }
            wallpaperColorsListener = null
        }
        if (::widgetController.isInitialized) {
            widgetController.destroy()
        }
        super.onDestroy()
    }

    private fun registerLauncherAppsCallback() {
        val service = getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
        launcherAppsService = service
        runCatching {
            service?.registerCallback(launcherAppsCallback, mainHandler)
        }
    }

    /**
     * Lightweight (<1 KB RAM) WallpaperColors observer matching Pixel / One UI / Lawnchair:
     * NEVER loads the wallpaper bitmap; only reads system-provided dark-text contrast hints.
     */
    private fun registerWallpaperColorsObserver() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return
        val wm = runCatching { WallpaperManager.getInstance(this) }.getOrNull() ?: return
        wallpaperManagerRef = wm
        fun applyColors(colors: WallpaperColors?) {
            val isLight = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && colors != null) {
                (colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0
            } else if (colors != null) {
                val c = colors.primaryColor
                val luminance = 0.299f * c.red() + 0.587f * c.green() + 0.114f * c.blue()
                luminance > 0.72f
            } else {
                false
            }
            if (isLightWallpaperState.value != isLight) {
                isLightWallpaperState.value = isLight
            }
        }
        runCatching { applyColors(wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)) }
        val listener = WallpaperManager.OnColorsChangedListener { colors, which ->
            if ((which and WallpaperManager.FLAG_SYSTEM) != 0) {
                applyColors(colors)
            }
        }
        wallpaperColorsListener = listener
        runCatching { wm.addOnColorsChangedListener(listener, mainHandler) }
    }
}
