# Lyri 2a — Tema vurguları Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Sitedeki tema eşleştirmesini Kotlin'e birebir taşımak ve eşleşen kelimeleri aktif satırda temanın renkleriyle yakmak (hareket ve parçacık yok; onlar Plan 2b).

**Architecture:** lechixynext'e eklenen bir Node script'i TS modüllerini (`lyricEmphasis`, `lyricThemes`, `lyricExpansion`) derleyip iki JSON üretir: tema verisi (asset) ve TS motorunun çıktıları (golden). Kotlin tarafı `data/emphasis/` paketinde saf fonksiyonlar olarak eşleştirmeyi port eder; doğruluk ölçütü golden dosyayla birebir eşitlik. Satırlar yüklenirken `cue`'lar bir kez hesaplanır (`Dispatchers.Default`), `ActiveLyricLine` bunları kare başı yalnız renk olarak çizer.

**Tech Stack:** Plan 1/1b ile aynı; ek olarak Node (lechixynext'teki `typescript`), kotlinx.serialization (asset ve golden okuma).

**Spec:** `docs/superpowers/specs/2026-12-18-lyri-design.md` §7.4 (Veri, Eşleştirme, Render'ın renk kısmı). Bölünme kararı (2a vurgular / 2b hareket) kullanıcının; yol haritasında kayıtlı.

## Global Constraints
- Eşleştirme doğruluğu: golden dosyadaki **tüm** satırlarda Kotlin çıktısı TS çıktısıyla birebir (start, end, theme; cue'larda startMs, endMs, automatic, particles).
- `app/src/main/assets/lyric-themes.json` ve `app/src/test/resources/lyric-emphasis-golden.json` elle düzenlenmez; yalnız `scripts/export-lyric-themes.cjs` (lechixynext) üretir.
- lechixynext reposuna yalnız `scripts/export-lyric-themes.cjs` eklenir; başka dosyasına dokunulmaz. O repoda commit'i kullanıcı atar.
- String indeksleri JS gibi UTF-16 birimidir (Kotlin `String` ile aynı); regex'ler Unicode özellikli (`\p{L}`, `\p{M}`) — Kotlin'de `Regex` + `RegexOption` ve gerekirse `(?U)`.
- Renk karışımı oklab'da (`color-mix(in oklab, …)`); orta renk yoksa start/end'in **srgb** karışımı (sitedeki `--meaning-midpoint`).
- minSdk 30; yeni UI string'i yok (varsa EN+TR birlikte).
- Testler: `./gradlew.bat testDebugUnitTest`; UI testi `ANDROID_SERIAL=emulator-5554 ./gradlew.bat connectedDebugAndroidTest` (tablete asla).

## Review Focus
1. **Tema verisi yüklenemezse** (asset bozuk/eksik) → sözler vurgusuz ama normal gösterilir; çökme yok.
2. **Çok satırlı şarkıda eşleştirme süresi** → yükleme ana iş parçacığında değil; 200 satırlık şarkı ekranı dondurmaz.
3. **Kelime zamanlaması olmayan (LRC) satır** → cue zamanı sitedeki `fallbackTime` ile; vurgu yine yanar.
4. **Emoji/vurgu işaretli harf/kesme işaretli kelime** (`sev'dim`, `aşk’ım`, birleşik karakterler) → indeksler kaymaz, yanlış harf boyanmaz.
5. **Satır değişirken aktif vurgu** → eski satırın vurgusu yeni satıra taşmaz; seviye 0'dan başlar.

---

### Task 1: Export script'i ve veri dosyaları
**Files:** Create (lechixynext) `scripts/export-lyric-themes.cjs`; Create (Lyri) `app/src/main/assets/lyric-themes.json`, `app/src/test/resources/lyric-emphasis-golden.json`, `scripts/README.md` (nasıl yeniden üretilir, EN+TR).

**Interfaces — Produces:**
- `lyric-themes.json`: `{ "themes": [{ "id", "group", "style": {"colors":[a,b], "symbols":[a,b], "direction", "middle"?, "motion"?}, "particles": bool, "aliases"?: string, "pairs"?: [[tr,en]], "variants"?: [..], "nouns"?: string, "verbs"?: string, "nounPhrases"?: [[prefix, stems]] }], "turkishNouns": [[theme, words]], "legacyNounPhrases": [[theme, prefix, stems]], "turkishVerbs": [[theme, roots]] }` — sıra TS'teki ekleme sırasıyla aynı (eşleştirme önceliği buna bağlı).
- `lyric-emphasis-golden.json`: `{ "normalize": [[in, normalize, spelling, keywordSpelling]], "tokens": [[text, [[word,start,end]...]]], "verbForms": [[root, [forms...]]] (her `turkishVerbs` kökü ve temaların `verbs` kökleri), "harmony": [[stem, sonuç]] (her isim kökü), "highlights": [[text, [[start,end,theme]...]]], "cues": [{ "line": {text,startMs,endMs,words?}, "cues": [[start,end,theme,startMs,endMs,automatic,particles]] }] }`.

- [ ] Script, `build-lyrics-preview.cjs`'teki `compileLyricsModule`/`loadLyricsModule` yöntemini kopyalar; `lyricEmphasis` kaynağına `export { themes, aliases, turkishNouns, legacyNounPhrases, turkishVerbs, normalize, spelling, keywordSpelling, wordTokens, verbForms, harmony }` ekleyerek derler. `group`, `lyricThemes.ts` kaynağındaki `// Başlık` yorumlarından çıkarılır; klasikler "Classic", `lyricExpansion` temaları "Expanded".
- [ ] Golden örnek satırları: önizlemedeki satırlar (`classicSamples` dahil) + her temanın `pairs[0][0]` ve `pairs[0][1]`'i bir cümle içinde + Türkçe ek durumları listesi (`özlüyom`, `seviyo’m`, `kalbime`, `gözlerinden`, `yanıyorum`, `sensiz`, `beni ara`, `aşkım,` …) + emoji/birleşik harf içeren 5 satır. `cues` için bunların yarısına sahte kelime zamanlaması (kelime başına 400 ms), yarısı zamanlamasız (`endMs: Infinity` JSON'da `null`).
- [ ] Çalıştır: `node scripts/export-lyric-themes.cjs --out "C:/Users/melih/Claude Code/Lyri"`. Expected: iki dosya yazıldı; konsolda tema sayısı (≈ klasik + eklenen + genişletilmiş) ve golden satır sayısı (≥ 400).
- [ ] Commit (Lyri): `chore(data): export lyric themes and emphasis golden`.

### Task 2: Tema modeli ve yükleyici
**Files:** Create `data/emphasis/LyricTheme.kt`, `data/emphasis/ThemeCatalog.kt`; Test `ThemeCatalogTest`.

**Interfaces — Produces:**
- `@Serializable data class ThemeStyle(val colors: List<String>, val symbols: List<String>, val direction: Int, val middle: String? = null, val motion: String? = null)`
- `@Serializable data class LyricTheme(val id: String, val group: String, val style: ThemeStyle, val particles: Boolean, …anahtar alanlar)`
- `class ThemeCatalog(val themes: List<LyricTheme>, val turkishNouns: …, val legacyNounPhrases: …, val turkishVerbs: …) { fun theme(id: String): LyricTheme? }`; `fun ThemeCatalog.Companion.parse(json: String): ThemeCatalog`
- Hilt: `@Provides @Singleton fun themeCatalog(@ApplicationContext): ThemeCatalog?` — asset okunamazsa `null` (Review Focus 1).

- [ ] Testler: `parsesAllThemes` (test kaynağındaki asset kopyası okunur; `themes.size` golden'daki tema sayısına eşit, ilk tema `love`, `group == "Classic"`); `missingMiddleIsNull`; `brokenJsonGivesNull` (`ThemeCatalog.parseOrNull("{")` → null). RED → GREEN.
- [ ] Commit `feat(emphasis): theme catalog from exported assets`.

### Task 3: Normalizasyon ve kelime tokenları
**Files:** Create `data/emphasis/Spelling.kt`; Test `SpellingGoldenTest`.

**Interfaces — Produces:** `fun normalize(word: String): String`, `fun spelling(word: String): String`, `fun keywordSpelling(word: String): String`, `fun expandProgressive(word: String): String`, `data class Token(val word: String, val start: Int, val end: Int)`, `fun wordTokens(text: String): List<Token>`, `fun runSignature(word: String): String`.

- [ ] Testler: `normalizeMatchesGolden` (golden `normalize` satırlarının hepsi), `tokensMatchGolden` (golden `tokens` hepsi). Hata mesajı ilk farklı girdiyi ve iki çıktıyı yazar. RED → GREEN.
- [ ] Commit `feat(emphasis): port spelling and word tokens`.

### Task 4: Anahtar kelime tabloları
**Files:** Create `data/emphasis/Keywords.kt`; Test `KeywordsTest`.

**Interfaces — Produces:** `class KeywordIndex(catalog: ThemeCatalog)` — TS'teki `keywords`, `stretchableKeywords`, `nounStems`, `nounPhrases`, `verbKeywords`, `verbNominals`, `colorOnlyThemes` karşılıkları; `addKeyword`, `addNounPhrase`, `harmony`, `verbForms` portları (`frontHarmony`, `narrowAorist`, `ambiguousVerbForms` Kotlin sabitleri).
- [ ] Testler: `verbFormsMatchGolden` (golden `verbForms` her kök için aynı liste, aynı sıra), `harmonyMatchesGolden`, `colorOnlyThemesFromParticles` (asset'te `particles:false` olan temalar tam olarak bu küme). Asıl doğruluk Task 5'in golden testinde. RED → GREEN.
- [ ] Commit `feat(emphasis): keyword tables`.

### Task 5: Eşleştirme (`matches`)
**Files:** Create `data/emphasis/LyricEmphasis.kt`; Test `HighlightsGoldenTest`.

**Interfaces — Produces:** `data class Highlight(val start: Int, val end: Int, val theme: String, val first: Int, val last: Int, val stretch: Int)`; `class LyricEmphasis(catalog: ThemeCatalog) { fun highlights(text: String): List<Highlight>; fun plain(text: String): List<Emphasis> }` (`Emphasis(start, end, theme)`) — `turkishMatch`, `nounMatch`, `matchesNoun*`, `sungSpellings`, `canStretch`, ifade birleştirme istisnaları (`phraseJoin`, `commaJoin`, `graveAdjectiveNoun`) dahil.
- [ ] Test: `highlightsMatchGolden` — golden `highlights` her satırda `(start, end, theme)` listesi birebir. Başarısızlıkta: farklı satır sayısı + ilk 10 fark. RED → GREEN. Ek: `emojiLineKeepsIndices` (Review Focus 4: `"🔥 aşkım 🔥"` → highlight `aşkım` aralığı, `text.substring(start,end) == "aşkım"`).
- [ ] Commit `feat(emphasis): port lyric emphasis matching`.

### Task 6: Cue zamanlaması ve satırlara bağlama
**Files:** `LyricEmphasis.kt` (`prepare`), `data/lyrics/LyricRows.kt`, `screens/nowplaying/NowPlayingViewModel.kt`; Test `CuesGoldenTest`, `NowPlayingViewModelTest`.

**Interfaces — Produces:** `data class Cue(val start: Int, val end: Int, val theme: String, val startMs: Long, val endMs: Long, val automatic: Boolean, val particles: Boolean)`; `fun LyricEmphasis.prepare(line: LyricLine): List<Cue>` (TS `prepareLyricEmphasis` + `divideWordTime`; sonsuz `endMs` = `Long.MAX_VALUE`); `LyricRow.Line` alanı `cues: List<Cue> = emptyList()`; `fun activeCue(cues: List<Cue>, positionMs: Long, rowEndMs: Long, nextStartMs: Long?): Cue?` (sitedeki `automatic && startMs <= t < endMs` ve `remaining > 0`).
- [ ] Testler: `cuesMatchGolden` (zamanlı ve zamanlamasız satırlar; ms karşılaştırması `Math.round` sonrası eşit), `activeCueSkipsManual` (`automatic=false` seçilmez), `lrcLineUsesFallbackTime` (Review Focus 3), ViewModel: `timedLyricsCarryCues` (fake catalog ile "aşk" satırı `cues` taşır) ve `missingCatalogStillShowsLyrics` (catalog `null` → satırlar boş cue ile). Eşleştirme `withContext(Dispatchers.Default)` içinde (Review Focus 2). RED → GREEN.
- [ ] Commit `feat(emphasis): cue timing on lyric rows`.

### Task 7: Vurgu renkleri (render)
**Files:** Create `screens/nowplaying/EmphasisColors.kt`; Modify `ActiveLyricLine.kt`, `LyricsList.kt`, `LyricsContent` (düz sözler); Test `EmphasisColorsTest`, androidTest `ActiveLyricLineTest`.

**Interfaces — Produces:** `fun mixOklab(a: Color, b: Color, t: Float): Color`; `fun mixSrgb(a: Color, b: Color, t: Float)`; `data class EmphasisPalette(val start: Color, val middle: Color, val end: Color)` + `fun ThemeStyle.palette(): EmphasisPalette` (middle yoksa `mixSrgb(start,end,0.5)`); `fun litPalette(p: EmphasisPalette, level: Float): EmphasisPalette` (beyazdan oklab karışım); `fun unsungEmphasis(p, level) = mixOklab(#a9adbd, p.end, 0.26·level)`.
- [ ] Testler: `oklabMixEndpoints` (t=0 → a, t=1 → b, ±1/255), `oklabMidpointOfBlackWhite` (≈ #636363, oklab L doğrusal), `midpointDefaultsToSrgbMix`, `litAtZeroIsWhite`. RED → GREEN.
- [ ] Render: aktif satırda aktif cue'nun seviyesi `0→1` (`tween(min(185, kalan·0.48) ms, CubicBezierEasing(0.2,0.7,0.26,1))`), cue bitince `1→0` (`150 ms ease-out`); seviye satır değişince sıfırlanır (Review Focus 5). Söylenmiş kısım cue aralığında 112°'lik `litPalette` gradyanı (start %10, middle, end %92), söylenmemiş kısım `unsungEmphasis`. Harf gölgesi rengi `mixOklab(primary, end, level)`, yarıçap `lift·0.32em + level·0.28em`. Pasif satırlarda renk yok. Düz (zamansız) sözlerde `plain()` vurguları statik gradyanla (`.staticEmphasis`).
- [ ] androidTest `emphasisWordIsColoured`: "my love" satırı, `love` cue'su aktifken yakalanan görüntüde `love` kutusundaki piksellerin ortalaması beyazdan `#ff7fbd` yönüne kaymış (kırmızı > mavi), `my` kutusu beyaz/gri. RED → GREEN (emülatör).
- [ ] Commit `feat(lyrics): theme colours on highlighted words`.

### Task 8: Tablette doğrulama
- [ ] Debug APK'yı tablete kur (`adb install -r`, veri korunur). Spotify'da Türkçe ve İngilizce birer şarkı: tema kelimeleri aktif satırda renkleniyor, vurgu bitince sönüyor, satır geçişinde taşma yok, takılma yok. Ekran görüntüleri.
