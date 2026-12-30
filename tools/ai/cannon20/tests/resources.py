"""Offline, standard-library checks scoped to the aircraft cannon resources only."""
import json
import math
from pathlib import Path
import re
import struct
import unicodedata
import zlib

MAIN = Path(__file__).resolve().parents[4] / 'src/main'
JAVA = MAIN / 'java/com/yourname/radaraddon/cannon'
ASSETS = MAIN / 'resources/assets/radaraddon'
DATA = MAIN / 'resources/data/radaraddon'
NS = 'radaraddon:'
# Extents relative to the centre of the mounting block in authored model pixels.
GUNS = {'belly_turret_cannon_30mm': (-33.8, 8.69611), 'aircraft_hmg_127mm': (-12.5, 27.5), 'aircraft_cannon_20mm': (-18, 36), 'aircraft_cannon_30mm': (-20, 42),
        'aircraft_cannon_rotary_20mm': (-18, 36), 'heavy_rotary_cannon_30mm': (-22, 74),
        'twin_autocannon_30mm': (-20, 54), 'aircraft_cannon_40mm': (-23, 55),
        'aircraft_cannon_57mm': (-40, 62), 'aircraft_cannon_75mm': (-37, 65)}
MOVING = {'aircraft_cannon_rotary_20mm': '_drum', 'heavy_rotary_cannon_30mm': '_drum',
          'aircraft_cannon_40mm': '_barrel', 'aircraft_cannon_57mm': '_barrel', 'aircraft_cannon_75mm': '_barrel'}
# The two long sleeves partially overlap their fixed shrouds at rest.
JOINTS = {'aircraft_cannon_57mm': (22.88, 30), 'aircraft_cannon_75mm': (5.69, 37.4)}
# Outside Y of exposed magazine (if any), cartridge count, length and base radius.
INLETS = {'aircraft_hmg_127mm': (5.24443, 11, 3.54, .29183),
          'aircraft_cannon_20mm': (None, 9, 4.94, .33809),
          'aircraft_cannon_30mm': (None, 9, 9.81, .52890),
          'twin_autocannon_30mm': (None, 10, 7.05, .35846),
          'aircraft_cannon_rotary_20mm': (5.55109, 14, 6.20, .35134),
          'heavy_rotary_cannon_30mm': (12.22322, 16, 11.95, .66780),
          'aircraft_cannon_40mm': (11.28601, 13, 9.40, .57158),
          'aircraft_cannon_57mm': (11.61097, 10, 12.15, .71673),
          'aircraft_cannon_75mm': (-12.55850, 9, 9.01, .88280)}
AMMO = ('ammo_hei', 'ammo_api', 'ammo_apds', 'ammo_aphe', 'ammo_vt')
CALIBRES = (20, 30, 40, 57, 75)
SHELLS = ()  # All installed guns use the same in-memory manager.
EVENTS = {f'aircraft_cannon_{mm}mm_{kind}': count for mm in CALIBRES
          for kind, count in [('fire', 3), ('bolt', 2)]}
EVENTS.update(aircraft_cannon_rotary_20mm_fire_loop=1, heavy_rotary_cannon_30mm_fire_loop=1, twin_autocannon_30mm_fire_loop=1)
FACING = dict(north=(0, 0), east=(0, 90), south=(0, 180), west=(0, 270), up=(270, 0), down=(90, 0))
# Terminology regression list. These tokens are confined to this developer-side test.
EXCLUDED = re.compile(
    r't72|т72|gau(?:4|8|12|13|19|22|25)|gsh(?:6|2|3)|гш(?:6|2|3)|m(?:39|61|197|230|242|811)'
    r'|2a(?:42|72)|bk27|mk(?:44|103|108)|mg151|hs404|hispano|vulcan|avenger|gatling|bushmaster'
    r'|generalelectric|generaldynamics|northrop|grumman|lockheed|boeing|mauser|oerlikon|bofors'
    r'|rheinmetall|nexter|browning|tulakbp|伍尔康|火神炮|复仇者|加特林|通用电气|通用动力'
    r'|格鲁曼|波音|洛克希德|毛瑟|厄利孔|博福斯|莱茵金属|勃朗宁|希斯帕诺')


def require(ok, message):
    if not ok:
        raise AssertionError(message)


def read(path):
    return path.read_text(encoding='utf-8-sig')


