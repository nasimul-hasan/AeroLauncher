package com.example

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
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

class MainActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels()
    private var highModeId = 0
    private val restoreRefreshRate = Runnable { setPreferredDisplayMode(0) }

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
        configureRefreshRate()
        registerPackageChanges()

        setContent {
            AeroLauncherTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(state.settings.showStatusBar, state.settings.showNavigationBar) {
                    applySystemBarVisibility(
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

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (highModeId != 0) {
            val decor = window.decorView
            decor.removeCallbacks(restoreRefreshRate)
            setPreferredDisplayMode(highModeId)
            decor.postDelayed(restoreRefreshRate, 2000L)
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun setPreferredDisplayMode(modeId: Int) {
        val attrs = window.attributes
        if (attrs.preferredDisplayModeId != modeId) {
            attrs.preferredDisplayModeId = modeId
            window.attributes = attrs
        }
    }

    private fun configureRefreshRate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            highModeId = display?.let { d ->
                val cur = d.mode
                d.supportedModes
                    .filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
                    .maxByOrNull { it.refreshRate }
                    ?.modeId
            } ?: 0
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
        val settings = viewModel.uiState.value.settings
        applySystemBarVisibility(
            showStatusBar = settings.showStatusBar,
            showNavigationBar = settings.showNavigationBar
        )
    }

    override fun onStop() {
        super.onStop()
        val decor = window.decorView
        decor.removeCallbacks(restoreRefreshRate)
        if (highModeId != 0 && window.attributes.preferredDisplayModeId != 0) {
            setPreferredDisplayMode(0)
        }
    }

    private fun applySystemBarVisibility(showStatusBar: Boolean, showNavigationBar: Boolean) {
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
