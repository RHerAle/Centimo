# Keep LiteRT-LM, LiteRT, ML Kit & Centimo native JNI bindings
-keep class com.rherale.centimo.ai.LlamaCppNative { *; }
-keep class com.rherale.centimo.ai.PaddleOcrNative { *; }
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class com.google.ai.edge.litert.** { *; }
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.ai.edge.litertlm.**
-dontwarn com.google.ai.edge.litert.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.**

# Keep Gson, Kotlinx Serialization, and domain/OTA models
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep class com.rherale.centimo.domain.** { *; }
-keep class com.rherale.centimo.update.** { *; }
-keep class com.google.gson.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <init>(...);
}
-keepclassmembers class com.rherale.centimo.domain.**$Companion {
    *** serializer();
}
