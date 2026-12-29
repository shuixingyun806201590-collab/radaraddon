"""Build the two rail rounds in blocks. The shared item origin stays at (.5,.5,.5).
Run with Python 3 and Pillow. No artwork, fonts or external textures are imported.
"""
import json
from math import cos, sin, pi
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/radaraddon'
MODEL = ROOT / 'models'
MESH = MODEL / 'custom/air_rounds'
A, D = 'medium_radar_a', 'medium_radar_d'
SIZE = 128


def skin(advanced):
    # One continuous axial UV strip for the shell. Black is confined to the recess.
    main = '#88969e' if advanced else '#cbd2d2'
    light = '#a4b1b6' if advanced else '#e1e6e5'
    shadow = '#697880' if advanced else '#9ba9ac'
    steel, edge = '#596771', '#bbc7cb'
    image = Image.new('RGB', (SIZE, SIZE), main)
    draw = ImageDraw.Draw(image)
    def band(x, w, color):
        draw.rectangle((x, 0, x+w-1, 42), fill=color)
    band(0, 17, '#d9e0de' if advanced else '#eef1ec')
    band(17, 1, steel)
    band(18, 1, light)
    band(30, 1, shadow)
    band(31, 14, '#79868c' if advanced else '#9eabae')
    for y in (7, 15, 23, 31):
        draw.line((31, y, 44, y), fill=steel)
        draw.line((31, y+1, 44, y+1), fill=edge)
        draw.rectangle((47, y, 49, y+1), fill=shadow)
        draw.point((49, y), fill=light)
    for x in (45, 53, 101, 118):
        band(x, 1, shadow)
        band(x+1, 1, light)
    if advanced:
        for x in (66, 72):
            band(x, 3, '#dce4e2')
            band(x+3, 1, '#76868e')
    else:
        band(64, 2, '#bd903d')
        band(69, 2, '#3b4e5b')
        band(94, 2, '#708b9a')
    band(120, 8, steel)
    for y in (10, 26):
        draw.rectangle((76, y, 95, y+1), fill=shadow)
        draw.line((76, y, 95, y), fill=light)
        draw.line((105, y, 110, y), fill=shadow)
        draw.point((111, y), fill=light)
    # Fin face and mounting foot. Insets isolate the adjacent UV islands at mip levels.
    draw.rectangle((0, 46, 48, 82), fill='#6d7d87' if advanced else '#a2aeb2')
    draw.rectangle((0, 52, 48, 54), fill=light)
    draw.line((0, 70, 48, 70), fill=shadow)
    draw.rectangle((0, 71, 48, 82), fill=steel)
    for x in (14, 24, 34):
        draw.point((x, 69), fill=edge)
    for i, color in enumerate((steel, edge, '#34414a', '#192129', '#0e151c', light)):
        draw.rectangle((i*20, 88, i*20+19, 127), fill=color)
    return image


