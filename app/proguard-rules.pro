# ShelfGuard ProGuard / R8 Keep Rules

-keepattributes Signature, *Annotation*, EnclosingMethod, InnerClasses

# Gson & TypeToken
-keep class com.google.gson.** { *; }
-keep class * extends com.google.gson.reflect.TypeToken
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Room Entities, Network DTOs, Backup, Update & Config Models
-keep class com.shelfguard.app.data.local.entity.** { *; }
-keep class com.shelfguard.app.data.remote.** { *; }
-keep class com.shelfguard.app.data.backup.** { *; }
-keep class com.shelfguard.app.core.update.** { *; }
-keep class com.shelfguard.app.core.config.** { *; }
-keep class com.shelfguard.app.data.sync.** { *; }

# Keep Hilt Workers & Reflection-instantiated classes
-keepclassmembers class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Suppress harmless warnings from third-party libraries
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn com.google.mlkit.**
