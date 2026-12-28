# Keep kotlinx.serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.lifecamera.app.data.**$$serializer { *; }
-keepclassmembers class com.lifecamera.app.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.lifecamera.app.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
