# ML Kit parçalarını adıyla bulup boş kurucusuyla yaratır. Kitaplığın kendi kuralı kurucuyu saymıyor,
# R8 de artık sayılmayanı siliyor. Bu satır olmadan yayın sürümünde paket inmez, çeviri yapılmaz.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
