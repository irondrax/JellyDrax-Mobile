# JavaScript bridge methods are called from the web client by name.
-keepclassmembers class app.finpocket.MainActivity$Bridge {
    @android.webkit.JavascriptInterface <methods>;
}
# Keep line numbers for readable crash traces.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
