<div align="center">

# ⚡ FlowPilot

### Gizlilik odaklı, pil dostu ve hafif Android otomasyon motoru — rootsuz.

Olay odaklı tetikleyiciler, Shizuku ile ayrıcalıklı sistem yetkileri ve akıcı Material 3 arayüzüyle cihazınızı zahmetsizce otomatikleştirin. Telemetri yok, bulut hesabı zorunluluğu yok ve arka planda gereksiz pil tüketimi yok.

<br/>

[![GitHub Sürümü](https://img.shields.io/github/v/release/emi-ran/flowpilot?color=4285F4&label=S%C3%BCr%C3%BCm&logo=github)](https://github.com/emi-ran/flowpilot/releases)
[![GitHub İndirmeleri](https://img.shields.io/github/downloads/emi-ran/flowpilot/total?color=2EA44F&label=%C4%B0ndirme&logo=github)](https://github.com/emi-ran/flowpilot/releases)
[![Android Uyumluluğu](https://img.shields.io/badge/Android-8.0%2B-34A853?logo=android&logoColor=white)](https://developer.android.com)
[![Shizuku Desteği](https://img.shields.io/badge/Shizuku-Destekli-FB8C00)](https://shizuku.rikka.app)
[![Gizlilik](https://img.shields.io/badge/Telemetri-S%C4%B1f%C4%B1r-00C853)](#-gizlilik-ve-s%C4%B1f%C4%B1r-g%C3%BCven-ilkesi)
[![Lisans: GPL-3.0](https://img.shields.io/badge/Lisans-GPL--3.0-blue.svg)](LICENSE)

<br/>

<p align="center">
  <a href="https://github.com/emi-ran/flowpilot/releases/latest">
    <img src="https://img.shields.io/badge/📥%20APK%20İndir-Son%20Sürüm-4285F4?style=for-the-badge" alt="APK İndir" />
  </a>
</p>

[**🇹🇷 Türkçe**](README.tr.md) · [**🇺🇸 English**](README.md) · [Nasıl Çalışır](#-nasıl-çalışır) · [Hazır Şablonlar](#-1-tıkla-hazır-reçeteler) · [Shizuku Rehberi](#-shizuku-kurulum-kılavuzu)

</div>

---

> [!NOTE]
> **📱 Cihaz Uyumluluğu & Topluluk Testi Bilgilendirmesi**
> FlowPilot bağımsız bir açık kaynak projesidir ve öncelikle **Xiaomi HyperOS (Xiaomi 15T Pro)** üzerinde test edilir. Android veya derleme girdileri değiştiğinde CI, JVM birim testlerini, Android lint'i, debug/release derlemelerini ve `scripts/` altındaki SDK'sız kontrolleri çalıştırır; diğer değişiklikler bu adımlar çalışmadan gerekli kontrolü geçebilir. Cihaz ve üretici davranışları elle ve topluluk geri bildirimleriyle doğrulanır.
>
> Farklı üretici arayüzleri (Samsung One UI, Google Pixel, Motorola, OxygenOS vb.) arka plan kısıtlamalarını farklı uygulayabildiğinden, test geri bildirimleriniz, cihaz deneyimleriniz ve katkılarınız (Pull Request) memnuniyetle karşılanır!

---

## 🌟 Neden FlowPilot?

Geleneksel Android otomasyon uygulamaları genelde karmaşık arayüzler, sürekli arka plan döngüleriyle pili bitiren servisler veya zorunlu bulut üyelikleriyle gelir. **FlowPilot bu anlayışı değiştirmek için geliştirildi.**

<table>
  <tr>
    <td width="50%">
      <h3>🔋 Pil Dostu &amp; Olay Odaklı</h3>
      <p>Motor çalışırken olayları düzenli aralıklarla işler. Donanım sensörleri ve ilgili yayın alıcıları <b>yalnızca etkin kurallar ihtiyaç duyduğunda</b> devreye girer ve ihtiyaç kalmayınca kapanır.</p>
    </td>
    <td width="50%">
      <h3>🔒 Gizlilik Odaklı</h3>
      <p>Analitik, telemetri ve uzak hesap yoktur. Release sürümünde GitHub güncelleme kontrolü varsayılan olarak açıktır ve Ayarlar'dan kapatılabilir. Webhook ve SMS eylemleri yapılandırdığınız verileri iletir.</p>
    </td>
  </tr>
  <tr>
    <td width="50%">
      <h3>🛡️ Root Gerektirmeyen Süper Güçler</h3>
      <p><b>Shizuku</b> desteği sayesinde Mobil Veri, Uçak Modu, GPS, Koyu Tema ve Uygulama Durdurma gibi yetkili işlemleri cihazınızı rootlamadan, güvenli ADB izinleriyle yönetin.</p>
    </td>
    <td width="50%">
      <h3>🎨 Modern Material 3 &amp; Compose</h3>
      <p>Tamamen yerel <b>Jetpack Compose</b> ile inşa edilmiştir. Akıcı animasyonlar, dinamik Material You renk temaları, dokunsal titreşim geri bildirimleri ve şık, yerel ana ekran widget'ı sunar.</p>
    </td>
  </tr>
  <tr>
    <td width="50%">
      <h3>🔊 Çevrimdışı Metin Okuma (TTS)</h3>
      <p>Bildirim metnini, SMS kodunu, arayan bilgisini, pil seviyesini ve diğer tetikleyici verilerini cihaz içi TTS ile seslendirin. Mesajlar ihtiyaç anında sentezlenir ve çevrimdışı önbelleğe alınır; internet gerekmez.</p>
    </td>
    <td width="50%">
      <h3>🔐 JSON Aktarımı &amp; Şifreli Yedek</h3>
      <p>Temel (düz JSON) dışa aktarımı telefon numaralarını, SMS gönderen filtrelerini, webhook bilgilerini, JSON komut kaynağını, Termux komut ayarlarını ve takvim hesaplarını çıkarır; SMS metni, Wi-Fi adları ve konumlar dosyada kalır, paylaşmadan önce inceleyin. Tam yedeklerinizi <b>AES-256-GCM parola korumasıyla</b> (600.000 iterasyon PBKDF2, en az 8 karakter parola) saklayın.</p>
    </td>
  </tr>
</table>

---

## 📸 Ekran Görüntüleri

<div align="center">
  <table>
    <tr>
      <td align="center" width="20%"><b>Ana Ekran</b></td>
      <td align="center" width="20%"><b>Hazır Şablonlar</b></td>
      <td align="center" width="20%"><b>Kural Oluşturucu</b></td>
      <td align="center" width="20%"><b>Ayarlar &amp; Yedek</b></td>
      <td align="center" width="20%"><b>Hakkında</b></td>
    </tr>
    <tr>
      <td><img src="assets/screenshots/tr/home_screen.png" alt="Ana Ekran" width="100%"/></td>
      <td><img src="assets/screenshots/tr/presets_screen.png" alt="Hazır Şablonlar" width="100%"/></td>
      <td><img src="assets/screenshots/tr/create_screen.png" alt="Kural Oluşturucu" width="100%"/></td>
      <td><img src="assets/screenshots/tr/settings_screen.png" alt="Ayarlar ve Yedek" width="100%"/></td>
      <td><img src="assets/screenshots/tr/about_dialog.png" alt="Hakkında Penceresi" width="100%"/></td>
    </tr>
  </table>
</div>

---

## 💡 Nasıl Çalışır?

FlowPilot son derece sezgisel, 3 adımlı bir zihinsel model izler:

```mermaid
flowchart LR
    A["1. TETİKLEYİCİ<br/>Şu olduğunda<br/><i>Örn: İşe vardığımda</i>"] --> B["2. KOŞULLAR<br/>Eşleşiyorsa<br/><i>Örn: Yalnızca Hafta İçi</i>"] --> C["3. EYLEMLER<br/>Sırayla şunları yap<br/><i>Sessize al + Wi-Fi'ı aç</i>"]
```

### Günlük Hayattan Senaryolar:
- 🌙 **Gece sessize al:** Saat 23:00 olduğunda ➔ *Rahatsız Etmeyin ve sessiz modu aç*, 07:00'de ikisini de kapat.
- 🔋 **Tam Şarj Uyarısı:** Cihaz şarjdayken pil %100 dolduğunda ➔ *Bildirim* göster ve uyarı sesi çal.
- 🔕 **Ters Çevir ve Sustur:** Telefon masaya yüzüstü konulduğunda ➔ *Hafif bir titreşim onayıyla* Rahatsız Etmeyin modunu aktif et.

---

## ⚡ 1 Tıkla Hazır Reçeteler

Günlük yaşamınızı anında kolaylaştıracak yerleşik şablonlarla hemen başlayın:

| Reçete | Tetikleyici | Başlıca Eylemler |
| :--- | :--- | :--- |
| 🌙 **Gece sessize al** | 23:00 ve 07:00 | Gece DND ve sessiz; sabah ikisi de kapanır |
| 🔕 **Ters çevirince sessize al** | Telefon yüzüstü veya yüzü yukarı çevrilince | DND kısa titreşimle açılır; yukarı çevirince kapanır |
| 🎧 **Kulaklık takınca müziği başlat** | Kulaklık bağlanınca veya kesilince | Bağlanınca oynatır, kesilince duraklatır |
| 🚗 **Arabaya binince müziği başlat** | Seçilen Bluetooth cihazı bağlanınca | Medya sesi %80 ve oynat |
| 🎯 **İş saatlerinde rahatsız etme** | Hafta içi 09:00 ve 18:00 | Mesaide DND ve titreşim; sonrasında normal ses |
| 🚪 **Evden Çıkış** | Seçilen Wi-Fi bağlantısı kopunca | Mobil veri açılır (Shizuku), normal ses, medya sesi %80 |
| 🏠 **Eve Varış** | Seçilen Wi-Fi ağına bağlanınca | Mobil veri kapanır (Shizuku), parlaklık %50 |
| 🔄 **Video izlerken ekranı döndür** | Seçilen uygulama açılınca veya kapanınca | Uygulamadayken otomatik döndürme açık, dışında kapalı |
| 🔦 **Açık kalan feneri kapat** | Fener 10 dakika açık kalınca | Feneri kapatır |
| 🔦 **Sallayınca feneri aç/kapat** | Cihaz sağlam sallanınca | Feneri çift titreşimle açar veya kapatır |
| 📸 **Arkaya çift dokununca ekran görüntüsü al** | Telefonun arkasına iki kez vurunca | Ekran görüntüsü alır (Shizuku) |
| ⚡ **Pil azalınca tasarrufa geç** | Pil şarjda değilken %15 altına inince | Pil Tasarrufu ve koyu tema açılır, parlaklık %15, Bluetooth kapanır |
| 🔋 **Pil dolunca haber ver** | Şarjdayken pil %100 olunca | Bildirim gösterir ve ses çalar |
| 📶 **Açık kalan hotspot'u kapat** | Erişim noktası 60 dakika açık kalınca | Erişim noktasını kapatır (Shizuku) |
| 🆘 **SMS ile telefonumu bul** | FINDMYPHONE içeren SMS | Kilit açılana kadar en yüksek seste alarm, fener açık |
| 📍 **SMS gelince konumumu gönder** | Seçtiğiniz göndericiden anahtar kelimeli SMS | Konumu açar ve konum alınabilirse bağlantıyı SMS ile yanıtlar; konum alınması garanti değildir |
| 📲 **Telefonu ntfy ile yönet** | ntfy uygulamasından bildirim (uygulama değiştirilebilir) | Bildirim metnindeki komutları bu kural için oluşturulan token ile çalıştırır |

---

## 🎛️ Kabiliyetler Matrisi

### 1. Tetikleyiciler (Olaylar)
FlowPilot zengin bir donanım, radyo ve sistem olayı yelpazesini dinler:

Bir kural en fazla beş bağımsız tetikleyiciyi VEYA mantığıyla birleştirebilir (örneğin Uygulama açıldı VEYA Wi-Fi bağlandı). Oluştur/Düzenle ekranında tetikleyici ekleyip kaldırabilirsiniz. Tüm kaynaklar ortak kural bekleme süresini ve aynı sıralı eylemleri kullanır; geçmiş eşleşen kaynağı gösterir. Eski tek tetikleyicili kurallar ve JSON biçimi korunur.

- 📱 **Uygulama Döngüsü:** Seçilen uygulamanın açılması veya kapanması (düşük maliyetli `UsageStatsManager` geçişleri).
- 🔌 **Güç & Pil:** Şarja takılma / çıkarılma, pil seviyesinin belirlenen yüzdenin üstüne çıkması veya altına inmesi.
- 🔔 **Ses:** Zil modunun normal, titreşim veya sessize alınması; Rahatsız Etme'nin açılması / kapanması (FlowPilot'un kendi eylemlerinin yaptığı değişiklikler döngüyü önlemek için yok sayılır).
- 💡 **Ekran & Durum:** Ekranın açılması / kapanması, kilit ekranının açılması.
- ⏰ **Zaman & Takvim:** Günlük, hafta içi, hafta sonu veya özel seçili gün ve saatlerde zamanlanmış tetikleme ya da isteğe bağlı saat aralığıyla her N dakikada/saatte bir tekrar.
- 📶 **Bağlantılar:** Wi-Fi ağına bağlanma / ayrılma (tüm ağlar veya belirli SSID), Bluetooth cihazına bağlanma / ayrılma.
  - **Mobil ağ türü değişti (Android 12+):** Önceki ve yeni türü seçin (2G, 3G, LTE, 5G NSA, 5G SA veya her iki 5G modu). Telefon izniyle etkin veri SIM kartını izler; kararlı değişiklikler Android 16+ Shizuku erişim noktası eylemlerini tetikleyebilir. Operatör, ikincil NR kanalı boşta olsa bile NSA gösterebilir.
  - **Cihaz durumları** tetikleyici veya koşul olabilir (Wi-Fi, mobil veri, uçak modu, Android 16+ erişim noktası, NFC, Pil Tasarrufu, otomatik parlaklık, koyu tema, otomatik döndürme, konum, ses seviyesi, parlaklık, ekran zaman aşımı ve kilit durumu dahil). Örneğin Erişim noktası açıldığında tetikleyicisini seçip Wi-Fi açık mı kontrol ederek Wi-Fi'ı kapatabilirsiniz. Erişim noktası takibi Android 16 ve üzerindeki Wi-Fi paylaşımını izler. Değiştirmek için Shizuku gerekir. Ses ve parlaklık için desteklenen en yakın basamaklar kullanılır. Motor başlatıldığında mevcut durum tekrar tetiklenmez.
  - **Adlandırılmış Haritalar bağlantıları** yer işaretini, yapılandırılmış konum bilgisini veya tek Android adres eşleşmesini kullanır. Kaydetmeden önce adres eşleşmesini kontrol edin.
  - **Wi-Fi açıldı/kapatıldı** bir ağa bağlanılmasa bile çalışır. Yeni otomasyonlarda tetikleyici ve eylem seçin veya hazır bir senaryo kullanın. Koşullarda eşleşen tetikleyici durumları, tetikleyiciler iki yönü de kapsamıyorsa gizlenir. Alan koşulları yakın zamanda alınmış hassas konum gerektirir.
  - **Gruplu seçiciler:** Aynı ayarın veya olayın seçenekleri (aç/kapat/durumu değiştir, bağlanınca/bağlantı kesilince, zil modları) tek satırdadır; seçmek için satıra dokunun. İki yönlü tetikleyicilerde **İkisinde de** her ikisini birden ekler. Aramaya `wifi kapat` yazınca doğrudan o seçenek gelir.
- 🎧 **Kulaklık:** Kablolu, USB ve Bluetooth ses çıkışları için kulaklık bağlandı / çıkarıldı. İlk kulaklık çıkışı göründüğünde ve sonuncusu kaldırıldığında tetiklenir (ek cihazlar ve dahili hoparlör yok sayılır); izin gerekmez ve açılışta eski durum tekrar işlenmez.
- 🔄 **Sensörler & Hareket:**
  - **Cihazı Çevirme:** Yüzüstü masaya konma veya tekrar çevrilme (Yakınlık + Yerçekimi Z-ekseni, 500ms kararlılık filtresi).
  - **Arkaya çift dokunma:** Telefonun arkasına hızlıca iki dokunuş; güç kaydırıcısı ve **Dene** düğmesi vardır. Yalnız ekran açıkken dinler ve jiroskop gerektirir.
  - **Sallama:** Tetik ayarlarındaki kural bazlı güç kaydırıcısı (6–60 m/s²) ve kaydetmeden önce sallamanın yeterli olup olmadığını canlı gösteren **Dene** düğmesi; tek sallama tek tetik üretir.
  - **Ortam Işığı:** Lüks değerinin belirlenen sınırın altına düşmesi veya üstüne çıkması.
- 📍 **Donanım Coğrafi Çit (Geofence):** Google Play Services `GeofencingClient` ile belirlenen alana giriş/çıkış. Boşta CPU wake-lock kullanmaz; yeniden başlatmada kaybolmayan 50 olaylık kalıcı kuyruk kullanır. Güncel geçiş koordinatları konum şablonlarında kullanılır; eski koordinatlar yerine yeni konum alınır veya değerler boş bırakılır.
  - **Yer bul** ile adres arayın, yakındaki sonuçlara öncelik verin veya bir Google Haritalar işaretçisi yapıştırın. Android paylaşım menüsünden FlowPilot’u seçtikten sonra giriş veya çıkış tetikleyicisinde **Paylaşılan Haritalar bağlantısını kullan** seçeneğine dokunun. Kaydetmeden önce bir sonuç seçin. Elle koordinat girişi de kullanılabilir.
- 🏷️ **NFC Etiketleri:** Fiziksel taramalarda anında hex UID eşleşmesi. Ön plandaki ReaderMode taramaları eşleşen kuralları otomatik çalıştırır; Android arka plan keşfi FlowPilot'ı açar ve eşleşen NFC otomasyonu çalışmadan önce açık onay ister.
- 📞 **Arama & SMS:** Gelen arama çalıyor, yanıtlandı, giden arama başladı, arama bitti; SMS gönderen numaraya ve kelime, önek veya regex kalıbına göre tetikleme.
- 🔔 **Bildirimler:** Seçili uygulamalardan gelen bildirimler ve anahtar kelime filtreleme. FlowPilot'un kendi durum bildirimleri ve HyperOS ses/kulaklık arayüz bildirimleri yok sayılır; yerinde güncelleme veya OEM süreç sonlandırması sonrası Android dinleyiciyi bağsız bırakırsa bildirim kuralları sistemden yeniden bağlanma ister.
  Bildirim erişimi verilmiş olması dinleyicinin bağlı olduğunu garanti etmez. FlowPilot bağlantının kesik olduğunu bildirirse Android ayarlarında FlowPilot bildirim erişimini kapatıp açmayı deneyin. Yeniden bağlantıyı Android yönetir; kaçırılan bildirimler tekrar işlenmez.
- 🎵 **Medya:** Oynatma başladığında, duraklatıldığında veya parça değiştiğinde tetikler; isteğe bağlı medya uygulaması filtresi vardır. Bildirim erişimi gerekir; dinleme yalnızca etkin kurallar ihtiyaç duyduğunda yapılır. Takipçi başladığında zaten mevcut oturumlar olay üretilmeden sessizce başlangıç durumuna alınır; başlangıçtan sonra yeni görülen ve zaten oynayan bir oturum ise oynatma olayı üretir. `${media.title}` ve `${media.artist}` geçici olay değerleridir; günlük veya çalışma geçmişine yazılmaz. Şablon destekli eylemler bu değerleri açıkça gösterebilir veya gönderebilir.

---

### 2. Koşullar (Mantıksal Filtreler)
Kurallar yalnızca koşulları sağlandığında çalışır. Koşulları VE veya VEYA ile birleştir, grupları iç içe kur ve herhangi bir grubu DEĞİL (NOT) ile tersine çevir:

- ⏳ **Zaman Aralığı:** Yalnızca belirlenen saatler arasında çalış (örn: 23:00 - 07:00, gece yarısını geçen aralıklar tam desteklenir).
- 📅 **Haftanın Günleri:** Hafta içi, hafta sonu veya özel seçili günler.
- 🔋 **Pil Seviyesi:** Pilin belirli bir yüzdenin $\ge$ veya $\le$ olması.
- ⚡ **Şarj Durumu:** Cihazın şarjda veya pilde olması koşulu.
- 📲 **Ekran Durumu:** Ekranın açık veya kilitli olması koşulu.
- 📶 **Wi-Fi Ağı:** Yalnızca belirli bir Wi-Fi ağına (SSID) bağlıyken çalış.
- 🎧 **Bluetooth Cihazı / Kulaklık:** Seçili (veya herhangi bir) Bluetooth cihazının ya da kablolu/USB/Bluetooth kulaklığın bağlı olması.
- 🔕 **Rahatsız Etmeyin, Zil Modu, Uçak Modu:** DND'nin açık olması, zil modunun normal/titreşim/sessiz olması veya Uçak modunun açık olması.
- 🌐 **Radyolar ve Konum:** Mobil veri, Wi-Fi radyosu, Konum, NFC, Pil Tasarrufu veya Otomatik parlaklık açık olsun.
- 🔌 **Şarj Türü / Pil Sıcaklığı:** AC, USB veya kablosuz şarj olsun ya da pil belirli bir sıcaklığın üstünde olsun.
- 🏷️ **Etiketler:** Kurallara etiket ver, ana listeyi etikete göre süz.
- 📱 **Uygulama ön planda:** Yalnızca seçilen uygulama ekrandayken çalış (Kullanım Erişimi).
- 🏷️ **Değişken eşittir:** Bir JSON komutunun ayarladığı kalıcı değişkeni eşleştir (örneğin mod bayrağı).
- 🧩 **İç İçe Mantık:** Koşulları grup başına VE/VEYA ile birleştir, bir grubu tersine çevir ve dört seviyeye kadar iç içe kur.

---

### 3. Eylemler (İşlemler)
Tek bir kuralda birden çok eylemi sürükle-bırak yöntemiyle dilediğiniz sırada çalıştırın ve eylemler arasına gecikme (0–300 sn) ekleyin:

Kural eksikse Kaydet, geçersiz tetikleyici veya eylemi işaretleyip neyin düzeltilmesi gerektiğini açıklar.

- 🌐 **Bağlantı Kontrolü (Shizuku ile):** Wi-Fi, Mobil Veri, Uçak Modu, Bluetooth, GPS Konum ve Wi-Fi Erişim Noktası (Android 16+) açma/kapatma.
- 🖥️ **Ekran & Sistem:** El Feneri açma/kapatma, Koyu Tema (Shizuku), Ekranı Otomatik Döndürme, Otomatik parlaklık, Parlaklık seviyesi, Ekranı Kilitleme (Shizuku), Pil Tasarrufu (Shizuku veya `WRITE_SECURE_SETTINGS`), NFC (Shizuku) ve Uygulamayı Zorla Durdurma (Shizuku).
- 🔊 **Ses & Uyarılar:** Rahatsız Etmeyin (DND) açma/kapatma, Ses Profilleri (Normal / Titreşim / Sessiz), Medya, Bildirim ve Alarm Sesi (%0–100), Ses Çalma (Bildirim, alarm kanalında Alarm, Zil sesi veya Özel ses; 1–60 sn, isteğe bağlı kilit açılınca durdurma), Titreşim Şablonları (Tek darbe, Çift dokunuş, Uyarı, Kalp atışı, Üçlü dokunuş, SOS) ve Bildirim Gösterme. Her ses seviyesi eyleminin kuralda ayrı kaydedilen bir yüzdesi vardır. Cihazın minimum seviyesi ve kademeleri uygulanabilir değerleri sınırlar; minimumun altındaki istekler veya sistemden geri okuma uyuşmazlıkları başarısız olarak bildirilir. Bazı cihazlarda bildirim ve zil sesi birbirine bağlı olabilir.
- 🔁 **Durum değiştirme:** Wi-Fi, Bluetooth, NFC, mobil veri, Uçak modu, erişim noktası, Konum, Koyu tema, otomatik döndürme, otomatik parlaklık, Pil Tasarrufu ve Rahatsız Etmeyin için durum değiştirme eylemi de vardır: açıksa kapatır, kapalıysa açar. Mevcut durum okunamazsa hiçbir şey değiştirilmez.
- 🎵 **Medya Kontrolleri:** Oynat, duraklat, oynat/duraklat, sonraki veya önceki parça; isteğe bağlı olarak belirli bir medya uygulaması hedeflenebilir. Medya oturumlarına erişim için bildirim erişimi gerekir; kullanılabilirlik oynatıcıya bağlıdır.
- 🔔 **Bildirimi Kapat:** Alınan bildirimle tetiklenen kurallarda o bildirimi veya aynı uygulamanın tüm etkin bildirimlerini kapatır. Bildirim erişimi ve bağlı dinleyici gerekir; bildirim anahtarı hiçbir zaman günlüğe yazılmaz veya dışa aktarılmaz ve yalnızca bir kural kapatmadan önce bekliyorsa bekleyen akış kaydında şifreli olarak tutulur. Kaldırma istenir ancak doğrulanmaz. Bu eylemi kullanan kuralda Bildirim alındığında tetikleyicisi bulunmalıdır.
- 🎵 **Şarkı ara veya aç:** Spotify ya da YouTube Music'te şarkı adına göre arayın veya desteklenen şarkı bağlantısını seçili uygulamada açın. Her iki alanda `${notification.text}` gibi tetikleyici değişkenleri kullanılabilir; çözümlenen bağlantı seçilen servise uygun olmalıdır. YouTube Music bağlantılarının başındaki ve sonundaki boşluklar doğrulamadan önce temizlenir. Otomatik oynatma garanti değildir; davranış oynatıcıya, hesaba ve Android arka plan kısıtlarına bağlıdır.
  Düzenleyici, yüklü olmayan veya devre dışı müzik uygulamalarını belirtir; kaydetmek ve elle çalıştırmak için seçili uygulama yüklü ve etkin olmalıdır.
- 📸 **Ekran zaman aşımı ve ekran görüntüsü:** Ekran zaman aşımını ayarlayın (15 sn ile 10 dk arası) veya ekran görüntüsü alın (Shizuku; tamamlanma durumu doğrulanamaz).
- 📷 **Fotoğraf çek:** Arka veya ön kamera. **Otomatik**, Shizuku ile telefonun kamera uygulamasını, o yoksa veya yeni fotoğraf çıkmazsa FlowPilot'un kendi kamerasını kullanır; iki yöntem tek başına da seçilebilir. FlowPilot kamerası Kamera ve Diğer uygulamaların üzerinde göster izinlerini ister, çalışırken her zaman önizleme gösterir ve `Pictures/FlowPilot` klasörüne kaydeder. Telefonun kilidi açık olmalıdır. Telefon kamerası yöntemi yeni fotoğrafı dahili depolamadaki `DCIM` klasöründe arar. FlowPilot'un ön kamerasında, ön izleme ile kaydedilen fotoğrafın aynalı olup olmayacağını bir aynalama anahtarı belirler (varsayılan kapalı).
- 🗣️ **Çevrimdışı Seslendirme (TTS):** Cihazın yerleşik TTS motoruyla metinleri sesli olarak okuyun (konuşma hızı ayarlı). Ses seçicide **Sistem varsayılanı** (telefonun çevrimdışı TTS sesi veya en iyi çevrimdışı yedek) bulunur ve örnek metin seçili sesin dilinde önizlenir. Şablonlarda `${notification.text|stripPrefix:"tts"|trim}`, `${sms.otp}`, `${call.state}` ve `${batteryPercent}` gibi tetikleyici verileri kullanılabilir; ses ihtiyaç anında sentezlenir ve önbelleğe alınır.
- ⏱️ **Saat & Sayaç:** İsteğe bağlı değişkenli etiket ve tekrar günleriyle sistem alarmı kurma veya zamanlayıcı başlatma (1 sn – 24 saat). Onay ekranı, alarmın gerçekten kurulması ve kapatıldıktan sonra silinmesi Saat uygulamasına bağlıdır.
- 📅 **Takvim etkinliği:** Seçilen yazılabilir takvimde değişken destekli bilgilerle, isteğe bağlı günlük, haftalık, aylık veya yıllık tekrar ve dört hafta öncesine kadar hazır veya özel hatırlatma içeren etkinlik oluşturun. Her tetikleme yeni bir etkinlik veya seri oluşturur; hatırlatma ve eşitleme takvim sağlayıcısına bağlıdır. Takvim izinleri ve açık seçim gereklidir.
- 🚀 **Uygulama & Web:** Cihazdaki bir uygulamayı açma veya web bağlantısına yönlendirme.
- 💬 **Telefon & SMS:** Arama ekranını açma, doğrudan telefon araması başlatma, doğrudan arka planda SMS gönderme veya SMS taslağı hazırlama.
- **Termux komutu çalıştır:** Termux’u [F-Droid](https://f-droid.org/packages/com.termux/) veya [GitHub](https://github.com/termux/termux-app/releases) üzerinden yükleyin. Kaynak değiştirirken Termux’u kaldırmadan önce dosyalarını yedekleyin. **Ayarlar → Gelişmiş** bölümünde Termux komutlarını açıp kurulum adımlarını tamamlayın. Komutu Termux’ta yazdığınız gibi girin. Örneğin `python ~/bot.py`. **Gelişmiş** modda çalıştırılabilir dosyanın yolunu, her satıra bir argümanı ve isterseniz çalışma dizinini girin. FlowPilot değişkenleri yalnızca Gelişmiş moddaki argümanlarda kullanılabilir. Mesajdan çalıştırmak için ayrıca uzaktan çalıştırma ayarı ve kuralın tokenı gerekir. Root veya Shizuku gerekmez.
  - Eski APK’ları temizlemek için önce Termux’ta bir kez `termux-setup-storage` çalıştırın, ardından `find ~/storage/downloads -name '*.apk' -mtime +30 -delete` komutunu kullanın. Bu komut eşleşen dosyaları kalıcı olarak siler.
- 🔗 **HTTPS Webhook:** Canlı şablon değişkenleriyle dış sunuculara güvenli HTTP istekleri (`GET`, `POST`, `PUT`, `PATCH`, `DELETE`, `HEAD`) gönderin; başlıklar ve anahtarlar AES-256-GCM Keystore ile cihazda şifrelenir.
- 📋 **Panoya kopyala:** Çıktı metnini, örneğin `${sms.otp}` ile SMS kodunu, panoya kopyalayın. Kopyalanan metin günlüklere veya geçmişe yazılmaz; Android 13 ve sonrası pano önizlemesinde gizler.
- 🧾 **JSON komutları:** Bildirim, SMS veya başka bir şablon kaynağından sınırlı, sürümlü komut çalıştırın. Tüm normal eylemler desteklenir; iç içe `EXECUTE_JSON_COMMAND` reddedilir. Mevcut eylem izinleri ve yetenek kontrolleri geçerlidir. Ortak bir sır kullanmak için isteğe bağlı **Token** alanını doldurun veya **Token oluştur** düğmesine dokunun. Her mesaj aynı tokenı içermelidir. **Örnek komutu kopyala** düğmesi feneri açıp kapatmak için gönderebileceğiniz bir komut verir. Token olmadan eşleşen içerik ücret doğurabilecek SMS veya arama, ağ değişikliği ya da cihaz kilitleme başlatabilir. Güvenilir kaynaklar ve kısıtlayıcı filtreler kullanın. Sonraki webhook veya SMS eylemi sonucu iletebilir; bildirim başlığı ve mesajı bağımsız filtrelenebilir. Ayrıntılı şema ve güvenlik bilgileri [komut sözleşmesinde](skills/flowpilot-json-command/references/json-commands.md) ve [kurulabilir ajan skill'inde](skills/flowpilot-json-command/SKILL.md) yer alır. `SET_VARIABLE` ve `SET_RULE_ENABLED` değişken saklar ve diğer kuralları açıp kapatır, istenirse N dakika sonra geri alır. Bir ajan ayrıca tam bir kural içeren `CREATE_RULE` komutu gönderebilir; kural her zaman kapalı oluşturulur (ortak token yalnız tanımladıysan istenir), izinleri sen inceleyip açarsın. **Otomasyon oluştur** ekranındaki **JSON İçe Aktar** kartından da doğrudan `CREATE_RULE` JSON yapıştırabilir ya da **JSON dosyası seç** ile bir `.json` dosyası açabilirsin; tek dokunuşluk **AI prompt'u kopyala** düğmesi de oradadır. `SET_VARIABLE` ve `SET_RULE_ENABLED` yalnız JSON ile kullanılır. Bu yolların çoğu yalnız birim testleriyle doğrulandı.
- 📲 **ntfy ile kontrol:** **Telefonu ntfy ile yönet** hazır kuralı, ntfy bildirimlerinden gelen token korumalı komutları çalıştırır. Komutların arka planda işlenmesi için FlowPilot’ta pil optimizasyonunu kapatın.
- 🧩 **Şablon Değişkenleri:** Seslendirme, bildirim, webhook, SMS, telefon, URL, alarm ve zamanlayıcı metinlerinde `${...}` kullanın. Şablon destekleyen her eylem alanı, kuralın tetikleyicilerine göre filtrelenmiş aynı aranabilir seçiciyi ve `trim`, `stripPrefix`, `drop`, `truncate`, `lower`, `upper`, `default`, `urlencode`, `jsonescape` filtrelerini sunar. Global değerler: `${trigger}`, `${trigger.index}`, `${batteryPercent}`, `${isCharging}`, `${wifiSsid}`, `${time}`, `${timestamp}` ve `${rule.name}`.

---

### 4. Akıllı Verimlilik & Kolaylıklar
- **Hızlı Ayarlar Kutusu ve Motor Bildirimi:** Otomasyon motorunu bildirim çubuğundan tek dokunuşla açıp kapatabilme veya canlı durumunu görme. Motor durumu ve başlatma hatası bildirimleri, arka plan yeniden başlatmalarından sonra da FlowPilot'ın İngilizce, Türkçe veya sistem dili ayarını izler.
- **Material 3 Ana Ekran Widget'ı:** Aktif kural sayısını gösteren ve tek dokunuşla motoru duraklatıp sürdüren yerel `AppWidgetProvider` (RemoteViews) widget'ı.
- **Canlı Eylem Testi:** Bir kuralı kaydetmeden önce oluşturduğunuz eylemleri doğrudan cihazınızda test edebilme.
- **Kurala Özel Ana Ekran Kısayolu:** Düzenle → Gelişmiş bölümünden başlatıcıya kısayol sabitleyin. Dokunulduğunda kural yeniden yüklenir ve çalıştırmadan önce onay ister; devre dışı veya silinmiş kurallar çalışmaz, sessiz çalıştırma yoktur. HyperOS'ta bu izin verilmemişse FlowPilot Ana ekran kısayolları izin sayfasını açar.
- **Kurala Özel Kontrol Paneli Kutucukları:** Oluşturma ekranından veya Düzenle → Gelişmiş bölümünden en fazla 10 otomasyonu kendi ikonuyla ayrı hızlı ayar kutucuğu olarak ekleyin. Android 13+ sistem ekleme penceresi açar; eski sürümlerde kutucuğu panel düzenleme ekranından sürükleyin. Dokunuş kuralı hemen çalıştırır; kilitli cihazda önce kilit açılır.
- **Güvenli Kural Çoğaltma:** Mevcut bir kuralı tek tıkla çoğaltma; webhook şifreleri hedef kopya için Keystore ile yeniden şifrelenir.
- **Çalışma Geçmişi ve Sorun Giderme:** Son 100 kural yürütmesini, eylem bazında sonuçları, maskelenmiş güvenli detayları, tekrarlayan tek eylemli hatalar için kural/eylem/neden bazlı gruplamayı (başarısız çalışma yapılandırılmış `ActionDiagnosticReason` içeren tek bir başarısız eyleme sahip olduğunda), içerik taşımayan yapılandırılmış tanı kodlarını (ör. geçersiz müzik bağlantılarında güvenli neden kodu ve beklenen/gözlenen video kimliği uzunluğu) ve eylem bazlı şablon tanılarını (`notification.text` / `notification.bigText` yok/boş/mevcut durumu, sözdizimi veya bilinmeyen değişken bayrakları ve boş çıktı durumu) yerel günlükte saklama. Ham sağlayıcı hataları, özel URI'ler, yerel dosya yolları, URL'ler, kimlik bilgileri, bildirim metinleri ve telefon numaraları kalıcı olarak saklanmaz. Çalışmaya dönüşmeyen olaylar geçmişe kaydedilmez.
  Eylemin nedeni saptayabildiği durumlarda geçmiş; Shizuku, izin, sistem komutu, durum okuması, hedef uygulama veya işleyici, medya oturumu, geçersiz girdi ve ağ hataları için güvenli nedenleri de gösterir. Gözlemlenmeyen nedenler tahmin edilmez; diğer hatalar genel kalır ve eski kayıtlar okunabilir.
  Uygulama açma istekleri hata verilmeden engellenebilir; geçmiş bu sonuçları doğrulanmadı olarak gösterir. Eski JSON komut kayıtlarında iç eylem saklanmadığından onlar da doğrulanmadı olarak gösterilir.
  Tanınan webhook hatalarında geçmiş, saklanan mesajı göstermeden HTTP yanıt durumunu da gösterir; tanınmayan mesajlar genel kalır.
  Her geçmiş kartı bir ayrıntı görünümü açar (durumun anlamı, tetikleyici, zamanlama, eylem bazında denenen işlem, gözlenen sonuç, neden kodu ve önerilen çözüm) ve hata bildirimine ya da bir yapay zekâ ajanına yapıştırılabilecek temizlenmiş bir Markdown raporunu (uygulama ve Android sürümü, cihaz modeli, kural yapısı, eylem sonuçları ve neden kodları) panoya kopyalar. Raporlar ve saklanan tanılar telefon numarası, SMS veya bildirim metni, webhook URL/başlık/gövde, JSON komut metni, belirteç veya ağ tanımlayıcısı içermez.
- **Çakışma Uyarıları:** Birbirine zıt durum eylemleri içeren kurallarda otomatik, engelleyici olmayan akıllı uyarı sistemi.
- **İlk Açılış Turu:** Altı adımlı spotlight turu (karşılama, şablonlar, oluştur, motor durumu, ayarlar, bitiş) ilk açılışta ilgili alanları vurgular; kural listeniz doluysa oluşturma adımı atlanır. Turu dilediğiniz an atlayabilirsiniz; tamamlandığı cihazda hatırlanır ve Ayarlar → Turu yeniden başlat ile tekrar açılır.

---

## 🛡️ Shizuku Kurulum Kılavuzu

FlowPilot, yetkili işlemleri (Mobil Veri, Uçak Modu, GPS, Koyu Tema, Uygulama Kapatma) root gerektirmeden güvenle yürütebilmek için **Shizuku** köprüsünü kullanır.

1. **Shizuku'yu Yükleyin:** [Google Play](https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api) veya [GitHub](https://shizuku.rikka.app/) üzerinden indirin.
2. **Shizuku Servisini Başlatın:**
   - **Android 11 ve üzeri (Kablosuz Hata Ayıklama):** Bilgisayara gerek kalmadan Geliştirici Seçenekleri > Kablosuz Hata Ayıklama üzerinden doğrudan telefonda başlatın.
   - **Bilgisayardan (ADB ile):** Şu komutu çalıştırın:
     ```bash
     adb shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh
     ```
3. **FlowPilot'a İzin Verin:** FlowPilot'ı açın ve ekranda beliren Shizuku yetkilendirmesini onaylayın.
4. Yetkilendirilen işlemler, cihaz ve sistem desteğine bağlı olarak kullanılabilir; yetki başarılı çalışmayı garanti etmez.

---

## 🔒 Gizlilik ve Sıfır-Güven İlkesi

FlowPilot kullanıcı gizliliğine tavizsiz bir bağlılıkla tasarlanmıştır:

- 🚫 **Sıfır Telemetri:** Firebase Analytics, Sentry, uzaktan çökme raporlayıcıları veya takip SDK'ları yer almaz.
- **Yer arama** Android önerilerini kullanır. Ad eşleşmezse veya daha fazla sonuç isterseniz Photon üzerinden [OpenStreetMap](https://www.openstreetmap.org/copyright) aranır. Photon arama metnini yakındaki konumunuz olmadan alır. Android isteğe bağlı olarak yakındaki bir alanı kullanabilir. İşaretçiler yerel olarak çözümlenir ve çözülemeyen Haritalar bağlantıları Google ile kontrol edilir. Yalnızca adres varsa yer adı boş kalır. API anahtarı gerekmez.
- 🔄 **İsteğe Bağlı Güncelleme Kontrolü:** Release sürümü herkese açık GitHub Releases API'sini varsayılan olarak otomatik biçimde günde en fazla bir kez kontrol eder; hesap veya cihaz kimliği göndermez. Otomatik kontrol Ayarlar'dan kapatılabilir, manuel kontrol kullanılabilir. Debug sürümü kontrol yapmaz.
- 📵 **Bulut Eşitlemesi Yok:** FlowPilot kuralları, günlükleri veya sırları otomatik olarak bir bulut hesabıyla eşitlemez. Kullanıcının yapılandırdığı eylemler seçilen verileri dış alıcılara gönderebilir.
- 🛡️ **Android Keystore Koruması:** Webhook şifreleri ve özel başlıklar AES-256-GCM ile Android Keystore içinde, cihaz desteklediğinde donanım destekli olarak korunur. Eylemlerden önce **Bekle** kullanan kurallarda yalnızca bekleme sonrası eylemlerin gerçekten başvurduğu olay şablonu değerleri bekleme bitene kadar aynı Keystore AES-GCM korumasıyla şifreli tutulur (ve akış çalıştırıldığında, iptal edildiğinde, yeniden başlatıldığında ya da kural düzenlendiğinde, devre dışı bırakıldığında, silindiğinde veya değiştirildiğinde hemen temizlenir). Eylemler olay değerine başvurmuyorsa hiçbir şey saklanmaz; bu değerler geçmişe, çalışma raporlarına, günlüklere, arayüze veya yedeklere asla yazılmaz.
- 🙈 **Günlük ve Tanılama Gizliliği:** Çalışma geçmişi ve günlüklerde hassas içerik maskelenir veya dışlanır; kalıcı tanı kayıtları içerik taşımayan durum kodları ve sınırlı sayısal meta veriler tutar. Telefon numaraları ve webhook alanları dahil yapılandırılmış değerler düzenleyicide görünür olabilir; temel (şifresiz) dışa aktarımlar telefon numaralarını, SMS gönderen filtrelerini, webhook bilgilerini, JSON komut kaynağını ve takvim hesaplarını çıkarır.

### Şeffaf İzin Açıklamaları
FlowPilot hassas izinleri yalnızca açık otomasyon özelliklerini yerine getirebilmek için talep eder:
- `QUERY_ALL_PACKAGES`: Android 11+ sürümlerinde Uygulama Tetikleyici ve Uygulama Açıcı listelerini gösterebilmek için gereklidir.
- `SYSTEM_ALERT_WINDOW`: Arka plan otomasyonlarının diğer uygulamaları açmasına yardımcı olabilen isteğe bağlı özel erişimdir. Diğer uygulamaların üzerine çizime de izin verir; Android veya cihaz kısıtlamaları açmayı yine engelleyebilir ve oynatma garanti değildir.
- `CAMERA` (Android 9 ve altında ayrıca `WRITE_EXTERNAL_STORAGE`): yalnızca FlowPilot kamerasıyla Fotoğraf çek için istenir; bu yöntem `SYSTEM_ALERT_WINDOW` da gerektirir. Gizli çekim yoktur.
- **Bildirim erişimi:** Bildirim tetikleyicileri ile medya oturumu tetikleyicileri ve kontrolleri için gereklidir; Android bildirim erişimi ayarlarında FlowPilot'a izin verin.
- `com.termux.permission.RUN_COMMAND`: Termux komutu çalıştıran kurallar için istenir. Termux’un dış uygulamalara izin vermesi gerekir.
- `RECEIVE_SMS` & `SEND_SMS`: Yalnızca SMS tetikleyicisi ve doğrudan SMS gönderme eylemlerinde kullanılır.
- `ACCESS_BACKGROUND_LOCATION`: Google Play Services geofence takibini (`GeofencingClient`) ve kullanıcı tarafından yapılandırılan konum şablonlarını destekler; pil tüketimi cihaza ve koşullara bağlıdır.
- `FOREGROUND_SERVICE_LOCATION`: Android 14+ sürümlerinde geofence ve aktif konum görevlerinin arka planda sorunsuz sürmesi için gereklidir.
- `REQUEST_INSTALL_PACKAGES`: Yalnızca kullanıcı "İndir ve yükle"ye dokunduktan sonra resmi FlowPilot GitHub sürümünden indirilen APK için Android yükleyicisini açar. FlowPilot gözetimsiz indirme veya kurulum yapmaz.

*Not: FlowPilot, bu temel otomasyon izinlerinden feragat etmemek adına Google Play Store dağıtımı hedeflemez. Doğrulanmış APK'ları doğrudan GitHub Releases üzerinden edinebilirsiniz.*

---

## 🔐 Sürüm APK'sını Doğrulama

GitHub Actions tarafından derlenen sürümler, imzalı APK için derleme kaynak kanıtı (build provenance) yayımlar. İndirdiğiniz dosyayı bu depoya karşı doğrulayın:

```bash
gh attestation verify FlowPilot-vX.Y.Z.apk --repo emi-ran/flowpilot
apksigner verify --print-certs FlowPilot-vX.Y.Z.apk
sha256sum FlowPilot-vX.Y.Z.apk
```

- `gh attestation verify` (GitHub CLI 2.49+) APK özetinin bu deponun release iş akışı tarafından kanıtlandığını doğrular ve kaynak commit'i yazdırır. Kanıt adımı eklenmeden önce yayımlanan sürümlerde kanıt bulunmaz.
- `apksigner verify --print-certs` çıktısında `Signer #1 certificate SHA-256 digest: f1e45d3a669954ddfb858d5d3a964a2fa7ba3d00bcb0e65b5ced1ca6d5a79f2b` görünmelidir.
- `sha256sum` sonucu yayımlanan `.sha256` dosyası ve sürüm notlarındaki özetle eşleşmelidir.

Herhangi bir kontrol başarısız olursa APK'yı yüklemeyin. Gradle bağımlılık sağlama toplamları, depo filtreleri ve tüm doğrulama adımları [`docs/security/supply-chain.md`](docs/security/supply-chain.md) dosyasında belgelenmiştir.

---

## 📦 Yedekleme ve Kurtarma

| Mod | Biçim | Güvenlik | Ne Zaman Kullanılır? |
| :--- | :--- | :--- | :--- |
| **Temel yedek** | Düz Metin JSON | Telefon numaraları, SMS gönderen filtreleri, webhook bilgileri, JSON komut kaynağı, Termux komut ayarları ve takvim hesapları çıkarılır; SMS metni, Wi-Fi adları ve konumlar dosyada kalır | Paylaşmadan önce kalan içeriği inceleyerek dışa aktarım |
| **Parolalı tam yedek** | Şifreli Paket | **AES-256-GCM + PBKDF2** (600.000 iterasyon, salt + IV, en az 8 karakter parola) | Tüm webhook sırları, telefon numaraları ve aktiflik durumlarıyla eksiksiz yedek |

Geri yükleme çok kolaydır: Dosyanızı seçin, parolanızı girin ve **Birleştir** veya **Üzerine Yaz** tercihinizi yapın. İçe aktarılan sırlar hedef cihazın yerel Android Keystore'u ile anında yeniden şifrelenir.

Normal JSON ile içe aktarılan kurallar devre dışı bırakılır; şifreli geri yüklemede etkinlik durumları korunur. TTS ses dosyaları yedeğe dahil edilmez. Ses şablonları taşınabilir ve ilk oynatmada sentezlenir; metni olmayan eski kurallar için içe aktarma sonrası yeni bir mesaj gerekir.

---

## 🛠️ Mimari ve Teknolojiler

FlowPilot modern Android mimari prensiplerine sadık kalır:

```
FlowPilot
├── app/src/main/java/com/flowpilot/app/
│   ├── actions/          # Eylem yürütücüleri: Shizuku, Ses, TTS, Webhook, SMS, Sistem
│   ├── analysis/         # Çakışma analizi (AutomationConflictAnalyzer) ve kontroller
│   ├── data/             # Veri modelleri, JSON serileştirme, DataStore depoları, Yedekleme
│   ├── diagnostics/      # ReasonCode, DiagnosticText, RuleDiagnostics, RunReportFormatter
│   ├── engine/           # Ön plan AutomationService, Alıcılar, Sensör takipçileri
│   ├── permission/       # Yetki ve kurulum durumu kontrolleri
│   ├── places/           # API anahtarsız yer arama (Android Geocoder + Photon) ve Haritalar bağlantı çözümleme
│   ├── quicksettings/    # Hızlı Ayarlar Servisi (TileService)
│   ├── shortcut/         # Kurala özel ana ekran kısayolları
│   ├── ui/               # Jetpack Compose Arayüzü (Material 3 Tema, Ekranlar, Bileşenler, Tanıtım Turu)
│   ├── update/           # Uygulama içi güncelleme kontrolü, indirme ve kurulum akışı
│   └── widget/           # Ana ekran widget'ı (AppWidgetProvider + RemoteViews)
└── app/src/test/         # Deterministik JUnit birim testleri
```

- **Dil:** Kotlin 2.2.10
- **Arayüz:** Jetpack Compose & Material 3
- **Eşzamanlılık:** Kotlin Coroutines & StateFlow
- **Depolama:** Jetpack DataStore (Preferences & JSON)
- **Şifreleme:** Android Keystore (AES-256-GCM)
- **Sistem Köprüsü:** Shizuku AIDL IPC
- **Widget:** Yerel AppWidget (`AppWidgetProvider` + `RemoteViews`)
- **Hedef SDK:** Android 16 (API 36) &bull; **Minimum SDK:** Android 8.0 (API 26)

---

## 📥 Kaynak Koddan Derleme

### Gereksinimler
- JDK 17 (OpenJDK veya Eclipse Temurin)
- Android SDK (Platform 36, Build-Tools 36.0.0+)
- Python 3 (SDK'sız sözleşme kontrolleri için)
- Git

```bash
# Depoyu klonlayın
git clone https://github.com/emi-ran/flowpilot.git
cd flowpilot

# Birim testlerini çalıştırın
./gradlew testDebugUnitTest

# SDK'sız sözleşme kontrollerinin tamamını çalıştırın
for script in scripts/*.py; do python "$script" || exit 1; done

# Hata ayıklama (Debug) APK'sını oluşturun
./gradlew assembleDebug
```

Derlenen APK çıktısı:
```text
app/build/outputs/apk/debug/app-debug.apk
```

Cihazınıza doğrudan ADB ile yükleyin:
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Debug derlemeleri **FlowPilot Dev** adıyla ve `com.flowpilot.app.debug` uygulama kimliğiyle kurulur; release uygulaması `com.flowpilot.app` olarak kalır, böylece ikisi yan yana durabilir. Shizuku, bildirim erişimi ve diğer ayrıcalıklı izinleri debug uygulamasına ayrıca verin. Debug derlemeleri release güncelleme kontrollerini atlar.

---

## 🤝 Katkıda Bulunma

Hata bildirimleri, öneriler ve kod katkıları memnuniyetle karşılanır!
- Başlamadan önce [CONTRIBUTING.md](CONTRIBUTING.md) dosyasını inceleyebilirsiniz.
- Bir sorunla karşılaştıysanız [Hata Bildirimi](https://github.com/emi-ran/flowpilot/issues/new?template=bug_report.md) oluşturabilirsiniz.
- Yeni bir tetikleyici veya eylem öneriniz varsa [Özellik İsteği](https://github.com/emi-ran/flowpilot/issues/new?template=feature_request.md) şablonunu kullanabilirsiniz.

---

## 📄 Lisans

FlowPilot, **[GNU General Public License v3.0 (GPL-3.0)](LICENSE)** kapsamında lisanslanmış özgür ve açık kaynaklı bir yazılımdır.

<div align="center">
  <br/>
  <b>Android Güç Kullanıcıları için ❤️ ile Geliştirildi</b>
</div>

Düzenleyicinin **Yap** bölümünde **Bekle** devam etmeden önce dakika ve saniye kadar duraklatır ve tetikleyici tekrar olursa süreyi baştan başlatabilir; **Eğer / değilse** o anda koşulları kontrol edip **O zaman** ya da **Değilse** eylemlerini çalıştırır. İki tarafta da kullanılan bir eylem tek ayar kümesini paylaşır. Hotspot ve el feneri tetikleyicilerinin sürme süresi kendi kartındadır; tetikleyici değişiklikleri bu süreleri sıfırlar. Bekleyen akışlar geçmişten iptal edilebilir.

Mevcut kuralların JSON içeriği kural ayrıntılarından incelenip düzenlenebilir. Eylem gecikmeleri önceki eylem tamamlandıktan sonra başlar ve birbirine eklenir. Değişken seçici kullanılabilir yer tutucuları kaynaklarına göre gruplar.
