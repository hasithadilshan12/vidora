-keep class com.vidora.player.browser.VideoBridge { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
