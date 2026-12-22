FlowPilot 2.6.0 adds one-tap Quick Settings tiles for your own rules, wait and if/else flow options, and a set of import, screenshot and Shizuku fixes.

---

## ✨ Highlights

- **Rule tiles:** Add up to 10 automations as their own Quick Settings tiles, each with an icon. One tap runs the rule; a locked device asks to unlock first. Home screen shortcuts still ask for confirmation.
- **Editor polish:** Reorder actions from a drag handle.

## 🔀 Flow Options

- Wait before continuing, run `if`/`else` actions on a condition, require a hotspot or flashlight state to last, and cancel pending flows from history.

## 🛡️ Fixes & Security

- The screenshot action no longer fails with "command not allowed". Thanks to **@DurchEins** (PR #117).
- Imported or stored device-state rules with out-of-range targets no longer crash the app. Thanks to **@DurchEins** (PR #118).
- Well-formed JSON that is not a `CREATE_RULE` command is no longer reported as a syntax error.
- Shizuku background-optimisation commands were silently rejected; they are now allowed for FlowPilot's own package.
- Screenshots taken by a rule run from a shortcut no longer include the progress dialog.

## 🧪 Verification

- The release workflow requires successful main-branch CI for `{{RELEASE_COMMIT}}`, runs JVM unit tests and lint, and verifies the signed APK's package, version, signing certificate, and checksum before publication.
- Rule tiles (locked and unlocked), wait + if/else branches and JSON import messages were tried on a Xiaomi 15T Pro with a debug build. Background-optimisation commands, pending waits across a reboot and hotspot/flashlight hold durations were not verified on a device. **The signed release APK is not tested on a device by this workflow.**

## 📥 Installation

1. Download **`{{APK_NAME}}`** and its accompanying checksum from the release assets.
2. Compare the APK's SHA-256 with the published checksum before installing. See [supply-chain verification](https://github.com/emi-ran/flowpilot/blob/v2.6.0/docs/security/supply-chain.md).
3. Install on Android 8.0+ (API 26). Updates an existing release install in place.

### SHA-256 Checksum

```text
SHA256 ({{APK_NAME}}) = {{SHA256}}
```

## 📱 Compatibility

Android behavior varies by device, OS version, permissions, installed apps, and OEM background restrictions. Primary physical testing is on Xiaomi HyperOS (Xiaomi 15T Pro).

---

## 🇹🇷 Türkçe Özet

- **Kural kutucukları:** En fazla 10 otomasyon kendi ikonuyla hızlı ayar kutucuğu olur. Tek dokunuş kuralı çalıştırır; kilitli cihazda önce kilit açılır. Ana ekran kısayolu onay istemeye devam eder.
- **Akış seçenekleri:** Bekleme, eğer/değilse koşulu, hotspot ve fener için süre şartı, bekleyen akışı geçmişten iptal etme.
- **Düzeltmeler:** Ekran görüntüsü eylemi artık çalışıyor; hatalı cihaz durumu kuralları uygulamayı çökertmiyor (katkıları için **@DurchEins**'e teşekkürler); JSON hata mesajı ve Shizuku pil komutları düzeltildi; eylemler tutamaçtan sürüklenerek sıralanıyor.
- Kurulumdan önce `{{APK_NAME}}` dosyasının SHA-256 değerini `{{SHA256}}` ile karşılaştırın.
