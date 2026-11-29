-dontwarn com.google.android.play.core.splitcompat.**
-dontwarn com.google.android.play.core.splitinstall.**
-dontwarn com.google.android.play.core.tasks.**
-dontwarn javax.xml.stream.**

-keep class com.sun.jna.** { *; }
-keep class com.spotiflac.backend.** { *; }
-dontwarn java.awt.Component
-dontwarn java.awt.GraphicsEnvironment
-dontwarn java.awt.HeadlessException
-dontwarn java.awt.Window

-keepclasseswithmembernames class * {
    native <methods>;
}

-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-keepclassmembernames class kotlinx.** {
    volatile <fields>;
}
-dontwarn kotlinx.coroutines.**

-keepattributes RuntimeVisibleAnnotations,AnnotationDefault,*Annotation*
-keepattributes Signature,InnerClasses,EnclosingMethod,Exceptions,SourceFile,LineNumberTable
-dontwarn kotlin.**
-dontwarn java.awt.**

-keep class uniffi.** { *; }
-keep class com.github.dart_lang.jni.** { *; }
-keep class * implements com.sun.jna.Structure { *; }
-keep class * implements com.sun.jna.Callback { *; }
-keep class * implements com.sun.jna.Library { *; }

-keep,allowoptimization class com.spotiflac.app.DownloadService {
    public <init>();
}
-keep,allowoptimization class com.spotiflac.app.BackgroundWorkService {
    public <init>();
}
-keep,allowoptimization class com.spotiflac.app.DownloadQueueWidgetProvider {
    public <init>();
}
-keep,allowoptimization class com.spotiflac.app.PlayerWidgetProvider {
    public <init>();
}
-keep,allowoptimization class com.spotiflac.app.MainActivity$ImpellerAwareFlutterFragment {
    public <init>();
}
-keep,allowoptimization class com.spotiflac.app.MainActivity$OverlayFlutterFragment {
    public <init>();
}
-keep class io.flutter.plugins.GeneratedPluginRegistrant { *; }
