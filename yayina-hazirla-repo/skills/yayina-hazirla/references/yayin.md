# Yayın

## README

Örnek: Lyri ve Kicker `README.MD` + `README.tr.MD`. Sıra:

afiş (açık ve koyu tema için) → bir cümlelik tanıtım → dil bağlantısı → rozetler → Download • Features • Screenshots • Contribute → 10-15 saniyelik video → Why → Features → Screenshots (telefon, tablet) → How to install → Notices & privacy → Contributing → Language support → FAQ → Dependencies → License

- Paylaşılan belgede İngilizce ve Türkçe metni birlikte güncelle.
- Arayüz ya da renk değiştiyse ekran görüntülerini ve videoyu yeniden çek.
- Videoda telifli içerik yerine demo için hazırlanmış içerik kullan.

## Sürüm notu

Önce o deponun son iki üç sürümünü oku ve biçimini izle. Varsayılan **yalnızca İngilizce**. Uplech'te uygulama notu kendi dilinde gösterdiği için `<!-- tr -->` ve `<!-- en -->` bölümleri var.

Kicker ve Lyri biçimi:

```markdown
# başlık: v1.3.3 — Darker Theme & Smoother Back Gesture 🌑

Bir iki cümlelik sıcak özet. 💚

## ✨ What's new
- Özellik adı. Kullanıcının göreceği sonuç.
## 🔧 Improvements
- Kısa madde.

**Full Changelog**: https://github.com/lechixy/<repo>/compare/<eski>...<yeni>
```

LechYTDLP biçimi farklıdır: `# Features`, `# Fixes`, büyük maddeler kalın ve 🎉 ile.

Dosya adlarını ve iç değişiklikleri yazma; kullanıcının fark edeceğini yaz.

## Sıra

1. Sürüm numarasını artır. Android'de `versionCode` da artar.
2. Testleri ve lint'i çalıştır, release derlemesini gerçek cihazda aç.
3. Sürüm notunu yaz ve kullanıcıya göster.
4. Kullanıcı isteyince commit, push ve tag. Claude satırı ekleme.
5. İş akışını izle; paketlerin sürüme eklendiğini gör.
6. İstenirse yayınlanan paketi cihaza kur. Kurulu olanın imzası farklıysa üstüne yüklenmez; kaldırmak veriyi sileceği için önce sor.

Projenin `RELEASING.md` dosyası varsa bu sıradan önce gelir. Microsoft Store için örnek: Uplech `docs/MICROSOFT-STORE.md` ve `store/`.
