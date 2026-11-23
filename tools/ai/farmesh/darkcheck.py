"""Dark-pixel self-check for FAR-MESH bench shots: python3 darkcheck.py <run dir>.
For each PNG named in the run's fm.log SHOT lines: the share of pixels with luminance < 0.08 (Rec.709 weights on the 0..1
sRGB values) among the pixels below the horizon (sky excluded: the horizon row is worked out from the shot's pitch with the
default 70 degree vertical field of view; GUI is hidden in the bench). Also the share of pure black (all channels < 8)."""
import math, os, re, sys
from PIL import Image
d = sys.argv[1]
fov = math.radians(float(os.environ.get('FOV', '70')))
for line in open(os.path.join(d, 'fm.log')):
    m = re.match(r'SHOT (\S+) camera .* pitch (-?[\d.]+)', line)
    if not m:
        continue
    name, pitch = m.group(1), float(m.group(2))
    p = os.path.join(d, name)
    if not os.path.exists(p):
        print(name, 'missing'); continue
    im = Image.open(p).convert('RGB')
    w, h = im.size
    f = (h / 2) / math.tan(fov / 2)
    horizon = h / 2 - math.tan(math.radians(pitch)) * f  # rows above it are sky
    top = max(0, min(h, int(math.ceil(horizon)) + 1))
    px = im.load()
    n = dark = black = 0
    for y in range(top, h):
        for x in range(w):
            r, g, b = px[x, y]
            lum = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255
            n += 1
            if lum < 0.08: dark += 1
            if r < 8 and g < 8 and b < 8: black += 1
    print('%-44s pitch %4.0f below-horizon rows %d..%d: dark (<0.08) %.3f%%  pure black %.3f%%' % (name, pitch, top, h - 1, 100 * dark / max(1, n), 100 * black / max(1, n)))
