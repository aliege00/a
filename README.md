# Mobil Slayt Üretici

Konu başlığından veya notlardan slayt üreten, cihaz üzerinde çalışan Android uygulaması (Gamma AI mantığı).

**Durum: Adım 2 — çıktı üretici.** Kotlin + Jetpack Compose, llama.cpp JNI (yalnız CPU, arm64-v8a). Uygulama taslak ve slaytları üretir, slaytları önizler, PDF ve PPTX olarak kaydeder. İkinci sekmede modelle sohbet edilir.

## Adım 2'de neler var

- **Tek yerleşim hesabı:** `SlideLayouter` her slaytı 1280x720 tasarım biriminde sayfalara yerleştirir. Önizleme, PDF ve PPTX aynı sayfaları çizer; üçü aynı görünür.
- **Taşma koruması:** Metin kutuya sığmazsa önce yazı boyutu küçültülür. Olmazsa slayt iki sayfaya bölünür (maddeler ikiye ayrılır; tek uzun madde kelime sınırından bölünür). Yine sığmazsa son satır "…" ile kısaltılır. Bölünen slaytlar ekranda duyurulur.
- **Önizleme:** 16:9 slayt kartı, önceki/sonraki düğmeleri, sayfa sayacı.
- **PDF:** Android `PdfDocument` ile 16:9 (960x540 pt) tek dosya. Tema: siyah zemin, mavi vurgu çubuğu, beyaz metin.
- **PPTX:** Kendi OOXML üretimimiz (`PptxExporter`), ek kütüphane yok. Metin kutuları, punto ve renkler aynı yerleşimden gelir.
- **Kaydetme:** Android dosya seçici (SAF) ile kullanıcı konumu seçer; izin gerekmez.
- **Sohbet sekmesi:** Modelle serbest sohbet. Son mesajlar bağlam sınırına göre kırpılır. Durdur düğmesi kısmi yanıtı korur. Model iki sekmede ortak kullanılır; bir kez yüklenir.
- **Adım 1'den gelenler:** Şemadan GBNF grameri, taslak + slayt slayt üretim, onarım/yeniden deneme, uzun not parçalama, ölçüm kartı.

## Gereksinimler

- Android Studio (veya komut satırı): JDK 17, Android SDK 36, NDK 27.0.12077973, CMake 3.22.1
- İlk derlemede internet gerekir: Gradle, androidx paketleri ve llama.cpp (`v1.2.0`) indirilir.
- Çevrimdışı derleme için `LLAMA_CPP_SOURCE_DIR` ortam değişkenini yerel bir llama.cpp v1.2.0 kopyasına yönlendir.

## Derleme

```sh
./gradlew assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

Android Studio ile: projeyi aç, telefonu bağla, Run.

## Telefonda deneme

1. Model dosyasını telefona kopyala (öneri: `Qwen2.5-1.5B-Instruct` GGUF, `Q4_K_M`, yaklaşık 1 GB).

   ```sh
   adb push qwen2.5-1.5b-instruct-q4_k_m.gguf /sdcard/Download/
   ```

2. Uygulamayı aç. **Sunum** sekmesinde **Model Seç (.gguf)** ile dosyayı seç.
3. Konuyu veya notları yaz ve **Sunum Oluştur**'a bas.
4. Slaytlar oluştukça **Önizleme** kartında görünür. Önceki/Sonraki ile sayfalara bak.
5. **PDF Kaydet** veya **PPTX Kaydet** ile dosyayı kaydet.
6. **Sohbet** sekmesinde modele mesaj yazıp **Gönder**'e bas. Uzun yanıtı **Durdur** ile kesebilirsin.

## Adım 2'de bilinçli olarak olmayanlar

- GPU ve NPU yok; yalnız CPU.
- Slayt düzenleme, silme, sıralama ve tek slaytı yeniden üretme yok (Adım 3).
- Taslak ekranında kullanıcı düzenlemesi yok; taslak doğrudan kullanılır.
- Model indirme yok; model dosyası kullanıcı tarafından seçilir.
- Görsel, ikon ve grafik yok.
- Sohbet, ayrı sohbet şablonu yerine son mesajları tek istem metnine yazar.

## Yapı

```
app/src/main/java/com/slayt/uretici/
  MainActivity.kt             iki sekme: Sunum (üretim, önizleme, dışa aktarma) ve Sohbet
  PresentationViewModel.kt    iş akışı, ölçüm, dışa aktarma, sohbet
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
