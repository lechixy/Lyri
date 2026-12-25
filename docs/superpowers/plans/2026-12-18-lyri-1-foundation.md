# Lyri Plan 1 — Temel: iskelet, yerel kaynak, sözler, Şimdi Çalıyor

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Telefonda herhangi bir müzik uygulamasında çalan şarkının lrclib sözlerini, notification listener izniyle, senkron (efektsiz) gösteren Lyri uygulamasını Kick iskeletiyle kurmak.

**Architecture:** Tek `:app` modülü, Kick'in dizin düzeni (`data/`, `screens/`, `components/`, `service/`, `module/`, `theme/`, `util/`). Saf Kotlin mantık (söz parse, satır zamanlaması, oturum seçimi, pozisyon hesabı) Android'den bağımsız dosyalarda ve JVM unit testleriyle; Android kenarları (NotificationListenerService, MediaSessionManager, Room, DataStore) ince adaptörler. UI Compose + `NavigationSuiteScaffold`.

**Tech Stack:** Kotlin 2.4.21, AGP 9.4.1, Gradle 9.8.0, Compose BOM 2026.09.00, Material 3 1.5.0-beta01, Hilt 2.60.1 + KSP, DataStore Preferences, Room (güncel kararlı), OkHttp 5.5.0, kotlinx.serialization 1.11.0, kaml (güncel kararlı), androidx.palette-ktx, Coil 3, kotlinx-coroutines-test, OkHttp `mockwebserver3` 5.5.0.

**Spec:** `docs/superpowers/specs/2026-12-18-lyri-design.md`

## Global Constraints

- Paket ve namespace: `com.lechixy.lyri`; applicationId `com.lechixy.lyri`; debug `applicationIdSuffix = ".debug"`, debug etiketi "Lyri Test".
- `minSdk = 30`, `targetSdk = 36`, `compileSdk` Kick ile aynı (`release(37) { minorApiLevel = 1 }`), Java toolchain 21, `sourceCompatibility/targetCompatibility = VERSION_11`.
- Sürümler Kick'in `C:\Users\melih\AndroidStudioProjects\Kick\gradle\libs.versions.toml` değerleriyle aynı; yeni eklenenler (Room, kaml, palette, coroutines-test, mockwebserver3) Maven Central/Google'daki güncel kararlı sürüm.
- Arayüz metinleri `values/strings.xml` (EN) ve `values-tr/strings.xml` (TR) içinde; kodda sabit kullanıcı metni yok.
- lrclib isteği başlığı: `Lrclib-Client: Lyri (https://github.com/lechixy/Lyri)`.
- Önbellek TTL: bulunan sözler 30 gün, `Missing` 1 gün; rate limit `429` + `Retry-After`, başlık yoksa 60 sn.
- Ağ yalnızca `lrclib.net` ve kapak görselleri; analytics yok; şarkı geçmişi loglanmaz.
- Hiçbir yüzey görünür değilken (uygulama arka planda) çerçeve döngüsü veya ağ yoklaması çalışmaz.
- Testler: `gradlew.bat testDebugUnitTest`.

## Review Focus

1. **Söz isteği sürerken şarkı değişir** → eski şarkının sözleri yeni şarkıda görünmemeli. (Task 6, `staleLyricsAreDroppedWhenTrackChanges`)
2. **Kullanıcı kaynak uygulamada duraklatır veya sarar** → pozisyon donmalı / yeni noktaya atlamalı, satır anında doğru olmalı. (Task 3, `pausedPositionDoesNotAdvance`, `seekReanchorsPosition`)
3. **Müzik uygulaması kapatılır veya oturum kalkar** → "Hiçbir şey çalmıyor" durumu, eski şarkı ekranda kalmamalı. (Task 5, `removedSessionClearsNowPlaying`)
4. **Oynatıcı süre vermez (0 veya bilinmiyor)** → lrclib sorgusuna `duration` eklenmemeli, parse sonsuz süreyle çalışmalı. (Task 2, `queryOmitsUnknownDuration`; Task 1 testleri `Long.MAX_VALUE`)
5. **İzin sonradan geri alınır** → uygulama çökmeden "izin yok" durumuna dönmeli. (Task 5, `securityExceptionMapsToNoPermission`)

---

## Dosya yapısı

