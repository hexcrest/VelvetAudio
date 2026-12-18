# VelvetAudio ProGuard / R8 Rules
-keepattributes *Annotation*
-keepattributes Signature
-keepattributes InnerClasses

# Kotlinx Serialization
-keepclassmembers class kotlinx.serialization.json.** { *; }
-keepattributes SourceFile,LineNumberTable
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Media3
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Ktor
-keep class io.ktor.** { *; }
-dontwarn io.ktor.**
-dontwarn kotlinx.atomicfu.**

# Hilt
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }

# NewPipeExtractor & Rhino
-keep class org.schabi.newpipe.** { *; }
-keep class org.mozilla.javascript.** { *; }
-dontwarn org.mozilla.javascript.**
-dontwarn javax.script.**
