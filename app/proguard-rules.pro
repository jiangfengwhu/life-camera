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

# Keep Rive Android runtime JNI bindings, state machines, and view classes
-keep class app.rive.runtime.kotlin.** { *; }
-keepclassmembers class app.rive.runtime.kotlin.** {
    native <methods>;
    <init>(...);
}
-keep class app.rive.runtime.kotlin.RiveInitializer { *; }
-keep class * implements androidx.startup.Initializer {
    <init>();
}
-dontwarn app.rive.runtime.kotlin.**

# Keep FileProvider for safe content:// photo sharing in Release builds
-keep class androidx.core.content.FileProvider { *; }

