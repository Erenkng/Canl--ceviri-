# ML Kit parçalarını adıyla bulup boş kurucusuyla yaratır. Kitaplığın kendi kuralı kurucuyu saymıyor,
# R8 de artık sayılmayanı siliyor. Bu satır olmadan yayın sürümünde paket inmez, çeviri yapılmaz.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }

# El ve yüz modelinin C++ yanı bu sınıfları adıyla bulup yaratır. R8 bunu göremediği için sonuçları okuyan kodu siler,
# işaret bölümü de yalnız yayın sürümünde bozulur.
-keep class com.google.mediapipe.framework.** { *; }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }
# Kullanılmayan iki ölçüm işlevi, kitaplıkla gelmeyen sınıfları anıyor.
-dontwarn com.google.mediapipe.proto.**
