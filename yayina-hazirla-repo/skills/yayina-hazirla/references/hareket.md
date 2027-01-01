# Hareket değerleri ve kaynak dosyalar

Değerler 1 Ocak 2027'de koddan okundu. Kod değiştiyse kod doğrudur.

Yollar şu köklere göredir. Bilgisayarda yerel kopya varsa onu kullan, yoksa GitHub'dan oku:

- Kicker: [lechixy/Kicker](https://github.com/lechixy/Kicker), `app/src/main/java/com/lechixy/kick/` (yerel klasörün adı `Kick` olabilir)
- Lyri: [lechixy/Lyri](https://github.com/lechixy/Lyri), `app/src/main/java/com/lechixy/lyri/`
- Uplech: [lechixy/Uplech](https://github.com/lechixy/Uplech), `src/`
- LechYTDLP: [lechixy/LechYTDLP](https://github.com/lechixy/LechYTDLP), `LechYTDLP/`

## Android (Compose)

| Hareket | Değer | Kaynak |
| --- | --- | --- |
| Ana sekmeler | giriş 220 ms, çıkış 180 ms solma, FastOutSlowIn | Kicker `components/NavigationTransitions.kt` |
| Alt sayfa | 240 ms solma (60 ms gecikme) + 300 ms'de .98 → 1; geri dönüş 300 ms | aynı dosya |
| Geri hareketi | 420 ms; %35'i parmakta, kalanı bırakınca. Köşe 28 dp, parmak altında ölçek 1 → .90 | Kicker ve Lyri `components/BackMotion.kt` |
| Diyalog girişi | 180 ms, .96 → 1 ve solma | Kicker `components/DialogEntrance.kt` |
| Diyalog zemini, AMOLED kenarlığı | 1 dp `outlineVariant` | Kicker `components/PredictiveDialog.kt` |
| Kart basma | 120 ms, .97; üzerine gelince görsel 1.045, 3 dp kalkar | Kicker `components/InteractiveCard.kt` |
| Ayar açılır kartı | açılış 240 ms, kapanış 220 ms, ok 220 ms | Kicker `components/settings/SettingsExpander.kt` |
| İskelet ışığı | 1800 ms, bütün ekranda tek çapraz ışık | Kicker `components/SkeletonLoading.kt` |
| Oynat/duraklat | yay, sönüm 1, sertlik 2500 | Kicker `components/PlayPauseMorph.kt` |

Taşınabilir diğer parçalar: Kicker `components/settings/`, `components/ReleaseDialog.kt`, `components/StarRequest.kt`, `data/diagnostics/CrashReports.kt`, `data/releases/AppUpdater.kt`, `data/settings/local/`; Lyri `screens/welcome/` (karşılama).

## GPUI

`motion.rs`: `enter` (solma + kayma, kübik yavaşlama), `shimmer` 1400 ms, `flash` 1200 ms durum değişiminde. Hepsi hareket azaltmada durur. Karşılama satırları 520 ms, 10 px, aralarında sürenin .12'si. Karşılama: `onboarding.rs`.

## WinUI 3

Sayfa içeriği `EntranceThemeTransition FromVerticalOffset="50"` ve `RepositionThemeTransition IsStaggeringEnabled="False"`. Özel hareketlerden önce `UISettings().AnimationsEnabled` denetlenir. Örnekler: `Views/MainPage.xaml.cs` (özet açılışı), `Components/StarDialog.xaml.cs` (yaylı yıldız).