```
settings.gradle.kts, build.gradle.kts, gradle.properties, gradle/libs.versions.toml, gradle/wrapper/*, gradlew(.bat), .gitignore, CLAUDE.md
app/build.gradle.kts
app/src/main/AndroidManifest.xml
app/src/main/java/com/lechixy/lyri/
  LyriApplication.kt                     @HiltAndroidApp
  MainActivity.kt                        NavigationSuiteScaffold + NavHost
  theme/{Color,Theme,Type}.kt            Kick'in theme/ yapısı
  util/TimeSource.kt                     test edilebilir saat
  data/lyrics/Lyrics.kt                  modeller
  data/lyrics/LyricsParser.kt            lyrics.ts parse portu
  data/lyrics/LyricRows.kt               lyricRows / displayEnd / findLyricLine
  data/lyrics/LrclibClient.kt            HTTP
  data/lyrics/LyricsCache.kt             arayüz + Room implementasyonu
  data/lyrics/LyricsRepository.kt        önbellek + rate limit + istek
  data/playback/NowPlaying.kt            model + positionAt
  data/playback/SessionSelector.kt       saf seçim mantığı
  data/playback/MediaSessionSource.kt    Android adaptörü
  data/settings/SettingsRepository.kt    DataStore
  service/LyriNotificationListener.kt    izin taşıyıcı
  module/{AppModule,DatabaseModule}.kt   Hilt
  screens/nowplaying/{NowPlayingScreen,NowPlayingViewModel,NowPlayingUiState,LyricsList}.kt
  screens/settings/{SettingsScreen,SettingsViewModel,AdaptiveSettings,WelcomeScreen}.kt
  screens/library/LibraryScreen.kt       Plan 3'e kadar boş durum
app/src/test/java/com/lechixy/lyri/...   JVM testleri
app/src/main/res/values{,-tr}/strings.xml
```

---

### Task 0: Proje iskeleti

**Files:**
- Create: yukarıdaki Gradle dosyaları, `app/build.gradle.kts`, `AndroidManifest.xml`, `LyriApplication.kt`, `MainActivity.kt`, `theme/*`, `screens/library/LibraryScreen.kt`, `strings.xml` (EN/TR), `.gitignore`, `CLAUDE.md`
- Test: `app/src/test/java/com/lechixy/lyri/SmokeTest.kt`

**Interfaces:**
- Produces: `sealed interface LyriRoute { NowPlaying, Library, Settings }` (`@Serializable` objeler, `MainActivity.kt`); `LyriTheme(content)` (`theme/Theme.kt`).

- [ ] **Step 1:** `git init`; `.gitignore`'u Kick'inkinden kopyala, `/docs` satırını **çıkar** (spec ve planlar repoda kalır). Gradle wrapper'ı (`gradlew`, `gradlew.bat`, `gradle/wrapper/*`) Kick'ten kopyala.
- [ ] **Step 2:** `settings.gradle.kts` (rootProject `Lyri`, yalnızca `:app`, baselineprofile yok), kök `build.gradle.kts`, `gradle.properties` ve `libs.versions.toml`'u Kick'ten uyarlayarak yaz. Media3, markwon, identity, baselineprofile, retrofit girdilerini alma; Room, kaml, palette, coroutines-test, mockwebserver3 ekle.
- [ ] **Step 3:** `app/build.gradle.kts`: Kick'inkinin imzalama, `RELEASE_VERSION` kontrolü ve ABI split blokları aynen; `versionCode = 1`, `versionName = "0.1.0"`; Room için `ksp` + `room { schemaDirectory("$projectDir/schemas") }`.
- [ ] **Step 4:** `LyriApplication`, `MainActivity` (edge-to-edge, splash, `NavigationSuiteScaffold` ile üç sekme: Şimdi Çalıyor / Kütüphane / Ayarlar, ikonlar `Icons.Rounded.Lyrics`, `LibraryMusic`, `Settings`), `theme/*` Kick'in `Theme.kt` yapısıyla (dinamik renk + açık/koyu). Üç ekran şimdilik başlıklı boş `Box`.
- [ ] **Step 5:** `CLAUDE.md`: Kick'inkinin ilk iki maddesi (test komutları, EN/TR doküman eşleşmesi) + "Tema verisi `app/src/main/assets/lyric-themes.json` lechixynext'teki `scripts/export-lyric-themes.cjs` ile üretilir; elle düzenlenmez."
- [ ] **Step 6:** `SmokeTest.assertTrue(true)` yaz; çalıştır: `gradlew.bat testDebugUnitTest assembleDebug` → `BUILD SUCCESSFUL`.
- [ ] **Step 7:** Commit `chore: scaffold Lyri project`.

