# Keep Parcelable payloads passed via Intent extras
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}

# Preserve services & Application entry points
-keep class com.oprecorder.app.OpRecorderApp { *; }
-keep class com.oprecorder.app.service.ScreenRecordingService { *; }
-keep class com.oprecorder.app.overlay.FloatingOverlayService { *; }