class Mesh:
    def __init__(self, name):
        self.name = name
        self.vertices, self.coords, self.faces = {}, {}, []

    def face(self, points, uv):
        if isinstance(uv, int):
            uv = [(uv*20+x, y) for x,y in ((6,98),(14,98),(14,112),(6,112))][:len(points)]
        assert len(points) == len(uv) and 3 <= len(points) <= 4
        corners = []
        for pos, st in zip(points, uv):
            xyz = tuple(round(c+.5, 6) for c in pos)
            tex = tuple(round(t/SIZE, 7) for t in st)
            assert all(0 < t < 1 for t in tex)
            i = self.vertices.setdefault(xyz, len(self.vertices)+1)
            j = self.coords.setdefault(tex, len(self.coords)+1)
            corners.append(f'{i}/{j}')
        self.faces.append('f '+' '.join(corners))

    def shell(self):
        # Nose, painted casing, lip, return wall and recessed nozzle. +Z points aft.
        def ring(z, r):
            return [(r*cos((i+.5)*pi/6), r*sin((i+.5)*pi/6), z) for i in range(12)]
        last = None
        for z, radius, material in [(-1.83,.009,None),(-1.74,.043,None),(-1.61,.076,None),
                (-1.45,.094,None),(-1.38,.096,None),(1.69,.096,None),(1.79,.095,None),
                (1.83,.088,0),(1.83,.071,1),(1.795,.065,2),(1.73,.059,3)]:
            cur = ring(z, radius)
            u = 5 + (z+1.83)*32
            for i in range(12):
                j = (i+1)%12
                if last is None:
                    self.face([(0,0,z),cur[j],cur[i]],5)
                else:
                    v = 5+i*2.5
                    uv = [(prev,v),(prev,v+2.5),(u,v+2.5),(u,v)]
                    self.face([last[i],last[j],cur[j],cur[i]], uv if material is None else material)
            last, prev = cur, u
        for i in range(12):
            self.face([(0,0,z),cur[i],cur[(i+1)%12]],4)

    def plate(self, angle, outline, thickness, fin=True):
        # (axial z, radial r) is a right-handed plane, with the tangent as normal.
        c, s = cos(angle), sin(angle)
        def side(t):
            return [(c*r-s*t, s*r+c*t, z) for z,r in outline]
        left, right = side(-thickness/2), side(thickness/2)
        start = min(z for z,r in outline)
        uv = [(7+(z-start)*46, 73-(r-.087)*116) for z,r in outline]
        self.face(right, uv if fin else 0)
        self.face(left[::-1], uv[::-1] if fin else 0)
        for i in range(len(left)):
            j = (i+1)%len(left)
            self.face([left[i], left[j], right[j], right[i]], 1 if i in (1,2) else 0)

    def write(self):
        lines = [f'mtllib radaraddon:models/custom/air_rounds/{self.name}.mtl','usemtl exterior']
        lines.extend('v %.6f %.6f %.6f'%p for p in self.vertices)
        lines.extend('vt %.7f %.7f'%p for p in self.coords)
        lines.append('g body')
        (MESH/f'{self.name}.obj').write_text('\n'.join(lines+self.faces)+'\n',encoding='ascii')


def save(path, obj):
    path.write_text(json.dumps(obj, indent=2)+'\n', encoding='utf8')


def main():
    for name in (A,D):
        advanced = name == D
        mesh = Mesh(name)
        mesh.shell()
        for i in range(4):
            a = (i+.5)*pi/2
            wing = [(-.59,.087),(-.07,.087)]
            tail = [(1.26,.087),(1.74,.087)]
            mesh.plate(a, wing+([(-.18,.225),(-.39,.225)] if advanced else [(-.255,.265)]), .014)
            mesh.plate(a, tail+([(1.71,.228),(1.49,.228)] if advanced else [(1.75,.265),(1.63,.265)]), .016)
        for z in (-.27,.25):
            mesh.plate(pi/2, [(z-.07,.087),(z+.07,.087),(z+.055,.134),(z-.055,.134)], .057, False)
        mesh.write()
        skin(advanced).save(ROOT/f'textures/block/air_rounds/{name}.png')
        # Bottom of the existing rail is 9/16. Lugs seat there, leaving the X fins clear.
        rack = json.loads((MODEL/f'block/{A}_rack.json').read_text())
        payload = rack['children']['round']
        payload['parent'] = f'radaraddon:custom/air_rounds/{name}'
        payload['transform'] = {'translation':[0,-.071,0]}
        save(MODEL/f'block/{name}_rack.json', rack)
    for path in [MESH/f'{A}.mtl',MESH/f'{A}.json',MODEL/f'item/{A}.json',
                 *sorted((MODEL/'block/combined_payload').glob(f'*_{A}.json'))]:
        path.with_name(path.name.replace(A,D)).write_text(path.read_text().replace(A,D), encoding='ascii')
    save(MODEL/f'item/{D}_rack.json', {'parent':f'radaraddon:block/{D}_rack',
        'display':json.loads((MODEL/f'item/{D}.json').read_text())['display']})
    save(ROOT/f'blockstates/{D}_rack.json', {'variants':{
        'facing='+f:{'model':f'radaraddon:block/{D}_rack','y':i*90}
        for i,f in enumerate(('north','east','south','west'))}})


if __name__ == '__main__':
    main()
