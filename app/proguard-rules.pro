# Sondy Android R8 / ProGuard Rules
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,InnerClasses,Signature,EnclosingMethod

# Kotlinx Serialization (preserve @Serializable DTOs, Companions & generated $serializer classes)
-keep,includedescriptorclasses class sondy.fasite.bluebridge.network.** { *; }
-keep,includedescriptorclasses class sondy.fasite.bluebridge.coreengine.** { *; }
-keep class de.sciss.jump3r.** { *; }
-dontwarn javax.sound.**
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class *$$serializer { *; }
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}

-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
