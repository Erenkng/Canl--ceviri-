<img src="docs/simge.png" width="96" alt="">

# Canlı Çeviri

Yazdığını, karşılıklı konuşmayı ve dinlediğini çeviren, işaret dilini yazıya döken Android uygulaması. Çeviri de el tanıma da telefonda yapılır.

<p>
  <img src="docs/ekranlar/cevir.webp" width="24%" alt="Dili tanınmış Almanca bir mesajın çevirisi">
  <img src="docs/ekranlar/karsilikli.webp" width="24%" alt="Karşılıklı konuşma ekranı, üst yarı karşıdakine dönük">
  <img src="docs/ekranlar/konusurken.webp" width="24%" alt="Koyu temada konuşurken yanan kenar ışığı">
  <img src="docs/ekranlar/isaret.webp" width="24%" alt="İşaret dili bölümü: kameradaki kişinin ellerine ve yüzüne ışık düşüyor, altta Su nerede yazıyor">
</p>
<img src="docs/ekranlar/katlanir.webp" width="73%" alt="Katlanır telefonda yan yana iki sayfa">

## Kurulum

[Sürümler](../../releases) sayfasından en yeni APK'yı indirip aç. Android 10 veya üstü gerekir.

İngilizce dışındaki her dil için uygulama bir kere yaklaşık 30 MB'lık paket indirir. Sonrasında çeviri internetsiz çalışır. Yapıştırdığın metnin dili de telefonda tanınır.

## İşaret dili

Çubuktaki el simgesine dokununca ekran kameraya döner. Uygulama işaret edenin ellerini ve yüzünü okur, tanıdığı işaretleri yazıya döker.

- Son işarette belirgin biçimde kalkan ya da çatılan kaş cümleyi soru yapar, iki yana sallanan baş “değil” ekler.
- Emin olmadığı işareti yazmaz, hangisi olduğunu sorar.
- **Cevap ver** deyip konuşursan söylediğin, karşındaki okusun diye büyük yazıyla çıkar.
- Bilmediği işareti öğretebilirsin: sağ üstteki kitap simgesine dokun, anlamını yaz, işareti üç kez göster.

Amerikan İşaret Dili’nden (ASL) 250 günlük kelime hazır gelir. Türk İşaret Dili (TİD) için hazır kelime yok, işaretleri sen öğretirsin. Karşındaki ASL kullanmıyorsa kitap simgesinden ASL’yi kapat, yoksa işaretleri o kelimelere benzetir.

Tek tek işaretleri okur, aralarında kısa bir an durmak gerekir. Parmak alfabesini okumaz, akıcı işaret dilini cümle cümle çevirmez. Yanılabilir; sağlık ya da hukuk gibi önemli işlerde bir işaret dili çevirmeni gerekir.

### Ne kadar doğru okuyor?

Açık veri kümelerindeki gerçek kayıtlar uygulamanın kendi kodu ve modelleriyle okunarak ölçüldü. Telefon kamerasıyla canlı ölçüm henüz yapılmadı.

