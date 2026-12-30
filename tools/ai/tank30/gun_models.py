"""Bake compact inventory versions of the three moving TankModels.Tube assemblies."""
from pathlib import Path
import json

OUT = Path(__file__).resolve().parents[3] / 'src/main/resources/assets/radaraddon/models/block'
OLIVE, DARK, EDGE, SEAM, STEEL, GUNMETAL, CHROME, BORE, GLASS = range(9)
FIELD, SOOT = 13, 14


def display(scale, rotation, shift=(0, 0, 0)):
    return dict(scale=[scale]*3, rotation=rotation, translation=shift)


def gun(c, length, r, can, tail):
    tip = -8 - length
    # Preserve relative lengths in the inventory while fitting the vanilla [-16,32] element limits.
    scale = .375
    origin = 8 - (tip + tail)*scale/2
    elements = []

    def box(x, y, z, a, b, end, mat):
        def point(i, j, k):
            coords = [round(8+i*scale, 4), round(8+j*scale, 4), round(origin+k*scale, 4)]
            assert min(coords) >= -16 and max(coords) <= 32
            return coords
        assert a > x and b > y and end > z
        u, v = mat%4*4+.02, mat//4*4+.02
        lo, hi = point(x, y, z), point(a, b, end)
        w, h, d = ((j-i)/4 for i, j in zip(lo, hi))
        assert 0 < min(w, h, d) <= max(w, h, d) <= 3.96
        faces = {}
        for pair, du, dv in [('north south', w, h), ('east west', d, h), ('up down', w, d)]:
            for name in pair.split():
                faces[name] = dict(uv=[u, v, round(u+du, 6), round(v+dv, 6)], texture='#plate')
        elements.append({'from':lo, 'to':hi, 'faces':faces})

    def bevel(x, y, z, end, w, h, cut, mat):
        box(x-w+cut, y-h, z, x+w-cut, y+h, end, mat)
        for sign in (-1, 1):
            near, far = sorted([x+sign*(w-cut), x+sign*w])
            box(near, y-h+cut, z, far, y+h-cut, end, mat)

    def tube(z, end, radius, mat, y=0, x=0):
        bevel(x, y, z, end, radius, radius, radius*.36, mat)

    # The tube is segmented so the front lip, reinforcement and opening are visible in the hand too.
    tube(tip, tip+2.3, r+.1, SOOT)
    tube(tip-.04, tip, .65*r, BORE)
    start = tip+2.3
    while start < -20.22:
        stop = min(-20.22, start+15/scale)
        tube(start, stop, r, OLIVE)
        start = stop
    center = -8-length*.45
    half = {105:6.5, 120:8, 125:6.3}[c]
    front, rear = center-half, center+half
    count = 2 if c == 125 else 1
    bands = [a+(b-a)*i/(count+1) for a,b in ((tip+4.1,front),(rear,-20.22)) for i in range(1,count+1)]
    if c == 105:
        tube(front, rear, can, FIELD, .52)
        tube(front+.38, front+1.68, can+.22, GUNMETAL, .52)
        for sign in (-1, 1):
            x = sign*can
            box(x-.31, .31, front-.27, x+.31, .73, front+2.14, STEEL)
        for z in bands:
            tube(z-.42, z+.42, r+.16, SEAM)
    if c == 120:
        tube(front+2.45, rear-2.45, can, FIELD, .84)
        for start, direction in ((front+2.45, -1), (rear-2.45, 1)):
            tube(*sorted([start, start+1.25*direction]), can-.28, FIELD, .62)
            tube(*sorted([start+1.25*direction, start+2.45*direction]), can-.72, EDGE, .28)
            tube(*sorted([start, start-.96*direction]), can+.15, STEEL, .84)
        tube(tip+2.84, tip+3.82, r+.14, STEEL)
        box(-.75, r-.1, tip+2.71, .75, r+.21, tip+4, STEEL)
        box(-.65, r+.21, tip+2.94, .65, r+.65, tip+4.06, GLASS)
        box(-.72, r+.65, tip+2.81, .72, r+.8, tip+4.06, CHROME)
        for z in bands:
            tube(z-.35, z+.35, r+.12, GUNMETAL)
    if c == 125:
        tube(front, rear, can, FIELD)
        for z in bands:
            tube(z-.68, z+.68, r+.34, SEAM)
            box(-.48, r+.19, z-.5, .48, r+.59, z+.5, GUNMETAL)

    # Guard sleeve, mantlet, trunnion saddle, receiver, exposed piston pair and slide lock.
    w, h, end, rx, ry, root = {
        105:(6.25, 5.25, 10.75, 4.75, 3.84, 3.63),
        120:(7.65, 6.4, 13.6, 5.95, 4.38, 4.42),
        125:(7.25, 6, 12.65, 5.88, 4.38, 4.21),
    }[c]
    for z, back, radius, metal in [
        (-20.22, -17.35, r+.48, GUNMETAL), (-17.35, -13.4, root*.79, OLIVE),
        (-13.4, -9.82, root, FIELD), (-9.82, -8.2, root+.27, SEAM),
        (-8.2, -5, root*1.26, OLIVE)
    ]:
        tube(z, back, radius, metal)
    bevel(0, 0, -5.5, -2.6, w, h, 1.75, FIELD)
    bevel(0, -6.9, -4.7, 4.3, w-.65, 1.07, .58, GUNMETAL)
    bevel(0, 0, -2.6, end, w*.53, h*.55, .92, GUNMETAL)
    bevel(0, 0, end, end+.86, w*.4, h*.38, .53, SEAM)
    bevel(0, 0, end+.86, end+1.03, w*.35, h*.34, .41, GUNMETAL)
    for sign in (-1, 1):
        x = sign*(w-.94)
        bevel(x, -1.7, -3.35, 2.48, .98, 4.08, .6, OLIVE)
        box(x-1.65, -1.65, -1.65, x+1.65, 1.65, 1.65, STEEL)
        x = sign*rx
        rad = 1.35 if c == 105 else 1.5
        tube(-3.2, 4.45, rad, GUNMETAL, ry, x)
        tube(4.45, 5.03, rad+.15, STEEL, ry, x)
        tube(5.03, 5.32, rad-.13, SEAM, ry, x)
        tube(5.32, end-.8, rad*.71, CHROME, ry, x)
        bevel(x-sign*1.28, ry-1.06, end-.84, end-.03, 1.59, 1.08, .43, GUNMETAL)
        tube(end-.8, end+.05, rad*.87, GUNMETAL, ry, x)
        tube(end+.05, end+.41, rad*.3, CHROME, ry, x)
        if c == 125:
            box(-4.3, sign*3-.48, end, 4.3, sign*3+.48, end+.94, STEEL)
        else:
            x = sign*(w*.53-.36)
            box(x-.48, -3, end, x+.48, 3, end+.94, STEEL)
    if c == 120:
        box(-4, -7.4, 7.8, 4, -6.5, 19.5, GUNMETAL)
        for x in (-3.76, 3.76):
            box(x-.24, -4.65, 7.9, x+.24, -4.2, 19.45, STEEL)
            for z in (8, 11, 14, 16.74, 19):
                box(x-.21, -6.5, z, x+.21, -2.6, z+.43, GUNMETAL)
        box(-4, -2.6, 19, 4, -2.1, 19.5, STEEL)
    if c == 125:
        box(-4.22, -4.08, 5.5, 4.22, -3.34, 15.15, GUNMETAL)
        box(-4.17, 3.34, 13.84, 4.17, 4.08, 15.15, GUNMETAL)
        for sign in (-1, 1):
            x = sign*3.17
            box(x-.44, 3.1, 6.35, x+.44, 3.86, 13.84, GUNMETAL)
            x = sign*3.68
            box(x-.4, -3.36, 13.58, x+.4, 3.36, 15.15, STEEL)
        bevel(0, 0, 15.15, 15.98, 3.35, 2, .48, GUNMETAL)
        box(-1.6, -.72, 15.98, 1.6, -.26, 16.15, SEAM)

    transforms = dict(gui=display(.33, [25, 120, 0]), fixed=display(.34, [0, 90, 0]),
                      ground=display(.2, [0, 90, 0], [0, 2, 0]))
    for hand in ('lefthand', 'righthand'):
        transforms['thirdperson_'+hand] = display(.245, [15, 0, 0], [0, 3, -2])
        transforms['firstperson_'+hand] = display(.33, [0, -20, 0], [1, 3, -2])
    model = dict(parent='minecraft:block/block', textures=dict(particle='#plate', plate='radaraddon:block/tank_gun_finish'),
                 display=transforms)
    data = json.dumps(model, separators=(',', ':'))[:-1] + ',\n"elements":[\n'
    data += ',\n'.join(json.dumps(e, separators=(',', ':')) for e in elements) + '\n]}\n'
    for e in elements:
        w,h,d = [b-a for a,b in zip(e['from'],e['to'])]
        for side, face in e['faces'].items():
            spans = (w,h) if side in ('north','south') else (d,h) if side in ('east','west') else (w,d)
            u,v,a,b = face['uv']
            for pixels, size in zip(((a-u)*4, (b-v)*4), spans):
                assert abs(pixels*16/size-16) < .01
    print(f'tank_cannon_{c}mm inventory {len(elements)*6} faces 16 texels/block')
    (OUT / f'tank_cannon_{c}mm.json').write_text(data, encoding='utf-8', newline='\n')


if __name__ == '__main__':
    gun(105, 5.2*16, 1.44, 2.4, 11.78)
    gun(120, 6.0*16, 1.71, 2.9, 19.5)
    gun(125, 6.4*16, 1.8, 3.1, 16.15)
