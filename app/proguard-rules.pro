# Third-party engine: yt-dlp / ffmpeg (youtubedl-android).
#
# These jars ship no consumer rules and reach their own classes through
# reflection and JNI. Keep the whole packages so R8 cannot rename or strip
# anything the native side or the Python bootstrap looks up by name.
-keep class com.yausername.youtubedl_android.** { *; }
-keep class com.yausername.youtubedl_common.** { *; }
-keep class com.yausername.ffmpeg.** { *; }
-keep class com.yausername.aria2c.** { *; }
-dontwarn com.yausername.**

# Jackson (pulled in transitively by the engine) builds serializers through
# reflection and annotations. The engine's YoutubeDL class initializes an
# ObjectMapper in its static block, so a minified Jackson throws
# ExceptionInInitializerError and the engine never starts.
-keep class com.fasterxml.jackson.** { *; }
-keepattributes *Annotation*, EnclosingMethod, Signature, InnerClasses
-dontwarn com.fasterxml.jackson.**
