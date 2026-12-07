# Keep Room generated implementations
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.cw.stocklocator.** {
    *** Companion;
}
-keepclasseswithmembers class com.cw.stocklocator.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# ML Kit
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
