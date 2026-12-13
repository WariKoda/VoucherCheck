# Tesseract4Android ships no consumer rules. Its JNI code finds the private mNativeData and
# mNativePix fields and the native methods by name, so R8 must not rename or remove them.
# zxing-cpp keeps its own classes through consumer rules.
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }

# Release builds strip all android.util.Log calls, in app and dependency code alike, so log
# output can never expose voucher codes or PINs.
-assumenosideeffects class android.util.Log {
    public static int v(...) return 0;
    public static int d(...) return 0;
    public static int i(...) return 0;
    public static int w(...) return 0;
    public static int e(...) return 0;
    public static int wtf(...) return 0;
    public static int println(...) return 0;
    public static boolean isLoggable(...) return false;
}
