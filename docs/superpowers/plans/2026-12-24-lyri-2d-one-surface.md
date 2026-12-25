# Lyri 2d — One Surface, Synced Themes, New Theme Looks

Approved by the user on 2026-12-24 ("Evet, başla"). A copy of the sources from before this work is in `../Lyri-yedek-2026-12-24`.

**Goal:** Now Playing becomes one surface with the tunnel behind the whole window, songs and pages change softly, lyric themes reach the app without a release, and all 413 themes get a new look.

## Decisions

- **Sync:** lechixynext is the only place where themes are edited. It publishes `public/lyrics/effects.json` (themes, symbol motions, letter motions). Lyri fetches it, checks it, stores it and uses it from the next start; the copy in the APK is the fallback. Code features are still ported by hand; `scripts/sync-from-site.cjs` lists which site files changed since the last port.
- **Screen:** stays on while music plays and the app is open.
- **Backdrop:** drawn once, behind the navigation and the top bar. The tunnel's stars belong to the backdrop, so they live on across songs.
- **Full screen:** hides the navigation, the bars and the song pane instead of opening a second window.
- **Page changes:** Kick's `NavigationTransitions.kt`: tabs fade 220/180 ms; Settings fades and grows from 0.98.
- **Letter motions:** data on the site (`lyricLetterMotions.ts`), read by a small interpreter on each side. A theme names one in `style.letters`.
- Word lists do not change.

## Tasks

- [x] 1. Page changes and keeping the screen on.
- [x] 2. Backdrop behind everything; tunnel sky; full screen without a window.
- [x] 3. Now Playing layout and controls in the top bar.
- [x] 4. Soft song changes: cover, colours, text, lyrics, late loading bars, no flash of the idle page.
- [x] 5. Theme sync: export on the site, store in the app, script that lists unported changes.
- [x] 6. Letter motions as data on both sides.
- [x] 7. New motions and a new look for all 413 themes.
- [ ] 8. All tests, visual comparison, tablet.