---

### Task 1: Söz modelleri ve parser

**Files:**
- Create: `data/lyrics/Lyrics.kt`, `data/lyrics/LyricsParser.kt`
- Test: `app/src/test/java/com/lechixy/lyri/data/lyrics/LyricsParserTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  @Serializable data class LyricWord(val text: String, val startMs: Long, val endMs: Long)
  @Serializable data class LyricLine(val text: String, val startMs: Long, val endMs: Long, val words: List<LyricWord>? = null)
  @Serializable sealed interface Lyrics {
      @Serializable data class Timed(val lines: List<LyricLine>) : Lyrics
      @Serializable data class Plain(val text: String) : Lyrics
      @Serializable data object Instrumental : Lyrics
      @Serializable data object Missing : Lyrics
  }
  object LyricsParser {
      fun parse(payload: JsonObject, durationMs: Long): Lyrics   // durationMs bilinmiyorsa Long.MAX_VALUE
      fun lrcLines(source: String, durationMs: Long): List<LyricLine>
  }
  ```

Davranış `C:\Users\melih\Desktop\lechs_codeverse\lechixynext\src\utils\lyrics.ts`'teki `parseLyrics`, `lrcLines`, `parseWords`, `withEndTimes`, `timedText` ile birebir. YAML için kaml, `lyricsfile` parse hatası sessizce yutulur (TS'teki gibi).

- [ ] **Step 1: Failing testler**

```kotlin
@Test fun instrumentalFlagWins() =
    assertEquals(Lyrics.Instrumental, parse("""{"instrumental":true,"syncedLyrics":"[00:01.00]a"}""", 10_000))
@Test fun lrcWithOffsetAndMultipleStamps() {
    val l = LyricsParser.lrcLines("[offset:+500]\n[00:01.50][00:03.00]hey\n[00:02.5]yo\n[00:04.00]", 10_000)
    assertEquals(listOf(1000L to "hey", 2000L to "yo", 2500L to "hey"), l.map { it.startMs to it.text })
    assertEquals(listOf(2000L, 2500L, 3500L), l.map { it.endMs }) // boş metinli satır son end'i belirler, sonra elenir
}
@Test fun twoDigitFractionIsPadded() = assertEquals(1500L, LyricsParser.lrcLines("[00:01.5]a", 9_000).single().startMs)
@Test fun lyricsfileWordsKeptWhenTheyJoinToLineText()  // words "Hel","lo" + text "Hello" → words != null, endMs'ler sonraki başlangıçtan
@Test fun lyricsfileWordsDroppedWhenTheyDoNotJoin()   // words "Hi" + text "Hello" → words == null
@Test fun lyricsfileWordsDroppedWhenOutsideLine()     // word.endMs > line.endMs → words == null
@Test fun invalidYamlFallsBackToSyncedLyrics()
@Test fun plainLyricsUsedWhenNoTiming() = assertEquals(Lyrics.Plain("a\nb"), parse("""{"plainLyrics":"  a\nb  "}""", 0))
@Test fun emptyPayloadIsMissing() = assertEquals(Lyrics.Missing, parse("{}", 0))
@Test fun unknownDurationUsesMaxValueForLastLine() // durationMs = Long.MAX_VALUE → son satır endMs == Long.MAX_VALUE
```
(`parse(json, d)` = `LyricsParser.parse(Json.parseToJsonElement(json).jsonObject, d)` test yardımcısı.) Gövdesi yorumla verilen testleri o yorumdaki girdi ve beklenen değerlerle yaz.

- [ ] **Step 2:** `gradlew.bat testDebugUnitTest --tests "*LyricsParserTest"` → FAIL (sınıf yok).
- [ ] **Step 3:** Modelleri ve `LyricsParser`'ı yaz.
- [ ] **Step 4:** Aynı komut → PASS.
- [ ] **Step 5:** Commit `feat(lyrics): port lrclib payload parser`.

---

### Task 2: Satır zamanlaması ve sorgu

