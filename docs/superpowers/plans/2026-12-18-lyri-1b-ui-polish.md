# Lyri 1b — Arayüz cilası Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax.

**Goal:** Lyri'yi Kicker/Resiscik görünümüne getirmek ve söz ekranına sitedeki bulanıklık, parıltı, dolum ve animasyonları eklemek.

**Architecture:** Görsel hesaplar saf fonksiyonlar (`screens/nowplaying/LyricStyle.kt`) olarak birim testli; Compose katmanı bunları `graphicsLayer`/`TextMeasurer` ile çizer. Kabuk değişiklikleri `MainActivity` + `components/`.

**Tech Stack:** Plan 1 ile aynı (Compose BOM 2026.09.00, M3 1.5.0-beta01).

**Spec:** `docs/superpowers/specs/2026-12-18-lyri-ui-polish-design.md`

## Global Constraints
- minSdk 30: blur yalnız `Build.VERSION.SDK_INT >= 31`.
- Sayılar spec'teki gibi: alpha 0.55/0.44/0.34, blur 0.55/1.15/1.9 dp, takip dışı 0.85, maske %13/%17, yay stiffness 320 damping 38, hedef %33, lift 0.045em/0.12/0.32em, dot light `(p·3−step)·1.25`, scale `0.92+0.18·light`, stagger 65 ms.
- EN ve TR string'ler birlikte eklenir.
- Testler: `./gradlew.bat testDebugUnitTest`; UI testi `connectedDebugAndroidTest`.

## Review Focus
1. **Çok uzun şarkı / yüzlerce satır** → kaydırma ve kare başı iş yalnız görünür + aktif satırda; takılma olmamalı.
2. **Android 11 (API 30)** → blur çağrısı yok, çökme yok, gradyan arka plan.
3. **Elle kaydırırken satır değişir** → liste kullanıcının elinden alınmamalı; buton basılınca dönmeli.
4. **Kapak yok (null bitmap ve uri)** → arka plan tema rengi, çökme yok.
5. **Kelimesiz (LRC) satır ve RTL metin** → dolum bütün satırda, harf animasyonu yok; RTL'de çökme yok.

---

### Task 1: AMOLED tema
**Files:** `data/settings/SettingsRepository.kt`, `theme/Theme.kt`, `MainActivity.kt`, `screens/settings/SettingsScreen.kt`, strings EN/TR; Test: `SettingsRepositoryTest`.
- [ ] Test `amoledThemeRoundTrips`: `setThemeMode(ThemeMode.Amoled)` sonra `settings.first().themeMode == Amoled`. RED (enum yok).
- [ ] `ThemeMode.Amoled` ekle; `LyriTheme(darkTheme, amoled, dynamicColor)`: amoled ise koyu şema `.copy(background, surface, surfaceContainer, surfaceContainerLow, surfaceContainerLowest = Black)`. Görünüm ayarına "AMOLED" radyo satırı.
- [ ] GREEN, commit `feat(theme): AMOLED option`.

### Task 2: Kabuk — üst çubuk ve ayar dişlisi
**Files:** `components/LyriTopBar.kt` (yeni: `ColoredAppText`, `LyriTopBar(onSettings)`), `MainActivity.kt`, strings.
- [ ] `Destination` yalnız NowPlaying, Library; `LyriRoute.Settings` NavHost'ta kalır, dişliden `navigate`. Üst çubuk Settings rotasında geri oku + "Ayarlar" gösterir.
- [ ] Android testi `LyriTopBarTest.settingsButtonInvokesCallback` (contentDescription "Settings" tıklanınca callback). RED→GREEN.
- [ ] Commit `feat(shell): Kicker-style top bar, settings behind gear`.

### Task 3: Ayarlar ve Hakkında (Kicker stili)
**Files:** `screens/settings/SettingsSearch.kt` (yeni), `AdaptiveSettings.kt`, `SettingsScreen.kt`, strings; Test `SettingsSearchTest`.
- [ ] `fun matchingCategories(query: String, entries: List<SearchEntry>): Set<String>` — büyük/küçük harf ve Türkçe I/İ duyarsız (`Locale.ROOT` lowercase + `ı→i`, `İ→i`), boş sorgu = hepsi. Testler: `emptyQueryMatchesAll`, `matchesSummaryText`, `turkishDotlessIMatches`.
- [ ] Yan listede "Ayarlarda ara" kutusu, eşleşmeyen kategoriler gizlenir. Bölüm başlığı `SectionHeader(icon, title)`. Satırlar `surfaceContainerHigh`, 20dp köşe kartlarda gruplanır. Hakkında: `ColoredAppText` büyük, sürüm kartı (tıkla → `https://github.com/lechixy/Lyri`), geliştirici kartı, LRCLIB kartı.
- [ ] Commit `feat(settings): Kicker-style settings and about`.

