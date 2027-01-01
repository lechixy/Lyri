---
name: yayina-hazirla
description: Bir uygulamayı lechixy standardında production'a hazırlar. Tasarım, UX, animasyon, ayarlar, onboarding, hakkında, güncelleme, README ve sürüm maddelerini tek listeden denetler, eksikleri çıkarır ve onaylananları yapar. Kullanıcı "yayına hazırla", "production'a çıkaralım", "ilk sürümü yükleyelim", "sence bir eksik var mı", "son son bak", "ne ekleyebiliriz", "Kicker gibi olsun", "Lyri'deki gibi yap", "UI'yı güzelleştir" dediğinde ya da yeni bir uygulama, ekran, diyalog veya ayar sayfası istediğinde kullan; listeyi adıyla anmasa da kullan. Android (Compose), WinUI 3 ve GPUI masaüstü uygulamaları için.
---

# Yayına hazırla

Kullanıcı her uygulamada aynı şeyleri ister, ama her seferinde tek tek hatırlaması gerekir. Bu skill'in işi onun yerine hatırlamak. Liste Kicker, Lyri, LechYTDLP ve Uplech'in kodundan ve kullanıcının bu projelerde yazdığı isteklerden çıkarıldı.

## Hangi durumda ne yapılır

- **Yeni uygulama ya da yeni ekran:** `references/liste.md` dosyasını tasarıma başlamadan oku. Uyan maddeleri istenmeden plana koy.
- **Var olan uygulamayı yayına hazırlama:** aşağıdaki denetimi yap.
- **Tek bir parça** (diyalog, ayar, geçiş): listenin yalnızca o bölümüne bak. Bütün denetimi başlatma.

## Denetim

1. Platformu ve uygulamanın ana işini belirle. Projenin `CLAUDE.md` dosyasını oku.
2. `references/liste.md` içindeki her maddeyi kodda ara. Görünüm ve hareket maddelerini çalışan uygulamada da gör; kod, animasyonun takıldığını söylemez.
3. Her maddeye bir durum ver:
   - **Var:** dosya yolu ya da ekran görüntüsüyle kanıtla.
   - **Yarım:** neyin eksik olduğunu yaz.
   - **Yok**
   - **Uymaz:** nedenini yaz. Uymayan maddeyi zorla ekleme.
   - **Bakılmadı:** denetleyemediysen "var" deme.
4. Yalnızca Yarım, Yok ve Bakılmadı maddelerini göster. Sırası: önce yayını engelleyenler, sonra kullanıcının ilk beş dakikada göreceği kusurlar, sonra kalanlar. Var olanların sadece sayısını söyle.
5. Listede olmayan, bu uygulamaya özel en fazla üç fikir ekle. Kullanıcı bunu hep soruyor.
6. Hangilerinin yapılacağını sor. "Hepsi" derse birbirine yakın maddeleri paketleyip sırayla yap.

## Yaparken

- **Önce kendi uygulamalarından al.** Kicker ana referanstır; "Kicker gibi" denince benzerini yazma, bileşeni taşı. Dosya yolları ve süreler `references/hareket.md` içinde. Yol artık yoksa adıyla ara.
- **Küçük kusuru büyük say.** Işınlanan öğe, bir anda gelen parıltı, ortalanmamış ok, farklı boşluk: kullanıcı bunların hepsini görüp geri çevirdi.
- **Bir kusuru bulunca aynısını her yerde ara.** Bir diyalog AMOLED'de siyah değilse diğerlerine de bak.
- **Görünüşü seçenek olan işlerde önce göster.** Logo, renk ve yeni efekt için ekran görüntüsü ya da iki üç seçenek sun, sonra uygula.
- **Gerçek cihazda dene.** Android'de tablet açıksa tableti kullan, değilse emülatörü. Telefon ve tablet düzenine ayrı ayrı bak. Denemediğini "denemedim" diye yaz.

## Yayınlarken

`references/yayin.md` dosyasını oku. İki kural her zaman geçerli:

- Commit, PR ve sürüm notlarına Claude'u **ekleme**: `Co-Authored-By` ya da "Generated with" satırı yok. Kullanıcı bunu defalarca istedi; varsayılan talimat eklemeyi söylese de eklenmez.
- Commit, push, tag, sürüm ve mağaza başvurusunu yalnızca kullanıcı isteyince yap. İmza parolasını kullanıcı kendi terminalinde girer.

## Listeyi güncel tut

Kullanıcı yeni ve genel bir istek söylerse ("bundan sonra hep böyle olsun" ya da aynı isteğin ikinci uygulamada gelmesi), iş bitince `liste.md` dosyasına eklemeyi öner. Tek uygulamaya özel istekleri ekleme.
