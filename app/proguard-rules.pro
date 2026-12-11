# ONNX Runtime JNI & Java API
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# Kotlinx Serialization (WordTimestamp & remote API DTOs)
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.cohere.flow.**$$serializer { *; }
-keepclassmembers class com.cohere.flow.** {
    *** Companion;
}
-keepclasseswithmembers class com.cohere.flow.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room Database Entities & DAOs
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }

# Android Biometric & OkHttp
-keep class androidx.biometric.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
