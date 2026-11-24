"""FAR-MESH with a shader pack, hover comparison (Fable 11-24): python3 hovercmp.py <run dir> [out png]
The run (-Dfm.scplan=hover, the player flying still at 100 once the chunks about it are in) shoots from one pose with
meshWithShaders off, after, off again: hoff/hafter/hoff2 (level), doff/dafter/doff2 (45 down). The mesh is drawn behind
everything, so where the off shot shows anything drawn (chunks, Distant Horizons' own terrain, water) the after shot must be
the same there: the share of those pixels that differ (any channel by more than THRESH, 24) must stay under 1%. off vs off2
(the same mode twice, the after shot between) is the noise floor (water, clouds and leaves move; chunks still coming in);
the verdict is on the drawn pixels steady from off to off2: of those, the share differing in after.
Nothing drawn in the off shot ("sky"): the rows above the horizon (from the pitch, 70 degree FOV), and below it the pixels of
the pack's sky and fog: within SKY_TOL (18, any channel) of the sky's colour (the median of the 10 rows just above the horizon
of the level off shot), or pale and grey-blue (luminance > 150, blue >= red, the channels within 60 of each other).
Out: per pose the off shot, the after shot and the map: grey = the same, red = differs, blue = nothing drawn in off."""
import math, os, statistics, sys
from PIL import Image, ImageDraw

D = sys.argv[1]; OUT = sys.argv[2] if len(sys.argv) > 2 else os.path.join(D, 'hovercmp.png')
THRESH, SKY_TOL = int(os.environ.get('THRESH', '24')), int(os.environ.get('SKY_TOL', '18'))
tag = os.path.basename(D.rstrip('/'))


def load(v):
    return Image.open(os.path.join(D, 'fm_sc_%s_%s.png' % (v, tag))).convert('RGB')


def horizon(h, pitch):
    return h / 2 - math.tan(math.radians(pitch)) * (h / 2) / math.tan(math.radians(35))


lv = load('hoff'); w, h = lv.size; px = lv.load(); hz = int(horizon(h, 0))
sky = tuple(int(statistics.median(px[x, y][i] for x in range(0, w, 4) for y in range(max(0, hz - 10), hz))) for i in range(3))
print('sky colour (off, level, 10 rows above the horizon): %s; differ > %d in a channel; sky/fog: within %d of it, or pale grey-blue' % (sky, THRESH, SKY_TOL))


def nothing(o):
    lum = 0.2126 * o[0] + 0.7152 * o[1] + 0.0722 * o[2]
    return max(abs(o[i] - sky[i]) for i in range(3)) <= SKY_TOL or (lum > 150 and o[2] >= o[0] and max(o) - min(o) <= 60)


panels = []
for pose, pitch in (('h', 0), ('d', 45)):
    off, aft, off2 = load(pose + 'off'), load(pose + 'after'), load(pose + 'off2')
    po, pa, p2 = off.load(), aft.load(), off2.load()
    top = horizon(h, pitch)
    vis = Image.new('RGB', (w, h)); pv = vis.load()
    n = nd = nb = nsky = ns = nsd = 0
    for y in range(h):
        for x in range(w):
            o = po[x, y]; g = int(0.2126 * o[0] + 0.7152 * o[1] + 0.0722 * o[2]) // 2 + 60
            if y < top or nothing(o):
                nsky += 1; pv[x, y] = (g // 2, g // 2, min(255, g + 90)); continue
            n += 1
            d = max(abs(o[i] - pa[x, y][i]) for i in range(3)) > THRESH
            nd += d
            moving = max(abs(o[i] - p2[x, y][i]) for i in range(3)) > THRESH
            nb += moving
            if not moving:
                ns += 1; nsd += d
            pv[x, y] = (255, 0, 0) if d else (g, g, g)
    name = 'level' if pose == 'h' else '45 down'
    print('%-8s nothing drawn in off %.1f%% of the frame; drawn pixels differing off -> after: %.3f%%; off -> off2 (noise floor): %.3f%%; of the drawn pixels steady from off to off2 (%.1f%% of them), differing in after: %.3f%% (%s)' % (
        name, 100 * nsky / (w * h), 100 * nd / max(1, n), 100 * nb / max(1, n), 100 * ns / max(1, n), 100 * nsd / max(1, ns), 'PASS < 1%' if nsd < 0.01 * ns else 'FAIL >= 1%'))
    panels.append((name, off, aft, vis))
W2, H2 = w // 2, h // 2
sheet = Image.new('RGB', (3 * W2 + 8, len(panels) * (H2 + 18)), (255, 255, 255)); d = ImageDraw.Draw(sheet)
for i, (name, off, aft, vis) in enumerate(panels):
    y = i * (H2 + 18)
    for j, (lab, im) in enumerate((('%s: meshWithShaders off' % name, off), ('%s: after' % name, aft), ('%s: grey = same, red = differs, blue = nothing drawn (off)' % name, vis))):
        d.text((j * (W2 + 4) + 4, y + 2), lab, fill=(0, 0, 0)); sheet.paste(im.resize((W2, H2)), (j * (W2 + 4), y + 16))
sheet.quantize(256).save(OUT, optimize=True)
print(OUT)
