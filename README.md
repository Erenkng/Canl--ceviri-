<img src="docs/simge.png" width="96" alt="">

# Canlı Çeviri

Yazdığını, karşılıklı konuşmayı ve dinlediğini çeviren Android uygulaması. Çeviri telefonda yapılır.

<p>
  <img src="docs/ekranlar/cevir.webp" width="24%" alt="Dili tanınmış Almanca bir mesajın çevirisi">
  <img src="docs/ekranlar/karsilikli.webp" width="24%" alt="Karşılıklı konuşma ekranı, üst yarı karşıdakine dönük">
  <img src="docs/ekranlar/konusurken.webp" width="24%" alt="Koyu temada konuşurken yanan kenar ışığı">
</p>
<img src="docs/ekranlar/katlanir.webp" width="73%" alt="Katlanır telefonda yan yana iki sayfa">

## Kurulum

[Sürümler](../../releases) sayfasından en yeni APK'yı indirip aç. Android 10 veya üstü gerekir.

İngilizce dışındaki her dil için uygulama bir kere yaklaşık 30 MB'lık paket indirir. Sonrasında çeviri internetsiz çalışır. Yapıştırdığın metnin dili de telefonda tanınır.

## Bilmen gerekenler

- **Konuşmayı yazıya dökme** telefonun kendi ses tanıma hizmetiyle yapılır. Telefona ve dile göre internet isteyebilir, ses o hizmetin sunucusuna gidebilir.
- **Sesli okuma** için telefonda o dilin sesi yüklü olmalı.
- **Arka kapak** düğmesi yalnızca telefon üreticisi uygulamalara izin veriyorsa görünür.
- Katlanır ekran düzenleri ekran görüntüsü testleriyle doğrulandı, gerçek bir katlanır telefonda henüz denenmedi.

## Geliştirme

JDK 21 ve Android SDK 37.2 gerekir.

```sh
./gradlew testDebugUnitTest   # testler; ekran görüntüleri app/build/ekranlar içine çizilir
./gradlew assembleDebug       # denemelik APK
```

Her çekme isteğinde GitHub, derlenen APK'yı sanal bir telefona da kurar. `tools/telefonda_dene.py` orada açılışı kare kare ölçer, tanıtımı gezer ve gerçek bir çeviri yapar. Ekran kayıtları iş akışının çıktılarında durur.

### Yeni sürüm yayınlamak

1. `gradle.properties` içindeki `surum` satırını yükselt.
2. `CHANGELOG.md` dosyasına aynı numarayla bir başlık ekle.
3. Değişikliği çekme isteğiyle `main` dalına birleştir. GitHub testleri çalıştırır, APK'yı derler ve sürümü yayınlar.

### İmza anahtarı

Güncellemelerin eskisinin üstüne kurulabilmesi için her sürüm aynı anahtarla imzalanmalı. Depo ayarlarında **Secrets and variables → Actions** altına şunları ekle:

| Ad | Değer |
| --- | --- |
| `IMZA_ANAHTARI` | Keystore dosyasının base64 hâli |
| `IMZA_SIFRESI` | Keystore şifresi |
| `IMZA_ADI` | Anahtarın adı |

Bunlar yoksa APK tek kullanımlık bir anahtarla imzalanır ve ön sürüm olarak yayınlanır.

## Lisanslar

Yazı tipi [Geologica](licenses/Geologica-OFL.txt) (OFL), simgeler [Material Symbols](licenses/MaterialSymbols-APACHE.txt) (Apache 2.0).
