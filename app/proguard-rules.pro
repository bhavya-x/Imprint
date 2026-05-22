# ONNX Runtime
-keep class ai.onnxruntime.** { *; }
-keep class ai.onnxruntime.providers.** { *; }

# MediaPipe
-keep class com.google.mediapipe.** { *; }

# ML Kit
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.** { *; }

# sqlite-vec shim
-keep class io.github.asg017.sqlitevec.** { *; }
-keep class dev.sqlitevec.** { *; }
-keep class com.alexcasalboni.sqlitevec.** { *; }

# Hilt
-keepclasseswithmembers class * {
    @dagger.hilt.android.AndroidEntryPoint *;
}

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.photomemory.**$$serializer { *; }
-keepclassmembers class com.photomemory.** {
    *** Companion;
}
-keepclasseswithmembers class com.photomemory.** {
    kotlinx.serialization.KSerializer serializer(...);
}