def load(path, selected=None):
    def unique(pairs):
        result = {}
        for key, value in pairs:
            if selected is None or key in selected:
                require(key not in result, f'{path}: duplicate {key}')
            result[key] = value
        return result
    return json.loads(read(path), object_pairs_hook=unique)


def fictional(value, location):
    key = unicodedata.normalize('NFKC', value).casefold()
    require(not EXCLUDED.search(re.sub(r'[\W_]', '', key)), f'unexpected real or retired name in {location}')


def registry():
    src = read(JAVA / 'AircraftCannonRegistry.java')
    profiles = dict(re.findall(r'^\s+(\w+)\("([^"]+)",', read(JAVA / 'AircraftCannonProfile.java'), re.M))
    guns = [profiles[n] for n in re.findall(r'= gun\(AircraftCannonProfile\.(\w+)\)', src)]
    items = re.findall(r'ITEMS\.register\("([^"]+)"', src)
    shells = re.findall(r'(?:ROUND_ID = | = shell\()"([^"]+)"', src)
    sounds = [tail if not prefix else 'aircraft_cannon_20mm' + tail
              for prefix, tail in re.findall(r'= sound\((GUN_ID\s*\+\s*)?"([^"]+)"', src)]
    for found, expected in [(guns, GUNS), (items, AMMO), (shells, SHELLS), (sounds, EVENTS)]:
        for key in found:
            fictional(key, 'registry')
        require(sorted(found) == sorted(expected), f'wrong registry group {found}')


def language():
    keys = {f'{kind}.radaraddon.{name}' for kind, ids in (
        ('block', GUNS), ('item', AMMO), ('entity', SHELLS), ('subtitles', EVENTS)) for name in ids}
    keys.add("subtitles.radaraddon.aircraft_hmg_127_fire_loop")
    keys.update(['hud.radaraddon.mount_shift', 'hud.radaraddon.mount_edit', 'block.radaraddon.rack_visual_shift.wrench'])
    keys.update('tooltip.radaraddon.cannon_' + k for k in 'full heat cooling ammo supply fire belt vt_unsupported vt_supply'.split())
    keys.update('ui.radaraddon.cannon.' + k for k in
                'title distance ammo next empty heat cooling left right above below center static angle save cancel saved denied'.split())
    args = {'mount_shift': 3, 'cannon_ammo': 3, 'cannon_supply': 2, 'cannon_heat': 2,
            'cannon_cooling': 1, 'cannon_fire': 1, 'cooling': 1, 'saved': 1, 'cannon_vt_supply': 2}
    for locale in ('zh_cn', 'en_us'):
        lang = load(ASSETS / f'lang/{locale}.json', keys)
        for k in sorted(keys):
            text = lang.get(k)
            require(isinstance(text, str) and text.strip() and text != k, f'{locale}: missing {k}')
            fictional(k, k)
            fictional(text, f'{locale}: {k}')
            refs = [int(n or i) for i, n in enumerate(re.findall(r'%(?:(\d+)\$)?s', text), 1)]
            n = args.get(k.split('.')[-1], 0)
            require(sorted(refs) == list(range(1, n+1)), f'{locale}: bad placeholders {k}')
    return len(keys)


def crafting():
    shapes = {}
    for item in (*GUNS, *AMMO):
        data = load(DATA / f'recipes/{item}.json')
        result, pattern, key = data['result'], data['pattern'], data['key']
        require(data['type'] == 'minecraft:crafting_shaped' and result['item'] == NS+item
                and result.get('count', 1) == 1, f'{item}: recipe result')
        require(1 <= len(pattern) <= 3 and 1 <= len(pattern[0]) <= 3
                and all(len(row) == len(pattern[0]) for row in pattern)
                and set(''.join(pattern)) - {' '} == set(key), f'{item}: recipe symbols')
        grid = tuple(tuple(key[c]['item'] if c != ' ' else '' for c in row) for row in pattern)
        require(all(re.fullmatch(r'minecraft:[a-z0-9_]+', x) for row in grid for x in row if x),
                f'{item}: ingredient id')
        signature = min(grid, tuple(row[::-1] for row in grid))
        require(signature not in shapes, f'{item}: overlaps {shapes.get(signature)}')
        shapes[signature] = item
    for gun in GUNS:
        data = load(DATA / f'loot_tables/blocks/{gun}.json')
        pool, = data['pools']
        drop, = pool['entries']
        require(data['type'] == 'minecraft:block' and pool['rolls'] == 1 and drop['type'] == 'minecraft:item'
                and drop['name'] == NS + gun, f'{gun}: drop')
        copied = {(op['source'], op['target']) for fn in drop['functions']
                  if fn['function'] == 'minecraft:copy_nbt' and fn['source'] == 'block_entity'
                  for op in fn['ops'] if op['op'] == 'replace'}
        for key in ('ammo', 'belt', 'convergenceMeters', 'cannonHeat', 'cannonCooling'):
            require((key, 'BlockEntityTag.' + key) in copied, f'{gun}: missing loot field {key}')


