# AeroLauncher R8 / ProGuard size-optimized production rules (< 3.5MB target).
-optimizationpasses 5
-allowaccessmodification
-repackageclasses 'a'

# Strip all verbose & debug logging calls in Release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}

# Keep Android manifest components & ViewModel entry points
-keep public class com.example.MainActivity { *; }
-keep public class com.example.PinShortcutActivity { *; }
-keep public class com.example.AeroLauncherApp { *; }
-keep public class com.example.service.FloatingWindowAccessibilityService { *; }
-keep public class com.example.service.AeroNotificationListenerService { *; }
-keep public class com.example.viewmodel.LauncherViewModel {
    public <init>(android.app.Application);
}

# Keep JSON backup/restore data models & enum valueOf/values lookups
-keep class com.example.data.LauncherSettings { *; }
-keep class com.example.data.PersistedLayout { *; }
-keep class com.example.data.DesktopItem { *; }
-keep class com.example.data.DesktopItem$* { *; }
-keep class com.example.data.AppEntry { *; }
-keep class com.example.data.AppShortcutItem { *; }
-keep class com.example.data.IconPackInfo { *; }
-keepclassmembers enum com.example.data.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep AppWidgetHost, custom AppWidgetHostView, and WidgetController hooks
-keep class com.example.widgets.** { *; }
-keep class * extends android.appwidget.AppWidgetHost { *; }
-keep class * extends android.appwidget.AppWidgetHostView { *; }

# Keep reflection target for notification shade expansion
-keepclassmembers class android.app.StatusBarManager {
    public void expandNotificationsPanel();
}
