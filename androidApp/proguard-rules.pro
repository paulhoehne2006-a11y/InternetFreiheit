# R8 rules for the release build. Libraries (Room, Hilt, WorkManager, kotlinx.serialization,
# Navigation) ship their own consumer rules; these cover what is specific to this app.

# Keep line numbers for readable crash reports, but hide the source file names.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Strip verbose, debug and info logs from release builds.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# kotlinx.serialization: keep reflection entry points for @Serializable types
# (stored security state, settings, remote payloads, navigation routes) while
# allowing class obfuscation where safe.
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-if @kotlinx.serialization.Serializable class com.example.internet_freiheit.**
-keep,allowobfuscation,allowshrinking class <1>
-keepclassmembers @kotlinx.serialization.Serializable class com.example.internet_freiheit.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class com.example.internet_freiheit.**$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}

# Enum resolved by name via PinSetupMode.valueOf(...) in navigation routes.
-keep enum com.example.internet_freiheit.ui.navigation.PinSetupMode {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Components referenced from the manifest or system settings by name.
-keep class com.example.internet_freiheit.service.GuardAccessibilityService
-keep class com.example.internet_freiheit.receiver.ParentDeviceAdminReceiver
