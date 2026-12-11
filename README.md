# magicube

GeekMagic HelloCubic Lite için kendi yazılımın + Android uygulaması.

| Klasör | Ne |
|---|---|
| `firmware/` | Küp yazılımı (PlatformIO, ESP8266) |
| `android/` | Telefon uygulaması (Kotlin + Compose) |
| `magicube.apk` | Derlenmiş uygulama, telefona kur |
| `tools/backup.ps1` | Orijinal flash yedeği (hiçbir şey yazmaz) |
| `backup/` | Yedekler burada durur |
| `esphome-eski/` | İlk denenen ESPHome yapılandırması (kullanılmıyor) |

## Küp ne yapıyor
- Açılışta dönen renkli küp + "magicube" animasyonu
- Kayıtlı Wi-Fi'ye bağlanamazsa **magicube** hotspot'u açar → telefonla bağlan → 192.168.4.1 → ev Wi-Fi'ni seç
- Büyük saat, altında küçük tarih; arkada seçtiğin resim (JPG) ya da animasyon (GIF)
- Uygulamadan: resim/GIF yükle, seç, sil, parlaklık, renkler, slayt gösterisi, saat dilimi, ekran yönü
- Kablosuz firmware güncelleme: `http://<küp-ip>/update`

## 1) USB-TTL bağlantısı
Küpün USB-C girişi sadece güç veriyor (bilgisayar hiçbir aygıt görmedi), bu yüzden 3,3 V USB-TTL çevirici (CH340 / CP2102) gerekiyor.

| USB-TTL | Küp kartı |
|---|---|
| GND | GND |
| 3V3 (5 V DEĞİL) | 3V3 |
| TX | RX (GPIO3) |
| RX | TX (GPIO1) |
| — | GPIO0 → GND (yükleme modu için, açılışta) |

GPIO0 GND'ye bağlıyken cihaza güç ver → yükleme moduna girer. İş bitince GPIO0 bağlantısını çöz ve yeniden başlat.

## 2) Yedek (ilk iş, zorunlu)
```powershell
powershell -ExecutionPolicy Bypass -File tools\backup.ps1 -Port COM5
```
Çip ve flash bilgisini okur, flash'ı **iki kez** okuyup karşılaştırır, yedeği `backup/` içine kaydeder.

## 3) Orijinal yazılımı geri yükleme
```powershell
python -m esptool --port COM5 --baud 460800 write-flash 0x0 backup\magicube_orig_TARIH.bin
```
(`TARIH` yerine yedeğin dosya adını yaz. Yavaş/hatalı olursa `--baud 115200`.)

## 4) magicube yazılımını yükleme
Flash 4 MB ise:
```powershell
cd firmware; pio run -e magicube -t upload --upload-port COM5
```
Flash 1 MB çıkarsa `-e magicube_1m` (çok az resim sığar).

## Kablosuz güncelleme (kasayı açmadan)

Bu küpün USB'si sadece güç taşır. Yazılım Wi-Fi'den yüklenir:

```powershell
cd firmware; pio run -e magicube; gzip -9 -k -f .pio/build/magicube/firmware.bin
```

Sonra tarayıcıda `http://magicube.local/update` aç ve `firmware.bin.gz` dosyasını seç.
Orijinal GeekMagic yazılımı sıkıştırılmamış .bin'i "Not Enough Space" diye reddeder; .bin.gz kullan.
Not: Orijinal yazılıma Wi-Fi'den geçilirken tam yedek alınamadı. Geri dönmek için GeekMagic'in
GitHub sayfasındaki HelloCubic-Lite yazılımı aynı sayfadan yüklenebilir.

Bu küpte doğru ekran ayarı: döndürme 0, ayna açık.

## 5) Uygulama
`magicube.apk`'yı telefona kur. Küp ve telefon aynı Wi-Fi'de olmalı; uygulama küpü kendisi bulur, bulamazsa küpün ekranda gösterdiği IP'yi yaz.

Yeniden derlemek için:
```powershell
cd android; $env:JAVA_HOME='D:\Documents\dev\AndroidTools\jdk\jdk-21.0.13.1+2'; .\gradlew.bat assembleDebug
```

## Ekran ters / renkler bozuk görünürse
Uygulama → Ayarlar → "Ekran yönü" ve "Renkleri ters çevir". Kırmızı ile mavi yer değiştirmişse firmware'de `-DTFT_RGB_ORDER=TFT_BGR` eklenip yeniden yüklenir.
