# Gyroslash: telefon uygulaması

**Android telefonu [Gyroslash](https://github.com/3A-Interactive/Gyroslash) oyununun kılıcına çevirir.**

[English](README.md) · [İndir](https://github.com/3A-Interactive/mobile-v2/releases/latest) · [Oyun](https://github.com/3A-Interactive/Gyroslash)

Uygulama telefonun hareket sensörlerini yerel ağdan PC'ye yollar. Oyun bunları kılıç hareketine çevirir, kılıçlar çarpışınca
telefona titreşim gönderir.

## Özellikler

- **IP yazmak yok.** Uygulama PC'yi yerel ağda broadcast ile bulur.
- Yönelim, açısal hız ve ivmeden **saniyede yaklaşık 100 örnek**. Okuma ayrı thread'de, ekran çizimi veriyi geciktirmez.
- **Titreşim desenleri PC'den gelir**, hissi değiştirmek için uygulamayı güncellemek gerekmez.
- Yürümek için **başparmağın altında joystick**; oyunda seçilen kılıç eline göre sağda ya da solda.
- Oyun sırasında **düşük gecikmeli Wi-Fi kilidi**; güç tasarrufu titreşimi bekletmez.

## Kullanım

1. APK'yı [Releases](https://github.com/3A-Interactive/mobile-v2/releases/latest) sayfasından Android 8.0 veya üstü telefona kur.
2. Telefonla PC'yi aynı Wi-Fi'a ya da telefon hotspot'una bağla.
3. Oyunda **Kalibrasyon**'a bas.
4. Telefonu ekranı sana bakacak şekilde kılıç gibi ileri tut, uygulamada **Kalibrasyon**'a bas.

Kılıç elinle hizasını kaybederse **YENİDEN ORTALA**'ya bas.

## Kaynaktan derleme

JDK 17 veya üstü ve Android SDK (API 37), ya da güncel bir Android Studio gerekir.

```bash
./gradlew assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug      # bağlı telefona kurar
```

Oyun olmadan denemek için PC'de `python tools/udp_listener.py` çalıştır. Telefonu kabul eder ve saniyede kaç sensör paketi
geldiğini yazar.

Kod yapısı ve ekip [İngilizce README](README.md#code)'de.

## Lisans

[MIT lisansı](LICENSE). Repodaki Gradle wrapper [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0) altında.
