# magicube: orijinal flash'ın tam yedeği (HİÇBİR ŞEY YAZMAZ)
# Kullanım:  powershell -ExecutionPolicy Bypass -File tools\backup.ps1 -Port COM5
param([Parameter(Mandatory = $true)][string]$Port, [int]$Baud = 460800)

$ErrorActionPreference = 'Stop'
$dir = Join-Path $PSScriptRoot '..\backup' | Resolve-Path
$stamp = Get-Date -Format 'yyyyMMdd_HHmmss'
$a = Join-Path $dir "magicube_orig_$stamp.bin"
$b = Join-Path $dir "magicube_orig_${stamp}_kontrol.bin"

Write-Host "1/4 Çip bilgisi okunuyor..." -ForegroundColor Cyan
python -m esptool --port $Port chip-id
python -m esptool --port $Port flash-id | Tee-Object -FilePath (Join-Path $dir "flash_id_$stamp.txt")
if ($LASTEXITCODE -ne 0) { throw "Çipe ulaşılamadı. GPIO0'ı GND'ye bağlayıp cihazı yeniden başlat." }

Write-Host "2/4 Flash okunuyor (1. kez)..." -ForegroundColor Cyan
python -m esptool --port $Port --baud $Baud read-flash 0 ALL $a
if ($LASTEXITCODE -ne 0) { throw "Okuma başarısız" }

Write-Host "3/4 Flash okunuyor (2. kez, karşılaştırma için)..." -ForegroundColor Cyan
python -m esptool --port $Port --baud $Baud read-flash 0 ALL $b
if ($LASTEXITCODE -ne 0) { throw "İkinci okuma başarısız" }

Write-Host "4/4 Doğrulama..." -ForegroundColor Cyan
$ha = (Get-FileHash $a -Algorithm SHA256).Hash
$hb = (Get-FileHash $b -Algorithm SHA256).Hash
$size = (Get-Item $a).Length
if ($ha -ne $hb) { throw "İki okuma farklı! Kablo/bağlantı sorunlu, yedek GÜVENİLMEZ. Daha düşük baud ile tekrar dene (-Baud 115200)." }
if (($size -band ($size - 1)) -ne 0) { throw "Beklenmeyen boyut: $size bayt" }
$allFF = -not ([System.IO.File]::ReadAllBytes($a) | Where-Object { $_ -ne 0xFF } | Select-Object -First 1)
if ($allFF) { throw "Yedek tamamen boş (0xFF). Okuma hatalı." }
Remove-Item $b
"$ha  $(Split-Path $a -Leaf)" | Out-File -Encoding ascii (Join-Path $dir "magicube_orig_$stamp.sha256")

Write-Host ""
Write-Host "YEDEK TAMAM: $a" -ForegroundColor Green
Write-Host "Boyut: $($size / 1MB) MB  SHA256: $ha"
Write-Host "Geri yükleme:  python -m esptool --port $Port --baud $Baud write-flash 0x0 `"$a`""
