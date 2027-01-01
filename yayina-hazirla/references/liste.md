# Yayın listesi

**Z** = her uygulamada olmalı. **U** = uygulamaya uyuyorsa.

## 1. Görünüm

- [ ] **Z** Tema: Sistem (varsayılan), Açık, Koyu. Android'de ayrıca AMOLED.
- [ ] **Z** Uygulamanın kendi rengi var ve logo, tema, README, videoda aynı. Android'de dinamik renk bir seçenek, varsayılan kapalı.
- [ ] **Z** Koyu tema nötr ve siyaha yakın; marka rengi yalnızca vurgularda.
- [ ] **Z** AMOLED'de bütün diyaloglar, alt paneller ve menüler tam siyah. Arka plandan ince bir kenarlıkla ayrılır.
- [ ] **Z** Açık temada da her yazı, rozet ve pencere düğmesi okunuyor.
- [ ] **Z** Logo saydam zeminde temiz. Başlatıcıda, görev çubuğunda ve küçük boyutta arkasında yabancı renk kalmıyor.
- [ ] **Z** Platformun kendi dili kullanılıyor: Android'de Material 3, Windows'ta Fluent/Mica, GPUI'de gpui-kit bileşenleri.
- [ ] **Z** Aynı görevdeki öğeler her ekranda aynı boşluk, köşe ve çip stilini kullanıyor. Ekranlar ayrı uygulamalardan gelmiş gibi durmuyor.
- [ ] **Z** Ayar, menü ve giriş alanlarında anlamıyla eşleşen simge var.
- [ ] **U** İçeriğin rengini arayüz de alıyor (albüm kapağı, yayın görüntüsü). Alıyorsa o ekrandaki bütün bileşenler uyuyor.
- [ ] **U** Üst çubukta renkli uygulama adı. Sayfa geçişinde yerinde duruyor, gereksiz iç boşluğu yok.
- [ ] **U** Android'de kenardan kenara düzen ve saydam gezinme çubuğu.
- [ ] **U** Masaüstünde uygulamanın çizdiği başlık çubuğu.

## 2. Hareket

Süreler ve kaynak dosyalar: `hareket.md`.

- [ ] **Z** Hiçbir şey ışınlanmıyor. Yer, boyut ya da renk değiştiren öğe geçişle değişiyor.
- [ ] **Z** Hiçbir hareket yarıda kesilmiyor; sonunda sıçrama ya da bir anda gelen parıltı yok.
- [ ] **Z** Sayfa geçişleri Kicker'daki gibi: ana sekmeler arasında solma, alt sayfada solma ve hafif büyüme.
- [ ] **Z** Diyaloglar yumuşak açılıp kapanıyor. İçerik yüklenirken pencere boyutu zıplamıyor.
- [ ] **Z** Açılır balon, düğmesinden büyüyerek geliyor ve oku düğmenin tam ortasını gösteriyor.
- [ ] **Z** Yükleme iskeleti, gerçek içeriğin çıkacağı yerde ve boyutta.
- [ ] **Z** Sonradan gelen içerik (çeviri, özet, küçük resim) belirirken yanındaki yazıları kaydırmıyor.
- [ ] **Z** Sistemde animasyon kapalıysa uygulama da azaltıyor.
- [ ] **U** Android'de öngörülü geri hareketi: sayfa parmağı izleyen karta dönüşüyor. Hızlı kaydırmada da akıcı; ayar alt sayfaları ve diyaloglarda da var.
- [ ] **U** Durum değiştiren simge dönüşüyor (oynat/duraklat). İleri/geri gibi düğmeler kendi yönünde tepki veriyor.
- [ ] **U** Değişen sayı yaylanarak değişiyor; kapatılabiliyor.
- [ ] **U** Ağır efektlerde basit sürüm, kapatma ve cihaza göre otomatik seçim var. Kare süresi ölçüldü.
- [ ] **U** İki efekt üst üste binince biri geri çekiliyor.

## 3. Kullanım

- [ ] **Z** Kapalı düğme neyin eksik olduğunu söylüyor (masaüstünde ipucu balonu).
- [ ] **Z** Bir eylemin sonucu hemen görünüyor. Örneğin bırakılan iki bağlantı, indirmeden önce listede.
- [ ] **Z** Seçildi/seçilmedi, açık/kapalı ve bitti/başarısız durumları renk **ve** simgeyle ayrılıyor.
- [ ] **Z** Düğmeler durum değişince yer değiştirmiyor. Açan düğme aynı yerde kapatıyor.
- [ ] **Z** Birlikte görünen parçalar birlikte açılıp gizleniyor.
- [ ] **Z** Geri ve sekme dokunuşu beklenen yere götürüyor (ayarlardan ana sekmeye dönmek gibi).
- [ ] **Z** Boş, yükleniyor, hata ve çevrimdışı durumları tasarlandı. Hata, sıradaki adımı söylüyor.
- [ ] **Z** Yarım kalan iş ve kuyruk, uygulama yeniden açılınca kaldığı yerden sürüyor.
- [ ] **Z** Uzun işte ilerleme ve güncellenen kalan süre var; iptal edilebiliyor.
- [ ] **Z** Geri alınamaz işlem onay istiyor.
- [ ] **Z** Metinler kısa, sıcak ve anlaşılır.
- [ ] **U** Telefon ve tablet düzenleri ayrı düşünüldü; geniş ekranda içerik ortalı ve ayarlar iki bölmeli.
- [ ] **U** Büyük alanlarda hareketle kontrol var ve hareketler birbiriyle çakışmıyor.
- [ ] **U** Masaüstünde sürükle bırak, yapıştırma, tepsi, bildirim, görev çubuğu ilerlemesi ve daralan menü.
- [ ] **U** Android'de başlatıcı kısayolları, resim içinde resim ve gerekli ekranda ekranı açık tutma.
- [ ] **U** Bildirimler seyrek, sessiz ve kapatılabilir; her olayda değil, oturumda bir.

