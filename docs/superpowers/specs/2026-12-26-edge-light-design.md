# Edge light and song card design

Approved in chat on 2026-12-26.

**Why:** a cover with bright borders once left white light in the corners of Now Playing. It looked good, so every song gets it on purpose, moving with the music.

## What it does

- Light along the four edges and in the corners of Now Playing, over the backdrop and under the lyrics, in the list and in the tunnel.
- Styles: **Blurred** (soft, strongest in the corners), **Stripe** (a thin clear line), **Wave** (light that rises and falls), **Off**.
- Colour: the album's colours, or white. White on a light page would not show, so the album's colours stand in there.
- It swells with each sung word and travels slowly; paused it slows down and dims. Without system animations it stands still.
- It always shows, a little stronger while the song's details are hidden.
- Settings > Appearance; default Blurred in the album's colours; part of the settings backup.
- Not in picture-in-picture or the floating lyrics.
- While the details are hidden, the next song shows as the card from the top on every window, not only in full screen. "Details and controls" stays as an explicit choice.

## Approaches

- **Drawn in the shared backdrop (chosen):** one place serves list and tunnel, and lies under the words. Reuses the clock and word pulse of `CoverAura.kt`.
- Brightening the blurred cover's borders: cheap, but depends on the cover, which is the accident we want to replace.
- An overlay above the lyrics: would tint the words.
