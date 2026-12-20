# R8 rules for the release build.
# These libraries call from native code (JNI) back into Java classes, fields and methods by name,
# or look classes up by name at start-up, so R8 must neither rename nor remove them.

# ML Kit (text recognition, document scanner): without this the app crashes on launch in MLTaskExecutor.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }
-keep class com.google.android.gms.dynamite.descriptors.com.google.mlkit.** { *; }

# sherpa-onnx: speech recognition and the Supertonic voice (JNI reads config fields by name)
-keep class com.k2fsa.sherpa.onnx.** { *; }

# LiteRT-LM: Gemma second reader
-keep class com.google.ai.edge.litertlm.** { *; }

# OpenCV: paper tracker
-keep class org.opencv.** { *; }

# Qualcomm GenieX: NPU reader (snapdragon flavour only)
-keep class com.geniex.** { *; }
-dontwarn com.geniex.**

# Keep line numbers so crash traces can be read with the mapping file.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