**Files:**
- Create: `data/lyrics/LyricRows.kt`
- Test: `app/src/test/java/com/lechixy/lyri/data/lyrics/LyricRowsTest.kt`

**Interfaces:**
- Consumes: `LyricLine` (Task 1).
- Produces:
  ```kotlin
  data class TrackInfo(val title: String, val artist: String, val album: String?, val durationMs: Long)
  sealed interface LyricRow { val startMs: Long; val endMs: Long
      data class Line(val line: LyricLine, override val endMs: Long) : LyricRow { override val startMs get() = line.startMs }
      data class Gap(override val startMs: Long, override val endMs: Long) : LyricRow }
  const val MINIMUM_INTERLUDE_MS = 900L
  fun lyricRows(lines: List<LyricLine>, durationMs: Long): List<LyricRow>
  fun lyricDisplayEnd(row: LyricRow, next: LyricRow?): Long
  fun findLyricLine(starts: List<Long>, elapsedMs: Long): Int   // -1 = ilk satırdan önce
  fun lyricsQuery(track: TrackInfo): Map<String, String>
  fun lyricsCacheKey(track: TrackInfo): String
  ```

`lyrics.ts`'teki `lyricRows`, `lyricDisplayEnd`, `findLyricLine`, `lyricsQuery` birebir (son kelime bitişi satır sonundan ≥1500 ms önceyse satır sonu = son kelime sonu kuralı dahil). `lyricsCacheKey` = `listOf(title, artist, album ?: "", durationSec).joinToString("|").lowercase()`.

- [ ] **Step 1: Failing testler**

```kotlin
@Test fun gapInsertedBeforeLateFirstLine()      // ilk satır 2000'de → rows[0] == Gap(0, 2000)
@Test fun noGapForShortPause()                   // satırlar arası 800 ms → Gap yok
@Test fun trailingGapUntilDuration()             // son satır 5000'de biter, süre 9000 → son row Gap(5000, 9000)
@Test fun lineEndsAtLastWordWhenFarFromLineEnd() // line 0..5000, son kelime 2000'de biter → Line.endMs == 2000
@Test fun displayEndBridgesShortGap()            // row.end 1000, next.start 1500 → 1500
@Test fun findLyricLineIsBinarySearch() { assertEquals(-1, findLyricLine(listOf(100, 200), 50)); assertEquals(1, findLyricLine(listOf(100, 200), 200)) }
@Test fun queryIncludesAlbumAndRoundedDuration() = assertEquals(mapOf("track_name" to "T", "artist_name" to "A", "album_name" to "B", "duration" to "185"), lyricsQuery(TrackInfo("T", "A", "B", 184_600)))
@Test fun queryOmitsUnknownDuration() = assertFalse("duration" in lyricsQuery(TrackInfo("T", "A", null, 0)))
@Test fun queryOmitsDurationOverOneHour()        // 3_601_000 → duration yok
```

- [ ] **Step 2:** `--tests "*LyricRowsTest"` → FAIL.
- [ ] **Step 3:** `LyricRows.kt`'yi yaz.
- [ ] **Step 4:** → PASS.
- [ ] **Step 5:** Commit `feat(lyrics): port row timing and lrclib query`.

---

### Task 3: Çalma modeli ve pozisyon

**Files:**
- Create: `util/TimeSource.kt`, `data/playback/NowPlaying.kt`
- Test: `app/src/test/java/com/lechixy/lyri/data/playback/NowPlayingTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  interface TimeSource { fun elapsedRealtime(): Long; fun currentTimeMillis(): Long }
  class SystemTimeSource @Inject constructor() : TimeSource
  sealed interface PlaybackOrigin { data class MediaSession(val packageName: String) : PlaybackOrigin }  // Plan 4 Spotify ekler
  data class NowPlaying(val origin: PlaybackOrigin, val title: String, val artist: String, val album: String?,
      val durationMs: Long, val positionMs: Long, val anchorRealtime: Long, val speed: Float, val artworkUri: String?)
  fun NowPlaying.positionAt(realtime: Long): Long      // positionMs + (realtime - anchor) * speed, [0, durationMs] aralığına sıkıştırılmış (durationMs <= 0 ise üst sınır yok)
  fun NowPlaying.track(): TrackInfo
  fun NowPlaying.isSameTrack(other: NowPlaying?): Boolean   // origin + title + artist + album
  ```

