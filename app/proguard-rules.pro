# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Keep the JSON models deserialised reflectively by Gson.
-keep class ro.nucilandia.profi.bot.botserver.dto.** { *; }
-keep class ro.nucilandia.profi.bot.lobyco.dto.** { *; }

# Keep the annotation-driven settings model and activity log entry.
-keep class ro.nucilandia.profi.bot.SettingsManager$AppSettings { *; }
-keep class ro.nucilandia.profi.bot.logging.ActivityLogEntry { *; }
