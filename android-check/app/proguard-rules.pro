# Only what the test calls is kept: the library itself is left to R8, as in an app.
-keep class check.app.Smoke { *; }
# The test APK shares these with the app.
-keep class kotlin.** { *; }
-keep class androidx.tracing.** { *; }