- [ ] **Step 1: Failing testler**

```kotlin
@Test fun positionAdvancesWithSpeed() = assertEquals(12_000, np(positionMs = 10_000, anchor = 0, speed = 1f).positionAt(2_000))
@Test fun pausedPositionDoesNotAdvance() = assertEquals(10_000, np(positionMs = 10_000, anchor = 0, speed = 0f).positionAt(60_000))
@Test fun seekReanchorsPosition() = assertEquals(31_000, np(positionMs = 30_000, anchor = 5_000, speed = 1f).positionAt(6_000))
@Test fun positionClampedToDuration() = assertEquals(180_000, np(durationMs = 180_000, positionMs = 179_000, anchor = 0, speed = 1f).positionAt(10_000))
@Test fun artistFormatIsPreserved() = assertEquals("A; B", np(artist = "A; B").track().artist)
```

- [ ] **Step 2–4:** FAIL → yaz → PASS (`--tests "*NowPlayingTest"`).
- [ ] **Step 5:** Commit `feat(playback): now-playing model with position extrapolation`.

---

### Task 4: lrclib istemcisi, önbellek, repository

**Files:**
- Create: `data/lyrics/LrclibClient.kt`, `data/lyrics/LyricsCache.kt`, `data/lyrics/LyricsRepository.kt`, `module/AppModule.kt`, `module/DatabaseModule.kt`
- Test: `app/src/test/java/com/lechixy/lyri/data/lyrics/LyricsRepositoryTest.kt`, `LrclibClientTest.kt`

**Interfaces:**
- Consumes: `LyricsParser`, `lyricsQuery`, `lyricsCacheKey`, `TrackInfo`, `TimeSource`.
- Produces:
  ```kotlin
  class LrclibClient(http: OkHttpClient, baseUrl: HttpUrl = "https://lrclib.net/".toHttpUrl()) {
      suspend fun get(query: Map<String, String>): LrclibResponse }
  sealed interface LrclibResponse { data class Found(val payload: JsonObject) ; data object NotFound; data class RateLimited(val retryAfterHeader: String?) }
  interface LyricsCache { suspend fun get(key: String): CachedLyrics?; suspend fun put(key: String, entry: CachedLyrics) }
  data class CachedLyrics(val lyrics: Lyrics, val expiresAt: Long)
  class RoomLyricsCache(dao: LyricsDao, json: Json) : LyricsCache   // tablo `lyrics_cache(key PK, json TEXT, expiresAt INTEGER)`
  sealed interface LyricsResult { data class Loaded(val lyrics: Lyrics); data class RateLimited(val retryAt: Long); data class Failed(val message: String) }
  @Singleton class LyricsRepository @Inject constructor(client: LrclibClient, cache: LyricsCache, time: TimeSource) {
      suspend fun get(track: TrackInfo): LyricsResult }
  ```

Kurallar: önce önbellek (süresi dolmuşsa yok say); `retryAt` gelecekteyse istek atmadan `RateLimited`; `429` → `Retry-After` saniye veya HTTP tarihi, ikisi de yoksa +60 sn; `404` → `Missing` 1 gün; bulunan → 30 gün; diğer hatalar `Failed`, önbelleğe yazılmaz. Parse süresi: payload `duration` (sn) × 1000, yoksa `track.durationMs`, o da ≤0 ise `Long.MAX_VALUE`.

- [ ] **Step 1: Failing testler** (`FakeLyricsCache`, `FakeTimeSource`, `MockWebServer`)

```kotlin
@Test fun sendsClientHeaderAndQuery()            // MockWebServer: path "/api/get?track_name=..", header Lrclib-Client == "Lyri (https://github.com/lechixy/Lyri)"
@Test fun cachedLyricsSkipNetwork()               // cache dolu → server.requestCount == 0
@Test fun expiredCacheRefetches()
@Test fun notFoundCachedForOneDay()               // expiresAt == now + 86_400_000
@Test fun foundCachedForThirtyDays()              // expiresAt == now + 2_592_000_000
@Test fun rateLimitUsesRetryAfterSeconds()        // 429 "Retry-After: 30" → RateLimited(now + 30_000), sonraki çağrı ağa gitmez
@Test fun rateLimitWithoutHeaderWaitsSixtySeconds()
@Test fun serverErrorIsNotCached()                // 500 → Failed, cache.put çağrılmadı
```

