# Lyri — Tasarım Dokümanı

Tarih: 2026-12-18
Durum: Onaylandı (2026-12-18)
Konum: `C:\Users\melih\Claude Code\Lyri`

## 1. Amaç ve neden

lechixy.dev'deki (proje: `C:\Users\melih\Desktop\lechs_codeverse\lechixynext`) senkron, kelime efektli şarkı sözü deneyimini herkese açık, native bir Android uygulaması olarak sunmak. Sitede bu deneyim yalnızca site sahibinin dinlediği şarkı için çalışıyor; Lyri onu herkesin kendi dinlediği müzik için çalıştırır. Kullanıcı efekt kütüphanesini görebilir, kendi kelimelerini ekleyip animasyonlarını seçerek özelleştirebilir.

Dağıtım: herkese açık, GitHub üzerinden (Kicker ile aynı model).

## 2. Hedefler

1. **İki kaynak:**
   - **Hesapsız (ana yol):** Notification listener izni ile `MediaSessionManager.getActiveSessions` üzerinden herhangi bir müzik uygulamasının (Spotify, YT Music, Apple Music vb.) oturumunu okumak: başlık, sanatçı, albüm, süre, çalma pozisyonu, durum.
   - **Spotify hesabı (OAuth PKCE):** Web API `currently-playing` ile; telefonda çalmayan (PC, hoparlör) çalmaları da gösterir.
2. **Sözler:** lrclib.net'ten satır ve kelime zamanlı sözler; sitedeki parse mantığıyla aynı sonuç (LRC, `lyricsfile` YAML, plain, instrumental, missing).
3. **Efekt motoru:** sitedeki vurgu (emphasis) motorunun Kotlin portu — aynı satır için aynı vurgular, aynı tema, aynı zamanlama.
4. **Kütüphane:** tüm temalar (yaklaşık 400: ~95 klasik + `lyricThemes.ts` + `lyricExpansion.ts`), her temanın kelimeleri, renkleri, sembolleri ve animasyon önizlemesi. Kullanıcı kelime ekler, yeni tema oluşturur, tema stilini (renk, sembol, motion, parçacık) değiştirir.
5. **Adaptive:** telefon, katlanabilir, tablet; Kick'teki `NavigationSuiteScaffold` + adaptive ayarlar yapısı.
6. **PiP:** Şimdi Çalıyor ekranı resim içinde resim moduna geçer, aktif satır ve efektler çalmaya devam eder.
7. **Diğer uygulamaların üzerinde gösterim (overlay):** sürüklenebilir küçük pencerede aktif satır.
8. **TR + EN** arayüz (Kick ile aynı, iki dilli dokümantasyon kuralı geçerli).

## 3. Hedef olmayanlar (v1)

