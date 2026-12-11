"""magicube GIF kodlayıcısını Pillow ile bağımsız doğrular."""
import struct, sys
from pathlib import Path
from PIL import Image, ImageSequence

d = Path(sys.argv[1])
ok = True
for name, lossless in (("few", True), ("flat", True), ("many", False)):
    raw = (d / f"{name}.raw").read_bytes()
    n, w, h = struct.unpack(">iii", raw[:12])
    vals = struct.unpack(f">{n*w*h}i", raw[12:])
    im = Image.open(d / f"{name}.gif")
    frames = [f.convert("RGB").tobytes() for f in ImageSequence.Iterator(im)]
    if len(frames) != n:
        print(name, "KARE SAYISI YANLIS", len(frames), n); ok = False; continue
    err = 0; maxe = 0
    for fi in range(n):
        fb = frames[fi]
        for i in range(w * h):
            c = vals[fi * w * h + i]
            for k, sh in enumerate((16, 8, 0)):
                e = abs(((c >> sh) & 255) - fb[i * 3 + k])
                err += e; maxe = max(maxe, e)
    mean = err / (n * w * h * 3)
    size = (d / f"{name}.gif").stat().st_size
    good = (maxe <= 4) if lossless else (mean < 12)
    ok &= good
    print(f"{name}: {n} kare, {size} bayt, ortalama hata {mean:.2f}, en büyük {maxe} -> {'OK' if good else 'HATA'}")
print("SONUC:", "GECTI" if ok else "KALDI")
sys.exit(0 if ok else 1)