- [ ] **Step 2:** `--tests "*LyricsRepositoryTest" --tests "*LrclibClientTest"` → FAIL.
- [ ] **Step 3:** Sınıfları ve Room `LyriDatabase` / `LyricsDao`'yu yaz; Hilt modülleri (`OkHttpClient`, `Json { ignoreUnknownKeys = true }`, `LyricsCache` bağlama, `TimeSource` bağlama).
- [ ] **Step 4:** → PASS; `gradlew.bat assembleDebug` → başarılı (Room şeması `app/schemas/` altında üretilir, commit'e dahil).
- [ ] **Step 5:** Commit `feat(lyrics): lrclib client with cache and rate limit`.

---

### Task 5: MediaSession kaynağı

**Files:**
- Create: `data/playback/SessionSelector.kt`, `data/playback/MediaSessionSource.kt`, `service/LyriNotificationListener.kt`
- Modify: `AndroidManifest.xml` (listener servisi, `BIND_NOTIFICATION_LISTENER_SERVICE`)
- Test: `app/src/test/java/com/lechixy/lyri/data/playback/SessionSelectorTest.kt`

**Interfaces:**
- Consumes: `NowPlaying`, `PlaybackOrigin`, `TimeSource`.
- Produces:
  ```kotlin
  data class SessionSnapshot(val packageName: String, val title: String?, val artist: String?, val album: String?,
      val durationMs: Long, val state: Int /* PlaybackState.STATE_* */, val position: Long,
      val lastPositionUpdateTime: Long, val speed: Float, val artworkUri: String?)
  object SessionSelector {
      fun select(sessions: List<SessionSnapshot>, allowedPackages: Set<String>?): SessionSnapshot?
      fun toNowPlaying(s: SessionSnapshot): NowPlaying? }
  sealed interface PlaybackSourceState { data object NoPermission; data object Idle; data class Active(val nowPlaying: NowPlaying) }
  interface PlaybackSource { val state: StateFlow<PlaybackSourceState> }
  @Singleton class MediaSessionSource @Inject constructor(@ApplicationContext ctx: Context, settings: SettingsRepository, time: TimeSource) : PlaybackSource {
      fun refreshPermission() }   // izin ekranından dönünce çağrılır
  ```

Seçim kuralı: `allowedPackages` null ise hepsi; önce `STATE_PLAYING` olanlar, aralarında `lastPositionUpdateTime` en büyük; çalan yoksa en büyük `lastPositionUpdateTime`. `toNowPlaying`: başlık boşsa null; durmuş/duraklatılmışsa `speed = 0f`; `anchorRealtime = lastPositionUpdateTime`; artist `METADATA_KEY_ARTIST`, yoksa `ALBUM_ARTIST`. `MediaSessionSource`, `getActiveSessions` + `addOnActiveSessionsChangedListener` + her controller'a `MediaController.Callback`; `SecurityException` → `NoPermission`. Dinleyiciler yalnızca `state` toplanırken kayıtlı (`callbackFlow` + `stateIn(WhileSubscribed(5_000))`).

- [ ] **Step 1: Failing testler**

```kotlin
@Test fun prefersPlayingSession()
@Test fun fallsBackToMostRecentlyUpdatedWhenNonePlaying()
@Test fun respectsAllowedPackages()               // allowed = {"b"} → a çalsa bile b seçilir
@Test fun blankTitleIsIgnored()                   // toNowPlaying == null
@Test fun pausedSessionHasZeroSpeed()
@Test fun removedSessionClearsNowPlaying()        // select(emptyList(), null) == null
@Test fun securityExceptionMapsToNoPermission()   // MediaSessionSource'un saf yardımcısı `fun stateFor(sessions: () -> List<SessionSnapshot>, allowed: Set<String>?): PlaybackSourceState` SecurityException fırlatan lambda ile → NoPermission
```

- [ ] **Step 2–4:** FAIL → yaz → PASS (`--tests "*SessionSelectorTest"`).
- [ ] **Step 5:** `AppModule`'e `@Binds PlaybackSource → MediaSessionSource` ekle; `gradlew.bat assembleDebug` → başarılı. (Cihazda doğrulama Task 7'de.)
- [ ] **Step 6:** Commit `feat(playback): media session source via notification listener`.

