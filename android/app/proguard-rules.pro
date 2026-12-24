# Keep source file names and line numbers for readable crash traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Room entities, DAOs, and generated implementations
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class app.lingxi.Track { *; }
-keep class app.lingxi.Playlist { *; }
-keep class app.lingxi.EditLog { *; }
-keep class app.lingxi.TrackAlias { *; }
-keep class app.lingxi.Library { *; }
-keep class app.lingxi.Store { *; }
-keep class app.lingxi.Store_Impl { *; }
-keep class app.lingxi.Lingxi { *; }

# Keep Kotlin metadata and generic signatures
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# Google ML Kit Translate
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**

# OkHttp optional TLS / Conscrypt providers
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
