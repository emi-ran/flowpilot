FlowPilot 2.7.0 makes rules easier to build, adds double tap on back, photo and toggle actions, and uses less CPU in the background.

---

## ✨ Highlights

- **Simpler rule editor:** Create and Edit now read top to bottom as When, Only if, Do. Related options share one row (Wi-Fi on, off and toggle, for example), everything optional sits under **Advanced**, and leaving with unsaved changes asks first.
- **Double tap on back:** Tap the back of the phone twice while the screen is on to run a rule. Set the strength and try it with **Test**. Needs an accelerometer and a gyroscope.
- **Take photo:** Use the back or front camera, through the phone's camera app (Shizuku) or FlowPilot's own visible camera screen, with an optional mirror for the front camera. The Camera permission is requested only for this action.
- **Toggle actions:** One action switches Wi-Fi, Bluetooth, NFC, mobile data, airplane mode, hotspot, location, dark theme, auto-rotate, auto-brightness, battery saver or Do Not Disturb to the opposite state.
- **Either direction:** Pick "Either" to run a rule on both sides of an event, such as plugged in and unplugged.
- **Mobile network type trigger (Android 12+):** React when the connection moves between 2G, 3G, LTE and 5G. Thanks to **@narauone** (PR #122).
- **16 everyday presets:** Reworked and renamed after what they do; five of them also undo what they turn on. Presets that need your own Wi-Fi, app or device ask for it first. Saved rules do not change.
- **Shake strength test:** Shake the phone to see the live strength before saving. The range now goes up to 60 m/s², limited to what the sensor can measure.

## 🔀 Flow Options

- If / Then / Otherwise now lives inside **Do**, and Otherwise accepts every action.
- Waits can be set in minutes and seconds, and cooldown accepts any value from 1 minute to 24 hours.
- Conditions join with a tappable **and** / **or**; a group reads as one sentence.

## 🛡️ Fixes & Security

- Lower idle CPU use: stored rules are decrypted only when they change, and with the screen off the engine waits for events when no rule needs the clock or polling.
- Shizuku helper processes now exit when released. Ones left by older versions stay until the phone or Shizuku restarts.
- The **Device flipped face up** trigger also fires when the phone rested tilted.
- App triggers and conditions no longer treat switching screens inside one app as closing it, and know that no app is in front while the screen is off.
- **Import JSON** also accepts a rule copied from the editor. It arrives turned off, and a copy with `[REDACTED]` values is refused.
- Rule cards look dimmed while the engine is paused.

## 🧪 Verification

- The release workflow requires successful main-branch CI for `{{RELEASE_COMMIT}}`, runs JVM unit tests and lint, and verifies the signed APK's package, version, signing certificate, and checksum before publication.
- Tried on a Xiaomi 15T Pro with debug builds: double tap on back was tuned from recordings made on that phone. Take photo results, mirroring, waits in seconds, Otherwise branches, toggle actions, most presets and battery use with the screen off were not verified on a device. **The signed release APK is not tested on a device by this workflow.**

## 📥 Installation

1. Download **`{{APK_NAME}}`** and its accompanying checksum from the release assets.
2. Compare the APK's SHA-256 with the published checksum before installing. See [supply-chain verification](https://github.com/emi-ran/flowpilot/blob/v2.7.0/docs/security/supply-chain.md).
3. Install on Android 8.0+ (API 26). Updates an existing release install in place.

### SHA-256 Checksum

```text
SHA256 ({{APK_NAME}}) = {{SHA256}}
```

## 📱 Compatibility

Android behavior varies by device, OS version, permissions, installed apps, and OEM background restrictions. Primary physical testing is on Xiaomi HyperOS (Xiaomi 15T Pro).

---

## 🇹🇷 Türkçe Özet

- **Sade kural ekranı:** Kural yukarıdan aşağı okunuyor, benzer seçenekler tek satırda, isteğe bağlı ayarlar **Gelişmiş** bölümünde toplandı. Kaydetmeden çıkarken uygulama soruyor.
- **Yeni tetikleyiciler:** Telefonun arkasına çift dokunma ve mobil ağ türü değişimi (Android 12+, **@narauone**'a teşekkürler, PR #122). "İkisinde de" seçeneğiyle takma ve çıkarma gibi iki yön tek kuralda.
- **Yeni eylemler:** Ön veya arka kamerayla fotoğraf çekme; Wi-Fi, Bluetooth, konum, karanlık tema ve benzerlerini tek eylemle tersine çevirme.
- **16 hazır kural:** Günlük işlere göre yenilendi; beşi açtığını kendisi geri alır. Kayıtlı kuralların değişmez.
- **Akış seçenekleri:** Eğer/değilse artık eylemlerin içinde, adımlar arası bekleme saniyeyle ayarlanabilir, kuralın yeniden çalışma aralığı 24 saate kadar seçilebilir.
- **Daha az işlemci kullanımı:** Ekran kapalıyken motor, saat veya sürekli kontrol gerektiren kural yoksa boşuna çalışmaz. Shizuku yardımcı işlemleri artık birikmez.
- **Sallama testi:** Sallama gücünü kaydetmeden önce canlı görebilirsin.
- Kurulumdan önce `{{APK_NAME}}` dosyasının SHA-256 değerini `{{SHA256}}` ile karşılaştırın.
