-dontwarn org.commonmark.ext.gfm.strikethrough.Strikethrough

# Erg: PlayerSeekBarTheme repaints these through reflection
-keepclassmembers class androidx.leanback.widget.SeekBar {
    android.graphics.Paint mKnobPaint;
    android.graphics.Paint mBackgroundPaint;
}

# Erg: NewPipe Extractor (in-app YouTube trailers), as in NewPipe's own rules. The extractor runs
# YouTube's player JavaScript in Rhino and reads protobuf/time-ago classes reflectively.
-keep class org.schabi.newpipe.extractor.services.youtube.protos.** { *; }
-keep class org.schabi.newpipe.extractor.timeago.patterns.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-keep class * extends com.google.protobuf.GeneratedMessageLite { *; }
-dontwarn org.mozilla.javascript.JavaToJSONConverters
-dontwarn org.mozilla.javascript.tools.**
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**
-dontwarn java.beans.**
