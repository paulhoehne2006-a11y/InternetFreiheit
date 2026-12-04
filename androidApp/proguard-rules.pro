# R8 rules for the release build. Libraries (Room, Hilt, WorkManager, kotlinx.serialization,
# Navigation) ship their own consumer rules; these cover what is specific to this app.

# Keep line numbers for readable crash reports, but hide the source file names.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# kotlinx.serialization: the generated serializers of @Serializable classes are looked up
# reflectively through their companion (stored security state, settings, navigation routes).
-keepattributes *Annotation*, InnerClasses
-keepclassmembers @kotlinx.serialization.Serializable class com.example.internet_freiheit.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class com.example.internet_freiheit.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Components referenced from the manifest or system settings by name.
-keep class com.example.internet_freiheit.service.GuardAccessibilityService
-keep class com.example.internet_freiheit.receiver.ParentDeviceAdminReceiver
