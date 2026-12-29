"""Bake compact inventory versions of the three moving TankModels.Tube assemblies."""
from pathlib import Path
import json

OUT = Path(__file__).resolve().parents[3] / 'src/main/resources/assets/radaraddon/models/block'
OLIVE, DARK, EDGE, SEAM, STEEL, GUNMETAL, CHROME, BORE, GLASS = range(9)
FIELD = 13


def display(scale, rotation, shift=(0, 0, 0)):
    return dict(scale=[scale]*3, rotation=rotation, translation=shift)


def gun(c, length, r, can, tail):
    tip = -8 - length
    # Preserve relative lengths in the inventory while fitting the vanilla [-16,32] element limits.
    origin = 8 - (tip + tail)*.2
    elements = []

    def box(x, y, z, a, b, end, mat):
        def point(i, j, k):
            coords = [round(8+i*.4, 3), round(8+j*.4, 3), round(origin+k*.4, 3)]
            assert min(coords) >= -16 and max(coords) <= 32
            return coords
        assert a > x and b > y and end > z
        u, v = mat%4*4+.02, mat//4*4+.02
        w, h, d = (round(min(3.96, side/4), 3) for side in (a-x, b-y, end-z))
        faces = {}
        for pair, du, dv in [('north south', w, h), ('east west', d, h), ('up down', w, d)]:
            for name in pair.split():
                faces[name] = dict(uv=[u, v, round(u+du, 3), round(v+dv, 3)], texture='#plate')
        elements.append({'from':point(x, y, z), 'to':point(a, b, end), 'faces':faces})

    def bevel(x, y, z, end, w, h, cut, mat):
        box(x-w+cut, y-h, z, x+w-cut, y+h, end, mat)
        for sign in (-1, 1):
            near, far = sorted([x+sign*(w-cut), x+sign*w])
            box(near, y-h+cut, z, far, y+h-cut, end, mat)

    def tube(z, end, radius, mat, y=0, x=0):
        bevel(x, y, z, end, radius, radius, radius*.36, mat)

    # The tube is segmented so the front lip, reinforcement and opening are visible in the hand too.
    tube(tip, tip+2.3, r+.1, GUNMETAL)
    tube(tip-.04, tip, .65*r, BORE)
    tube(tip+2.3, -20.22, r, OLIVE)
    if c == 105:
        tube(-44, -31, can, FIELD, .52)
        tube(-43.62, -42.32, can+.22, GUNMETAL, .52)
        for sign in (-1, 1):
            x = sign*can
            box(x-.31, .31, -44.27, x+.31, .73, -41.86, STEEL)
        for z in (-56.3, -25.2):
            tube(z-.42, z+.42, r+.16, SEAM)
    if c == 120:
        tube(-56.05, -44.95, can, FIELD, .84)
        for start, direction in ((-56.05, -1), (-44.95, 1)):
            tube(*sorted([start, start+1.25*direction]), can-.28, FIELD, .62)
            tube(*sorted([start+1.25*direction, start+2.45*direction]), can-.72, EDGE, .28)
            tube(*sorted([start, start-.96*direction]), can+.15, STEEL, .84)
        tube(tip+2.84, tip+3.82, r+.14, STEEL)
        box(-.75, r-.1, tip+2.71, .75, r+.21, tip+4, STEEL)
        box(-.65, r+.21, tip+2.94, .65, r+.65, tip+4.06, GLASS)
        box(-.72, r+.65, tip+2.81, .72, r+.8, tip+4.06, CHROME)
    if c == 125:
        tube(-52.2, -39.6, can, FIELD)
        for z in (-74, -61, -34, -24):
            tube(z-.68, z+.68, r+.34, SEAM)
            box(-.48, r+.19, z-.5, .48, r+.59, z+.5, GUNMETAL)

    # Guard sleeve, mantlet, trunnion saddle, receiver, exposed piston pair and slide lock.
    w, h, end, rx, ry, root = {
        105:(6.25, 5.25, 10.75, 4.28, 3.24, 3.63),
        120:(7.65, 6.4, 13.6, 5.25, 3.88, 4.42),
        125:(7.25, 6, 12.65, 5.06, 4.06, 4.21),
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
    bevel(0, 0, end, end+1.03, w*.4, h*.38, .53, SEAM)
    for sign in (-1, 1):
        x = sign*(w-1.18)
        bevel(x, -1.35, -3.35, 3.65, 1.25, 4.46, .72, OLIVE)
        box(x-1.95, -1.65, -1.65, x+1.95, 1.65, 1.65, STEEL)
        x = sign*rx
        tube(-3.2, 5.78, 1.2 if c == 105 else 1.43, GUNMETAL, ry, x)
        tube(5.78, end-.6, .86, CHROME, ry, x)
        bevel(x-sign*.96, ry-.77, end-1.3, end-.1, 1.86, 1.64, .7, FIELD)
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
        for sign in (-1, 1):
            y = sign*3.78
            box(-4.45, y-.44, 6.35, 4.45, y+.44, 15.15, OLIVE)
        bevel(0, 0, 15.15, 15.98, 3.35, 2, .48, FIELD)
        box(-1.6, -.72, 15.98, 1.6, -.26, 16.15, SEAM)

    transforms = dict(gui=display(.37, [25, 120, 0]), fixed=display(.34, [0, 90, 0]),
                      ground=display(.2, [0, 90, 0], [0, 2, 0]))
    for hand in ('lefthand', 'righthand'):
        transforms['thirdperson_'+hand] = display(.245, [15, 0, 0], [0, 3, -2])
        transforms['firstperson_'+hand] = display(.33, [0, -20, 0], [1, 3, -2])
    model = dict(parent='minecraft:block/block', textures=dict(particle='#plate', plate='radaraddon:block/tank_plate'),
                 display=transforms)
    data = json.dumps(model, separators=(',', ':'))[:-1] + ',\n"elements":[\n'
    data += ',\n'.join(json.dumps(e, separators=(',', ':')) for e in elements) + '\n]}\n'
    (OUT / f'tank_cannon_{c}mm.json').write_text(data, encoding='utf-8', newline='\n')


if __name__ == '__main__':
    gun(105, 60, 1.6, 2.4, 11.78)
    gun(120, 84, 1.9, 2.9, 19.5)
    gun(125, 76, 2, 3.1, 16.15)