### Task 4: Bulanık kapak arka planı
**Files:** `screens/nowplaying/ArtworkBackdrop.kt` (yeni), `NowPlayingScreen.kt`.
- [ ] `ArtworkBackdrop(bitmap, uri, colors)`: `Crossfade(trackKey, tween(600))`; API 31+ `Image(ContentScale.Crop).blur(80.dp, BlurredEdgeTreatment.Rectangle)` + `Color.Black.copy(0.55f)` + dikey gradyan; API 30 veya kapak yok → mevcut Palette gradyanı.
- [ ] Palette anahtarı izleme kimliği + `artworkUri` (bitmap kimliği değil) — inceleme minörünü de kapatır.
- [ ] Görsel kontrol tablette. Commit `feat(nowplaying): blurred artwork backdrop`.

### Task 5: Satır görünümü — uzaklık, bulanıklık, parıltı, maske
**Files:** `screens/nowplaying/LyricStyle.kt` (yeni), `LyricsList.kt`; Test `LyricStyleTest`.
- [ ] `fun rowAlpha(distance: Int, active: Boolean, following: Boolean): Float`, `fun rowBlurDp(distance: Int, active: Boolean, following: Boolean): Float`. Testler `alphaFollowsDistance` (0.55/0.44/0.34, 4+→0.34, aktif 1), `notFollowingIsReadable` (0.85, blur 0), `blurFollowsDistance` (0.55/1.15/1.9, aktif 0). RED→GREEN.
- [ ] Satır `graphicsLayer { alpha; renderEffect = blur (API31+) }` animasyonlu (250 ms). Aktif satır `TextStyle.shadow(primary 40%, blurRadius = 0.75·fontSize)`. Liste `drawWithContent` + `BlendMode.DstIn` dikey maske (0→%13 opak, %83→1 saydam), `CompositingStrategy.Offscreen`.
- [ ] Commit `feat(lyrics): distance fade, blur, glow, edge mask`.

### Task 6: Kelime dolumu ve harf kalkışı
**Files:** `LyricStyle.kt`, `ActiveLyricLine.kt` (yeni); Test `LyricStyleTest`.
- [ ] `fun wordProgress(word: LyricWord, positionMs: Long): Float`; `fun letterLift(wordProgress: Float, index: Int, count: Int): Float` (spec formülü). Testler: `wordProgressClamps`, `liftPeaksMidWord` (progress 0 → 0, harf 0 için phase 0.5 iken lift 1), `liftZeroAfterWordEnds`.
- [ ] `ActiveLyricLine`: `TextMeasurer` ile satırı ölç; her harf `Canvas` üzerinde kendi konumunda, `translate`/`scale`/parıltı uygulanarak çizilir; dolum: harf içi sert kenarlı `Brush.horizontalGradient` (lit→unsung, `fill` noktasında). RTL (`TextLayoutResult.getParagraphDirection`) veya kelimesiz satır → düz `Text` + bütün satır dolum. Yalnız aktif satır kare başı çizer.
- [ ] Commit `feat(lyrics): word fill and letter lift`.

### Task 7: Boşluk noktaları, yay kaydırma, takip modu
**Files:** `LyricStyle.kt`, `LyricsList.kt`, strings; Test `LyricStyleTest`, androidTest `LyricsListTest`.
- [ ] `fun dotLight(progress: Float, step: Int): Float` testi `dotsLightInOrder`.
- [ ] Pasif boşluk: alpha 0, yükseklik 30dp. Aktif: noktalar `spring(dampingRatio 0.55, stiffness 380)` ile scale 0.64→1, 65 ms stagger; parıltı `dotLight`.
- [ ] Kaydırma: `Animatable` yerine `listState.animateScrollBy(delta, spring(stiffness = 320f, dampingRatio = 38/(2·√320)))`, hedef satır ortası %33.
- [ ] Takip: kullanıcı sürüklemesi `following = false`; "Sözleri takip et" butonu (alt orta); basınca `scrollToItem` anında + `following = true`. 3 sn zamanlayıcı kalkar. Android testi `followButtonAppearsAfterUserScroll` (swipeUp → buton görünür → tıkla → gizlenir, aktif satır seçili). RED→GREEN.
- [ ] Commit `feat(lyrics): gap dots, spring scroll, follow mode`.

### Task 8: Tablette doğrulama
- [ ] Debug APK tablete kur, Spotify ile: bulanık arka plan, satır efektleri, harf kalkışı, boşluk noktaları, elle kaydır + buton, AMOLED, ayarlar arama. Ekran görüntüleri.
