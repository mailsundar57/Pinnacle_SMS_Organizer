# Pinnacle SMS Organizer ProGuard / R8 Rules

# Preserve source file and line number information for crash diagnostics (no PII)
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Room Database classes and entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keep class com.pinnacle.smsorganizer.data.local.** { *; }

# Keep Android manifest components (Activities, Services, BroadcastReceivers)
-keep public class com.pinnacle.smsorganizer.MainActivity
-keep public class com.pinnacle.smsorganizer.PinnacleSmsApp
-keep public class com.pinnacle.smsorganizer.ui.compose.ComposeSmsActivity
-keep public class com.pinnacle.smsorganizer.data.receiver.** { *; }

# Strip verbose/debug Android Log calls in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
