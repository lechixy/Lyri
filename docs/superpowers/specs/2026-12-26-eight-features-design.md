# Eight features design

Approved in chat on 2026-12-26. Built in this order, each tested before the next.

1. **Text size.** Small, Normal, Large, Extra large. The list, the tunnel and the floating lyrics change together.
2. **Quick settings tile.** Turns the floating lyrics on and off. Without the permission to draw over apps it opens that page.
3. **Own lyrics.** "Choose a file" and "Paste" in the lyrics search. Kept for that song only, as a `SongChoice`, so the backup has it.
4. **Preloading.** The next song's lyrics load ahead, from the queue of the player's media session. Without a queue nothing changes.
5. **Lyric card.** A long press on a line selects up to four; Share makes a square or tall picture in the album's colours with the word themes.
6. **Favourite lines.** A heart in the same selection. Listed in the library, part of the backup; a widget shows one a day.
7. **Translation.** On the device with ML Kit, small under the line, after the romanization. Not for lyrics already in the app's language. The source is a seam, so another one can follow.
8. **Timing studio.** Tap at each line while the song plays, undo a tap. Kept for the user first; goes to LRCLIB only after "Send" and a confirmation, since it is public there.

## Approaches

- **Translation:** ML Kit (chosen: free, offline, private; about 30 MB a language, plain on poetic lines, closed source) or an online model with the user's own key (better, paid, sends the lyrics away).
- **Own lyrics and studio results:** as `SongChoice` (chosen: already kept for good, backed up, and shown before anything found) or as a fourth provider (would mix with the cache and the order).
- **Selection:** one long press for card and favourites (chosen) instead of two gestures; taps already play a line or replay a word.