- Discord/Lanyard kaynağı.
- Söz düzenleme veya lrclib'e söz gönderme.
- Söz çevirisi.
- Satıra dokunarak sarma (seek). (MediaSession'da ucuz; v2 adayı.)
- Ana ekran widget'ı, Wear OS, Android Auto.
- Play Store yayını (Spotify kotası ve overlay politikası ayrıca ele alınır).
- Sitedeki 64 motion tipinin tamamı v1'de: 16'sı port edilir, kalanlar fallback ile (bkz. 7.4).

## 4. Anti-hedefler (çalışsa bile başarısızlık sayılır)

- **Pil tüketimi:** hiçbir şey görünür değilken (ekran, PiP, overlay kapalı) ağ yoklaması veya animasyon döngüsü çalışmaz.
- **Takılan animasyon:** efektler 60 fps altında kalıyorsa veya söz senkronu gözle görülür kayıyorsa (>150 ms) başarısız.
- **Siteden ayrışma:** aynı satır sitede bir temayı tetikleyip Lyri'de tetiklemiyorsa (veya tersi) hata sayılır; golden testlerle korunur.
- **Gizli veri sızıntısı:** Spotify token'ları düz metin saklanmaz, loglanmaz.

## 5. Kısıtlar

- **Spotify Development Mode (Şubat 2026 kuralları):** bir Client ID'ye en fazla 5 yetkili kullanıcı, kullanıcılar dashboard'dan elle eklenir, uygulama sahibi Premium olmalı. Temmuz 2026 güncellemesi hesap başına uygulama sayısını 25'e çıkardı; kullanıcı başı 5 sınırının kalktığına dair resmi açıklama yok. Extended quota (sınırsız kullanıcı) Partner başvurusu gerektirir.
  - Varsayılan Client ID: `511ce019845e468eb5d8de09c3650771` (gizli değil; PKCE secret kullanmaz). `gradle.properties` / `BuildConfig` üzerinden verilir. Redirect URI bu uygulamanın Spotify dashboard ayarlarına eklenmeli (uygulama sahibi yapar).
  - Sonuç: **ikisi birden** — varsayılan olarak geliştiricinin Client ID'si (allowlist'teki birkaç kişi için), gelişmiş ayarlarda kullanıcının kendi Client ID'sini girmesi. Hesapsız mod ana yol olarak kalır.
- **lrclib:** rate limit (`429` + `Retry-After`) sitedeki gibi ele alınır; `Lrclib-Client` başlığı uygulamayı tanıtır.
- **Notification listener** ve **overlay** kullanıcı tarafından sistem ayarlarından verilen izinlerdir; uygulama yönlendirir, zorlamaz.
- **minSdk 30** (Kick ile aynı, Android 11+). Proje yapısı, sürümler ve bağımlılıklar Kick'in `gradle/libs.versions.toml`'u ile hizalanır.

## 6. Yaklaşımlar

