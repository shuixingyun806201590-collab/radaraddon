"""STRIKE-1: 16x16 item icon for radaraddon:recon_photo (a sepia aerial print with a red chalk box). Run from repo root."""
from pathlib import Path
from PIL import Image

OUT = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/radaraddon/textures/item/recon_photo.png'
PAPER, EDGE, SHADOW = (236, 228, 208, 255), (176, 166, 140, 255), (60, 48, 36, 140)
SEPIA = [(58, 46, 34, 255), (92, 76, 56, 255), (128, 108, 82, 255), (164, 142, 110, 255), (196, 176, 140, 255)]
RED = (200, 58, 46, 255)
# 12x10 picture area, values index SEPIA
PIC = [
    "011122333211",
    "112333443221",
    "123344443322",
    "113244342211",
    "001224331100",
    "012234321110",
    "123344432211",
    "233444433221",
    "122333332211",
    "011222221100",
]

def main():
    img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = img.load()
    for y in range(2, 15):
        for x in range(1, 15):
            px[x, y] = PAPER
    for x in range(2, 16):
        px[x, 15] = SHADOW
    for y in range(3, 16):
        px[15, y] = SHADOW
    for x in range(1, 15):
        px[x, 2] = EDGE if x % 3 == 0 else PAPER
    for y, row in enumerate(PIC):
        for x, c in enumerate(row):
            px[2 + x, 3 + y] = SEPIA[int(c)]
    for x, y in [(6, 5), (7, 5), (8, 5), (9, 5), (10, 6), (10, 7), (10, 8), (9, 9), (8, 9), (7, 9), (6, 9), (5, 8), (5, 7), (5, 6)]:
        px[x, y] = RED
    for x, y in [(11, 4), (12, 3)]:
        px[x, y] = RED
    OUT.parent.mkdir(parents=True, exist_ok=True)
    img.save(OUT)
    print(OUT)

if __name__ == '__main__':
    main()
