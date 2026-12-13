package com.example.widgets

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.DeadSystemException
import android.os.SystemClock
import android.os.TransactionTooLargeException
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.geometry.Offset
import com.example.util.MyBugLog
import java.util.concurrent.Executors
import kotlin.math.hypot

const val WIDGET_HOST_ID = 1024
private const val REQ_CONFIGURE = 4242
private const val REQ_RECONFIGURE = 4243

class LongPressHostView(ctx: Context) : AppWidgetHostView(ctx) {
    var lastReportedSize: Pair<Float, Float>? = null
    var onPressHoldChange: ((Boolean) -> Unit)? = null
    var onLongPressStart: ((touchOffsetInWidget: Offset, rawPos: Offset) -> Unit)? = null
    var onDragMove: ((rawDelta: Offset) -> Unit)? = null
    var onDragFinish: (() -> Unit)? = null
    var onLongPressRelease: (() -> Unit)? = null

    private var fired = false
    private var dragging = false
    private var downX = 0f
    private var downY = 0f
    private var downRawX = 0f
    private var downRawY = 0f

    private val longPressRunnable = Runnable {
        if (!isAttachedToWindow) return@Runnable
        fired = true
        dragging = false
        parent?.requestDisallowInterceptTouchEvent(true)
        onPressHoldChange?.invoke(true)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        val now = SystemClock.uptimeMillis()
        val cancelEvent = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, downX, downY, 0)
        super.dispatchTouchEvent(cancelEvent)
        cancelEvent.recycle()

        MyBugLog.d("WIDGET") { "LongPressHostView longPress widgetId=$appWidgetId down=($downX,$downY)" }
        onLongPressStart?.invoke(Offset(downX, downY), Offset(downRawX, downRawY))
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                removeCallbacks(longPressRunnable)
                fired = false
                dragging = false
                downX = ev.x
                downY = ev.y
                downRawX = ev.rawX
                downRawY = ev.rawY
                val timeout = (ViewConfiguration.getLongPressTimeout() * 0.75f).toLong()
                postDelayed(longPressRunnable, timeout)
                super.dispatchTouchEvent(ev)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.rawX - downRawX
                val dy = ev.rawY - downRawY
                val dist = hypot(dx, dy)
                if (!fired) {
                    if (dist > slop) {
                        removeCallbacks(longPressRunnable)
                    }
                    return super.dispatchTouchEvent(ev)
                }
                parent?.requestDisallowInterceptTouchEvent(true)
                if (!dragging && dist > slop * 0.4f) {
                    dragging = true
                    MyBugLog.d("WIDGET") { "LongPressHostView dragStart widgetId=$appWidgetId" }
                }
                if (dragging) {
                    onDragMove?.invoke(Offset(dx, dy))
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressRunnable)
                if (fired) {
                    parent?.requestDisallowInterceptTouchEvent(false)
                    onPressHoldChange?.invoke(false)
                    val wasDragging = dragging
                    fired = false
                    dragging = false
                    if (wasDragging) {
                        MyBugLog.d("WIDGET") { "LongPressHostView dragFinish widgetId=$appWidgetId" }
                        onDragFinish?.invoke()
                    } else {
                        onLongPressRelease?.invoke()
                    }
                    return true
                }
                return super.dispatchTouchEvent(ev)
            }
        }
        return super.dispatchTouchEvent(ev)
    }
}

/**
 * Ported from forkyhome-launcher's ResetSafeWidgetHost:
 * Safely catches DeadSystemException, TransactionTooLargeException, and binder RuntimeExceptions
 * in startListening()/stopListening() so system-server hiccups on Android 13-16 never crash the launcher.
 */
class ResetSafeWidgetHost(ctx: Context) : AppWidgetHost(ctx, WIDGET_HOST_ID) {
    override fun onCreateView(
        context: Context,
        appWidgetId: Int,
        appWidget: AppWidgetProviderInfo?,
    ): AppWidgetHostView = LongPressHostView(context)

    override fun startListening() {
        try {
            super.startListening()
            MyBugLog.d("WIDGET") { "ResetSafeWidgetHost.startListening() ok" }
        } catch (e: RuntimeException) {
            val cause = e.cause
            if (cause is DeadSystemException || cause is TransactionTooLargeException) {
                MyBugLog.w("WIDGET") { "ResetSafeWidgetHost.startListening() swallowed ${cause.javaClass.simpleName}" }
            } else {
                MyBugLog.w("WIDGET") { "ResetSafeWidgetHost.startListening() caught ${e.javaClass.simpleName}: ${e.message}" }
            }
        }
    }

    override fun stopListening() {
        try {
            super.stopListening()
            MyBugLog.d("WIDGET") { "ResetSafeWidgetHost.stopListening() ok" }
        } catch (e: RuntimeException) {
            MyBugLog.w("WIDGET") { "ResetSafeWidgetHost.stopListening() caught ${e.javaClass.simpleName}: ${e.message}" }
        }
    }
}

