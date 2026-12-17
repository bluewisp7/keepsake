# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Uncomment to preserve line numbers in stack traces for debugging
#-keepattributes SourceFile,LineNumberTable
#-renamesourcefileattribute SourceFile

# -----------------------------------------------------------------------
# Room
# -----------------------------------------------------------------------
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keep @androidx.room.Dao interface *
-dontwarn androidx.room.**

# -----------------------------------------------------------------------
# Hilt / Dagger
# -----------------------------------------------------------------------
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keepnames @dagger.hilt.android.lifecycle.HiltViewModel class *

# -----------------------------------------------------------------------
# Coil
# -----------------------------------------------------------------------
-keep class coil.** { *; }
-dontwarn coil.**

# -----------------------------------------------------------------------
# Kotlin coroutines
# -----------------------------------------------------------------------
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }

# -----------------------------------------------------------------------
# Biometric
# -----------------------------------------------------------------------
-keep class androidx.biometric.** { *; }

# -----------------------------------------------------------------------
# DataStore
# -----------------------------------------------------------------------
-keep class androidx.datastore.** { *; }

# -----------------------------------------------------------------------
# Media3 / ExoPlayer
# -----------------------------------------------------------------------
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# -----------------------------------------------------------------------
# Gson
# -----------------------------------------------------------------------
-keepattributes Signature
-keepattributes *Annotation*
-dontwarn sun.misc.**
-keep class com.google.gson.** { *; }
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer

# -----------------------------------------------------------------------
# Guava (file hashing)
# -----------------------------------------------------------------------
-dontwarn com.google.common.**
-keep class com.google.common.hash.** { *; }
-keep class com.google.common.io.** { *; }

# -----------------------------------------------------------------------
# OkHttp platform stubs — transitive dep, not used at runtime (no network calls)
# -----------------------------------------------------------------------
-dontwarn org.bouncycastle.jsse.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn okhttp3.internal.platform.**

# -----------------------------------------------------------------------
# Keepsake — keep entity, DAO, and security-critical classes
# -----------------------------------------------------------------------
-keep class app.keepsake.gallery.data.database.entity.** { *; }
-keep class app.keepsake.gallery.data.database.dao.** { *; }
-keep class app.keepsake.gallery.data.security.** { *; }
