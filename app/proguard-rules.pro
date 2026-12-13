# Keep WebView JS bridge methods intact if minification is enabled later.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
