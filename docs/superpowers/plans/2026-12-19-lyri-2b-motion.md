# Lyri 2b — Hareketli vurgular Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Aktif satırda yanan tema kelimelerine sitedeki sembol patlamasını (burst), 16 motion'ı ve sembolsüz temalar için aura fallback'ini eklemek. Sistem animasyonları kapalıysa ya da kullanıcı kapattıysa yalnız renk kalır.

**Architecture:** Sitede 16 motion'ın hepsi aynı iki sembolü (`::before`/`::after`) hareket ettiriyor; yalnız keyframe'ler değişiyor. Bu yüzden saf Kotlin bir keyframe motoru (`motion/Keyframes.kt`) ve sitedeki CSS'ten birebir kopyalanmış keyframe tabloları (`motion/SymbolMotions.kt`) yazılır. Her temanın görünümü dört sınıftan birine düşer: `Burst`, `Symbol(motion)`, `Aura`, `None`. `BurstPlanner`, sitedeki `canBurst` kuralını uygular. Çizim, aktif satırın kendi çizim geçişinde, metinden sonra yapılır; tek katman olur ve kare başına `withFrameNanos` saatini kullanır. Bu çizim hem `ActiveLyricLine` hem `EmphasisText` (LRC satırı) için geçerlidir.

**Tech Stack:** Plan 1/2a ile aynı. Ek bağımlılık yok.

