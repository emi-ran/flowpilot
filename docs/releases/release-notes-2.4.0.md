FlowPilot 2.4.0 reworks the rule editor and adds repeating schedules, new triggers, conditions and actions, variables, rule creation by JSON and a readable run history, along with security and reliability fixes.

---

## ✨ Editor & Home

- A simpler rule editor and pickers: one-line rule summary, paired on/off actions, a single Screen timeout card and grouped conditions.
- Rule labels and label filters, rule search, and bulk enable / disable.
- Permission warnings open a list with that rule's missing items first.

## ⚙️ Triggers, Conditions & Actions

- **Triggers:** repeating schedules, headset connected / disconnected, ringer mode and Do Not Disturb.
- **Conditions:** Bluetooth device, headset, Do Not Disturb, ringer, Airplane mode, Mobile data, Wi-Fi radio, Location, charger type, battery temperature, app in foreground and variables.
- **Actions:** screen timeout, screenshot (Shizuku), copy to clipboard, dismiss notification, notification and alarm volume.

## 🤖 JSON Commands

- `CREATE_RULE` lets an agent send a complete rule. It is created **disabled**, so you review and enable it.
- `SET_VARIABLE` and `SET_RULE_ENABLED` (JSON only), with optional automatic revert.
- Optional `@token=` shared secret. **Without one, anyone able to produce a matching notification or SMS can run commands, including adding disabled rules.** See [JSON commands](https://github.com/emi-ran/flowpilot/blob/v2.4.0/skills/flowpilot-json-command/references/json-commands.md).

## 🛡️ Security & Reliability

- Plain exports no longer contain phone numbers. New encrypted backups are stronger (8+ character password) and **cannot be restored by 2.3.0 or older**; older backups still restore.
- Template values are escaped in JSON payloads; SMS regex matching is bounded.
- Fixes for silent rule loss, stalled triggers, dropped SMS, daylight-saving replays, notification reconnection, Shizuku process leaks and a rule-command deadlock.
- Run history now explains each result and can copy a report without personal data.

## 🧪 Verification

- The release workflow requires successful main-branch CI for `{{RELEASE_COMMIT}}`, runs unit tests and lint, and verifies the signed APK's package, version, signing certificate and checksum before publication.
- On a Xiaomi 15T Pro development build, a `CREATE_RULE` message sent through ntfy created a disabled rule and the reworked editor was used by hand. **Most new triggers, conditions and actions are covered by unit tests only.** The signed release APK has not been tested on a device by this workflow.

## 📥 Installation

1. Download **`{{APK_NAME}}`** and its accompanying checksum from the release assets.
2. Compare the APK's SHA-256 with the published checksum before installing. A matching checksum alone does not establish signer identity; see [supply-chain verification](https://github.com/emi-ran/flowpilot/blob/v2.4.0/docs/security/supply-chain.md).
3. Install on Android 8.0+ (API 26). It updates an existing release install in place. Grant permissions only as rules need them.

### SHA-256 Checksum

```text
SHA256 ({{APK_NAME}}) = {{SHA256}}
```

## 📱 Compatibility

Android behavior varies by device, OS version, permissions, installed apps and OEM background restrictions. Device observations are limited to one Xiaomi HyperOS phone.

---

## 🇹🇷 Türkçe Özet

- Kural düzenleyici ve seçiciler yenilendi; kural etiketleri, arama ve toplu aç/kapat eklendi.
- Yeni tetikleyiciler (tekrarlayan zamanlama, kulaklık, zil modu, Rahatsız Etmeyin), yeni koşullar (Bluetooth, mobil veri, konum, şarj tipi, pil sıcaklığı, uygulama ön planda, değişken) ve yeni eylemler (ekran zaman aşımı, ekran görüntüsü, panoya kopyala, bildirimi kapat, ses seviyeleri).
- JSON komutuyla kural oluşturulabilir; kural **kapalı** gelir. Token tanımlamazsanız eşleşen bildirim veya SMS gönderebilen herkes komut çalıştırabilir.
- Düz dışa aktarmada telefon numarası yer almaz. Yeni şifreli yedekler 2.3.0 ve öncesine geri yüklenemez; eski yedekler açılır.
- Yeni özelliklerin çoğu yalnız birim testleriyle doğrulandı. Kurulumdan önce `{{APK_NAME}}` dosyasının SHA-256 değerini `{{SHA256}}` ile karşılaştırın.
