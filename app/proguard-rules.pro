# yt-dlp / ffmpeg engine (youtubedl-android).
#
# The engine jar ships no consumer rules and reaches some of its own classes
# through reflection and JNI. Keep the whole package so R8 cannot rename or
# strip anything the native side or the Python bootstrap looks up by name.
-keep class com.yausername.youtubedl_android.** { *; }
-keep class com.yausername.ffmpeg.** { *; }
-keep class com.yausername.aria2c.** { *; }

-dontwarn com.yausername.**
