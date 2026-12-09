package com.example

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.HomeScreen
import com.example.ui.theme.AeroLauncherTheme
import com.example.viewmodel.LauncherViewModel
import com.example.widgets.WidgetController

class MainActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels()
    private lateinit var widgetController: WidgetController
    private var lastShowStatusBar: Boolean? = null
    private var lastShowNavigationBar: Boolean? = null

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            viewModel.refreshAll()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        lockNativeHighRefreshRate()
        registerPackageChanges()

        widgetController = WidgetController(this) { appWidgetId, info ->
            val d = resources.displayMetrics.density.coerceAtLeast(1f)
            val colSpan = if (info.targetCellWidth > 0) {
                info.targetCellWidth.coerceIn(1, com.example.data.GRID_COLUMNS)
            } else {
                ((info.minWidth / d + 30f) / 70f).toInt().coerceIn(1, com.example.data.GRID_COLUMNS)
            }
            val rowSpan = if (info.targetCellHeight > 0) {
                info.targetCellHeight.coerceIn(1, com.example.data.GRID_ROWS)
            } else {
                ((info.minHeight / d + 30f) / 70f).toInt().coerceIn(1, com.example.data.GRID_ROWS)
            }
            val label = runCatching { info.loadLabel(packageManager) }.getOrNull().orEmpty().ifBlank {
                info.provider.packageName
            }
            viewModel.addWidgetToHome(
                appWidgetId = appWidgetId,
                providerPackage = info.provider.packageName,
                label = label,
                colSpan = colSpan,
                rowSpan = rowSpan,
                preferredPage = 0
            )
        }

        setContent {
            AeroLauncherTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(state.settings.showStatusBar, state.settings.showNavigationBar) {
                    applySystemBarVisibilityIfChanged(
                        showStatusBar = state.settings.showStatusBar,
                        showNavigationBar = state.settings.showNavigationBar
                    )
                }

                // A Home launcher absorbs root Back presses cleanly instead of exiting
                BackHandler(
                    enabled = !state.isSettingsOpen && !state.isDrawerOpen && state.expandedFolderId == null
                ) {
                    // Stay on Home desktop
                }

                HomeScreen(
                    state = state,
                    iconProvider = viewModel::getAppIcon,
                    widgetController = widgetController,
                    onLaunchApp = viewModel::launchApp,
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
                    onUpdateFolderApps = viewModel::updateFolderApps,
                    onRemoveFolder = viewModel::removeFolder,
                    onMoveItemToPage = viewModel::moveItemToPage,
                    onDropGridItemOnCell = viewModel::onDropGridItemOnCell,
                    onDropExternalAppOnGrid = viewModel::onDropExternalAppOnGrid,
                    onMergeAppsIntoFolder = viewModel::onMergeAppsIntoFolder,
                    onDropAppIntoFolder = viewModel::onDropAppIntoFolder,
                    onDropAppOnDock = viewModel::onDropAppOnDock,
                    onResizeWidget = viewModel::resizeWidget,
                    onRemoveWidget = viewModel::removeWidget,
                    onToggleHideApp = viewModel::toggleHideApp,
                    onExportBackupJson = viewModel::exportBackupJson,
                    onImportBackupJson = viewModel::importBackupJson,
                    onSetDrawerOpen = viewModel::setDrawerOpen,
                    onUpdateDrawerQuery = viewModel::updateDrawerQuery,
                    onSetSettingsOpen = viewModel::setSettingsOpen,
                    onUpdateSettings = viewModel::updateSettings,
                    onResetLayout = viewModel::resetLayoutToDefault,
                    onOpenOverlaySettings = viewModel::openOverlaySettings,
                    onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
                    onOpenDefaultHomeSettings = viewModel::openDefaultHomeSettings,
                    onOpenDeveloperOptions = viewModel::openDeveloperOptions,
                    onPreviewTapDot = viewModel::previewTapDotOnScreen,
                    onRefreshPermissions = viewModel::refreshPermissions,
                    onClearToast = viewModel::clearStatusToast
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME) || Intent.ACTION_MAIN == intent.action) {
            viewModel.closeOverlaysIfOpen()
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
     * Lock the launcher window once to the display's native peak refresh rate (90Hz/120Hz) in onCreate.
     * Avoids toggling window.attributes in onStop()/dispatchTouchEvent(), which caused SurfaceFlinger
     * to renegotiate the display mode mid-animation when closing apps on Realme UI / ColorOS.
     */
    private fun lockNativeHighRefreshRate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val highModeId = display?.let { d ->
                val cur = d.mode
                d.supportedModes
                    .filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
                    .maxByOrNull { it.refreshRate }
                    ?.modeId
            } ?: 0
            if (highModeId != 0) {
                val attrs = window.attributes
                if (attrs.preferredDisplayModeId != highModeId) {
                    attrs.preferredDisplayModeId = highModeId
                    window.attributes = attrs
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (::widgetController.isInitialized) {
            widgetController.startListeningAsync()
        }
    }

    override fun onStop() {
        if (::widgetController.isInitialized) {
            widgetController.stopListeningAsync()
        }
        super.onStop()
    }

    private fun applySystemBarVisibilityIfChanged(showStatusBar: Boolean, showNavigationBar: Boolean) {
        if (lastShowStatusBar == showStatusBar && lastShowNavigationBar == showNavigationBar) return
        lastShowStatusBar = showStatusBar
        lastShowNavigationBar = showNavigationBar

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
        runCatching { unregisterReceiver(packageReceiver) }
        super.onDestroy()
    }

    private fun registerPackageChanges() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(packageReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(packageReceiver, filter)
        }
    }
}
