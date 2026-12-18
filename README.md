# Mobil Slayt Üretici

Konu başlığından veya notlardan slayt üreten, cihaz üzerinde çalışan Android uygulaması (Gamma AI mantığı).

**Durum: Adım 4 — model yönetimi.** Kotlin + Jetpack Compose, llama.cpp JNI (yalnız CPU, arm64-v8a). Uygulama model indirir veya cihazdaki GGUF dosyasını bağlar, donanıma göre model önerir, slayt üretir, düzenler, önizler ve PDF/PPTX olarak kaydeder. İkinci sekmede modelle sohbet edilir.

## Adım 4'te neler var

- **Donanım özeti:** Cihaz adı, RAM, çekirdek sayısı, mimari, Android sürümü ve boş depolama gösterilir. RAM'e göre model önerilir (5 GiB ve üzeri: Qwen2.5-1.5B, altı: Qwen2.5-0.5B).
- **Model kataloğu:** Lisansı Apache 2.0 olan iki Qwen2.5 GGUF modeli (0.5B ve 1.5B, Q4_K_M) uygulama içinden indirilir. Boyut ve SHA-256 değerleri katalogda kayıtlıdır; indirme bitince dosya doğrulanır.
- **İndirme:** İndirme yüzdesi gösterilir, iptal edilebilir ve kaldığı yerden sürdürülür (`.part` + HTTP Range). Boş alan yetmezse indirme başlamaz ve uyarı verilir.
- **Depolama yönetimi:** İndirilmiş model silinebilir; seçiliyse seçim de temizlenir. Cihazdan seçilen dosyalar kopyalanmaz, yalnız okunur.
- **Uyumluluk rozetleri:** "Önerilen", "Uyumlu", "Sınırda – kısa slayt önerilir", "Büyük dosya – kasma/ısı riski". Rozet, dosya boyutunun toplam RAM'e oranına göre hesaplanır.
- **Çalışma modu:** Otomatik (varsayılan), CPU ve GPU (Deneysel). Bu derlemede GPU arka ucu yoktur; GPU seçilirse kısa bildirimle CPU moduna düşülür.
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
2. **İndirilebilir modeller** altından önerilen modele **İndir**'e bas veya **Cihazdan Model Seç (.gguf)** ile dosyayı seç.
3. Konuyu veya notları yaz ve **Sunum Oluştur**'a bas.
4. Slaytlar oluştukça **Önizleme** kartında görünür; **Düzenle / Sil / Yukarı / Aşağı / Yeniden Üret** ile değiştir.
5. **PDF Kaydet** veya **PPTX Kaydet** ile dosyayı kaydet.
6. **Sohbet** sekmesinde modele mesaj yazıp **Gönder**'e bas. Uzun yanıtı **Durdur** ile kesebilirsin.

## Adım 4'te bilinçli olarak olmayanlar

- GPU'nun gerçek arka ucu yok; GPU seçimi deneyseldir ve CPU'ya düşer. NPU yok.
- Bulut yok; üretim tamamen cihazda yapılır.
- Foreground service, çökme sonrası devam ettirme ve ısı/pil testleri yok (Adım 5).
- Taslak ekranında kullanıcı düzenlemesi yok; taslak doğrudan kullanılır.
- Görsel, ikon ve grafik yok.
- Sohbet, ayrı sohbet şablonu yerine son mesajları tek istem metnine yazar.

## Yapı

```
app/src/main/java/com/slayt/uretici/
  MainActivity.kt             iki sekme: Sunum ve Sohbet
  PresentationScreen.kt       üretim, canlı akış, ölçüm, önizleme ve slayt işlemleri
  ModelSection.kt             donanım özeti, model kataloğu, indirme, mod seçici
  ChatScreen.kt               sohbet sekmesi
  Theme.kt                    sabit renk paleti ve yuvarlatılmış köşeler
  Components.kt               ortak yuvarlatılmış bileşenler ve çizim
  PresentationViewModel.kt    iş akışı, model yönetimi, indirme, ölçüm, dışa aktarma, sohbet
  ModelCatalog.kt             model kataloğu (lisans, boyut, SHA-256), donanım profili, rozetler
  ModelDownloader.kt          sürdürülebilir indirme ve SHA-256 doğrulaması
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
