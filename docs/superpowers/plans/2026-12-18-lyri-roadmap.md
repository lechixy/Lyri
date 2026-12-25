# Lyri — Uygulama Planları Yol Haritası

Spec: `docs/superpowers/specs/2026-12-18-lyri-design.md`

Spec birbirinden bağımsız test edilebilen beş alt sistem içeriyor. Plan 2, kullanıcı kararıyla 2a (vurgular) ve 2b (hareket) olarak bölündü. Her biri ayrı bir plan olarak yazılır ve sırayla uygulanır. Her plan sonunda çalışan, test edilmiş bir uygulama kalır.

| # | Plan | Spec bölümleri | Sonuç | Durum |
|---|---|---|---|---|
| 1 | `2026-12-18-lyri-1-foundation.md` | 7.1, 7.2 (MediaSession), 7.3, 8.1, 8.2 (efektsiz), 8.4 (kısmi), 11, 12 | Telefonda çalan şarkının senkron sözlerini gösteren uygulama | Yazıldı |
| 2a | `2026-12-19-lyri-2a-highlights.md` | 7.4 (veri, eşleştirme, renk) | Tema kelimeleri aktif satırda sitedeki renklerle yanar | Bitti |
| 2b | `2026-12-19-lyri-2b-motion.md` | 7.4 (render: parçacık, burst, 16 motion, aura, animasyonları azalt) | Site ile birebir hareketli vurgular | Bitti |
| 2c | `2026-12-24-lyri-2c-site-parity.md` | 7.4, 8.2 | Sitenin güncel hali: 413 tema, tüm hareketler, yumuşak karaoke dolgusu, arka vokaller, yıldızlar, tünel görünümü | Kod ve emülatör testleri bitti; tablet denemesi kaldı |
| 3 | `lyri-3-library` | 7.5, 8.3 | Kütüphane, kullanıcı kelimeleri/temaları, yedekleme | Plan 2 bitince |
| 4 | `lyri-4-spotify` | 7.2 (Spotify), 8.4 (Spotify), 11 | OAuth PKCE, kendi Client ID, kaynak önceliği | Plan 1 bitince (2–3'ten bağımsız) |
| 5 | `lyri-5-pip-overlay` | 9, 10, 8.4 (PiP/Overlay), Hakkında + sürüm kontrolü | PiP, overlay servisi, GitHub sürüm kontrolü | Plan 2 bitince |

Sonraki planlar bir öncekinin gerçek kodundaki isimlere göre yazılır; bu yüzden hepsi baştan yazılmıyor.
