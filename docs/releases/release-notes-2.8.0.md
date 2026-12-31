FlowPilot 2.8.0 runs Termux commands, lets you control the phone over ntfy with a token, and fixes scheduled rules that could be missed with the screen off.

---

## ✨ Highlights

- **Run Termux command:** Type a command as you would in Termux, or use Advanced mode for an executable and arguments. Off by default under Settings → Advanced; running it from messages needs a second switch and a matching rule token. Needs Termux from F-Droid or GitHub.
- **Control phone with ntfy:** A new preset runs commands from ntfy notifications, with a fresh token each time you apply it.
- **Token field:** **Run JSON command** now has its own token field, a generator and a flashlight example to copy.

## 🛡️ Fixes & Security

- Scheduled rules now fire with the screen off, including after a delayed alarm or a cold start. Thanks to **@10ursylmz** (PR #129).
- A rule being edited is no longer lost when the theme changes or the phone rotates.
- Rules with a **Wait** keep only the event values they need, encrypted with Android Keystore.
- Run history records specific failure reasons, the branch an if/else took, and skipped triggers.
- If stored rules cannot be read, the home screen says so instead of looking empty, and a damaged store is backed up first.

## 🧪 Verification

- The release workflow requires successful main-branch CI for `{{RELEASE_COMMIT}}`, runs JVM unit tests and lint, and verifies the signed APK's package, version, signing certificate, and checksum before publication.
- Tried on a Xiaomi 15T Pro with debug builds: Termux commands (screen off, failure codes, token rejection) and the ntfy preset. Scheduled rules in real deep sleep or after a reboot, waiting rules, and updating a 2.7.0 install were not verified on a device. **The signed release APK is not tested on a device by this workflow.**

## 📥 Installation

1. Download **`{{APK_NAME}}`** and its accompanying checksum from the release assets.
2. Compare the APK's SHA-256 with the published checksum before installing. See [supply-chain verification](https://github.com/emi-ran/flowpilot/blob/v2.8.0/docs/security/supply-chain.md).
3. Install on Android 8.0+ (API 26). Updates an existing release install in place. Export a backup first if your rules matter to you.

### SHA-256 Checksum

```text
SHA256 ({{APK_NAME}}) = {{SHA256}}
```

## 📱 Compatibility

Android behavior varies by device, OS version, permissions, installed apps, and OEM background restrictions. For remote commands, turn off battery optimization for FlowPilot; some devices (observed on HyperOS) otherwise delay them until the app is opened. Primary physical testing is on Xiaomi HyperOS (Xiaomi 15T Pro).

---

## 🇹🇷 Türkçe Özet

- **Termux komutu çalıştır:** Komutu Termux'taki gibi yaz. Ayarlar → Gelişmiş'te varsayılan kapalı; mesajla çalıştırmak için ikinci anahtar ve eşleşen token gerekir.
- **Telefonu ntfy ile yönet:** ntfy bildirimlerinden gelen token korumalı komutları çalıştıran hazır kural; JSON komutunda ayrı Token kutusu.
- **Zamanlanmış kurallar:** Ekran kapalıyken kaçırılabilen zamanlamalar düzeltildi (**@10ursylmz**'a teşekkürler, PR #129).
- Düzenlenen kural tema değişince kaybolmuyor; çalışma geçmişi daha açıklayıcı.
- Kurulumdan önce yedek al ve `{{APK_NAME}}` dosyasının SHA-256 değerini `{{SHA256}}` ile karşılaştır.
