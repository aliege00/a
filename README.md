# Mobil Slayt Üretici

Konu başlığından veya notlardan slayt üreten, cihaz üzerinde çalışan Android uygulaması (Gamma AI mantığı).

**Durum: Adım 5 — dayanıklılık.** Kotlin + Jetpack Compose, llama.cpp JNI (yalnız CPU, arm64-v8a). Uygulama model indirir veya cihazdaki GGUF dosyasını bağlar, donanıma göre model önerir, slaytları üretir, düzenler, önizler ve PDF/PPTX olarak kaydeder. Üretim ve indirme ön plan servisiyle arka planda sürer; yarım kalan sunum kaldığı yerden devam eder.

## Adım 5'te neler var

- **Ön plan servisi ve bildirim:** Sunum üretimi ve model indirmesi `WorkNotificationService` ile ön planda çalışır. Bildirimde adım ve slayt ilerlemesi görünür; uygulama arka planda kalınca iş öldürülmez. Android 13+ için bildirim izni istenir.
- **Slayt slayt kayıt:** Taslak ve üretilen her slayt `checkpoint.json` dosyasına yazılır. Uygulama sistem tarafından öldürülürse açılışta slaytlar geri yüklenir; "Yarım kalan sunum" kartından **Devam Et** ile kalan slaytlar üretilir veya **Vazgeç** ile kayıt silinir.
- **İptal ve koruma:** Durdurulan üretimde o ana kadar üretilen slaytlar korunur ve yarım kalan sunum devam ettirilebilir.
- **Isı ve pil izleme:** Pil sıcaklığı ve yüzdesi ölçüm kartında görünür. Pil 45 °C ve üzerindeyse sonraki slayttan önce 5 sn, 48 °C ve üzerindeyse 10 sn beklenir ve uyarı verilir. Pil %15 ve altındaysa (şarjda değilse) uyarı gösterilir.
- **Adım 4'ten gelenler:** Donanım özeti, model kataloğu ve sürdürülebilir indirme (HTTP Range + SHA-256), uyumluluk rozetleri, Otomatik/CPU/GPU (Deneysel) modu.
- **Adım 3'ten gelenler:** Tema, yuvarlatılmış bileşenler, animasyonlar, slayt düzenleme (metin değiştir, sil, sırala, tek slaytı yeniden üret), canlı çalışma akışı.
- **Adım 2'den gelenler:** Önizleme, PDF/PPTX, taşma koruması, sohbet sekmesi.
- **Adım 1'den gelenler:** Şemadan GBNF grameri, taslak + slayt slayt üretim, onarım/yeniden deneme, uzun not parçalama, ölçüm kartı.

## Gereksinimler

- Android Studio (veya komut satırı): JDK 17, Android SDK 36, NDK 27.0.12077973, CMake 3.22.1
- İlk derlemede internet gerekir: Gradle, androidx paketleri ve llama.cpp (`v1.2.0`) indirilir.
- Çevrimdışı derleme için `LLAMA_CPP_SOURCE_DIR` ortam değişkenini yerel bir llama.cpp v1.2.0 kopyasına yönlendir.
- Model indirme için cihazda internet gerekir (yalnız model dosyası indirilir; üretim cihazda çevrimdışı çalışır).

## Derleme

```sh
./gradlew assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

Android Studio ile: projeyi aç, telefonu bağla, Run.

## Telefonda deneme

1. Uygulamayı aç. **Sunum** sekmesinde **Cihaz ve donanım** kartında RAM ve öneri görünür.
2. **İndirilebilir modeller** altından önerilen modele **İndir**'e bas veya **Cihazdan Model Seç (.gguf)** ile dosyayı seç. Bildirim iznini kabul et.
3. Konuyu veya notları yaz ve **Sunum Oluştur**'a bas. Bildirimde ilerlemeyi ve uygulama arka plandayken üretimin sürdüğünü gör.
4. Slaytlar oluştukça **Önizleme** kartında görünür; **Düzenle / Sil / Yukarı / Aşağı / Yeniden Üret** ile değiştir.
5. **PDF Kaydet** veya **PPTX Kaydet** ile dosyayı kaydet.
6. **Sohbet** sekmesinde modele mesaj yazıp **Gönder**'e bas. Uzun yanıtı **Durdur** ile kesebilirsin.
7. Dayanıklılık denemesi: Üretim sırasında uygulamayı arka plana at veya durdur; uygulamayı yeniden açınca **Yarım kalan sunum** kartından **Devam Et**'e bas.

## Adım 5'te bilinçli olarak olmayanlar

- GPU'nun gerçek arka ucu yok; GPU seçimi deneyseldir ve CPU'ya düşer. NPU yok.
- Bulut yok; üretim tamamen cihazda yapılır.
- Sıcaklık pil sensöründen okunur; ayrı bir CPU çekirdek sıcaklığı kaynağı yoktur.
- Taslak ekranında kullanıcı düzenlemesi yok; taslak doğrudan kullanılır.
- Görsel, ikon ve grafik yok.
- Sohbet, ayrı sohbet şablonu yerine son mesajları tek istem metnine yazar.

## Yapı

```
app/src/main/java/com/slayt/uretici/
  MainActivity.kt             iki sekme: Sunum ve Sohbet
  PresentationScreen.kt       üretim, yarım kalan sunum, canlı akış, ölçüm, önizleme ve slayt işlemleri
  ModelSection.kt             donanım özeti, model kataloğu, indirme, mod seçici
  ChatScreen.kt               sohbet sekmesi
  Theme.kt                    sabit renk paleti ve yuvarlatılmış köşeler
  Components.kt               ortak yuvarlatılmış bileşenler ve çizim
  PresentationViewModel.kt    iş akışı, model yönetimi, indirme, kayıt/devam, ölçüm, dışa aktarma, sohbet
  ModelCatalog.kt             model kataloğu (lisans, boyut, SHA-256), donanım profili, rozetler
  ModelDownloader.kt          sürdürülebilir indirme ve SHA-256 doğrulaması
  CheckpointStore.kt          yarım kalan üretimin diske kaydı ve geri yüklenmesi
  DeviceHealth.kt             pil ve sıcaklık izleme, bekleme kuralı
  WorkNotificationService.kt  ön plan servisi ve bildirim
  SlideModels.kt              SlideLayout, Slide, Outline
  SlidePipeline.kt            JSON şemaları, istemler, parçalama, JSON ayrıştırma, yedek slayt
  SlideLayouter.kt            tasarım ölçüleri, satır sarma, taşma koruması, sayfa yerleşimi
  SlideDraw.kt                önizleme ve PDF için ortak çizim
  PdfExporter.kt              PdfDocument ile PDF yazımı
  PptxExporter.kt             kendi OOXML üretimiyle PPTX yazımı (zip)
  InferenceBackend.kt         arka uç arayüzü + LlamaCpuBackend
  NativeLlama.kt              JNI bildirimleri
app/src/main/cpp/
  CMakeLists.txt              llama.cpp (v1.2.0, yalnız CPU) + şema->gramer kaynakları + slayt kütüphanesi
  slayt_jni.cpp               yükleme, sohbet şablonu, şema->GBNF, üretim, ölçüm
  common_glue.cpp             llama.cpp common yardımcılarının küçük kopyası (bağlantı için)
```