| Ne okundu | Sonuç |
| --- | --- |
| Hazır ASL kelimeleri: [PopSign](https://huggingface.co/datasets/sign/popsign-images), 8 kişi, 1072 işaret | Yarısından biraz çoğunu (%56) kendiliğinden yazdı, yazdıklarının %96’sı doğru |
| Aynı kayıtlardan elin en az üç karede göründüğü 486 işaret | %79’unu yazdı, yazdıklarının %98’i doğru |
| Öğretilen işaret, öğreten kişi yapınca: [MINDS-Libras](https://huggingface.co/datasets/danielelvs/multilingual-islr-mediapipe), 3 kişi, 119 deneme | %92’sini doğru yazdı, en çok %1’ini yanlış |
| Aynı kişilerin öğretmediği işaretler | %15’ine öğretilenlerden birini yazdı |
| Öğretilen işaret, başkası yapınca: aynı kişiler, 598 deneme | %26’sını doğru yazdı, %42’sinde doğrusunu seçenek olarak sundu |
| ASL açıkken başka bir işaret dili (Libras), 300 kayıt | Yaklaşık üçte birine yanlış bir ASL kelimesi yazdı |
| Yüz: aynı PopSign kayıtlarından üçer işaretlik 354 düz cümle | %1,7’sini haksız yere soru, %0,8’ini olumsuz yaptı |

Sorulan ve başla reddedilen cümlelerin ne kadarını yakaladığı ölçülmedi, elde böyle kayıt yok. PopSign kayıtları saniyede yalnızca 5 kare içeriyor, telefon daha sık bakar. Bu kayıtlar el havadayken başlıyor; uygulama elin kalktığını da görmek istediği için başlarına kişinin kolu aşağıdayken birkaç kare yapay olarak eklendi. Eklenmeyince yazdığı işaret %56’dan %46’ya iniyor, doğruluğu değişmiyor.

Duran kişi işaret yapmış sayılmaz. Elleri havada dört insan resmine yaklaşan, titreyen ve sonradan çevrilen bir kamera taklit edildi: 132 denemede 5 yanlış hareket görüldü. Yaklaşık üç metreden uzaktaki kişinin elleri seçilmediği için işaretleri okunmaz, uygulama yaklaşmanı söyler. Öte yandan ASL modeli de aynı projenin kayıtlarıyla eğitildi, günlük kullanımda sonuç daha düşük olabilir.

## Bilmen gerekenler

- **Kamera** yalnızca işaret dili bölümü açıkken çalışır. Görüntü kaydedilmez ve telefondan çıkmaz. Öğrettiğin işaretlerden yalnızca el ve gövde noktaları telefonda saklanır.
- **Google’a giden ölçümler:** Çeviriyi yapan [ML Kit](https://developers.google.com/ml-kit/terms) ve elleri bulan [MediaPipe](https://developers.google.com/edge/mediapipe/solutions/privacy), Google’a kullanım ve hız ölçümleri gönderir. Yazdıkların ve kameranın gördükleri bunların içinde yoktur.
- **Konuşmayı yazıya dökme** telefonun kendi ses tanıma hizmetiyle yapılır. Android 13 ve üstünde dilin konuşma paketi telefondaysa önce telefonun içindeki tanıma denenir. Diğer durumlarda telefona ve dile göre internet isteyebilir, ses o hizmetin sunucusuna gidebilir.
- **Sesli okuma** için telefonda o dilin sesi yüklü olmalı.
- **Arka kapak** düğmesi yalnızca telefon üreticisi uygulamalara izin veriyorsa görünür.
- Katlanır ekran düzenleri ekran görüntüsü testleriyle doğrulandı, gerçek bir katlanır telefonda henüz denenmedi.

## Geliştirme

JDK 21 ve Android SDK 37.2 gerekir.

```sh
./gradlew testDebugUnitTest   # testler; ekran görüntüleri app/build/ekranlar içine çizilir
./gradlew assembleDebug       # denemelik APK
```

Her çekme isteğinde GitHub, derlenen APK'yı sanal bir telefona da kurar. `tools/telefonda_dene.py` orada açılışı kare kare ölçer, tanıtımı gezer, gerçek bir çeviri yapar ve işaret bölümünde kamerayı bir insan resminin önüne götürür. Ekran kayıtları iş akışının çıktılarında durur.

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

Yazı tipi [Geologica](licenses/Geologica-OFL.txt) (OFL), simgeler [Material Symbols](licenses/MaterialSymbols-APACHE.txt) (Apache 2.0). El ve yüz noktalarını [MediaPipe](https://github.com/google-ai-edge/mediapipe) bulur (Apache 2.0). Hazır ASL kelimelerini [Kaggle’daki ASL yarışmasını kazanan model](https://huggingface.co/sign/kaggle-asl-signs-1st-place) tanır ([MIT](licenses/ASL-modeli-MIT.txt)), onu [LiteRT](https://github.com/google-ai-edge/LiteRT) çalıştırır (Apache 2.0). Modeller depoda durmaz, derlerken indirilir.
