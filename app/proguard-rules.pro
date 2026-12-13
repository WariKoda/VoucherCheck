# Tesseract4Android ships no consumer rules. Its JNI code finds the private mNativeData and
# mNativePix fields and the native methods by name, so R8 must not rename or remove them.
# zxing-cpp keeps its own classes through consumer rules.
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