class WidgetController(
    private val activity: ComponentActivity,
    private val onAdded: (id: Int, info: AppWidgetProviderInfo) -> Unit,
) {
    val host = ResetSafeWidgetHost(activity.applicationContext)
    val manager: AppWidgetManager = AppWidgetManager.getInstance(activity)
    private val viewCache = HashMap<Int, LongPressHostView>()
    private val hostExecutor = Executors.newSingleThreadExecutor()

    fun startListeningAsync() {
        hostExecutor.execute {
            runCatching { host.startListening() }
                .onFailure { MyBugLog.w("WIDGET") { "startListeningAsync failed: ${it.message}" } }
        }
    }

    fun stopListeningAsync() {
        hostExecutor.execute {
            runCatching { host.stopListening() }
                .onFailure { MyBugLog.w("WIDGET") { "stopListeningAsync failed: ${it.message}" } }
        }
    }

    private var pendingId = -1
    private var pendingInfo: AppWidgetProviderInfo? = null

    fun getOrCreateView(ctx: Context, appWidgetId: Int): LongPressHostView {
        val cached = viewCache[appWidgetId]
        if (cached != null) {
            (cached.parent as? android.view.ViewGroup)?.removeView(cached)
            return cached
        }
        val info = manager.getAppWidgetInfo(appWidgetId)
        val created = (host.createView(ctx, appWidgetId, info) as LongPressHostView).apply {
            clipToPadding = false
        }
        viewCache[appWidgetId] = created
        MyBugLog.d("WIDGET") { "Created AppWidgetHostView id=$appWidgetId provider=${info?.provider}" }
        return created
    }

    private val bindLauncher =
        activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            MyBugLog.d("WIDGET") { "bindLauncher result=${r.resultCode} pendingId=$pendingId" }
            if (r.resultCode == Activity.RESULT_OK) configureOrFinish() else cancel()
        }

    fun request(info: AppWidgetProviderInfo) {
        cancel()
        pendingInfo = info
        pendingId = host.allocateAppWidgetId()
        MyBugLog.d("WIDGET") { "request widget id=$pendingId provider=${info.provider}" }
        if (manager.bindAppWidgetIdIfAllowed(pendingId, info.provider)) {
            configureOrFinish()
        } else {
            bindLauncher.launch(
                Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingId)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            )
        }
    }

    fun canReconfigure(appWidgetId: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val info = manager.getAppWidgetInfo(appWidgetId) ?: return false
        return info.configure != null &&
            (info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE) != 0
    }

    fun reconfigure(appWidgetId: Int) {
        val info = manager.getAppWidgetInfo(appWidgetId) ?: return
        if (info.configure != null) {
            MyBugLog.d("WIDGET") { "reconfigure widget id=$appWidgetId" }
            runCatching {
                host.startAppWidgetConfigureActivityForResult(activity, appWidgetId, 0, REQ_RECONFIGURE, null)
            }.onFailure {
                MyBugLog.w("WIDGET") { "reconfigure failed id=$appWidgetId err=${it.message}" }
            }
        }
    }

    private fun configureOrFinish() {
        val info = pendingInfo ?: return
        val isOptional = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0
        if (info.configure != null && !isOptional) {
            runCatching {
                host.startAppWidgetConfigureActivityForResult(activity, pendingId, 0, REQ_CONFIGURE, null)
            }.onFailure {
                MyBugLog.w("WIDGET") { "configure activity failed id=$pendingId -> finishing anyway" }
                finish()
            }
        } else {
            finish()
        }
    }

    fun onActivityResult(requestCode: Int, resultCode: Int) {
        if (requestCode == REQ_RECONFIGURE) return
        if (requestCode != REQ_CONFIGURE) return
        MyBugLog.d("WIDGET") { "configure result=$resultCode pendingId=$pendingId" }
        if (resultCode == Activity.RESULT_OK) finish() else cancel()
    }

    private fun finish() {
        val info = pendingInfo ?: return
        val id = pendingId
        pendingId = -1
        pendingInfo = null
        onAdded(id, info)
    }

    private fun cancel() {
        if (pendingId != -1) {
            MyBugLog.d("WIDGET") { "cancel pending widget id=$pendingId" }
            runCatching { host.deleteAppWidgetId(pendingId) }
        }
        pendingId = -1
        pendingInfo = null
    }

    fun delete(id: Int) {
        MyBugLog.d("WIDGET") { "delete widget id=$id" }
        viewCache.remove(id)?.let { v ->
            (v.parent as? android.view.ViewGroup)?.removeView(v)
        }
        runCatching { host.deleteAppWidgetId(id) }
    }

    fun destroy() {
        cancel()
        viewCache.values.forEach { v ->
            v.onPressHoldChange = null
            v.onLongPressStart = null
            v.onDragMove = null
            v.onDragFinish = null
            v.onLongPressRelease = null
            (v.parent as? android.view.ViewGroup)?.removeView(v)
        }
        viewCache.clear()
        runCatching { host.stopListening() }
        hostExecutor.shutdownNow()
    }
}
