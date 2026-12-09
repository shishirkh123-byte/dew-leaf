# DewLeaf Release Obfuscation & Protection Rules

# Hide original source file names and strip debug/verbose logs in release APKs
-renamesourcefileattribute SourceFile
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Keep AndroidManifest entry points (Activity, BroadcastReceivers, FileProvider)
-keep public class com.example.MainActivity
-keep public class com.example.namaz.NamazAlarmReceiver
-keep public class com.example.namaz.BootReceiver
-keep public class com.example.update.AppUpdateCheckReceiver
-keep class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}

# Keep Room database schema & entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class com.example.data.local.** { *; }
-keep @androidx.room.Dao interface com.example.data.local.** { *; }

# Keep Android WebView JavaScript/CustomView bridges if present
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Prevent R8 warnings on optional JVM/OkHttp/Firebase annotations
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
