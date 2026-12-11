# Kamera TV

Android TV için RTSP kamera izleme uygulaması. Tüm kameralar ızgarada (alt akış), seçilen kamera tam ekranda (ana akış) açılır.

## APK indir

Son sürüm her zaman şu adreste:

https://github.com/YunusKnt/KameraTV/releases/latest/download/KameraTV.apk

## TV'ye kurulum

1. TV'de Play Store'dan **Downloader** uygulamasını kur.
2. Ayarlar → Cihaz tercihleri → Güvenlik → **Bilinmeyen kaynaklar**: Downloader'a izin ver.
3. Downloader'ı aç, yukarıdaki adresi yaz, indir ve **Yükle**'ye bas.
4. Güncelleme için aynı adımları tekrarla; ayarlar ve şifreler silinmez.

## İlk kurulum

Uygulama ilk açılışta **kurulum ekranını** gösterir:

- **DVR (kayıt cihazı):** IP adresi, kullanıcı adı, şifre ve kanal sayısı. 4 kanal için 4 kamera kendiliğinden eklenir.
- **Okam Wi-Fi kamera:** IP adresi, kullanıcı adı (genelde `admin`) ve şifre. Kameranın hangi RTSP adresiyle çalıştığını uygulama sırayla deneyip kendisi bulur ve hatırlar.
- **Ağda kamera ara:** Aynı ağdaki kamera ve DVR'ları tarar; listeden "DVR bu" / "Okam bu" ile seçilir.

Şifreler yalnızca TV'de saklanır, koda ya da bu depoya yazılmaz. Ayarlara sonradan ızgaranın son kutusundaki **Ayarlar / Şifreler** düğmesinden girilir.

DVR'ın IP adresi değişirse (modem yeniden başladığında DHCP yüzünden) uygulama ağı tarayıp DVR'ı yeni adresinde kendisi bulur.

## Kumanda

| Tuş | Izgarada | Tam ekranda |
|---|---|---|
| OK | Kamerayı tam ekran aç | Otomatik geçişi aç/kapat (10 sn'de bir sonraki kamera) |
| OK'yi ~1 sn basılı tut / MENU | Kamerayı yeniden adlandır | Kamerayı yeniden adlandır |
| ◀ ▶ ▲ ▼ / Kanal +/- | Kameralar arasında gez | Önceki / sonraki kamera |
| Geri | – | Tüm kameralara dön |

## Derleme

`main` dalına her push'ta GitHub Actions APK'yı derler ve Releases'a yükler. Tüm sürümler aynı anahtarla (`app/debug.keystore`) imzalanır, böylece TV'de üstüne güncellenir.
