# AeroLauncher R8 / ProGuard size-optimized rules (< 3.5MB target).
# Note: MyBugLog already gates on BuildConfig.DEBUG, so R8 strips all debug logs
# automatically in release builds while keeping them intact in debug builds.

-optimizationpasses 5
-allowaccessmodification
-repackageclasses 'a'

# Keep Android manifest components & ViewModel entry points
-keep public class com.example.MainActivity { *; }
-keep public class com.example.AeroLauncherApp { *; }
-keep public class com.example.service.FloatingWindowAccessibilityService { *; }
-keep public class com.example.service.AeroNotificationListenerService { *; }
-keep public class com.example.viewmodel.LauncherViewModel {
    public <init>(android.app.Application);
}

# Keep reflection target for notification shade expansion
-keepclassmembers class android.app.StatusBarManager {
    public void expandNotificationsPanel();
}