def png(name, folder='block'):
    data = (ASSETS / f'textures/{folder}/{name}.png').read_bytes()
    require(data.startswith(b'\x89PNG\r\n\x1a\n') and data.endswith(b'IEND\xaeB\x60\x82'), f'{name}: PNG')
    w, h, bits, color = struct.unpack_from('>IIBB', data, 16)
    require(w == h and w > 0 and bits == 8 and color in (2, 6), f'{name}: texture header')
    chunks = []
    offset = 8
    while offset < len(data):
        size, kind = struct.unpack_from('>I4s', data, offset)
        end = offset + 8 + size
        require(zlib.crc32(data[offset+4:end]) == struct.unpack_from('>I', data, end)[0], f'{name}: CRC')
        if kind == b'IDAT':
            chunks.append(data[offset+8:end])
        offset = end + 4
    pixels = zlib.decompress(b''.join(chunks))
    require(len(pixels) == h * (1 + w * (3 if color == 2 else 4)), f'{name}: incomplete texture')
    return pixels


def mesh(model, name, skin, span):
    base = ASSETS / 'models/block'
    require(model['loader'] == 'forge:obj' and model['model'] == f'{NS}models/block/{name}.obj'
            and model['textures']['particle'] == skin, f'{name}: object reference')
    obj, mtl = read(base / (name + '.obj')), read(base / (name + '.mtl'))
    require(f'mtllib {NS}models/block/{name}.mtl' in obj and 'map_Kd ' + skin in mtl, f'{name}: material')
    mats = set(re.findall(r'^newmtl (\S+)', mtl, re.M))
    used = set(re.findall(r'^usemtl (\S+)', obj, re.M))
    require(used and used <= mats, f'{name}: unresolved materials')
    points = [tuple((float(v) - .5) * 16 for v in line.split()[1:4])
              for line in obj.splitlines() if line.startswith('v ')]
    require(points and all(len(p)==3 and all(map(math.isfinite, p)) for p in points), f'{name}: vertices')
    z = [p[2] for p in points]
    require(math.isclose(min(z), span[0], abs_tol=.0001) and math.isclose(max(z), span[1], abs_tol=.0001),
            f'{name}: muzzle or rear extent')
    key = name.removesuffix('_whole')
    if key in INLETS:
        height, count, length, radius = INLETS[key]
        if height is not None:
            outside = min if height < 0 else max
            require(math.isclose(outside(p[1] for p in points), height, abs_tol=.001),
                    f'{name}: drum socket missing or moved')
        # Front and back cap centres must be coaxial, with the narrow cap facing -Z.
        verts = {tuple(round(v * 10000) for v in point) for point in points}
        dz = round(length * 10000)
        def rim(x, y, z, r):
            return any((x + round(r * 10000) + dx, y, z) in verts for dx in (-1, 0, 1))
        aligned = sum((x, y, z + dz) in verts and rim(x, y, z, radius * .055)
                      and rim(x, y, z + dz, radius) for x, y, z in verts)
        require(aligned == count, f'{name}: {aligned}/{count} cartridges face the muzzle')
    uv = len(re.findall('^vt ', obj, re.M))
    faces = re.findall(r'^f (.+)', obj, re.M)
    require(faces and all(3 <= len(face.split()) <= 4 for face in faces), f'{name}: faces')
    for face in faces:
        for ref in face.split():
            v, t, *_ = ref.split('/')
            if not (1 <= int(v) <= len(z) and 1 <= int(t) <= uv):
                raise AssertionError(f'{name}: invalid OBJ reference {ref}')
    return len(faces)


