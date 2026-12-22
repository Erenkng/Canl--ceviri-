# ML Kit parçalarını adıyla bulup boş kurucusuyla yaratır. Kitaplığın kendi kuralı kurucuyu saymıyor,
# R8 de artık sayılmayanı siliyor. Bu satır olmadan yayın sürümünde paket inmez, çeviri yapılmaz.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }

# El ve yüz modelinin C++ yanı bu sınıfları adıyla bulup yaratır. R8 bunu göremediği için sonuçları okuyan kodu siler,
# işaret bölümü de yalnız yayın sürümünde bozulur.
-keep class com.google.mediapipe.framework.** { *; }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }
# MediaPipe'ın günlük kitaplığı, kendisini çağıran sınıfı çağrı sırasından bulur. R8 aradaki çağrıları birleştirince
# bulamaz ve kamera açılır açılmaz uygulama çöker.
-keep class com.google.common.flogger.** { *; }
# Kullanılmayan iki ölçüm işlevi, kitaplıkla gelmeyen sınıfları anıyor.
-dontwarn com.google.mediapipe.proto.**