---

### Task 6: Ayarlar deposu ve Şimdi Çalıyor ViewModel

**Files:**
- Create: `data/settings/SettingsRepository.kt`, `screens/nowplaying/NowPlayingUiState.kt`, `screens/nowplaying/NowPlayingViewModel.kt`
- Test: `app/src/test/java/com/lechixy/lyri/screens/nowplaying/NowPlayingViewModelTest.kt`

**Interfaces:**
- Consumes: `PlaybackSource`, `LyricsRepository`, `lyricRows`, `TimeSource`.
- Produces:
  ```kotlin
  enum class ThemeMode { System, Light, Dark }
  data class LyriSettings(val allowedPackages: Set<String>? = null, val themeMode: ThemeMode = ThemeMode.System,
      val dynamicColor: Boolean = true, val onboardingDone: Boolean = false)
  @Singleton class SettingsRepository @Inject constructor(store: DataStore<Preferences>) {
      val settings: Flow<LyriSettings>; suspend fun update(transform: (LyriSettings) -> LyriSettings) }
  sealed interface LyricsUiState { data object Loading; data class Timed(val rows: List<LyricRow>); data class Plain(val text: String)
      data object Instrumental; data object Missing; data class RateLimited(val retryAt: Long); data object Error }
  sealed interface NowPlayingUiState { data object NoPermission; data object Idle
      data class Playing(val nowPlaying: NowPlaying, val lyrics: LyricsUiState) }
  @HiltViewModel class NowPlayingViewModel @Inject constructor(source: PlaybackSource, lyrics: LyricsRepository) : ViewModel() {
      val uiState: StateFlow<NowPlayingUiState>; fun retry() }
  ```

Söz isteği şarkı kimliğine (`isSameTrack`) göre `distinctUntilChanged` + `flatMapLatest`; aynı şarkıda pozisyon güncellemeleri yeni istek açmaz. `RateLimited` durumunda `retryAt`'te otomatik tekrar.

- [ ] **Step 1: Failing testler** (`FakePlaybackSource`, `FakeLyricsRepository` gecikmeli cevaplı, `StandardTestDispatcher`)

```kotlin
@Test fun noPermissionPassesThrough()
@Test fun loadingThenTimedRows()
@Test fun staleLyricsAreDroppedWhenTrackChanges()     // A isteği 1 sn sürerken B gelir → A'nın sözleri hiç yayılmaz, sonuç B
@Test fun positionUpdateDoesNotRefetch()               // aynı şarkı yeni pozisyon → repository.get çağrı sayısı 1
@Test fun rateLimitedRetriesAtRetryAt()
```

- [ ] **Step 2–4:** FAIL → yaz → PASS (`--tests "*NowPlayingViewModelTest"`).
- [ ] **Step 5:** Commit `feat(nowplaying): view model joining playback and lyrics`.

---

### Task 7: Şimdi Çalıyor ekranı

**Files:**
- Create: `screens/nowplaying/NowPlayingScreen.kt`, `screens/nowplaying/LyricsList.kt`
- Modify: `MainActivity.kt` (sekmeye bağla), `strings.xml` EN/TR
- Test: `app/src/test/java/com/lechixy/lyri/screens/nowplaying/ActiveRowTest.kt`

**Interfaces:**
- Consumes: `NowPlayingUiState`, `LyricRow`, `findLyricLine`, `lyricDisplayEnd`, `positionAt`, `TimeSource`.
- Produces: `fun activeRowIndex(rows: List<LyricRow>, positionMs: Long): Int` (`LyricsList.kt`, saf; Plan 2 kullanır), `@Composable fun LyricsList(rows, positionProvider: () -> Long, modifier)`.

