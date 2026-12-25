# Lyri — Arayüz cilası (Plan 1.5) — Kısa tasarım

Durum: Onaylandı (2026-12-18). Ana tasarım: `2026-12-18-lyri-design.md`.

## Neden
Plan 1 sonrası tablet testinde Lyri, Kicker ve Resiscik'e "az biraz" benziyor; söz ekranı sitedekine göre çok sade (bulanıklık, parıltı, animasyon yok). Hedef: uygulamanın Kicker/Resiscik ailesinden görünmesi, söz ekranının lechixy.dev'deki gibi hissettirmesi.

## Hedefler
1. **Uygulama kabuğu (Kicker/Resiscik gibi)**
   - Tema seçeneklerine **AMOLED** eklenir (koyu + `background`/`surface`/`surfaceContainer` siyah), Kick ile aynı.
   - Üst çubuk: solda ana renkte, parlayan ve gradyanla akan uygulama adı (Kick `ColoredAppText` stili; debug'da "Lyri Test"), sağda yuvarlak tonal ikon butonu olarak **Ayarlar** dişlisi.
   - Ayarlar alt menüden çıkar; alt menü/ray: Şimdi Çalıyor, Kütüphane. Ayarlar ayrı rota, geri tuşuyla dönülür.
   - Ayarlar: Kicker gibi yan liste + "Ayarlarda ara" kutusu (başlık ve özet metninde arar). Bölüm başlıkları: küçük ana renkte ikon + kalın başlık. Satırlar yuvarlak köşeli koyu kartlarda.
   - Hakkında: ortada parlayan uygulama adı, sürüm kartı (sürüm + "GitHub'da incele"), "@lechixy tarafından geliştirildi" kartı, LRCLIB atfı.
2. **Şimdi Çalıyor arka planı: bulanık kapak** (kullanıcı seçimi a)
   - Kapak tüm ekranı kaplayacak şekilde ölçeklenir, Android 12+ `Modifier.blur(~80dp)`, üstüne siyah karartma (~%55) ve kapak renginden hafif gradyan. Android 11'de bulanıklık yok: mevcut kapak-rengi gradyanı.
   - Şarkı değişince arka plan çapraz geçişle (crossfade ~600 ms) değişir.
3. **Söz ekranı (sitedeki `SpotifyLyrics` temel görünümü)**
   - Aktif satıra uzaklık (en çok 3): saydamlık 0,55 / 0,44 / 0,34; bulanıklık 0,55 / 1,15 / 1,9 px (sitedeki CSS px; Android'de dp olarak aynı sayılar). Yalnız Android 12+ ve takip modundayken bulanık. Geçişler ~250 ms.
   - Aktif satır: beyaz, ana renkte %40 parıltı (gölge `0.75em`).
   - Kelime dolumu: kelime içinde soldan sağa dolum (lit beyaz → unsung `#A9ADBD`), sert kenarlı gradyan; kelimesiz (sadece satır zamanlı) satırlar bütün olarak beyaz.
   - Harf kalkışı: aktif kelimenin her harfi `phase = clamp(wordProgress·1.28 − index/count·0.35, 0, 1)`, `lift = sin(phase·π)`; `translateY = −0.045em·lift`, `scale = 1 + 0.12·lift`, ana renkte parıltı `0.32em·lift`.
   - Kenar maskesi: üstte %13, altta %17 soluklaşma.
   - Boşluk noktaları: aktif değilken görünmez (yükseklik korunur, 1.85rem≈30dp); aktifken yay animasyonuyla (stagger 65 ms) belirir; her nokta `light = clamp((progress·3 − step)·1.25, 0, 1)` ile parlar, `scale = 0.92 + light·0.18`.
   - Kaydırma: yay (sitedeki stiffness 320, damping 38), aktif satır ortası görünür alanın %33'ünde.
   - Elle kaydırma: takip bırakılır; tüm satırlar 0,85 saydamlık, bulanıklık yok, "Sözleri takip et" butonu çıkar; butona basınca anında aktif satıra döner. 3 sn bekleme kalkar (site de beklemiyor; buton var).

## Hedef dışı
- 16 hareket, kelime efektleri, kütüphane (Plan 2–3). Bu iş onların üstüne kurulacağı temel görünümdür.
- Kick'in kış modu, kart animasyonları.

## Anti-hedef
- 60 fps altına düşen söz ekranı. Harf animasyonu yalnız aktif satırda; diğer satırlar tek `Text`.

## Yaklaşımlar
- **Seçilen:** Compose içinde yerel uygulama — `graphicsLayer` (alpha, blur `RenderEffect`), `TextMeasurer` ile harf düzeni, `Animatable` yay kaydırma. Hızlı, ek bağımlılık yok.
- Elenen: WebView ile sitenin bileşenini göstermek (ana tasarımda zaten reddedildi: yerel hissiyat, PiP/overlay).

## Benim kararlarım
- AMOLED varsayılan değil; seçenek olarak eklenir (Kick'te de öyle). Bulanıklık API 31+; 30'da sessizce kapalı.
- Ayarlar arama: yalnız kategori/satır başlıkları ve özetleri.
