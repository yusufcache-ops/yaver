# Yaver R8 kuralları
-keepattributes SourceFile,LineNumberTable,Signature,*Annotation*
-renamesourcefileattribute SourceFile

# sherpa-onnx: yerel kod Kotlin sınıflarının alanlarına adıyla erişir
-keep class com.k2fsa.sherpa.onnx.** { *; }

# commons-compress: isteğe bağlı, Android'de olmayan sınıflar
-dontwarn org.objectweb.asm.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-dontwarn org.tukaani.xz.**
-dontwarn org.apache.commons.codec.**
-dontwarn org.apache.commons.lang3.**
-dontwarn java.lang.management.**
-dontwarn org.osgi.**

# sherpa-onnx geri çağrıları yerel koddan "invoke" adıyla çağırır: ad değişirse uygulama kapanır
-keep interface kotlin.jvm.functions.Function1 { *; }
-keepclassmembers class * implements kotlin.jvm.functions.Function1 { public java.lang.Object invoke(java.lang.Object); }
