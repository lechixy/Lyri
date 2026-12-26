# Edge Light Implementation Plan

**Goal:** Light at the edges of Now Playing that follows the music, and the song card on every window.

**Architecture:** `EdgeLight.kt` draws a full-size canvas as the last layer of `NowPlayingBackdrop`. `BackdropState` carries what it needs.

**Spec:** `docs/superpowers/specs/2026-12-26-edge-light-design.md`

## Review Focus

- A window of any shape: the light has no gaps on the long side.
- The loop closes: no jump where the way around ends.
- A device with round corners: the stripe follows them.
- A light page without a cover: white falls back to the album's colours.
- An unknown stored name: falls back to the default.

## Tasks

- [x] **1. Song card.** `songIntro(choice, details, fullscreen)`: Automatic gives Card. Test in `SongIntroductionTest`.
- [x] **2. Settings.** `EdgeLight { Blurred, Stripe, Wave, Off }`, `EdgeLightColor { Album, White }`, keys `edge_light` and `edge_light_color`, both in `ALL_KEYS`. Round trip and defaults in `SettingsRepositoryTest`.
- [x] **3. Drawing.** `edgePoint`, `cornerShare`, `waveDepth`, `edgeColor` and `EdgeLightLayer`: a net of coloured points for Blurred and Wave, a stroke for Stripe. Tests in `EdgeLightTest`.
- [x] **4. Settings page, English and Turkish texts, both READMEs.**
- [x] **5. Check.** All unit tests, then each style on the tablet.
