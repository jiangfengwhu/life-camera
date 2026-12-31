# ==============================================================================
# 「无印相机」生产级 R8 / ProGuard 混淆与反射/JNI 安全保活规则
# ==============================================================================

# 1. 保留线上崩溃堆栈可读性（源文件名、行号表、泛型签名、内部类与运行时可见注解）
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations
-keepattributes *Annotation*

# 2. 精简 Release 冗余调试日志（仅移除 Log.v/d/i 与 isLoggable，保留 Log.w/e 关键告警与错误）
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# 3. 保留 @Keep 注解标记的类与成员
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep <fields>;
    @androidx.annotation.Keep <methods>;
}

# 4. 应用核心入口、系统组件、自定义 View 与 LifecycleObserver 保活
-keep public class com.lifecamera.app.LifeCameraApplication { *; }
-keep public class com.lifecamera.app.MainActivity { *; }
-keep class androidx.core.content.FileProvider { *; }
-keep class * extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
-keep class * implements androidx.lifecycle.LifecycleObserver { *; }

# 5. Rive Android 运行时 JNI 绑定、原生方法、状态机、视图类与 App Startup 初始化器保活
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

# 6. CameraX 与 Camera2 Interop 反射工厂及预览宿主保活
-keep class androidx.camera.camera2.Camera2Config$DefaultProvider { *; }
-keep class androidx.camera.camera2.interop.** { *; }
-keep class * implements androidx.camera.core.CameraXConfig$Provider { *; }
-keep class androidx.camera.view.PreviewView { *; }
-keepclassmembers class androidx.camera.** {
    <init>(...);
}

# 7. kotlinx.serialization 序列化器、核心持久化数据模型与枚举保活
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
-keep class com.lifecamera.app.data.MemoryRecord { *; }
-keep class com.lifecamera.app.data.AppSettings { *; }
-keep class com.lifecamera.app.data.CameraPreferenceSnapshot { *; }
-keep class com.lifecamera.app.data.PersistedStore { *; }
-keep class com.lifecamera.app.data.PhotoRating { *; }
-keep class com.lifecamera.app.data.PhotoRatingDimensions { *; }
-keep,includedescriptorclasses class com.lifecamera.app.ui.journal.**$$serializer { *; }
-keepclassmembers class com.lifecamera.app.ui.journal.** {
    *** Companion;
}
-keepclasseswithmembers class com.lifecamera.app.ui.journal.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.lifecamera.app.ui.journal.PaperJournalDocument { *; }
-keep class com.lifecamera.app.ui.journal.PaperBrushTool { *; }
-keep class com.lifecamera.app.ui.journal.PaperStrokeWeightPreset { *; }
-keep class com.lifecamera.app.ui.journal.JournalStroke { *; }
-keep class com.lifecamera.app.ui.journal.JournalStrokePoint { *; }
-keep class com.lifecamera.app.ui.journal.JournalStickerItem { *; }
-keep class com.lifecamera.app.ui.journal.JournalStickerKind { *; }
-keep class com.lifecamera.app.ui.journal.JournalTextNoteItem { *; }
-keep class com.lifecamera.app.ui.journal.JournalTextFontStyle { *; }
-keepclassmembers enum com.lifecamera.app.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# 8. Coil 图像加载工厂、ExifInterface、AGSL RuntimeShader 宿主与 Compose/Parcelable 状态快照保活
-keep class * implements coil.ImageLoaderFactory { *; }
-keep class androidx.exifinterface.media.ExifInterface { *; }
-keep class com.lifecamera.app.shaders.AgslRuntimeGuard { *; }
-keep class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
-keepclassmembers class * implements androidx.compose.runtime.saveable.Saver { *; }

# 9. 机械声景引擎、PCM 波形合成器与 SoundPool 异步加载监听器保活（防止 Release R8 误裁剪）
-keep class com.lifecamera.app.audio.** { *; }
-keep class com.lifecamera.app.ui.tactile.** { *; }
-keep class * implements android.media.SoundPool$OnLoadCompleteListener {
    public void onLoadComplete(android.media.SoundPool, int, int);
}

