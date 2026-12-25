# ProGuard rules for ScrollGuard / Semestra (com.scrollguard.focus)
# Add project-specific ProGuard rules here.

# Keep the entry point Activity and all Android components so reflection/intents work.
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Application
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.content.ContentProvider
-keep public class * extends android.accessibilityservice.AccessibilityService
-keep public class * extends android.appwidget.AppWidgetProvider
-keep public class * extends android.app.admin.DeviceAdminReceiver

# Keep R class and BuildConfig
-keep class com.scrollguard.focus.R { *; }
-keep class com.scrollguard.focus.BuildConfig { *; }

# Keep native methods
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep setters in Views for animations / data binding
-keepclassmembers class * extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# Keep WebView JavaScript interfaces if any
# -keepclassmembers class * extends android.webkit.WebView {
#     public <init>(android.content.Context);
#     public <init>(android.content.Context, android.util.AttributeSet);
#     public <init>(android.content.Context, android.util.AttributeSet, int);
# }

# Preserve enum values and Class.forName lookups used in preference keys
-keep class com.scrollguard.focus.Prefs { *; }
-keep class com.scrollguard.focus.FocusEngine { *; }

# R8: keep method names accessed via reflection
-keepnames class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator *;
}

# Suppress warnings for unused references in older support artifacts
-dontwarn androidx.**
-dontwarn com.google.android.**
