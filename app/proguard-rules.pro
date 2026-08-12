# Checkpoint Watch NZ ProGuard / R8 rules

# --- Kotlin ---
-keepattributes *Annotation*, InnerClasses
-dontnote kotlin.**

# --- Gson ---
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.google.gson.** { *; }
-keep class nz.co.checkpointwatch.network.ApiClient$* { *; }
-keep class nz.co.checkpointwatch.data.models.** { *; }

# --- Room ---
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keep @androidx.room.Dao class *

# --- OkHttp ---
-dontwarn okhttp3.**
-dontwarn okio.**

# --- osmdroid ---
-keep class org.osmdroid.** { *; }
-dontwarn org.osmdroid.**

# --- Google Play Services ---
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.android.gms.**

# --- Compose ---
-dontwarn androidx.compose.**

# General: keep enum valueOf
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}