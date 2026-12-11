package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.example.R
import com.example.data.FloatingMode
import com.example.data.HandlePosition
import com.example.data.LauncherSettings
import com.example.data.LauncherStorage
import com.example.util.MyBugLog
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Rootless AccessibilityService + Invisible Gesture Overlay for AeroLauncher.
 *
 * Highlights:
 * - Invisible Gesture Zone (0% visual clutter by default!) at Bottom-Right Corner (swipe UP)
 *   or Bottom-Left / Right / Left / Bottom — nothing visible on screen until you swipe!
 * - Registers systemGestureExclusionRects on API 29+ so Android Back/Home gestures never conflict.
 * - Turbo Event-Driven Smart Recents Auto-Float: polls every 50ms and clicks the 3-dot menu and
 *   "Floating window" the instant they appear (~0.35-0.5s total).
 */
class FloatingWindowAccessibilityService : AccessibilityService() {

    private lateinit var windowManager: WindowManager
    private lateinit var storage: LauncherStorage
    private val mainHandler = Handler(Looper.getMainLooper())

    private var settings: LauncherSettings = LauncherSettings()
    private var currentForegroundApp: String? = null
    private var cachedHomePackages: Set<String> = emptySet()
    private var cachedImePackages: Set<String> = emptySet()
    private var lastCacheRefreshMs: Long = 0L
    private var handleView: View? = null
    private var handleLayoutParams: WindowManager.LayoutParams? = null
    private var isHandleInteractive: Boolean = false
    private var releasePillView: View? = null
    private var releasePillCard: LinearLayout? = null
    private var previewDotView: View? = null
    private var isArmed: Boolean = false
    private var isTouchActive: Boolean = false
    private var isAutomationRunning: Boolean = false

    // Defer View.GONE until after Recents/Home transition settles (~600ms) so WindowManagerService
    // never runs destroySurface + global relayout in the middle of ColorOS Recents entrance animation.
    private val deferredGoneRunnable = Runnable {
        if (!isHandleInteractive && currentForegroundApp == null) {
            val v = handleView
            if (v != null && v.visibility != View.GONE) {
                v.visibility = View.GONE
            }
        }
    }

