# Sondy Android R8 / ProGuard Rules
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,InnerClasses

-keepclassmembers class * {
    @kotlinx.serialization.Serializable *;
}
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
