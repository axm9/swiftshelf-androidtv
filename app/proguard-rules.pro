# Keep Gson data models for serialization/deserialization
-keep class com.swiftshelf.data.model.** { *; }

# Keep background Media3 PlaybackService and manifest components
-keep class com.swiftshelf.audio.PlaybackService { *; }
-keep class com.swiftshelf.MainActivity { *; }

# Keep Retrofit service interfaces and generic signatures
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}

# Keep Gson TypeToken & fields annotated with @SerializedName
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Media3 / ExoPlayer & Android AudioFx
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**
-keep class android.media.audiofx.LoudnessEnhancer { *; }

# JSoup EPUB HTML parser
-keep class org.jsoup.** { *; }
-dontwarn org.jsoup.**

# OkHttp / Okio / Retrofit / Tink (EncryptedSharedPreferences)
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn retrofit2.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
