# C2C: shrink + optimize with R8; keep what Android, JNI or the WebView reach by name.
-keep class com.sivr.goya.engine.Native { native <methods>; }
-keep class com.sivr.pdftranslator.engine.Bergamot { native <methods>; }
-keepclasseswithmembernames class * { native <methods>; }
-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }
-dontwarn **
-allowaccessmodification
-repackageclasses ''
