-dontwarn org.commonmark.ext.gfm.strikethrough.Strikethrough

# Erg: PlayerSeekBarTheme repaints these through reflection
-keepclassmembers class androidx.leanback.widget.SeekBar {
    android.graphics.Paint mKnobPaint;
    android.graphics.Paint mBackgroundPaint;
}
