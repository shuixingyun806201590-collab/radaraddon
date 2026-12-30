"""Check every physical edge and diagonal, including moving parts and held meshes."""
from itertools import combinations
import json
import math
import re
import struct

from resources import AMMO, ASSETS, GUNS, JAVA


def texture(key):
    path = ASSETS / 'textures/block' / (key+'.png')
    assert json.loads(path.with_suffix('.png.mcmeta').read_text())['texture']['blur'] is False, key
    return struct.unpack('>II', path.read_bytes()[16:24])


def audit(name, spans):
    count, low, high = 0, math.inf, 0
    for count, face in enumerate(spans, 1):
        for world, pixels in face:
            ratio = pixels/world
            assert 13.5 <= ratio <= 18.5, (name, count, world, pixels, ratio)
            low, high = min(low,ratio), max(high,ratio)
    assert count
    print(f'{name:40} faces={count:6} min={low:.4f} max={high:.4f}')
    return count, low, high


def obj(path):
    mtl = path.with_suffix('.mtl').read_text()
    w,h = texture(mtl.split('map_Kd radaraddon:block/')[1].strip())
    vertices, uv = [None], [None]
    for line in path.read_text().splitlines():
        fields = line.split()
        if line.startswith('v '):
            vertices.append(tuple(map(float,fields[1:])))
        elif line.startswith('vt '):
            u,v = map(float,fields[1:])
            assert 0<=u<=1 and 0<=v<=1, (path,line)
            uv.append((u*w,v*h))
        elif line.startswith('f '):
            refs = [tuple(map(int,x.split('/'))) for x in fields[1:]]
            assert 3<=len(refs)<=4
            yield [(math.dist(vertices[a],vertices[b]), math.dist(uv[i],uv[j]))
                   for (a,i),(b,j) in combinations(refs,2)]


def supply(key):
    w,h = texture(key)
    model = json.loads((ASSETS/'models/item'/(key+'.json')).read_text())
    for part in model['elements']:
        dx,dy,dz = [(b-a)/16 for a,b in zip(part['from'],part['to'])]
        assert len(part['faces'])==6
        for side,face in part['faces'].items():
            u,v,x,y = face['uv']
            assert all(0<=p<=16 for p in face['uv'])
            a,b = (dx,dz) if side in ('up','down') else (dz,dy) if side in ('west','east') else (dx,dy)
            yield ((a,abs(x-u)*w/16),(b,abs(y-v)*h/16))


if __name__ == '__main__':
    registered = re.findall(r'^    [A-Z0-9_]+\("([^"]+)",', (JAVA/'AircraftCannonProfile.java').read_text(), re.M)
    assert set(registered)==set(GUNS)
    meshes = sorted({p for name in registered for p in (ASSETS/'models/block').glob(name+'*.obj')})
    assert len(meshes)==24
    rows = [audit(p.stem, obj(p)) for p in meshes]
    rows += [audit(name, supply(name)) for name in AMMO]
    sizes, lows, highs = zip(*rows)
    print(f'CANNON_UV PASS guns={len(registered)} OBJ={len(meshes)} supplies={len(AMMO)} '
          f'faces={sum(sizes)} texels/block={min(lows):.4f}..{max(highs):.4f} nearest=true')