    // Strict allowlist: ONLY floating-handle keys touch this service. Unrelated writes like
    // KEY_LAUNCH_COUNTS or KEY_LAYOUT_JSON are ignored completely (zero overlay window churn!).
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            LauncherStorage.KEY_FLOATING_HANDLE,
            LauncherStorage.KEY_INVISIBLE_HANDLE,
            LauncherStorage.KEY_HANDLE_POSITION,
            LauncherStorage.KEY_HANDLE_SIZE,
            LauncherStorage.KEY_HANDLE_OPACITY -> {
                settings = storage.loadSettings()
                mainHandler.post { updateHandleVisibility(forceRecreate = true) }
            }
            LauncherStorage.KEY_FLOATING_MODE,
            LauncherStorage.KEY_FAST_DIRECT_RECENTS,
            LauncherStorage.KEY_RECENTS_DELAY_MS,
            LauncherStorage.KEY_FALLBACK_TAP_X,
            LauncherStorage.KEY_FALLBACK_TAP_Y -> {
                settings = storage.loadSettings()
            }
            LauncherStorage.KEY_PREVIEW_TAP_TRIGGER -> {
                settings = storage.loadSettings()
                mainHandler.post { showLivePreviewTapDot() }
            }
            LauncherStorage.KEY_FLOAT_LAUNCH_TRIGGER -> {
                settings = storage.loadSettings()
                val targetPkg = storage.getFloatTargetPackage()
                if (!targetPkg.isNullOrBlank()) {
                    mainHandler.post { triggerNativeFloatAfterHomeLaunch(targetPkg) }
                }
            }
            LauncherStorage.KEY_LOCK_SCREEN_TRIGGER -> {
                mainHandler.post {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        MyBugLog.d("A11Y_FLOAT") { "Executing GLOBAL_ACTION_LOCK_SCREEN" }
                        performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
                    }
                }
            }
            else -> Unit
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        storage = LauncherStorage(this)
        settings = storage.loadSettings()
        refreshPackageCaches()
        storage.prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        MyBugLog.d("A11Y_FLOAT") {
            "onServiceConnected mode=${settings.floatingMode} handleEnabled=${settings.floatingHandleEnabled} pos=${settings.handlePosition}"
        }
    }

    private fun refreshPackageCaches() {
        val now = System.currentTimeMillis()
        if (now - lastCacheRefreshMs < 10_000L && cachedHomePackages.isNotEmpty()) return
        lastCacheRefreshMs = now
        runCatching {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
            cachedImePackages = imm?.enabledInputMethodList?.map { it.packageName }?.toSet().orEmpty()
        }
        runCatching {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            cachedHomePackages = packageManager.queryIntentActivities(homeIntent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .toSet() + packageName
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || isAutomationRunning || isTouchActive) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val eventPkg = event.packageName?.toString()?.takeIf { it.isNotBlank() } ?: return
            val eventClass = event.className?.toString().orEmpty()
            onForegroundPackageEvent(eventPkg, eventClass)
        }
    }

    override fun onInterrupt() {
        mainHandler.post { hideAllOverlays() }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        if (activeInstance === this) {
            activeInstance = null
        }
        if (::storage.isInitialized) {
            storage.prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        }
        mainHandler.removeCallbacksAndMessages(null)
        hideAllOverlays()
    }

    private fun onHomeActivityVisibilityChanged(isHomeVisible: Boolean) {
        if (isAutomationRunning || isTouchActive) return
        if (isHomeVisible) {
            if (currentForegroundApp != null) {
                MyBugLog.d("A11Y_FLOAT") { "MainActivity resumed -> hiding floating handle" }
                currentForegroundApp = null
                updateHandleVisibility(forceRecreate = false)
            }
        }
    }

    /**
     * Fast, zero-IPC foreground package transition handler.
     * Critically ignores our own overlay window events (FrameLayout/LinearLayout belonging to
     * packageName) so attaching or showing the floating handle NEVER triggers a fake "HOME"
     * transition that makes the bar blink or auto-hide!
     */
    private fun onForegroundPackageEvent(detectedAppPkg: String, eventClass: String = "") {
        if (isTransientOverlayPackage(detectedAppPkg, eventClass)) return

        // CRITICAL FIX: Our own floating handle bar & release pill belong to `packageName`
        // and emit TYPE_WINDOW_STATE_CHANGED with className="android.widget.FrameLayout" whenever
        // they appear or become VISIBLE. Only treat `packageName` as Home when it is actually
        // MainActivity (or MainActivity is currently resumed)!
        if (detectedAppPkg == packageName) {
            val isRealHomeActivity = isHomeActivityVisible ||
                eventClass.contains("MainActivity", ignoreCase = true)
            if (!isRealHomeActivity) {
                return
            }
            if (currentForegroundApp != null) {
                MyBugLog.d("A11Y_FLOAT") { "Foreground -> HOME ($detectedAppPkg/$eventClass) from $currentForegroundApp" }
                currentForegroundApp = null
                updateHandleVisibility(forceRecreate = false)
            }
            return
        }

        if (isHomeOrRecentsPackage(detectedAppPkg)) {
            if (currentForegroundApp != null) {
                MyBugLog.d("A11Y_FLOAT") { "Foreground -> HOME/RECENTS ($detectedAppPkg) from $currentForegroundApp" }
                currentForegroundApp = null
                updateHandleVisibility(forceRecreate = false)
            }
            return
        }

        if (currentForegroundApp != detectedAppPkg) {
            MyBugLog.d("A11Y_FLOAT") { "Foreground -> APP ($detectedAppPkg class=$eventClass)" }
            currentForegroundApp = detectedAppPkg
            updateHandleVisibility(forceRecreate = false)
        }
    }

    private fun syncForegroundAppFromWindows() {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return
        try {
            val pkg = root.packageName?.toString()
            val cls = root.className?.toString().orEmpty()
            if (!pkg.isNullOrBlank()) {
                onForegroundPackageEvent(pkg, cls)
            }
        } finally {
            safeRecycleNode(root)
        }
    }

    private fun isTransientOverlayPackage(pkg: String, eventClass: String): Boolean {
        if (pkg == "com.android.systemui" ||
            pkg == "android" ||
            pkg == "com.oplus.smartsidebar" ||
            pkg == "com.coloros.floatassistant" ||
            pkg == "com.oplus.exsystemservice" ||
            pkg == "com.oplus.gesture" ||
            pkg == "com.oplus.screenshot" ||
            pkg == "com.google.android.permissioncontroller" ||
            pkg == "com.android.permissioncontroller"
        ) return true
        if (eventClass.endsWith(".Toast") ||
            eventClass.contains("PopupWindow") ||
            eventClass.contains("InputMethod")
        ) return true
        return pkg in cachedImePackages
    }

    private fun isHomeOrRecentsPackage(pkg: String): Boolean {
        if (pkg == "com.android.launcher" || pkg == "com.coloros.launcher") return true
        return pkg != packageName && pkg in cachedHomePackages
    }

    private fun updateHandleVisibility(forceRecreate: Boolean) {
        if (!settings.floatingHandleEnabled || !Settings.canDrawOverlays(this)) {
            removeReleasePillView()
            removeHandleView()
            return
        }

        if (forceRecreate) {
            removeHandleView()
        }

        val shouldBeInteractive = currentForegroundApp != null && !isAutomationRunning && !isHomeActivityVisible
        if (shouldBeInteractive) {
            setHandleInteractive(true)
        } else {
            removeReleasePillView()
            setHandleInteractive(false)
        }
    }

    /**
     * Switches the handle between active (touchable) and passive (FLAG_NOT_TOUCHABLE + alpha 0)
     * without destroying its surface during App -> Recents swipe animations, eliminating ColorOS
     * Recents "Close all" button jumps. Once settled (>600ms idle), cleanly hides via View.GONE.
     */
    private fun setHandleInteractive(active: Boolean) {
        if (active) {
            mainHandler.removeCallbacks(deferredGoneRunnable)
            val view = handleView
            val params = handleLayoutParams
            if (view == null || params == null) {
                attachHandleView()
                return
            }
            if (view.visibility != View.VISIBLE) {
                view.visibility = View.VISIBLE
            }
            if (!isHandleInteractive) {
                isHandleInteractive = true
                params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                params.alpha = 1f
                view.alpha = 1f
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && view.width > 0 && view.height > 0) {
                    view.systemGestureExclusionRects = listOf(Rect(0, 0, view.width, view.height))
                }
                runCatching { windowManager.updateViewLayout(view, params) }
            }
        } else {
            val view = handleView ?: return
            val params = handleLayoutParams
            if (isHandleInteractive && params != null) {
                isHandleInteractive = false
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                params.alpha = 0f
                view.alpha = 0f
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    view.systemGestureExclusionRects = emptyList()
                }
                runCatching { windowManager.updateViewLayout(view, params) }
            }
            mainHandler.removeCallbacks(deferredGoneRunnable)
            mainHandler.postDelayed(deferredGoneRunnable, 600L)
        }
    }

    private fun hideOverlays() {
        removeReleasePillView()
        setHandleInteractive(false)
    }

    private fun hideOverlaysImmediately() {
        releasePillView?.let { view ->
            runCatching { windowManager.removeViewImmediate(view) }
                .onFailure { runCatching { windowManager.removeView(view) } }
        }
        releasePillView = null
        releasePillCard = null
        setHandleInteractive(false)
    }

    private fun hideAllOverlays() {
        releasePillView?.let { view ->
            runCatching { windowManager.removeViewImmediate(view) }
                .onFailure { runCatching { windowManager.removeView(view) } }
        }
        releasePillView = null
        releasePillCard = null
        removeHandleView()
        removePreviewDotView()
    }

    private fun overlayWindowType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachHandleView() {
        if (handleView != null || !Settings.canDrawOverlays(this)) return

        val pos = settings.handlePosition
        val isHorizontal = pos == HandlePosition.BOTTOM ||
            pos == HandlePosition.BOTTOM_RIGHT ||
            pos == HandlePosition.BOTTOM_LEFT

        val lengthPx = dp(settings.handleSizeDp)
        val touchThicknessPx = dp(if (isHorizontal) 22f else 24f)
        val container = FrameLayout(this)

        // When Invisible Mode is ON, draw ZERO visual bar on screen—100% clean display!
        if (!settings.invisibleHandle) {
            val pillThicknessPx = dp(4.5f)
            val pillLengthPx = (lengthPx * 0.68f).toInt().coerceAtLeast(dp(38f))
            val pill = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(99f).toFloat()
                    val alphaByte = (settings.handleOpacity * 255f).toInt().coerceIn(30, 235)
                    setColor(Color.argb(alphaByte, 248, 250, 252))
                    setStroke(dp(0.8f), Color.argb((alphaByte * 0.65f).toInt(), 18, 22, 30))
                }
            }
            val pillLp = when (pos) {
                HandlePosition.BOTTOM, HandlePosition.BOTTOM_RIGHT, HandlePosition.BOTTOM_LEFT ->
                    FrameLayout.LayoutParams(pillLengthPx, pillThicknessPx).apply {
                        gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
                        bottomMargin = dp(5f)
                    }
                HandlePosition.RIGHT -> FrameLayout.LayoutParams(pillThicknessPx, pillLengthPx).apply {
                    gravity = Gravity.CENTER_VERTICAL or Gravity.END
                    marginEnd = dp(3f)
                }
                HandlePosition.LEFT -> FrameLayout.LayoutParams(pillThicknessPx, pillLengthPx).apply {
                    gravity = Gravity.CENTER_VERTICAL or Gravity.START
                    marginStart = dp(3f)
                }
            }
            container.addView(pill, pillLp)
        }

        // Exclude this tiny gesture strip from Android 10+ System Back/Edge Gestures ONLY when active
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            container.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                if (isHandleInteractive && v.width > 0 && v.height > 0) {
                    v.systemGestureExclusionRects = listOf(Rect(0, 0, v.width, v.height))
                } else {
                    v.systemGestureExclusionRects = emptyList()
                }
            }
        }

        val params = WindowManager.LayoutParams(
            if (isHorizontal) lengthPx else touchThicknessPx,
            if (isHorizontal) touchThicknessPx else lengthPx,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            // Decouple completely from status/navigation bar inset layout frames on Android 11+
            // so ColorOS/Realme UI Recents bottom bar never relayouts or jumps around this overlay!
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = 0
                isFitInsetsIgnoringVisibility = true
            }
            gravity = when (pos) {
                HandlePosition.BOTTOM_RIGHT -> Gravity.BOTTOM or Gravity.END
                HandlePosition.BOTTOM_LEFT -> Gravity.BOTTOM or Gravity.START
                HandlePosition.BOTTOM -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                HandlePosition.RIGHT -> Gravity.END or Gravity.CENTER_VERTICAL
                HandlePosition.LEFT -> Gravity.START or Gravity.CENTER_VERTICAL
            }
            when (pos) {
                HandlePosition.BOTTOM_RIGHT, HandlePosition.BOTTOM_LEFT -> {
                    x = dp(6f)
                    y = 0
                }
                HandlePosition.BOTTOM -> y = 0
                HandlePosition.RIGHT, HandlePosition.LEFT -> y = -dp(56f)
            }
        }

        var startX = 0f
        var startY = 0f
        val thresholdPx = dp(54f).toFloat()

        container.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isTouchActive = true
                    startX = event.rawX
                    startY = event.rawY
                    isArmed = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startX
                    val dy = startY - event.rawY // positive when swiping UP
                    val dragDistance = when (pos) {
                        HandlePosition.BOTTOM_RIGHT -> maxOf(dy, -dx)
                        HandlePosition.BOTTOM_LEFT -> maxOf(dy, dx)
                        HandlePosition.BOTTOM -> dy
                        HandlePosition.RIGHT -> maxOf(-dx, dy)
                        HandlePosition.LEFT -> maxOf(dx, dy)
                    }

                    if (dragDistance > dp(14f)) {
                        ensureReleasePillAttached()
                        val nowArmed = dragDistance >= thresholdPx
                        if (nowArmed != isArmed) {
                            isArmed = nowArmed
                            updateReleasePillVisual(nowArmed)
                            if (nowArmed) {
                                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            }
                        }
                    } else if (abs(dragDistance) < dp(10f) && releasePillView != null) {
                        isArmed = false
                        updateReleasePillVisual(false)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val shouldLaunch = event.actionMasked == MotionEvent.ACTION_UP && isArmed
                    isArmed = false
                    isTouchActive = false
                    removeReleasePillView()
                    if (shouldLaunch) {
                        triggerFloatingWindowForCurrentApp()
                    }
                    true
                }
                else -> false
            }
        }

        runCatching {
            windowManager.addView(container, params)
            handleView = container
            handleLayoutParams = params
            isHandleInteractive = true
        }
    }

    private fun ensureReleasePillAttached() {
        if (releasePillView != null || !Settings.canDrawOverlays(this)) return

        val wrapper = FrameLayout(this).apply {
            setPadding(dp(20f), dp(42f), dp(20f), dp(8f))
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(34f), dp(16f), dp(34f), dp(16f))
            background = createPillBackground(armed = false)
        }

        val iconRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val windowGlyph = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(5f).toFloat()
                setColor(Color.parseColor("#E6FFFFFF"))
            }
        }
        val badgeGlyph = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(3f).toFloat()
                setColor(Color.parseColor("#5CC8FF"))
            }
        }
        val glyphBox = FrameLayout(this).apply {
            addView(windowGlyph, FrameLayout.LayoutParams(dp(22f), dp(24f), Gravity.START or Gravity.BOTTOM))
            addView(badgeGlyph, FrameLayout.LayoutParams(dp(12f), dp(10f), Gravity.END or Gravity.TOP))
        }
        iconRow.addView(glyphBox, LinearLayout.LayoutParams(dp(28f), dp(26f)))

        val titleView = TextView(this).apply {
            text = getString(R.string.floating_release_title)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(8f), 0, 0)
        }

        val subtitleView = TextView(this).apply {
            text = getString(R.string.floating_release_subtitle)
            setTextColor(Color.parseColor("#DCE6F2"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            setPadding(0, dp(2f), 0, 0)
        }

        card.addView(iconRow)
        card.addView(titleView)
        card.addView(subtitleView)
        wrapper.addView(
            card,
            FrameLayout.LayoutParams(
                dp(236f),
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL
            )
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            // Android 12+ requires alpha <= 0.80 on FLAG_NOT_TOUCHABLE overlays for touch pass-through
            alpha = 0.8f
        }

        runCatching {
            windowManager.addView(wrapper, params)
            releasePillView = wrapper
            releasePillCard = card
            card.alpha = 1f
            card.translationY = 0f
        }
    }

    private fun updateReleasePillVisual(armed: Boolean) {
        val card = releasePillCard ?: return
        card.background = createPillBackground(armed)
        val scale = if (armed) 1.05f else 0.98f
        card.scaleX = scale
        card.scaleY = scale
    }

    private fun createPillBackground(armed: Boolean): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(24f).toFloat()
            setColor(
                if (armed) Color.parseColor("#E04A4E57") else Color.parseColor("#CC424242")
            )
            setStroke(
                dp(if (armed) 1.6f else 1f),
                if (armed) Color.parseColor("#E6FFFFFF") else Color.parseColor("#88FFFFFF")
            )
        }
    }

    private fun areSystemAnimationsDisabled(): Boolean {
        return runCatching {
            val cr = contentResolver
            val win = Settings.Global.getFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE, 1f)
            val trans = Settings.Global.getFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f)
            val anim = Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            win == 0f || trans == 0f || anim == 0f
        }.getOrDefault(false)
    }

    private fun triggerFloatingWindowForCurrentApp() {
        val targetPkg = currentForegroundApp ?: return
        hideOverlaysImmediately()

        when (settings.floatingMode) {
            FloatingMode.SMART_RECENTS -> {
                // CRITICAL FIX FOR REALME UI WITH "REMOVE ANIMATIONS" ON:
                // When Android animation scales are 0x, calling GLOBAL_ACTION_RECENTS directly while
                // inside an app causes Realme UI / OplusLauncher Recents to freeze mid-close on release.
                // Going HOME first (or when fastDirectRecents is false) lets OplusLauncher enter Recents
                // cleanly from the settled Home state without ever getting stuck!
                val animationsOff = areSystemAnimationsDisabled()
                val shouldGoHomeFirst = animationsOff || !settings.fastDirectRecents
                runTurboRecentsAutoFloat(
                    useHomeFirst = shouldGoHomeFirst,
                    animationsOff = animationsOff
                )
            }
            FloatingMode.ANDROID_FREEFORM -> {
                performGlobalAction(GLOBAL_ACTION_HOME)
                mainHandler.postDelayed(
                    { FreeformLauncher.launchInFloatingWindow(applicationContext, targetPkg) },
                    if (areSystemAnimationsDisabled()) 90L else 180L
                )
            }
        }
    }

    private fun triggerNativeFloatAfterHomeLaunch(packageName: String) {
        if (isAutomationRunning) {
            MyBugLog.w("A11Y_FLOAT") { "triggerNativeFloatAfterHomeLaunch ignored (already running) pkg=$packageName" }
            return
        }
        currentForegroundApp = packageName
        isAutomationRunning = true
        hideOverlaysImmediately()
        val animationsOff = areSystemAnimationsDisabled()
        val delayMs = if (animationsOff) 260L else 480L
        MyBugLog.d("A11Y_FLOAT") { "triggerNativeFloatAfterHomeLaunch pkg=$packageName animOff=$animationsOff delay=${delayMs}ms" }
        mainHandler.postDelayed({
            runTurboRecentsAutoFloat(useHomeFirst = true, animationsOff = animationsOff)
        }, delayMs)
    }

    /**
     * Turbo Event-Driven Smart Recents Auto-Float:
     * - Automatically adapts timing for both normal animations and Remove Animations (0x scale).
     * - Polls every 40-50ms for the 3-dot button and "Floating window" menu item so Realme UI's
     *   native floating window opens cleanly without getting stuck in Recents.
     */
    private fun runTurboRecentsAutoFloat(useHomeFirst: Boolean, animationsOff: Boolean) {
        isAutomationRunning = true
        hideOverlaysImmediately()
        MyBugLog.d("A11Y_FLOAT") { "runTurboRecentsAutoFloat useHomeFirst=$useHomeFirst animOff=$animationsOff" }

        if (useHomeFirst) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            val homeSettleDelay = if (animationsOff) 95L else 210L
            mainHandler.postDelayed({
                performGlobalAction(GLOBAL_ACTION_RECENTS)
                pollAndClickMoreButton(elapsedMs = 0L, animationsOff = animationsOff)
            }, homeSettleDelay)
        } else {
            performGlobalAction(GLOBAL_ACTION_RECENTS)
            pollAndClickMoreButton(elapsedMs = 0L, animationsOff = animationsOff)
        }
    }

    private fun pollAndClickMoreButton(elapsedMs: Long, animationsOff: Boolean) {
        val maxWait = if (animationsOff) {
            settings.recentsDelayMs.toLong().coerceIn(120L, 420L)
        } else {
            settings.recentsDelayMs.toLong().coerceIn(160L, 850L)
        }
        val step = if (elapsedMs == 0L) (if (animationsOff) 85L else 140L) else 45L
        mainHandler.postDelayed({
            val nextElapsed = elapsedMs + step
            val clickedNode = tryClickRecentsMoreButton()
            when {
                clickedNode -> {
                    MyBugLog.d("A11Y_FLOAT") { "Clicked Recents 3-dot node at ${nextElapsed}ms" }
                    pollAndClickFloatingOption(attempt = 0, animationsOff = animationsOff)
                }
                nextElapsed >= maxWait -> {
                    // Fallback coordinate tap on the 3-dot button
                    val dm = resources.displayMetrics
                    val tapX = dm.widthPixels * settings.fallbackTapXPercent
                    val tapY = dm.heightPixels * settings.fallbackTapYPercent
                    MyBugLog.w("A11Y_FLOAT") { "3-dot node not found after ${nextElapsed}ms -> fallback tap (${tapX.toInt()},${tapY.toInt()})" }
                    dispatchTapGesture(tapX, tapY)
                    pollAndClickFloatingOption(attempt = 0, animationsOff = animationsOff)
                }
                else -> pollAndClickMoreButton(nextElapsed, animationsOff)
            }
        }, step)
    }

    private fun pollAndClickFloatingOption(attempt: Int, animationsOff: Boolean) {
        val delay = if (attempt == 0) (if (animationsOff) 75L else 125L) else 50L
        mainHandler.postDelayed({
            val clicked = tryClickFloatingMenuItem()
            when {
                clicked -> {
                    MyBugLog.d("A11Y_FLOAT") { "Clicked Floating Window menu item on attempt=$attempt" }
                    isAutomationRunning = false
                    mainHandler.postDelayed({ syncForegroundAppFromWindows() }, 350L)
                }
                attempt == 4 -> {
                    // Fallback tap for Realme UI / ColorOS when Recents popup hides Accessibility nodes.
                    val dm = resources.displayMetrics
                    val menuX = dm.widthPixels * (settings.fallbackTapXPercent - 0.17f).coerceIn(0.42f, 0.72f)
                    val menuY = dm.heightPixels * (settings.fallbackTapYPercent + 0.12f).coerceIn(0.20f, 0.42f)
                    MyBugLog.w("A11Y_FLOAT") { "Floating menu node missing at attempt=4 -> fallback tap (${menuX.toInt()},${menuY.toInt()})" }
                    dispatchTapGesture(menuX, menuY)
                    isAutomationRunning = false
                    mainHandler.postDelayed({ syncForegroundAppFromWindows() }, 400L)
                }
                attempt < 8 -> pollAndClickFloatingOption(attempt + 1, animationsOff)
                else -> {
                    MyBugLog.w("A11Y_FLOAT") { "Floating menu item timed out after 8 attempts" }
                    isAutomationRunning = false
                    mainHandler.postDelayed({ syncForegroundAppFromWindows() }, 350L)
                }
            }
        }, delay)
    }

    private fun collectActiveRoots(): List<AccessibilityNodeInfo> {
        val roots = mutableListOf<AccessibilityNodeInfo>()
        runCatching {
            windows?.forEach { window ->
                window.root?.let { roots.add(it) }
            }
        }
        if (roots.isEmpty()) {
            rootInActiveWindow?.let { roots.add(it) }
        }
        return roots
    }

    private fun tryClickRecentsMoreButton(): Boolean {
        val dm = resources.displayMetrics
        val screenW = dm.widthPixels.toFloat().coerceAtLeast(1f)
        val screenH = dm.heightPixels.toFloat().coerceAtLeast(1f)
        val preferredX = screenW * settings.fallbackTapXPercent
        val preferredY = screenH * settings.fallbackTapYPercent

        val keywords = listOf("more", "menu", "option", "three", "overflow")
        val candidates = mutableListOf<Pair<AccessibilityNodeInfo, Float>>()
        val visited = mutableListOf<AccessibilityNodeInfo>()

        val roots = collectActiveRoots()
        try {
            for (root in roots) {
                traverseNodes(root, visited) { node ->
                    val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
                    val text = node.text?.toString()?.lowercase().orEmpty()
                    val viewId = node.viewIdResourceName?.lowercase().orEmpty()

                    val matches = keywords.any { kw ->
                        desc.contains(kw) || text.contains(kw) || viewId.contains(kw)
                    }
                    if (matches && node.isVisibleToUser) {
                        val rect = Rect()
                        node.getBoundsInScreen(rect)
                        val cx = rect.exactCenterX()
                        val cy = rect.exactCenterY()
                        if (rect.width() > 8 && rect.height() > 8 &&
                            cy in (screenH * 0.08f)..(screenH * 0.28f) &&
                            cx in (screenW * 0.56f)..(screenW * 0.90f)
                        ) {
                            val dist = hypot(cx - preferredX, cy - preferredY)
                            candidates.add(node to dist)
                        }
                    }
                }
            }

            val best = candidates.minByOrNull { it.second }?.first ?: return false
            return clickNodeOrClickableParent(best)
        } finally {
            visited.forEach { safeRecycleNode(it) }
            roots.forEach { root -> if (root !in visited) safeRecycleNode(root) }
        }
    }

    private fun tryClickFloatingMenuItem(): Boolean {
        val keywords = listOf("floating window", "flexible window", "mini window", "float", "ভাসমান")
        val roots = collectActiveRoots()
        val visited = mutableListOf<AccessibilityNodeInfo>()
        try {
            for (root in roots) {
                var matched: AccessibilityNodeInfo? = null
                traverseNodes(root, visited) { node ->
                    if (matched != null) return@traverseNodes
                    val text = node.text?.toString()?.lowercase().orEmpty()
                    val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
                    if (keywords.any { kw -> text.contains(kw) || desc.contains(kw) }) {
                        matched = node
                    }
                }
                val target = matched
                if (target != null && clickNodeOrClickableParent(target)) {
                    return true
                }
            }
            return false
        } finally {
            visited.forEach { safeRecycleNode(it) }
            roots.forEach { root -> if (root !in visited) safeRecycleNode(root) }
        }
    }

    private fun clickNodeOrClickableParent(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        val parentsToRecycle = mutableListOf<AccessibilityNodeInfo>()
        var depth = 0
        try {
            while (current != null && depth < 6) {
                if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
                val parent = current.parent
                if (parent != null) {
                    parentsToRecycle.add(parent)
                }
                current = parent
                depth++
            }
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (!rect.isEmpty) {
                dispatchTapGesture(rect.exactCenterX(), rect.exactCenterY())
                return true
            }
            return false
        } finally {
            parentsToRecycle.forEach { safeRecycleNode(it) }
        }
    }

    private fun traverseNodes(
        root: AccessibilityNodeInfo?,
        visited: MutableList<AccessibilityNodeInfo>,
        visitor: (AccessibilityNodeInfo) -> Unit
    ) {
        if (root == null) return
        val stack = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        stack.addLast(root to 0)
        var count = 0
        while (stack.isNotEmpty() && count < MAX_A11Y_TRAVERSE_NODES) {
            val (node, depth) = stack.removeLast()
            visited.add(node)
            count++
            visitor(node)
            if (depth >= MAX_A11Y_TRAVERSE_DEPTH) continue
            for (i in (node.childCount - 1) downTo 0) {
                node.getChild(i)?.let { child ->
                    stack.addLast(child to (depth + 1))
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun safeRecycleNode(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            runCatching { node.recycle() }
        }
    }

    private fun dispatchTapGesture(x: Float, y: Float) {
        val path = Path().apply {
            moveTo(x.coerceAtLeast(1f), y.coerceAtLeast(1f))
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 45L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        runCatching { dispatchGesture(gesture, null, null) }
    }

    private fun showLivePreviewTapDot() {
        removePreviewDotView()
        if (!Settings.canDrawOverlays(this)) return

        val dm = resources.displayMetrics
        val dotSize = dp(38f)
        val targetX = (dm.widthPixels * settings.fallbackTapXPercent - dotSize / 2f).toInt()
        val targetY = (dm.heightPixels * settings.fallbackTapYPercent - dotSize / 2f).toInt()

        val outer = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#555CC8FF"))
                setStroke(dp(2f), Color.parseColor("#FF5CC8FF"))
            }
        }
        val centerDot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            }
        }
        outer.addView(centerDot, FrameLayout.LayoutParams(dp(8f), dp(8f), Gravity.CENTER))

        val params = WindowManager.LayoutParams(
            dotSize,
            dotSize,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = targetX
            y = targetY
            // Android 12+ requires alpha <= 0.80 on FLAG_NOT_TOUCHABLE overlays for touch pass-through
            alpha = 0.8f
        }

        runCatching {
            windowManager.addView(outer, params)
            previewDotView = outer
            mainHandler.postDelayed({ removePreviewDotView() }, 3500L)
        }
    }

    private fun removeHandleView() {
        mainHandler.removeCallbacks(deferredGoneRunnable)
        handleView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        handleView = null
        handleLayoutParams = null
        isHandleInteractive = false
    }

    private fun removeReleasePillView() {
        releasePillView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        releasePillView = null
        releasePillCard = null
    }

    private fun removePreviewDotView() {
        previewDotView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        previewDotView = null
    }

    private fun dp(value: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            resources.displayMetrics
        ).toInt()
    }

    companion object {
        private const val MAX_A11Y_TRAVERSE_DEPTH = 18
        private const val MAX_A11Y_TRAVERSE_NODES = 250

        @Volatile
        private var isHomeActivityVisible: Boolean = false

        @Volatile
        private var activeInstance: FloatingWindowAccessibilityService? = null

        fun notifyHomeVisibility(visible: Boolean) {
            isHomeActivityVisible = visible
            val svc = activeInstance ?: return
            svc.mainHandler.post { svc.onHomeActivityVisibilityChanged(visible) }
        }
    }
}
