# Manglish Android ProGuard / R8 Rules

# Preserve Coroutines & Flow
-keepnames class kotlinx.coroutines.** { *; }

# Preserve DataStore Preferences
-keepclassmembers class * extends androidx.datastore.preferences.core.Preferences { *; }

# Preserve Models & Engine Data Classes
-keep class com.manglish.app.domain.model.** { *; }
-keep class com.manglish.app.engine.mapper.** { *; }

# Preserve TinyASR JNI bindings
-keep class io.github.cayde6.tinyasr.** { *; }

# Strip Android Log calls in Release
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}
