# Lyric theme data / Söz tema verisi

**EN.** The lyric themes (colours, words, symbols) and their motions live in one place, the lechixy.dev source (lechixynext):

- themes: `src/utils/lyricEmphasis.ts`, `lyricThemes.ts` and `lyricExpansion.ts`
- small drawings around a word: `src/components/activity/_lyricScenes.scss`
- what a word's letters do: `src/components/activity/_lyricLetters.scss`

After a change there, run `yarn effects` in lechixynext and commit the result. It measures the motions with Chrome or Edge
and writes `public/lyrics/effects.json`. Once the site is deployed, the app downloads that file when it starts and uses it
from the next start on. No new version of the app is needed. Offline, or if the file is broken, the app keeps the last good one.

The app also carries its own copy, for the first start. Before a release, bring it up to date from this repository:

```
node scripts/sync-from-site.cjs "<path to lechixynext>"
```

This rewrites the files below, so do not edit them by hand. It also lists the site's lyric code that changed since the last
port, such as the tunnel view, because code still has to be ported by hand. When that is done, run it again with `--ported`.

- `app/src/main/assets/lyric-themes.json`, `app/src/test/resources/lyric-themes.json`: the themes
- `app/src/main/assets/lyric-motions.json`: the symbol and letter motions
- `app/src/test/resources/lyric-emphasis-golden.json`: the site engine's own output for about 4,000 sample lines, which the
  Kotlin port must match exactly
- `app/src/test/resources/lyric-parity-golden.json`: outputs of the site's vocal, sweep, palette and tunnel code

**TR.** Söz temaları (renkler, kelimeler, semboller) ve hareketleri tek yerde durur: lechixy.dev kaynağı (lechixynext).

- temalar: `src/utils/lyricEmphasis.ts`, `lyricThemes.ts` ve `lyricExpansion.ts`
- kelimenin çevresindeki küçük çizimler: `src/components/activity/_lyricScenes.scss`
- kelimenin harflerinin yaptıkları: `src/components/activity/_lyricLetters.scss`

Orada bir şey değiştirince lechixynext klasöründe `yarn effects` çalıştır ve sonucu commit'le. Komut, hareketleri Chrome veya
Edge ile ölçer ve `public/lyrics/effects.json` dosyasını yazar. Site yayınlanınca uygulama bu dosyayı açılışta indirir ve bir
sonraki açılıştan itibaren kullanır. Uygulamanın yeni sürümü gerekmez. İnternet yoksa ya da dosya bozuksa son sağlam dosya kalır.

Uygulama, ilk açılış için kendi kopyasını da taşır. Sürüm çıkarmadan önce bu repodan güncelle:

```
node scripts/sync-from-site.cjs "<lechixynext yolu>"
```

Bu komut aşağıdaki dosyaları yeniden yazar; bu yüzden onları elle düzenleme. Tünel görünümü gibi kodlar hâlâ elle taşındığı
için, son taşımadan beri sitede değişen söz kodunu da listeler. Taşıma bitince komutu `--ported` ile yeniden çalıştır.

- `app/src/main/assets/lyric-themes.json`, `app/src/test/resources/lyric-themes.json`: temalar
- `app/src/main/assets/lyric-motions.json`: sembol ve harf hareketleri
- `app/src/test/resources/lyric-emphasis-golden.json`: sitenin motorunun yaklaşık 4.000 örnek satır için ürettiği çıktı;
  Kotlin portu bununla birebir eşleşmelidir
- `app/src/test/resources/lyric-parity-golden.json`: sitenin vokal, dolgu, palet ve tünel kodunun çıktıları