| Yaklaşım | Artı | Eksi |
|---|---|---|
| **A) Native Kotlin port** (seçildi) | PiP/overlay hafif ve native; düşük pil; Kick tarzına uyar; kütüphane özelleştirmesi doğal | Motion'ları Compose ile yeniden yazmak gerekir; ilk sürümde bir kısmı eksik |
| B) WebView içinde sitenin React bileşeni | Siteyle birebir, tüm motion'lar ilk gün | PiP/overlay'de ağır; pil; native hissettirmez; özelleştirme JS köprüsü ister |
| C) Karma (native + eksik motion'lar için WebView) | Hızlı eşitlik | İki render yolunun bakımı |

Seçim: **A**, kullanıcı kararı. Neden: PiP, overlay ve özelleştirilebilir kütüphane işin özü; üçü de native'de temiz çalışır.

## 7. Mimari

### 7.1 Proje iskeleti (Kick'ten alınan)

- Paket: `com.lechixy.lyri`.
- Kotlin + Jetpack Compose + Material 3 (expressive bileşenler Kick'te nasıl kullanılıyorsa öyle), Hilt, DataStore Preferences, Room, kotlinx.serialization, OkHttp/Retrofit, Coil 3, core-splashscreen, appcompat (uygulama içi dil seçimi).
- Dizin düzeni Kick ile aynı mantıkta: `screens/<ekran>/{Screen, ViewModel, UiState}`, `components/`, `data/`, `service/`, `theme/`, `util/`, `module/` (Hilt).
- Navigasyon: `NavigationSuiteScaffold` ile üç sekme — **Şimdi Çalıyor**, **Kütüphane**, **Ayarlar**. Ayarlar Kick'teki `AdaptiveSettings` + kategori (`general`, `customization`, …) düzeniyle.
- Testler Kick'teki gibi: `gradlew.bat testDebugUnitTest`.

### 7.2 Çalma kaynağı katmanı

Ortak model:

```kotlin
data class NowPlaying(
    val source: Source,            // MediaSession(packageName) | Spotify
    val title: String,
    val artist: String,            // birden fazla sanatçı "; " ile (site ile aynı format)
    val album: String?,
    val durationMs: Long,
    val positionMs: Long,          // anchorRealtime anındaki pozisyon
    val anchorRealtime: Long,      // SystemClock.elapsedRealtime()
    val speed: Float,              // durmuşsa 0
    val artworkUri: String?,
)
```

Anlık pozisyon her karede `positionMs + (elapsedRealtime() - anchorRealtime) * speed` ile hesaplanır; ağ veya callback bekleyerek değil.

- **MediaSessionSource:** `NotificationListenerService` (yalnızca izin taşıyıcısı) + `MediaSessionManager.getActiveSessions(componentName)` + `OnActiveSessionsChangedListener` + her `MediaController` için `Callback`. Pozisyon `PlaybackState.position`, `lastPositionUpdateTime`, `playbackSpeed`'den. Birden fazla oturumda: çalan olan, yoksa en son değişen. Kullanıcı Ayarlar'dan izinli uygulama listesini kısıtlayabilir (varsayılan: hepsi).
- **SpotifySource:** OAuth Authorization Code + PKCE, Custom Tabs ile (Kick `androidx.browser` kullanıyor). Scope: `user-read-currently-playing user-read-playback-state`. Yalnızca bir yüzey görünürken (uygulama ön planda, PiP veya overlay açık) yoklama: ~1 sn aralıkla `currently-playing`; şarkı değişimi ve pozisyon sapması >1 sn ise yeniden çapalama. `401` → refresh token ile yenile; `403` (kullanıcı allowlist'te değil) → "Kendi Client ID'ni kullan" yönlendirmesi.
- **Kaynak önceliği (benim kararım):** varsayılan **Otomatik** — yerel MediaSession'da çalan bir şey varsa o, yoksa bağlı Spotify hesabı. Ayarlardan "Yalnızca yerel" / "Yalnızca Spotify" seçilebilir.

### 7.3 Söz katmanı

- `lrclib.net/api/get?track_name&artist_name&album_name&duration` — sitedeki `lyricsQuery` ile aynı parametreler.
- Parse: `lyrics.ts`'in birebir portu (`lyricsfile` YAML → satır/kelime, `syncedLyrics` LRC + `[offset:]`, `plainLyrics`, `instrumental`, 404 → missing). YAML için küçük bir Kotlin YAML kütüphanesi (ör. `kaml`) — builder seçer.
- `lyricRows` (900 ms+ boşluklar "gap" satırı), `lyricDisplayEnd`, `findLyricLine` (ikili arama), `lyricParticleSpeed` aynen port.
- Önbellek: Room'da kalıcı (sitedeki bellek içi önbellek yerine). TTL: bulunduysa 30 gün (benim kararım; sözler nadiren değişir), missing 1 gün. Rate limit durumu bellekte tutulur.

### 7.4 Efekt motoru

**Veri:** lechixynext'e yeni bir script eklenir: `scripts/export-lyric-themes.cjs`. Mevcut `scripts/build-lyrics-preview.cjs`'deki TS transpile + değerlendirme yöntemiyle `lyricEmphasis` / `lyricThemes` / `lyricExpansion` modüllerini yükler ve iki dosya üretir:

1. `lyric-themes.json` — her tema: `id`, `group` (`lyricThemes.ts`'teki yorum başlığı, ör. "Longing"; klasikler için "Classic"; `lyricExpansion.ts`'te yorum başlığı olmadığından oradaki temalar "Expanded" grubuna düşer), `style` (`colors`, `middle`, `symbols`, `direction`, `motion`), `particles`, anahtar kelime kaynağı (`aliases` / `pairs` / `variants` / `nouns` / `verbs` / `nounPhrases`).
2. `lyric-emphasis-golden.json` — örnek satırlar (sitedeki önizleme satırları + her temadan en az bir örnek + Türkçe ek durumları) ve TS motorunun bu satırlar için ürettiği `highlights` (start, end, theme) çıktısı.

Her iki dosya Lyri'nin `app/src/main/assets/` ve `app/src/test/resources/` altına kopyalanır. Site güncellendiğinde script yeniden çalıştırılır.

**Eşleştirme:** `lyricEmphasis.ts`'teki mantığın (normalize/spelling, kelime tokenları, Türkçe `-iyo → -iyor` açılımı, kapanış kesme işareti, ifade birleştirme istisnaları, `colorOnlyThemes`, `automatic` kuralı, `prepareLyricEmphasis` zamanlaması, `divideWordTime`) Kotlin portu. Doğruluk ölçütü: golden dosyadaki tüm satırlarda TS çıktısıyla birebir aynı.

**Render:** Şimdi Çalıyor satırı Compose `Text` + `AnnotatedString` ile; vurgulu parça iki renkli gradyan, `startMs`'te başlayan efekt. Efektler tek bir `Canvas` katmanında, `withFrameNanos` ile çizilir (satır başına ayrı animasyon nesnesi değil).

**Motion'lar (v1 kapsamı, kullanıcı kararı: 16 motion + özel fallback):**
- Varsayılan **burst**: `motion` alanı olmayan temalar (klasiklerin çoğu): semboller `direction` yönünde parçacık olarak saçılır, hız `lyricParticleSpeed`'e göre.
- Port edilecek 16 motion: `fade, split, sweep, trace, converge, wave, glimmer, drop, spin, pulse, contract, steady, interrupted, flutter, unravel, steps`.
- Ölçüm (site kaynağı): 306 temanın `motion`'ı var; 49 temanın sembolleri boş (`["", ""]`) ve tamamen motion'a dayanıyor (31 farklı motion: `gravity`, `sprout`, `electric`, `spiral`, `shards`, `scan`, `ink`, `hinge`, `headlights`, `frame`, `envelope`, `bars` ve tek temalık 19 motion).
- **Fallback kuralı:** motion'ı port edilmemiş bir tema:
  - sembolleri doluysa **burst** ile çizilir;
  - sembolleri boşsa **aura** fallback'i ile çizilir: kelime temanın `colors`/`middle` renklerinde parlama (glow) + nabız (scale) + hafif titreşim alır, süre cue'nun `startMs`–`endMs` aralığı. Hiçbir tema "yalnızca renk" kalmaz.
- Kütüphane'de port edilmemiş motion'lar "yakında" etiketiyle gösterilir; motion seçicide de seçilemez.
- Referans: `src/components/activity/SpotifyLyrics.module.scss` keyframe'leri ve `artifacts/presence-lyrics-effects.html` önizlemesi. Kalan 48 motion sonraki sürümlerde aynı yöntemle eklenir.
- Sistemde "animasyonları azalt" açıksa veya kullanıcı kapattıysa parçacıklar çizilmez, yalnızca renk kalır (sitedeki `particlePreference` karşılığı).

### 7.5 Kullanıcı özelleştirmesi

Room tabloları (benim kararım):

- `user_theme` — kullanıcının oluşturduğu temalar (`id`, `name`, `style`).
- `theme_override` — yerleşik bir temanın stil değişikliği (renk, sembol, motion, parçacık açık/kapalı, devre dışı).
- `user_keyword` — `themeId` (yerleşik veya kullanıcı teması), `phrase`, `enabled`.
- `builtin_keyword_disabled` — kullanıcının kapattığı yerleşik anahtar kelimeler.

Kullanıcı kelimeleri için eşleştirme (benim kararım): **normalize edilmiş tam kelime/ifade** eşleşmesi (büyük/küçük harf ve aksan bağımsız, Türkçe `ı/i` kuralı motorla aynı). Türkçe ek çözümlemesi kullanıcı kelimelerine uygulanmaz; kullanıcı istediği çekimleri ayrı ayrı ekler. Çakışmada kullanıcı kelimesi yerleşik olanı ezer; aynı satırda daha uzun ifade kazanır (motorun mevcut kuralı).

Yedekleme: özelleştirmeler JSON olarak dışa/içe aktarılabilir (Kick'te `SettingsBackupHost` var, aynı yaklaşım).

## 8. Ekranlar

### 8.1 Karşılama (ilk açılış)

Kick'teki `WelcomeScreen` gibi. Adımlar: kaynak seçimi → notification listener izni (sistem ayarına yönlendirme, durum kontrolü) → isteğe bağlı Spotify bağlama → bitti. İzin verilmeden de geçilebilir; Şimdi Çalıyor ekranı eksik izni boş durum olarak gösterir.

### 8.2 Şimdi Çalıyor

```
┌──────────────────────────────────┐
│ [kapak] Şarkı adı                │
│         Sanatçı · YT Music  ⤢ ▢  │  ⤢ = PiP, ▢ = overlay
│                                  │
│   önceki satır (soluk)           │
│   ▶ aktif satır, kelime kelime   │
│     dolan, vurgulu kelimede efekt│
│   sonraki satır (soluk)          │
│   ...                            │
│ ━━━━━━━━━●──────────── 1:42/3:30 │
└──────────────────────────────────┘
```

- Arka plan: kapak görselinden çıkarılan renklerle gradyan (site `extract-colors` kullanıyor; Android'de `androidx.palette`).
- Aktif satır ortada tutulur, otomatik kaydırma; kullanıcı kaydırırsa birkaç saniye sonra geri döner.
- Kelime zamanlaması varsa kelime kelime dolum, yoksa satır bazlı.
- Durumlar: yükleniyor, plain (kaydırılabilir düz metin, efektler satır bazında `getPlainLyricEmphasis` ile statik renk), instrumental, bulunamadı, rate limit (geri sayım), izin yok, hiçbir şey çalmıyor.
- Geniş ekranda (expanded): solda kapak + bilgi, sağda sözler (iki panel).

### 8.3 Kütüphane

```
┌──────────────────────────────────┐
│ 🔍 Tema veya kelime ara          │
│ [Tümü] [Klasik] [Özlem] [Doğa]...│  grup filtresi
│ ┌──────┐ love      ♥ converge    │
│ │önizl.│ 42 kelime · özelleşti   │
│ └──────┘                         │
│ ...                     [+ Tema] │
└──────────────────────────────────┘
```

- Liste/detay: geniş ekranda `ListDetailPaneScaffold`, telefonda ayrı ekran.
- **Tema detayı:** canlı animasyon önizlemesi (örnek bir satırla), renkler, semboller, motion seçici (port edilmemişler "yakında"), parçacık anahtarı, temayı kapatma; yerleşik kelimeler (her biri kapatılabilir) + kullanıcı kelimeleri (ekle/sil); "Varsayılana döndür".
- **Dene alanı:** kullanıcı bir satır yazar, hangi kelimelerin hangi temaya düştüğü anında gösterilir.

### 8.4 Ayarlar

Kick'teki kategori düzeniyle:

- **Kaynak:** Otomatik / Yalnızca yerel / Yalnızca Spotify; izinli müzik uygulamaları; notification listener durumu.
- **Spotify:** bağla/çıkış, bağlı hesap adı. **Gelişmiş:** kendi Client ID'ni kullan — adım adım yönerge, kopyalanabilir Redirect URI, Client ID alanı, "neden gerekli" açıklaması (5 kullanıcı sınırı).
- **Görünüm:** tema (sistem/açık/koyu, dinamik renk), yazı boyutu, parçacıklar açık/kapalı, animasyon yoğunluğu.
- **PiP:** uygulamadan çıkınca otomatik PiP.
- **Overlay:** izin durumu, boyut, opaklık, arka plan bulanıklığı/kartı, kilitle (dokunmayı geçir).
- **Kütüphane:** özelleştirmeleri dışa/içe aktar, hepsini sıfırla.
- **Hakkında:** sürüm, değişiklik günlüğü (Kick'teki `ChangelogScreen`), GitHub sürüm kontrolü (Kick'teki `data/releases/ReleaseRepository.kt` + `ReleaseDialog` aynı şekilde), lrclib ve Spotify atıfları, lisans.

## 9. PiP

- Activity `supportsPictureInPicture`, Android 12+'da `setAutoEnterEnabled` (ayara bağlı), `setSeamlessResizeEnabled`.
- PiP içeriği: aktif satır büyük, sonraki satır küçük, efektler açık. Oran 16:9 (benim kararım).
- Kick'teki `updatePlayerPipParams` yaklaşımı örnek alınır.

## 10. Overlay

- `SYSTEM_ALERT_WINDOW` izni; izin ekranına yönlendirme.
- Foreground service (`specialUse` tipi, kalıcı bildirim: "Lyri sözleri gösteriyor" + Kapat eylemi), `WindowManager` ile `TYPE_APPLICATION_OVERLAY`; içerik `ComposeView` (service için `LifecycleOwner` + `SavedStateRegistryOwner` sağlanır).
- İçerik: aktif satır (+ isteğe bağlı sonraki satır), efektler açık. Sürüklenebilir, ekran kenarına yapışır; dokununca uygulamayı açar; ekranın altındaki "kapat" hedefine sürükleyince kapanır. Kilit modunda `FLAG_NOT_TOUCHABLE`.
- Çalan bir şey yoksa overlay kendini gizler (servis açık kalır), müzik durunca 5 dk sonra servis kapanır (benim kararım).

## 11. Güvenlik ve gizlilik

- PKCE: client secret yok; Client ID gizli değildir ve `BuildConfig`'e konabilir.
- Access/refresh token: DataStore'da Android Keystore ile şifrelenmiş olarak.
- Hiçbir token, Client ID veya şarkı geçmişi loglanmaz; analytics yok.
- Ağ: yalnızca `lrclib.net`, `accounts.spotify.com`, `api.spotify.com`, kapak görselleri.

## 12. Test

- **Birim:** LRC/YAML parse (sitedeki durumlar), `lyricRows`/`findLyricLine`, pozisyon ekstrapolasyonu, kaynak önceliği, kullanıcı kelime eşleştirmesi.
- **Golden:** `lyric-emphasis-golden.json` ile Kotlin eşleştirme motoru TS çıktısına birebir eşit.
- **Manuel kontrol listesi:** Spotify + YT Music ile senkron, PiP, overlay, katlanabilir/tablet düzeni, TR/EN.

## 13. Builder'a bırakılanlar

- Kotlin YAML kütüphanesi seçimi.
- Room şema ayrıntıları ve migration stratejisi.
- Compose'da efekt çizim katmanının iç yapısı (performans hedefini karşıladığı sürece).
- Redirect URI biçimi (custom scheme, ör. `lyri://spotify-callback`) — Spotify'ın güncel redirect URI kurallarına göre doğrulanmalı.
- Uygulama ikonu ve marka renkleri (Kick'teki gibi `ColoredAppText` benzeri bir başlık olabilir).

## 14. Benim kararlarım (onayda kontrol et)

1. Kaynak önceliği varsayılanı "Otomatik" (önce yerel, sonra Spotify).
2. Söz önbelleği Room'da, 30 gün / missing 1 gün.
3. Aura fallback'inin görünümü (parlama + nabız + titreşim). Motion kapsamı (16 + fallback) kullanıcı kararı.
4. Kullanıcı kelimelerinde ek çözümlemesi yok; tam ifade eşleşmesi.
5. PiP oranı 16:9; overlay müzik durunca 5 dk sonra kapanır.
6. Tema verisi lechixynext'teki yeni bir export script'inden gelir; site tek kaynak olarak kalır.
