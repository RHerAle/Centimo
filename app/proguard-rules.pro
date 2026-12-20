# Keep all native method declarations across all classes
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep Centimo native JNI bridges (libcentimo_native.so)
-keep class com.rherale.centimo.ai.LlamaCppNative { *; }
-keep class com.rherale.centimo.ai.PaddleOcrNative { *; }

# Keep LiteRT-LM & LiteRT JNI callbacks (litertlm-android AAR ships no proguard.txt)
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class com.google.ai.edge.litert.** { *; }
-keep class kotlin.Metadata { *; }

# Keep ONNX Runtime JNI callbacks (libonnxruntime4j_jni.so looks up OnnxTensor, OrtException, etc.)
-keep class ai.onnxruntime.** { *; }

# Keep ML Kit, VisionKit pipeline & Google Play Services
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.libraries.vision.** { *; }
-keep class com.google.android.gms.** { *; }

# Keep OSMDroid (AAR ships no proguard.txt; uses reflection for map/tile providers)
-keep class org.osmdroid.** { *; }

# Keep Kotlinx Serialization, Gson, domain models and OTA updater
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, SourceFile, LineNumberTable
-keep class com.rherale.centimo.domain.** { *; }
-keep class com.rherale.centimo.update.** { *; }
-keep class com.google.gson.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <init>(...);
}
-keepclassmembers class com.rherale.centimo.domain.**$Companion {
    *** serializer();
}

-dontwarn com.google.ai.edge.litertlm.**
-dontwarn com.google.ai.edge.litert.**
-dontwarn ai.onnxruntime.**
-dontwarn org.osmdroid.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
