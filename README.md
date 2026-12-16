<sub><sup><i>AI copilot used</i></sup></sub>

# magicube

Custom firmware for the GeekMagic HelloCubic Lite + an Android app.

<sub>⚠️ The app's interface is currently in Turkish only. English is coming soon.</sub>

| Folder | What |
|---|---|
| `firmware/` | Cube firmware (PlatformIO, ESP8266) |
| `android/` | Phone app (Kotlin + Compose) |
| `magicube.apk` | Prebuilt app, install it on the phone |
| `tools/backup.ps1` | Backup of the original flash (writes nothing) |
| `backup/` | Backups are kept here |
| `esphome-eski/` | The first ESPHome configuration that was tried (unused) |

## What the cube does
- A spinning colored cube + "magicube" animation on boot
- If it cannot join the saved Wi-Fi, it opens a **magicube** hotspot → connect with the phone → 192.168.4.1 → pick your home Wi-Fi
- A large clock with a small date below; the picture (JPG) or animation (GIF) of your choice in the background
- From the app: upload, select and delete pictures/GIFs, brightness, colors, slideshow, time zone, screen orientation
- Wireless firmware update: `http://<cube-ip>/update`

## 1) USB-TTL connection
The cube's USB-C port only provides power (the computer saw no device), so a 3.3 V USB-TTL adapter (CH340 / CP2102) is needed.

| USB-TTL | Cube board |
|---|---|
| GND | GND |
| 3V3 (NOT 5 V) | 3V3 |
| TX | RX (GPIO3) |
| RX | TX (GPIO1) |
| — | GPIO0 → GND (for upload mode, at boot) |

Power the device while GPIO0 is connected to GND → it enters upload mode. When done, disconnect GPIO0 and restart.

## 2) Backup (first, mandatory)
```powershell
powershell -ExecutionPolicy Bypass -File tools\backup.ps1 -Port COM5
```
Reads the chip and flash info, reads the flash **twice** and compares, and saves the backup into `backup/`.

## 3) Restoring the original firmware
```powershell
python -m esptool --port COM5 --baud 460800 write-flash 0x0 backup\magicube_orig_DATE.bin
```
(Replace `DATE` with the backup's file name. If it is slow or fails, use `--baud 115200`.)

## 4) Flashing the magicube firmware
If the flash is 4 MB:
```powershell
cd firmware; pio run -e magicube -t upload --upload-port COM5
```
If the flash turns out to be 1 MB, use `-e magicube_1m` (very few pictures fit).

## Wireless update (without opening the case)

This cube's USB only carries power. The firmware is uploaded over Wi-Fi:

```powershell
cd firmware; pio run -e magicube; gzip -9 -k -f .pio/build/magicube/firmware.bin
```

Then open `http://magicube.local/update` in a browser and choose `firmware.bin.gz`.
The original GeekMagic firmware rejects an uncompressed .bin with "Not Enough Space"; use .bin.gz.
Note: a full backup could not be taken when switching from the original firmware over Wi-Fi. To go back,
the HelloCubic-Lite firmware from GeekMagic's GitHub page can be uploaded from the same page.

Correct display setting for this cube: rotation 0, mirror on.

## 5) App
Install `magicube.apk` on the phone. The cube and the phone must be on the same Wi-Fi; the app finds the cube by itself, and if it can't, type the IP the cube shows on its screen.

To rebuild:
```powershell
cd android; $env:JAVA_HOME='<JDK 17+ folder>'; .\gradlew.bat assembleDebug
```

## If the screen is upside down / colors look wrong
App → Settings → "Screen orientation" and "Invert colors". If red and blue are swapped, add `-DTFT_RGB_ORDER=TFT_BGR` to the firmware and flash it again.
