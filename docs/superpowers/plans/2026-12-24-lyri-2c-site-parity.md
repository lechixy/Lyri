# Lyri 2c — Site Parity Plan

**Goal:** Bring every lyric feature of lechixynext at `6ac9c1f` (2026-12-21) into Lyri with the same behaviour: 413 themes, all 60 symbol motions, soft karaoke sweep, accordion scrolling, backing vocals, word replay, album colours, the starfield and the tunnel view.

**Architecture:** Pure logic (matching, voices, sweep, row lag, tunnel units, tunnel flight, palette) is ported to plain Kotlin and checked against golden data that the site's own code writes. One renderer (`SungText`) draws a strip of sung words for both the list and the tunnel. One table (`SymbolShapes`) describes every symbol motion's pseudo-elements.

**Source of truth:** `components/activity/{SpotifyLyrics,TunnelLyrics,lyricWords}.tsx`, `lyricSweep.ts`, `rowLag.ts`, both `.module.scss` files, `utils/{lyrics,lyricEmphasis,albumPalette}.ts`, `components/Starfield.tsx`.

## Global constraints

- `lyric-themes.json` comes only from `scripts/export-lyric-themes.cjs` in lechixynext; parity golden data comes only from `scripts/export-parity-golden.cjs` here.
- 1 CSS px is 1 dp. A CSS shadow of radius R has sigma R/2; a CSS `blur(R)` has sigma R; Android's radius is `(sigma - 0.5) / 0.57735`.
- Animations off in the system is the site's `prefers-reduced-motion`.
- English and Turkish strings change together.

## Tasks

- [x] 1. Re-export themes; port `restoreDroppedG` and `isVocableLine`; golden tests green for 413 themes.
- [x] 2. `VocalLayers.kt`: `splitBackingVocals`; `EffectWords.kt`: `splitLyricEffectWords`, `sliceWords`; golden tests.
- [x] 3. `LyricSweep.kt`: keys and monotone front; `RowLag.kt`; `WordAccents`; `Scatter.kt`; golden tests.
- [x] 4. `TunnelUnits.kt`: units, placement and routes; golden tests against the site.
- [x] 5. `AlbumPalette.kt`: extract-colors and `getAlbumPalette`; golden test.
- [x] 6. `SymbolShapes.kt` and `SymbolPainter.kt`: all 60 motions; a test that no catalogue motion is unknown.
- [x] 7. `SungText.kt`: sweep, rise, swell, glow, explode, mirage; list rows with backing vocals, settle after a line, word replay.
- [x] 8. List behaviour: spring 170/23, row lag, follow again after 4 s, mode notice, skeleton, gap dots, starfield and its sync switch.
- [x] 9. `TunnelFlight.kt` (camera, placement, dimming) and `TunnelLyrics.kt` (drawing, stars, backdrops, speed probe).
- [x] 10. Controls (star sync, tunnel, background, full screen), stored preferences, settings, strings.
- [x] 11. Unit and emulator tests, screenshots (all motions compared with the site in Chrome).
- [ ] 12. Tablet check with a playing song: tunnel, list, frame times.

## Not taken over

- "Hide lyrics": on the site it opens and closes the panel inside a page; in Lyri the lyrics are the page.
- The site's Lanyard and `/api/spotify` sources: Lyri reads the phone's media session.
