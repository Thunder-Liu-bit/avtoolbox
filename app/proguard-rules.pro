# ---- FFmpegKit (dev.ffmpegkit-maintained) ----
# FFmpegKit 通过 JNI + 反射调用原生层，混淆类名会导致 UnsatisfiedLinkError
-keep class com.arthenica.ffmpegkit.** { *; }
-keep class com.arthenica.smartexception.** { *; }
-keep class com.arthenica.ffmpegkit.**$* { *; }
-dontwarn com.arthenica.**

# ---- Room ----
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# ---- Kotlin 协程 ----
-dontwarn kotlinx.coroutines.**
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }

# ---- Media3 / ExoPlayer ----
-dontwarn androidx.media3.**
-keep class androidx.media3.exoplayer.** { *; }

# ---- Compose ----
-dontwarn androidx.compose.**

# ---- 保留行号，便于崩溃日志定位 ----
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
