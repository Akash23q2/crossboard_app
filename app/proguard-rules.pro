# Production R8 / ProGuard rules for CrossBoard

# Preserve stack trace line numbers while obfuscating class/method names
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Strip verbose and debug logs in production release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}

# Keep Android entry points and components referenced from Manifest
-keep public class com.example.MainActivity { *; }
-keep public class com.example.ui.TransparentClipboardReaderActivity { *; }
-keep public class com.example.service.CrossBoardServerService { *; }
-keep public class com.example.service.CrossBoardNotificationListenerService { *; }
-keep public class com.example.service.ClipboardActionReceiver { *; }

# Keep CrossBoard data models
-keep class com.example.data.** { *; }

# OkHttp optional platform/TLS references
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
