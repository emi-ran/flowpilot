FlowPilot 2.5.0 adds named place search, Google Maps link sharing, new device/hotspot/flashlight triggers, in-app `Import JSON` with `Copy AI prompt`, a `Find My Phone` preset, refreshed EN/TR screenshots, and a broad round of UI, security, and documentation fixes.

---

## ✨ Highlights

- **Place Search & Google Maps Share:** Search named locations via Android and OpenStreetMap (Photon) with an optional "Prefer nearby places" toggle, or share a pin straight from Google Maps (`ACTION_SEND`). Thanks to **@narauone** (PR #111) for place search and automation fixes!
- **New Triggers, Conditions & Options:** Wi-Fi hotspot (Android 16+), flashlight (torch), Wi-Fi on/off, device state switches, and **Stop when unlocked** (`stopOnUnlock`) for `PLAY_SOUND` (with `ALARM` now using the Android alarm stream).
- **UI & Ripple Polish:** Compact side-by-side `Presets` & `Import JSON` cards in `Create automation`, `AND`/`OR` controls hidden until 2+ conditions are added, clean `GridView`/`Bolt`/`Hub` icons (no more repeated sparkles), one-screen `About` dialog, clipped card ripples across pickers/sheets/editors, Turkish uppercase fixes (`PİL`/`BİLDİRİM`), and `Ellipsis` on `TopAppBar` titles.
- **Presets & Localization:** New **Find My Phone** preset (`preset_find_phone`), simplified Full Battery alert, and localized preset defaults/placeholders (`Home Wi-Fi`/`Ev Wi-Fi`, `WHEREAREYOU`/`NEREDESIN`, SMS placeholders).
- **Docs & Website:** Refreshed EN/TR screenshots, Mermaid diagram and Downloads badge in README, and updated `skills/flowpilot-json-command/` reference.

## 🤖 Import JSON & AI Prompt

- Open **Create automation → Import JSON** to paste a `CREATE_RULE` JSON directly or tap **Copy AI prompt** to copy a ready-to-use prompt linking to the [JSON command reference](https://github.com/emi-ran/flowpilot/blob/v2.5.0/skills/flowpilot-json-command/references/json-commands.md).
- Imported rules always start **disabled** so you review permissions before turning them on.

## 🛡️ Fixes & Security

- Legacy **v1 encrypted backups** (6–7 character passwords) can be decrypted again in `BackupDisclosureDialog`.
- Hardened `PlaceLookup` (case-insensitive `maps.app.goo.gl`, `BuildConfig.VERSION_NAME` User-Agent, clamped reader), `GoogleWire`, `JsonCommandParser` (`OPEN_URL` scheme/`userInfo`), `BackupManager` (zeroing `keyBytes`), and `AutomationRepository` (`MERGE` rule cap).
- Fixed `HomeScreen` multi-select title wrapping (`2 selected`) and kept the `home_presets` tutorial anchor working on empty lists.
- **Basic backup note:** Plain/basic backups keep locations and Wi-Fi names while stripping phone numbers, SMS sender filters, webhooks, JSON command sources, and calendar accounts.

## 🧪 Verification

- The release workflow requires successful main-branch CI for `{{RELEASE_COMMIT}}`, runs JVM unit tests and lint, and verifies the signed APK's package, version, signing certificate, and checksum before publication.
- Google Maps share (`ACTION_SEND`), Photon/OpenStreetMap place search, and hotspot/flashlight triggers were manually tested on device; the `Import JSON` dialog, UI polish, and tutorial anchor were verified on an Android emulator. **The signed release APK is not tested on a device by this workflow.**

## 📥 Installation

1. Download **`{{APK_NAME}}`** and its accompanying checksum from the release assets.
2. Compare the APK's SHA-256 with the published checksum before installing. See [supply-chain verification](https://github.com/emi-ran/flowpilot/blob/v2.5.0/docs/security/supply-chain.md).
3. Install on Android 8.0+ (API 26). Updates an existing release install in place.

### SHA-256 Checksum

```text
SHA256 ({{APK_NAME}}) = {{SHA256}}
```

## 📱 Compatibility

Android behavior varies by device, OS version, permissions, installed apps, and OEM background restrictions. Primary physical testing is on Xiaomi HyperOS (Xiaomi 15T Pro).

---

## 🇹🇷 Türkçe Özet

- **Yer Arama & Google Maps Paylaş:** API anahtarsız Android + OpenStreetMap (Photon) yer arama, "Yakındaki yerlere öncelik ver" ve Google Maps'ten doğrudan paylaşım (`ACTION_SEND`). Katkıları için **@narauone**'a (PR #111) teşekkürler!
- **Yeni Tetikleyiciler & Ses:** Hotspot (Android 16+), fener, Wi-Fi aç/kapa, cihaz durumları ve `PLAY_SOUND` için "Kilit açılınca durdur" (`stopOnUnlock`; `ALARM` artık alarm ses kanalını kullanıyor).
- **JSON İçe Aktar & AI Prompt:** **Otomasyon oluştur → JSON İçe Aktar** penceresinden doğrudan `CREATE_RULE` JSON yapıştırabilir veya **AI prompt'u kopyala** ile rehber bağlantılı prompt alabilirsiniz. Kurallar her zaman **kapalı** gelir.
- **Arayüz & Görsel Cila:** Yan yana `Hazır Şablonlar` / `JSON İçe Aktar` kartları, tek ekrana sığan `Hakkında` penceresi, temizlenen `AutoAwesome` ikonları, yuvarlatılmış kartlarda taşmayan dokunma vurguları, Türkçe büyük harf düzeltmesi (`PİL`/`BİLDİRİM`), `TopAppBar` başlık taşma koruması ve yenilenen EN/TR ekran görüntüleri.
- **Güvenlik & Düzeltmeler:** Eski v1 şifreli yedeklerde (6–7 karakter) şifre çözme düzeltildi; `PlaceLookup`, `GoogleWire`, `JsonCommandParser`, `BackupManager` ve `AutomationRepository` sertleştirildi. Temel yedekte konum ve Wi-Fi adları kalır; telefon no, SMS gönderen filtresi, webhook, JSON komut kaynağı ve takvim hesabı silinir.
- Kurulumdan önce `{{APK_NAME}}` dosyasının SHA-256 değerini `{{SHA256}}` ile karşılaştırın.
