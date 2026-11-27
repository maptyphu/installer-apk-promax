# Proguard rules for Universal Installer
-keepattributes *Annotation*
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}