**Spec:** `docs/superpowers/specs/2026-12-18-lyri-design.md` §7.4 (Render, Motion'lar, animasyonları azalt), §8.4 (Görünüm: parçacıklar açık/kapalı), §14 madde 3 (aura). Kaynak: lechixynext `src/components/activity/SpotifyLyrics.tsx` satır 18–21 ve 385–470; `SpotifyLyrics.module.scss` satır 345–380 ve 450–470 (sembol kuralları), 479–484 (`lyric-symbol`), 640–790 (motion seçicileri) ve 1736–1895 (16 motion'ın keyframe'leri).

**Spec'ten bilinçli sapmalar** (sitenin gerçek davranışı esas alınır; spec bunları yanlış özetliyor):
- **Burst süresi `lyricParticleSpeed` değildir:** `min(740, kalan·0.94)` ms. Sitede `lyricParticleSpeed` kart arkasındaki yıldız alanının hızıdır ve Lyri'de yıldız alanı yok.
- **`particles: false` olan 5 temadan 4'ü (`it`, `other`, `just`, `this`) sitedeki gibi yalnız renk kalır.** Spec'teki "hiçbir tema yalnızca renk kalmaz" cümlesi sembolsüz temalar içindir. `connector` sembolsüzdür ve port edilmemiştir, bu yüzden aura alır.

## Global Constraints
- **Görünüm sınıflandırması:** katalogda tam olarak Burst 90, Symbol 199, FallbackBurst 54, Aura 49, None 4 tema var. Kural sırası:
  1. Semboller boş ve motion port edilmemişse → Aura.
  2. Değilse, `particles == false` → None.
  3. Değilse, motion yoksa → Burst.
  4. Değilse, motion 16'dan biriyse → Symbol(motion).
  5. Hiçbiri değilse → Burst (fallback).
- **Burst kuralı** (`SpotifyLyrics.tsx` 447–449). Burst yalnız şu koşulların hepsi tutunca başlar:
  - Gösterilen vurgu (satır, cue) değişmiş olmalı.
  - `cue.particles` açık olmalı ve hareket izinli olmalı.
  - `kalan ≥ 300` ms olmalı.
  - `geçen − cue.startMs < 140` ms olmalı.
  - Son burst'ten bu yana ≥ 360 ms geçmiş olmalı ya da saat geri gitmiş olmalı.
  - Süre `min(740, kalan·0.94)` ms olur.
  - Gösterilen vurgu değişince burst hemen biter.
- **Sembol geometrisi** (scss 345–380). Çapa noktası A, cue kutusunun yatayda %55'i, dikeyde %38'idir.
  - Kap ölçeği 1.55, glif boyu 0.68·satır-em. Bu değerler Burst, FallbackBurst ve 16 motion için aynıdır.
  - Glif kalınlığı 650.
  - `::before` rengi start, `::after` rengi end.
  - Gölge: end renginde iki katman, 0.48em ve 1em; em, glifin kendi boyudur.
  - Bir glif noktası q şuraya gider: `A + 1.55·(o + T + R·S·(q − o))`. Burada o glif kutusunun merkezi, T çeviri; %'ler glif kutusuna, em'ler glif boyuna göredir.
- **Sembol değişkenleri** (scss 450–470).
  - `::before`: travel-x −1.55em, travel-y yön·1.65em, turn −19°.
  - `::after`: travel-x 1.2em, travel-y yön·2.1em, turn 24°. Süresi 0.86·T, gecikmesi min(55, 0.14·T) ms.
  - Zamanlama `cubic-bezier(0.16, 0.76, 0.26, 1)`, her keyframe aralığına ayrı uygulanır. Dolgu `both`.
- **Motion'a özgü farklar:**
  - split: travel-y yön·0.85em.
  - interrupted: travel-y 0.
  - flutter: kanat açısı ∓32°.
  - unravel: knot keyframe'leri ters yönde.
  - steps: `steps(1, end)`; `::after` için 0.86·T süre ve 0.14·T gecikme.
  - contract, spin, steady: yalnız `::before` motion'ı oynatır, `::after` varsayılan `lyric-symbol` kalır.
- **Hareket izni:** `motionAllowed = ayar "Söz parçacıkları" açık && ANIMATOR_DURATION_SCALE != 0`. İzin yoksa burst ve aura çizilmez, renkler kalır.
- **Yeni UI metinleri** EN ve TR birlikte yazılır. minSdk 30.
- **Commit:** mesajlara `Co-Authored-By` ya da başka Claude imza satırı **eklenmez**. Commit yazarlığını kullanıcı kendisi yönetiyor.
- **Testler:**
  - Birim testleri: `./gradlew.bat testDebugUnitTest`.
  - UI testleri yalnız emülatörde: `ANDROID_SERIAL=emulator-5554 ./gradlew.bat connectedDebugAndroidTest`. Tablette asla çalıştırılmaz.

## Review Focus
1. **Art arda kısa vurgular:** 360 ms aralık kuralı semboller üst üste yığılmasın diye var; 300 ms'den kısa cue'da burst yok. Test: `BurstPlannerTest.spacingAndMinimumLength`.
2. **Burst sürerken satır değişirse:** eski satırın sembolleri hemen kaybolur, yeni satırda kendi cue'su gelmeden bir şey çizilmez. Test: `BurstPlannerTest.changingEmphasisEndsBurst`.
3. **Animasyonlar kapalı (sistem ya da ayar):** sembol ve aura hareketi yok, renkler sürüyor. Ayar uygulama yeniden başlatılmadan uygulanır; sistem değeri ekrana dönüşte okunur. Testler: `MotionPolicyTest`, androidTest `motionOffDrawsNoSymbols`.
4. **Satır kutusunun dışına taşan semboller:** satır kendi sınırında kırpılmaz; yalnız liste görünümü kırpar. Test: androidTest `burstDrawsSymbols` sembol piksellerini satır kutusunun üstünde arar.
5. **Emoji olabilen semboller** (♡, ☀, ♏︎): tema renginde metin glifi olarak çizilir. Seçici yoksa U+FE0E eklenir. Test: `SymbolGlyphTest.textPresentation`; tablet görüntüsünde kontrol.

---

### Task 1: Keyframe motoru ve 16 motion tablosu
**Files:** Create `screens/nowplaying/motion/Keyframes.kt`, `screens/nowplaying/motion/SymbolMotions.kt`; Test `KeyframesTest`, `SymbolMotionsTest`.

**Interfaces — Produces:**
- `data class Length(val percent: Float = 0f, val em: Float = 0f)` (`percent` glif kutusuna göre, −50 = −%50).
- `data class SymbolTransform(val x: Length, val y: Length, val rotate: Float = 0f, val scaleX: Float = 1f, val scaleY: Float = 1f)`.
- `data class SymbolVars(val travelX: Float, val travelY: Float, val turn: Float, val wing: Float)`.
- `class SymbolKeyframes(val opacity: List<Pair<Float, Float>>, val transform: List<Pair<Float, (SymbolVars) -> SymbolTransform>>)`.
- `data class SymbolFrame(val opacity: Float, val transform: SymbolTransform)`.
- `fun SymbolKeyframes.at(progress: Float, vars: SymbolVars, easing: Easing): SymbolFrame`.
- `enum class SymbolMotion { Fade, Split, Sweep, Trace, Converge, Wave, Glimmer, Drop, Spin, Pulse, Contract, Steady, Interrupted, Flutter, Unravel, Steps; companion fun of(name: String?): SymbolMotion? }`.
- `class SymbolAnimation(val keyframes: SymbolKeyframes, val durationFactor: Float, val delay: (burstMs: Long) -> Long, val reverse: Boolean, val stepped: Boolean)`.
- `fun animations(motion: SymbolMotion?, direction: Int): Pair<Pair<SymbolAnimation, SymbolVars>, Pair<SymbolAnimation, SymbolVars>>` (before, after; `null` = varsayılan burst).
- `fun SymbolAnimation.frame(elapsedMs: Long, burstMs: Long, vars: SymbolVars): SymbolFrame` (gecikme, süre, ters yön, steps ve `both` dolgusu burada).

**Değerlendirme kuralı:** her özellik (opacity, transform) kendi keyframe listesinde aranır; o özelliği vermeyen keyframe atlanır. Aralık içi yerel ilerlemeye easing uygulanır, değerler bileşen bileşen doğrusal karışır. Ters yönde `1 − t` ile aynı tablo okunur. Steps'te aralığın başındaki değer tutulur.

- [ ] Testler (RED → GREEN):
  - `lyricSymbolEndpoints`:
    - t=0: opacity 0, translate (−50%, −50%), scale 0.4.
    - t=1: opacity 0, translate (−1.55em, 1.65em), dönüş −19°, scale 0.78 (before, yön 1).
  - `opacityKeysSkipTransform`: lyric-symbol'de t=0.26 → opacity 0.94; transform, 0→1 aralığının eased değeri.
  - `easingPerSegment`: pulse'ta t=0.23 ve t=0.56 → scale 1.3; t=0.39 → 0.86.
  - `unravelReversesKnot`: unravel(t) == knot(1−t).
  - `stepsHolds`: steps'te t=0.47 → keyframe 25%'in değeri (translate −0.95em, −0.48em; opacity 0.9).
  - `afterDelayAndDuration`:
    - Varsayılan burst, T=740: after için gecikme 55 ms, süre 636.4 ms.
    - T=300: gecikme 42 ms.
    - Gecikme sırasında opacity 0.
  - `oneSidedMotions`: contract, spin ve steady'de `::after` varsayılan `lyric-symbol` olur.
  - `sixteenMotions`: `SymbolMotion.of` tam olarak 16 adı tanır; `"embers"` → null.
- [ ] Tablolar scss 1736–1895'teki 16 `@keyframes` bloğundan ve `lyric-symbol`'den (scss 479–484) birebir kopyalanır; hangi pseudo-element'in hangi keyframe'i oynattığı scss 640–790'dan okunur.
- [ ] Commit `feat(motion): keyframe engine and the sixteen symbol motions`.

### Task 2: Görünüm sınıfı, glif ve burst planlayıcı
**Files:** Create `screens/nowplaying/motion/MotionLook.kt`, `screens/nowplaying/motion/BurstPlanner.kt`; Test `MotionLookTest`, `SymbolGlyphTest`, `BurstPlannerTest`.

**Interfaces — Produces:**
- `sealed interface MotionLook { data object Burst; data class Symbol(val motion: SymbolMotion); data object Aura; data object None }`.
- `fun LyricTheme.motionLook(): MotionLook`.
- `fun symbolGlyph(symbol: String): String?` (boşsa null; varyasyon seçicisi yoksa sona U+FE0E eklenir).
- `class BurstPlanner { fun update(row: Int, cue: Int, value: Cue?, elapsedMs: Long, remainingMs: Long, nowMs: Long, allowed: Boolean): Burst? }`.
- `data class Burst(val row: Int, val cue: Int, val startedAtMs: Long, val durationMs: Long)`.

- [ ] Testler (RED → GREEN):
  - `catalogClassCounts`: test kaynaklarındaki katalogda Burst 90, Symbol 199, FallbackBurst (motion'lı ama Burst sınıfı) 54, Aura 49, None 4.
  - `connectorIsAura` ve `itIsColourOnly`.
  - `textPresentation`:
    - `"♡"` → `"♡\uFE0E"`.
    - `"♏︎"` değişmez.
    - `""` → null.
  - `changingEmphasisEndsBurst`: aynı (satır, cue) için aynı Burst döner; cue −1 ya da yeni satır → eski burst biter.
  - `spacingAndMinimumLength`:
    - kalan 299 ms → burst yok.
    - Cue'ya 140 ms geç başlanırsa → burst yok.
    - İki burst arası 359 ms → ikincisi yok; 360 ms → var.
    - Saat geri giderse → burst var.
  - `durationRule`: kalan 2000 → 740; kalan 400 → 376.
  - `notAllowedOrNoParticles`: `allowed=false` ya da `cue.particles=false` → burst yok.
- [ ] Commit `feat(motion): look classes and burst timing`.

### Task 3: Hareket izni (ayar + sistem)
**Files:** Modify `data/settings/SettingsRepository.kt` (`particles: Boolean = true`, anahtar `lyric_particles`), `screens/settings/SettingsScreen.kt` (Görünüm'e Switch ekle, arama metinlerine ekle), `SettingsViewModel.kt`, `NowPlayingViewModel.kt` (`val particles: StateFlow<Boolean>`), `res/values/strings.xml` + `res/values-tr/strings.xml`. Create `screens/nowplaying/motion/MotionPolicy.kt`. Test `MotionPolicyTest`, `SettingsRepositoryTest`.

**Interfaces — Produces:**
- `fun motionAllowed(particles: Boolean, animatorScale: Float): Boolean`.
- `@Composable fun rememberMotionAllowed(particles: Boolean): Boolean`: `Settings.Global.ANIMATOR_DURATION_SCALE` değerini her `ON_RESUME`'da yeniden okur.

**Metinler:**
- `settings_particles` = "Lyric particles" / "Söz parçacıkları".
- `settings_particles_summary` = "Symbols and motion around highlighted words. Off when system animations are off." / "Vurgulu kelimelerin etrafındaki semboller ve hareket. Sistem animasyonları kapalıyken çalışmaz."

- [ ] Testler:
  - `systemAnimationsOffStopsMotion`: (true, 0f) → false; (true, 0.5f) → true; (false, 1f) → false.
  - `particlesPersist`: varsayılan true; false yazılınca false okunur.
  - ViewModel `particlesFollowSetting`.
  - RED → GREEN.
- [ ] Commit `feat(settings): lyric particles switch`.

### Task 4: Sembol çizimi (burst ve 16 motion)
**Files:** Create `screens/nowplaying/motion/SymbolPainter.kt`; Modify `ActiveLyricLine.kt`, `EmphasisText.kt`, `LyricsList.kt`, `NowPlayingScreen.kt`; Test androidTest `MotionTest`.

**Interfaces:**
- **Consumes:** Task 1–3.
- **Produces:**
  - `class LineMotion(val planner: BurstPlanner)`: `LyricsList` içinde `remember(rows)`.
  - `class SymbolPainter(measurer: TextMeasurer)`: glif layout'ları (sembol, renk, boyut) anahtarıyla önbelleğe alınır.
  - `fun DrawScope.drawBurst(painter: SymbolPainter, burst: Burst, anchor: Offset, lineEm: Float, style: ThemeStyle, palette: EmphasisPalette, nowMs: Long)`.
  - `ActiveLyricLine` ve `EmphasisText` ek parametre alır: `motion: LineMotion?`, `looks: List<MotionLook>` (cue sırasıyla), `rowIndex: Int`, `motionAllowed: Boolean`.

**Çizim:**
- `CueLevels.advance` ile aynı karede `planner.update` çağrılır.
- Burst bu satıra aitse metinden sonra çizilir.
- A noktası, cue kutularının birleşiminden hesaplanır (Global Constraints).
- Satır `Modifier`'ına kırpma eklenmez.

- [ ] androidTest (emülatör, RED → GREEN):
  - `burstDrawsSymbols`: "my love" satırında `love` cue'su başlar başlamaz yakalanan görüntüde, satır kutusunun üst yarısı ve üstünde pembe (kırmızı > mavi) sembol pikseli var.
  - `motionOffDrawsNoSymbols`: aynı satır `motionAllowed=false` ile çizilince o bölgede pembe piksel yok, kelime yine pembe.
- [ ] Commit `feat(motion): symbol bursts on highlighted words`.

### Task 5: Aura fallback
**Files:** Modify `ActiveLyricLine.kt`, `EmphasisText.kt`, `motion/MotionLook.kt` (`fun auraTransform(level: Float, nowMs: Long, em: Float): AuraFrame`); Test `AuraTest`, androidTest `MotionTest.auraMovesWord`.

**Görünüm** (spec §14.3, değerler bu planın kararı). Etki, aktif cue'nun seviyesiyle (`level`) ölçeklenir:
- **Nabız:** ölçek `1 + 0.08·level·(0.5 − 0.5·cos(2π·t/520))`.
- **Titreşim:** `(0.018em·sin(2π·t/83), 0.012em·sin(2π·t/71))·level`.
- **Parlama:**
  - Önce cue metninin kendi ölçülmüş layout'u end renginde ve `Shadow(end, 0.55em·level)` ile alta çizilir.
  - Sonra parçalar aynı dönüşümle üstüne çizilir.
- Dönüşüm cue kutusunun merkezi etrafında uygulanır. Cue birden çok görsel satıra yayılıyorsa dönüşüm uygulanmaz, yalnız parlama çizilir.
- `motionAllowed=false` → aura yok.

- [ ] Testler:
  - `auraRestsAtLevelZero`: level 0 → ölçek 1, kayma 0.
  - `auraPulsePeak`: t=260 ms, level 1 → ölçek 1.08.
  - androidTest `auraMovesWord`: aura temalı cue aktifken 130 ms arayla iki görüntü alınır; cue bölgesi farklı, satırın geri kalanı aynı.
  - RED → GREEN.
- [ ] Commit `feat(motion): aura for themes without symbols`.

### Task 6: Tablette doğrulama
- [ ] Debug APK'yı tablete kur (`adb install -r`). Çalan müziği kullanıcı başlatır; şarkıyı ben değiştirmem.
- [ ] Türkçe ve İngilizce birer şarkıda şunlara bakılır:
  - Varsayılan burst.
  - En az bir port edilmiş motion.
  - Mümkünse bir fallback burst ve bir aura.
  - Semboller metin glifi olarak, tema renginde mi.
- [ ] Ayar kapatılınca semboller kayboluyor, renkler sürüyor.
- [ ] `dumpsys gfxinfo` ile 15 saniyede takılan kare (janky) oranı 2a ile aynı düzeyde.
- [ ] Ekran görüntüleri alınır.