def models():
    for gun, (front, rear) in GUNS.items():
        if gun == 'belly_turret_cannon_30mm':
            import turret_assets, sys
            turret_assets.check(sys.modules[__name__])
            continue
        v = load(ASSETS / f'blockstates/{gun}.json')['variants']
        require(len(v) == 6, f'{gun}: missing orientations')
        for direction, xy in FACING.items():
            state = v['facing=' + direction]
            require(state['model'] == NS+'block/'+gun and (state.get('x', 0), state.get('y', 0)) == xy,
                    f'{gun}: orientation {direction}')
        # All three heavy single barrels share the 30 mm atlas.
        skin = NS + 'block/aircraft_cannon_' + ('20mm' if gun.endswith(('20mm','127mm')) else '30mm')
        fixed, moving = JOINTS.get(gun, (-front, -front))
        faces = mesh(load(ASSETS / f'models/block/{gun}.json'), gun, skin, (fixed if gun in MOVING else front, rear))
        if gun in MOVING:
            part = gun + MOVING[gun]
            faces += mesh(load(ASSETS / f'models/block/{part}.json'), part, skin, (front, moving))
        item = load(ASSETS / f'models/item/{gun}.json')
        require(item['loader']=='forge:separate_transforms' and set(item['perspectives'])=={'gui'}, gun+' GUI')
        gui=item['perspectives']['gui']
        require(len(gui['elements'])==1 and len(gui['elements'][0]['faces'])==1,gun+' GUI face count')
        require((ASSETS / ('textures/'+gui['textures']['icon'].split(':')[1]+'.png')).is_file(),gun+' GUI texture')
        item_faces = mesh(item['base'], gun + ('_whole' if gun in MOVING else ''), skin, (front, rear))
        require(item_faces == faces, f'{gun}: mounted and held assemblies have different face counts')
    for item in (*GUNS, *AMMO):
        data = load(ASSETS / f'models/item/{item}.json')
        if item in GUNS: data=data['base']
        for view in ('gui', 'firstperson_righthand', 'firstperson_lefthand'):
            require(all(n > 0 for n in data['display'][view]['scale']), f'{item}: display {view}')
        if item in AMMO:
            require(data['textures']['skin'] == NS+'block/'+item and data['textures']['particle'] == '#skin'
                    and data['elements'] and all(e['faces'] and all(f['texture'] == '#skin' for f in e['faces'].values())
                                                for e in data['elements']), f'{item}: box textures')
    require(len({png(name) for name in (*AMMO, 'aircraft_cannon_20mm', 'aircraft_cannon_30mm')}) == len(AMMO)+2,
            'duplicate skin')


def audio():
    sounds = load(ASSETS / 'sounds.json', EVENTS)
    resources = set()
    for key, count in EVENTS.items():
        event = sounds[key]
        require(event['subtitle'] == 'subtitles.radaraddon.' + key and len(event['sounds']) == count,
                f'{key}: subtitle or variants')
        for variant in event['sounds']:
            name = variant['name']
            fictional(name, key)
            require(re.fullmatch(r'radaraddon:aircraft_cannon_(?:(?:20|30|40|57|75)mm/[a-z0-9_]+|rotary_20mm/fire_loop)', name)
                    and name not in resources and not variant.get('stream'), f'{key}: {name}')
            resources.add(name)
            buf = (ASSETS / ('sounds/' + name.split(':')[1] + '.ogg')).read_bytes()
            last = buf.rfind(b'OggS')
            require(buf.startswith(b'OggS\x00\x02') and buf[28:35] == b'\x01vorbis'
                    and struct.unpack_from('<BI', buf, 39) == (1, 44100)
                    and last > 0 and buf[last+5] & 4, f'{name}: expected complete mono Vorbis')
    return len(resources)


def main():
    registry()
    emitter = read(JAVA / 'AircraftCannonBlockEntity.java')
    assert 'new CannonFxPacket(' in emitter and '.sendParticles(' not in emitter, 'duplicate muzzle particles'
    crafting()
    models()
    keys, clips = language(), audio()
    print(f'CANNON_RESOURCES PASS guns={len(GUNS)} supplies={len(AMMO)} recipes={len(GUNS)+len(AMMO)} '
          f'loot={len(GUNS)} orientations={len(GUNS)*6} obj={len(GUNS)+2*len(MOVING)+4} '
          f'inlets={len(INLETS)+1} skins={len(AMMO)+3} locales=2 keys={keys} events={len(EVENTS)} clips={clips}')


if __name__ == '__main__':
    main()
