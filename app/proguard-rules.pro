# youtubedl-android loads its native Python/ffmpeg and parses JSON with Jackson via reflection.
-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keep class org.apache.commons.compress.archivers.zip.** { *; }
-dontwarn com.fasterxml.jackson.**
-dontwarn org.apache.commons.**
-dontwarn java.beans.**
-dontwarn org.w3c.dom.bootstrap.**
# The persisted data model (data.json, backups) is (de)serialized by kotlinx.serialization.
-keep class io.github.iliank.ytdlpgui.core.** { *; }
