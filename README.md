# Yaver

Kişisel sesli asistan (com.lexi.yaver). Kotlin + Jetpack Compose. Ses kısma tuşuna iki kere basınca açılan panel, konuşmayı yazıya çevirir, Claude Haiku'ya sorar, cevabı sesli okur.

Her `main` push'unda GitHub Actions imzalı APK derler ve `build-<numara>` etiketiyle sürüm olarak yayınlar. Uygulama güncellemeleri bu sürümlerden kendisi indirip kurar. Yeni sürümün notları `WHATSNEW.md` dosyasından alınır.

Gerekli secret'lar: `YAVER_KEYSTORE_B64`, `YAVER_KEYSTORE_PASSWORD`, `YAVER_KEY_ALIAS`, `YAVER_KEY_PASSWORD`.

## Haiku bağlantısı

Uygulama Anthropic'e doğrudan gitmez; `supabase/functions/yaver/index.ts` içindeki Supabase Edge Function üzerinden gider. Fonksiyonun iki secret'ı vardır: `ANTHROPIC_API_KEY` ve `YAVER_KEY` (uygulamada Ayarlar > Bağlantı'ya yazılan parola). Fonksiyon "Verify JWT" kapalı olarak yayınlanır; yetki denetimini `YAVER_KEY` yapar.

## Ses

Cevaplar Piper Türkçe sesiyle (Fahrettin, sherpa-onnx) okunur. Model APK'da değildir; uygulama ilk açıldığında bir kez indirilir (yaklaşık 67 MB), inene kadar telefonun kendi sesi konuşur.
