-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class sondy.fasite.bluebridge.network.dto.**$$serializer { *; }
-keepclassmembers class sondy.fasite.bluebridge.network.dto.** {
    *** Companion;
}
-keepclasseswithmembers class sondy.fasite.bluebridge.network.dto.** {
    kotlinx.serialization.KSerializer serializer(...);
}
