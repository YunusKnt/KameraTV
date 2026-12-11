# Kamera TV

Android TV için RTSP kamera izleme uygulaması. Tüm kameralar ızgarada (alt akış), seçilen kamera tam ekranda (ana akış) açılır.

## APK indir

Son sürüm her zaman şu adreste:

https://github.com/YunusKnt/KameraTV/releases/latest/download/KameraTV.apk

## TV'ye kurulum

1. TV'de Play Store'dan **Downloader** uygulamasını kur.
2. Ayarlar → Cihaz tercihleri → Güvenlik → **Bilinmeyen kaynaklar**: Downloader'a izin ver.
3. Downloader'ı aç, yukarıdaki adresi yaz, indir ve **Yükle**'ye bas.
4. Güncelleme için aynı adımları tekrarla; kayıtlı kameralar silinmez.

## Kumanda

| Tuş | Izgarada | Tam ekranda |
|---|---|---|
| OK | Kamerayı tam ekran aç | – |
| OK'yi ~1 sn basılı tut / MENU | Kamerayı düzenle | Kamerayı düzenle |
| ◀ ▶ ▲ ▼ / Kanal +/- | Kameralar arasında gez | Önceki / sonraki kamera |
| Geri | – | Izgaraya dön |

## Kamera adresleri

İlk açılışta örnek bir liste gelir. `DVR_IP`, `SIFRE` ve `XX` yazan yerleri uygulamanın içinden düzenle. **Gerçek şifreleri koda yazma**, depo herkese açık.

- DVR: `rtsp://IP:554/user=admin&password=SIFRE&channel=1&stream=0.sdp?real_stream` (stream=0 ana, 1 alt akış)
- Okam: `rtsp://admin:SIFRE@IP:PORT/tcp/av0_0` (av0_0 ana, av0_1 alt akış)

## Derleme

`main` dalına her push'ta GitHub Actions APK'yı derler ve Releases'a yükler. Tüm sürümler aynı anahtarla (`app/debug.keystore`) imzalanır, böylece TV'de üstüne güncellenir.