Davranış (spec 8.2): kapak + başlık/sanatçı/kaynak uygulama adı; arka plan `androidx.palette` ile kapaktan çıkarılan iki renkli dikey gradyan (kapak yoksa tema `surfaceContainer`); aktif satır ortada, `LazyColumn` `animateScrollToItem`; kullanıcı kaydırınca 3 sn otomatik kaydırma durur; geçmiş/gelecek satırlar `alpha 0.45`; satırda kelime zamanı varsa kelime kelime renk dolumu (`AnnotatedString` + `drawWithContent` maskesi, efekt yok); Gap satırı üç nokta animasyonu; ilerleme çubuğu + `m:ss / m:ss`. Pozisyon `withFrameNanos` döngüsünde `positionAt(time.elapsedRealtime())` — döngü yalnızca `Lifecycle.State.STARTED` iken. Durum ekranları: NoPermission ("Bildirim erişimi ver" butonu → `Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS`), Idle, Loading, Plain (kaydırılabilir metin), Instrumental, Missing, RateLimited (geri sayım), Error (Tekrar dene). Expanded genişlikte (`currentWindowAdaptiveInfoV2().windowSizeClass` en az `WIDTH_DP_EXPANDED_LOWER_BOUND`) solda kapak paneli, sağda sözler.

- [ ] **Step 1: Failing test**

```kotlin
@Test fun activeRowBeforeFirstLineIsMinusOne()
@Test fun activeRowFollowsPosition()                  // rows [Gap 0-2000, Line 2000-4000, Line 4000-6000], pos 4500 → 2
@Test fun activeRowStaysThroughBridgedGap()           // Line 0-1000, Line 1500-3000, pos 1200 → 0 (displayEnd köprüsü)
```

- [ ] **Step 2–4:** FAIL → `activeRowIndex` + ekranı yaz → PASS (`--tests "*ActiveRowTest"`).
- [ ] **Step 5:** Manuel doğrulama (debug APK, gerçek cihaz): YT Music veya Spotify'da kelime zamanlı bir şarkı çal → satırlar senkron; uygulamada duraklat → satır donar; ileri sar → 1 sn içinde doğru satır; şarkı değiştir → eski sözler görünmez; tablet/katlanabilir veya `adb shell wm size 1800x1200` ile iki panel.
- [ ] **Step 6:** Commit `feat(nowplaying): synced lyrics screen`.

---

### Task 8: Karşılama ve Ayarlar iskeleti

**Files:**
- Create: `screens/settings/{SettingsScreen,SettingsViewModel,AdaptiveSettings,WelcomeScreen}.kt`
- Modify: `MainActivity.kt` (`onboardingDone == false` ise Welcome), `theme/Theme.kt` (`themeMode`, `dynamicColor` ayarı), `strings.xml` EN/TR
- Test: `app/src/test/java/com/lechixy/lyri/data/settings/SettingsRepositoryTest.kt`

**Interfaces:**
- Consumes: `SettingsRepository`, `MediaSessionSource.refreshPermission()`.
- Produces: `AdaptiveSettings` (Kick'teki `screens/settings/AdaptiveSettings.kt` yapısı: dar ekranda liste→detay, geniş ekranda iki panel); kategori anahtarları `"source"`, `"appearance"`, `"about"` (Plan 3–5 yeni kategori ekler).

İçerik: **Kaynak** — bildirim erişimi durumu + ayara git; izinli müzik uygulamaları (aktif oturumu olmuş paketler, `PackageManager` etiketi ile, çoklu seçim; hiçbiri seçili değil = hepsi). **Görünüm** — tema modu, dinamik renk. **Hakkında** — sürüm, lrclib atfı, lisans. Welcome (Kick'in `WelcomeScreen` akışı): tanıtım → bildirim erişimi (atlanabilir) → bitti; `onResume`'da `refreshPermission()`.

- [ ] **Step 1: Failing testler** (`PreferenceDataStoreFactory` + `TemporaryFolder`)

```kotlin
@Test fun defaultsWhenEmpty() = assertEquals(LyriSettings(), repo.settings.first())
@Test fun allowedPackagesRoundTrip()
@Test fun emptyAllowedSetMeansAll()                   // update { it.copy(allowedPackages = emptySet()) } → settings.allowedPackages == null
```

- [ ] **Step 2–4:** FAIL → yaz → PASS (`--tests "*SettingsRepositoryTest"`).
- [ ] **Step 5:** Tüm testler: `gradlew.bat testDebugUnitTest` → PASS. Manuel: temiz kurulumda Welcome görünür, izin verip dönünce Şimdi Çalıyor dolu; Ayarlar telefonda liste→detay, tablette iki panel; dil TR/EN.
- [ ] **Step 6:** Commit `feat(settings): welcome flow and settings skeleton`.
