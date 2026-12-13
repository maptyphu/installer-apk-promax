# Proguard rules for Universal Installer
-keepattributes *Annotation*
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Keep Shizuku UserService & AIDL interfaces for release builds
-keep class com.universal.installer.shizuku.** { *; }
-keep class rikka.shizuku.** { *; }