## 4. İlk açılış

- [ ] **Z** Kısa bir karşılama var: ne işe yarar, gereken kurulum, temel tercihler (dil, tema), hazırsın.
- [ ] **Z** Atlanabiliyor ve ayarlardan yeniden açılabiliyor.
- [ ] **Z** Zaten verilmiş izni ya da yapılmış adımı fark ediyor.
- [ ] **Z** İzni istemeden önce neyi gördüğünü ve neyi görmediğini söylüyor; korkutmuyor.
- [ ] **U** Zor kurulum küçük adımlara bölünmüş. Her adım ilgili sayfayı açan bir düğme taşıyor.
- [ ] **U** Yeniden kurulumda yedek bulunursa geri yükleme öneriliyor.

## 5. Ayarlar

- [ ] **Z** Gruplu, simgeli ve açıklamalı kartlar. Değişen ayarın yanında sıfırlama düğmesi.
- [ ] **Z** Bütün ayarları sıfırlama; neyin silinmeyeceğini söylüyor.
- [ ] **Z** Ayarlar yeniden kurulumdan sonra geri geliyor: otomatik yedek, ayrıca dışa ve içe aktarma. Hesap bilgileri yedeğe girmiyor.
- [ ] **Z** Dil: Türkçe ve İngilizce, varsayılan Sistem. Android'de sistemin uygulama dili ayarıyla iki yönlü eşit.
- [ ] **Z** Aralık seçimi kaydırıcıyla; ara değerler anlamlı (30 sn, 1 dk, 15 dk, 1 saat...).
- [ ] **Z** Yeni ya da dikkat dağıtan özellik kapatılabiliyor. Varsayılanı ölçülü.
- [ ] **U** Ayar sayısı çoksa arama; aksan ve ı/i farkını önemsemiyor.

## 6. Hakkında ve güncelleme

- [ ] **Z** Sürüm kartı: sürüm, son güncelleme tarihi ve göreli zamanı ("1 hafta önce"), dokununca GitHub.
- [ ] **Z** Geliştirici satırı: "lechixy tarafından geliştirildi" / "Developed by lechixy".
- [ ] **Z** Değişiklik günlüğü GitHub sürümlerinden geliyor; kullanılan sürüm işaretli.
- [ ] **Z** Güncelleme varsa diyalog. Güncellemeden sonra bir kez "bu sürümde gelenler" diyaloğu.
- [ ] **Z** Güncelleme uygulama içinden kuruluyor: Android'de APK, Store paketinde Store API'si.
- [ ] **Z** GitHub yıldızı: ayarlarda ya da Hakkında'da kalıcı kart. Diyalog yalnızca bir kez, üç farklı günde kullanımdan sonra ve uygulama boştayken.
- [ ] **U** Teşekkürler bölümü, başlığında kalp simgesi. Değişiklik günlüğü başlığında geçmiş simgesi.

## 7. Güven

- [ ] **Z** Çökme raporu (Sentry): varsayılan açık, ayarlardan kapatılabilir, ilk açılışta sorulmaz. Bağlantı, dosya adı, kullanıcı adı ve içerik gönderilmez. Kapatınca bekleyen raporlar silinir.
- [ ] **Z** README'nin gizlilik bölümü bunu aynen anlatıyor. Uygulama ya da bağlı hizmet isterse ayrı gizlilik politikası var.
- [ ] **Z** Jeton ve oturum, sistemin güvenli deposunda (Keystore, Kimlik Bilgisi Yöneticisi).
- [ ] **Z** Depoda, geçmişte ve paketin içinde gizli anahtar yok.
- [ ] **Z** Simge düğmelerinin erişilebilirlik adı var. Metin büyütülünce düzen bozulmuyor.
- [ ] **Z** Testler ve lint temiz. Release derlemesi gerçek cihazda açıldı.

Varsayılan açık raporlama kullanıcının tercihidir. Ülkelere ve mağaza kurallarına uygunluğu bu listede denetlenmedi; yeni bir mağazaya çıkarken ayrıca bak.

## 8. Depo ve sürüm

Ayrıntı: `yayin.md`.

- [ ] **Z** İngilizce ve Türkçe README: afiş, rozetler, kısa video, ekran görüntüleri, kurulum, gizlilik, SSS.
- [ ] **Z** Görseller güncel sürümden ve güncel renkte.
- [ ] **Z** LICENSE, CONTRIBUTING, CODE_OF_CONDUCT, SECURITY, issue ve PR şablonları.
- [ ] **Z** Tag ya da sürümle çalışan, imzalı paketi sürüme ekleyen GitHub iş akışı ve secret'ları anlatan RELEASING.
- [ ] **Z** Sürüm numarası, tag ve sürüm notu aynı.
- [ ] **U** Mağaza için iki dilde metin, ekran görüntüleri, gizlilik adresi.
