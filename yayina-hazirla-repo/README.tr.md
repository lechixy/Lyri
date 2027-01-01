# yayina-hazirla

Bir uygulamanın yayından önce neye ihtiyacı olduğunu senin yerine hatırlayan Claude Code skill'i ✨

[English](README.md) • **Türkçe**

[![Lisans: MIT](https://img.shields.io/badge/Lisans-MIT-85CED1?style=flat-square)](LICENSE)

Her uygulamada aynı şeyleri istiyordum: tam siyah diyaloglar, yumuşak sayfa geçişleri, neden basılamadığını söyleyen düğmeler. Bu skill hepsini tek listede topluyor. Liste dört uygulamanın kodundan ve onları yaparken istediklerimden çıktı: [Kicker](https://github.com/lechixy/Kicker), [Lyri](https://github.com/lechixy/Lyri), [LechYTDLP](https://github.com/lechixy/LechYTDLP) ve [Uplech](https://github.com/lechixy/Uplech).

## Ne yapar

- **Var olan uygulamayı denetler.** Her maddeyi kodda ve çalışan uygulamada arar, yalnızca eksik ya da yarım olanları gösterir, hangilerinin yapılacağını sorar.
- **Yeni uygulamayı doğru başlatır.** Uyan maddeler en baştan plana girer.
- **Tek parçaya yardım eder.** Diyalog, ayar sayfası ya da geçiş için yalnızca o bölümü okur.

Commit, push ve yayını yalnızca sen isteyince yapar.

## Liste

74 madde: 55'i her uygulama için, 19'u uyuyorsa.

| Bölüm | Örnekler |
| --- | --- |
| Görünüm | Sistem, açık ve koyu tema, Android'de AMOLED, logoda, uygulamada ve README'de aynı renk |
| Hareket | Hiçbir şey ışınlanmaz, iskelet gerçek içerikle aynı yerde, hareket azaltmaya uyulur |
| Kullanım | Kapalı düğme nedenini söyler, yarım kalan iş sürer |
| İlk açılış | Atlanabilen, verilmiş izni fark eden kısa karşılama |
| Ayarlar | Yedek, sıfırlama, Türkçe ve İngilizce |
| Hakkında ve güncelleme | Değişiklik günlüğü, uygulama içinden güncelleme, bir kez yıldız isteği |
| Güven | Kapatılabilen çökme raporu, depoda gizli anahtar yok |
| Depo ve sürüm | İki dilde README, imzalı sürüm iş akışı |

[Listenin tamamı](skills/yayina-hazirla/references/liste.md).

## Kurulum

### Eklenti olarak

Claude Code'da sırayla çalıştır:

```text
/plugin marketplace add lechixy/yayina-hazirla
```

```text
/plugin install yayina-hazirla@lechixy
```

### Kişisel skill olarak

`skills/yayina-hazirla` klasörünü `~/.claude/skills/` içine kopyala. Windows'ta bu klasör `%USERPROFILE%\.claude\skills\`.

İkisinden birini seç; ikisi birden kuruluysa skill iki kez görünür.

## Kullanım

Uygulamanın projesini Claude Code'da aç ve ne istediğini söyle:

```text
yayına hazırla
```

```text
sence bir eksik var mı, son son bak
```

Adıyla da çağırabilirsin: kişisel skill ise `/yayina-hazirla`, eklenti ise `/yayina-hazirla:yayina-hazirla`.

## Kendine göre değiştir

Liste benim zevkim. Repoyu forkla ve bunları değiştir:

| Dosya | İçinde ne var |
| --- | --- |
| [`SKILL.md`](skills/yayina-hazirla/SKILL.md) | Ne zaman ve nasıl çalıştığı |
| [`liste.md`](skills/yayina-hazirla/references/liste.md) | Liste. **Z** her uygulama için, **U** uyuyorsa |
| [`hareket.md`](skills/yayina-hazirla/references/hareket.md) | Animasyon süreleri ve alındıkları dosyalar |
| [`yayin.md`](skills/yayina-hazirla/references/yayin.md) | README sırası, sürüm notu biçimi, yayın adımları |

## Bilmende fayda var

- Android (Compose), WinUI 3 ve GPUI uygulamaları için yazıldı. Maddelerin çoğu başka platformlara da uyar, ama hareket değerleri onları kapsamaz.
- Uygulamanın yasalara ya da mağaza kurallarına uygunluğunu denetlemez. Onlara ayrıca bak.

## Lisans

[MIT](LICENSE). [lechixy](https://github.com/lechixy) tarafından Claude ile geliştirildi.
