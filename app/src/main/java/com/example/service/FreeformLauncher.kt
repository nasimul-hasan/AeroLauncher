package com.example.service

import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import com.example.data.SystemPermissionStatus
import com.example.util.MyBugLog

/**
 * Launches any installed app in Android Freeform / Floating Window mode without Root or Shizuku.
 * Injects "android.activity.windowingMode" = 5 and "android.activity.launchBounds" directly into
 * the ActivityOptions Bundle to bypass Android 12/13+ hidden API reflection restrictions, while
 * also including the ColorOS / Realme UI multi-window flag (0x00000800).
 */
object FreeformLauncher {

    const val WINDOWING_MODE_FREEFORM = 5
    const val COLOROS_MULTI_WINDOW_FLAG = 0x00000800
    private const val KEY_LAUNCH_WINDOWING_MODE = "android.activity.windowingMode"
    private const val KEY_LAUNCH_BOUNDS = "android.activity.launchBounds"

    @SuppressLint("PrivateApi", "WrongConstant")
    fun launchInFloatingWindow(context: Context, packageName: String): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent == null) {
            MyBugLog.w("FLOAT") { "FreeformLauncher: no launchIntent for pkg=$packageName" }
            Toast.makeText(context, "Cannot open app in floating window", Toast.LENGTH_SHORT).show()
            return false
        }

        launchIntent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                COLOROS_MULTI_WINDOW_FLAG
        )

        val bounds = computeFloatingBounds(context)
        val options = ActivityOptions.makeBasic()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            options.launchBounds = bounds
        }

        // Reflection only on pre-Android 12 (API < 31) so Android 12-16 never log hiddenapi denied
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            runCatching {
                val method = ActivityOptions::class.java.getMethod(
                    "setLaunchWindowingMode",
                    Int::class.javaPrimitiveType
                )
                method.invoke(options, WINDOWING_MODE_FREEFORM)
            }.onFailure { err ->
                MyBugLog.w("FLOAT") { "FreeformLauncher reflection failed sdk=${Build.VERSION.SDK_INT}: ${err.message}" }
            }
        }

        // Direct Bundle injection works cleanly on Android 12-16 without triggering hiddenapi blocks
        val bundle: Bundle = options.toBundle() ?: Bundle()
        bundle.putInt(KEY_LAUNCH_WINDOWING_MODE, WINDOWING_MODE_FREEFORM)
        bundle.putParcelable(KEY_LAUNCH_BOUNDS, bounds)

        MyBugLog.d("FLOAT") {
            "FreeformLauncher startActivity pkg=$packageName sdk=${Build.VERSION.SDK_INT} bounds=$bounds"
        }

        return runCatching {
            context.startActivity(launchIntent, bundle)
            true
        }.getOrElse { err ->
            MyBugLog.w("FLOAT") { "FreeformLauncher bundle start failed pkg=$packageName err=${err.message} -> plain fallback" }
            runCatching {
                context.startActivity(launchIntent)
                true
            }.getOrDefault(false)
        }
    }

    private fun computeFloatingBounds(context: Context): Rect {
        val dm = context.resources.displayMetrics
        val screenW = dm.widthPixels.coerceAtLeast(720)
        val screenH = dm.heightPixels.coerceAtLeast(1280)

        val windowW = (screenW * 0.72f).toInt()
        val windowH = (screenH * 0.54f).toInt()
        val horizontalMargin = (screenW - windowW) / 2
        val topMargin = (screenH * 0.14f).toInt()

        val left = horizontalMargin.coerceAtLeast(24)
        val right = (left + windowW).coerceAtMost(screenW - 24)
        val bottom = (topMargin + windowH).coerceAtMost(screenH - 48)
        return Rect(left, topMargin, right, bottom)
    }

    fun hasOverlayPermission(context: Context): Boolean {
        return Settings.canDrawOverlays(context)
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            ?: return false
        val expectedComponent = ComponentName(context, FloatingWindowAccessibilityService::class.java)
        val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        if (enabledServices.any {
                it.resolveInfo?.serviceInfo?.let { si ->
                    si.packageName == expectedComponent.packageName &&
                        si.name == expectedComponent.className
                } == true
            }
        ) {
            return true
        }
        val flatSetting = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        return containsEnabledComponent(flatSetting, expectedComponent)
    }

    fun isFreeformFeatureSupported(context: Context): Boolean {
        return context.packageManager.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)
    }

    fun isFreeformDeveloperSettingEnabled(context: Context): Boolean {
        return runCatching {
            Settings.Global.getInt(context.contentResolver, "enable_freeform_support", 0) == 1 ||
                Settings.Global.getInt(context.contentResolver, "force_resizable_activities", 0) == 1
        }.getOrDefault(false)
    }

    fun isDefaultHomeLauncher(context: Context): Boolean {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
        }
        val resolved = context.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == context.packageName
    }

    fun hasNotificationListenerPermission(context: Context): Boolean {
        val flat = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ).orEmpty()
        val expected = ComponentName(context, AeroNotificationListenerService::class.java)
        return containsEnabledComponent(flat, expected)
    }

    private fun containsEnabledComponent(flatList: String, expected: ComponentName): Boolean {
        if (flatList.isBlank()) return false
        return flatList.split(':').any { rawEntry ->
            val parsed = ComponentName.unflattenFromString(rawEntry.trim())
            parsed != null &&
                parsed.packageName == expected.packageName &&
                parsed.className == expected.className
        }
    }

    fun queryPermissionStatus(context: Context): SystemPermissionStatus {
        return SystemPermissionStatus(
            hasOverlayPermission = hasOverlayPermission(context),
            isAccessibilityEnabled = isAccessibilityServiceEnabled(context),
            isFreeformFeatureSupported = isFreeformFeatureSupported(context),
            isFreeformDeveloperSettingEnabled = isFreeformDeveloperSettingEnabled(context),
            isDefaultHome = isDefaultHomeLauncher(context),
            hasNotificationListenerPermission = hasNotificationListenerPermission(context)
        )
    }

    fun openNotificationListenerSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun openOverlayPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.fromParts("package", context.packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun openDefaultHomeSettings(context: Context) {
        val intent = Intent(Settings.ACTION_HOME_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun openDeveloperOptions(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
    }
}
