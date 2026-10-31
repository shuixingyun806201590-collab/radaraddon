#!/usr/bin/env python3
"""Build original vanilla-block military modules and compact fenced compounds.
The game and the WebGL preview consume the same JSON geometry. Legacy resources
are intentionally not regenerated: they remain the exact historical snapshots.
"""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'src/main/resources/data/radaraddon/campaign_structures'
ART = ROOT / 'art/campaign_nodes'
DIRECTIONS = ['north', 'east', 'south', 'west']


class House:
    def __init__(self, name, width, depth, title, height=None):
        self.name, self.w, self.d, self.title = name, width, depth, title
        self.b, self.entrance, self.height = {}, [width // 2, 0, 0], height
        self.metadata = {}

    def put(self, x, y, z, state):
        self.b[x, y, z] = state if ':' in state else 'minecraft:' + state

    def box(self, start, end, state):
        for x in range(start[0], end[0] + 1):
            for y in range(start[1], end[1] + 1):
                for z in range(start[2], end[2] + 1):
                    self.put(x, y, z, state)

    def shell(self, wall='light_gray_concrete', height=4, garage=False):
        self.wall_height = height
        self.box((0, 0, 0), (self.w - 1, 0, self.d - 1), 'smooth_stone')
        self.box((1, 1, 2), (self.w - 2, height, self.d - 2), 'air')
        for z in (1, self.d - 1):
            self.box((0, 1, z), (self.w - 1, height, z), wall)
        for x in (0, self.w - 1):
            self.box((x, 1, 1), (x, height, self.d - 1), wall)
        # Dark plinth, narrow horizontal glazing and a flat capped roof.
        for x in range(self.w):
            for z in (1, self.d - 1):
                self.put(x, 1, z, 'gray_concrete')
        for z in range(2, self.d - 1):
            for x in (0, self.w - 1):
                self.put(x, 1, z, 'gray_concrete')
        for x in range(2, self.w - 2):
            if abs(x - self.w // 2) > 1:
                self.put(x, 3, 1, 'gray_stained_glass')
            self.put(x, 3, self.d - 1, 'gray_stained_glass')
        for z in range(3, self.d - 2):
            for x in (0, self.w - 1):
                self.put(x, 3, z, 'gray_stained_glass')
        self.box((0, height + 1, 1), (self.w - 1, height + 1, self.d - 1), 'smooth_stone')
        for x in range(self.w):
            for z in (1, self.d - 1):
                self.put(x, height + 2, z, 'stone_slab[type=bottom]')
        for z in range(2, self.d - 1):
            for x in (0, self.w - 1):
                self.put(x, height + 2, z, 'stone_slab[type=bottom]')
        mid = self.w // 2
        if garage:
            self.box((mid - 3, 1, 1), (mid + 3, 4, 1), 'air')
            self.box((mid - 4, 1, 1), (mid - 4, 4, 1), 'green_terracotta')
            self.box((mid + 4, 1, 1), (mid + 4, 4, 1), 'green_terracotta')
            self.box((mid - 3, 5, 1), (mid + 3, 5, 1), 'green_terracotta')
            self.box((mid - 3, 0, 0), (mid + 3, 0, self.d - 2), 'polished_andesite')
        else:
            for dx in (-1, 1):
                self.box((mid + dx, 1, 1), (mid + dx, 2, 1), 'green_terracotta')
            self.put(mid, 1, 1, 'dark_oak_door[facing=north,half=lower,hinge=left,open=false,powered=false]')
            self.put(mid, 2, 1, 'dark_oak_door[facing=north,half=upper,hinge=left,open=false,powered=false]')
            self.put(mid, 3, 1, 'green_terracotta')
        # Flush lighting is supported on all sides; no unsupported hanging lamps.
        self.put(mid, height, 1, 'glowstone')
        self.vent(2, self.d - 4, height + 2)
        return self

    def vent(self, x, z, y):
        self.box((x, y, z), (x + 1, y, z + 1), 'polished_andesite')
        for dx in (0, 1):
            for dz in (0, 1):
                self.put(x + dx, y + 1, z + dz, 'iron_trapdoor[facing=north,half=bottom,open=false,powered=false]')

    def bench(self, x, z):
        self.put(x, 1, z, 'polished_andesite')
        self.put(x, 2, z, 'heavy_weighted_pressure_plate[power=0]')

    def bunk(self, x, z, color='green'):
        # Full supports beneath the carpets: unlike slab beds these survive updates.
        self.box((x, 1, z), (x, 1, z + 1), 'gray_concrete')
        self.put(x, 2, z, color + '_carpet')
        self.put(x, 2, z + 1, 'white_carpet')

    def crate(self, x, y, z):
        self.put(x, y, z, 'stripped_spruce_log[axis=y]')

    def document(self):
        assert all(0 <= x < self.w and 0 <= z < self.d and y >= 0 for x, y, z in self.b), self.name
        palette = sorted(set(self.b.values()))
        lookup = {s: i for i, s in enumerate(palette)}
        height = self.height or (max(y for x, y, z in self.b) + 1)
        assert all(y < height for x, y, z in self.b), self.name
        return {'schema': 1, 'title': self.title, 'size': [self.w, height, self.d],
                'entrance': self.entrance, 'palette': palette,
                'blocks': [[*p, lookup[s]] for p, s in sorted(self.b.items(), key=lambda r: (r[0][1], r[0][2], r[0][0]))],
                **self.metadata}

    def save(self):
        doc = self.document()
        (OUT / (self.name + '.json')).write_text(json.dumps(doc, ensure_ascii=False, separators=(',', ':')) + '\n')
        return {'id': self.name, 'title': self.title, 'size': doc['size'], 'blocks': len(self.b), 'entrance': self.entrance}


def rotate_pos(x, z, w, d, quarter):
    return ((x, z), (d - 1 - z, x), (w - 1 - x, d - 1 - z), (z, w - 1 - x))[quarter]


def rotate_state(state, quarter):
    if not quarter or '[' not in state:
        return state
    name, suffix = state.split('[', 1)
    props = {}
    for item in suffix[:-1].split(','):
        key, value = item.split('=')
        if key in DIRECTIONS:
            key = DIRECTIONS[(DIRECTIONS.index(key) + quarter) % 4]
        if key == 'facing' and value in DIRECTIONS:
            value = DIRECTIONS[(DIRECTIONS.index(value) + quarter) % 4]
        if key == 'axis' and quarter % 2 and value in ('x', 'z'):
            value = 'z' if value == 'x' else 'x'
        props[key] = value
    return name + '[' + ','.join(k + '=' + v for k, v in props.items()) + ']'


def modules():
    result = {}
    h = House('command_house', 11, 9, '作战指挥所 · 平顶机房').shell()
    for x in range(3, 8):
        h.bench(x, 5)
    h.box((2, 2, 7), (8, 3, 7), 'green_terracotta')
    h.put(5, 3, 7, 'lime_terracotta')
    h.put(1, 1, 6, 'cartography_table')
    h.box((9, 1, 5), (9, 2, 7), 'gray_concrete')
    h.put(9, 2, 6, 'black_wool')
    result[h.name] = h

    h = House('barracks', 13, 9, '值勤营房 · 混凝土长屋').shell('light_gray_terracotta')
    for x in (2, 4, 8, 10):
        h.bunk(x, 5)
    for x in (2, 10):
        h.crate(x, 1, 3)
    h.bench(6, 6)
    result[h.name] = h

    h = House('workshop', 15, 11, '装备维修库 · 七格检修门').shell('light_gray_concrete', 5, True)
    h.box((1, 1, 3), (1, 1, 8), 'gray_concrete')
    h.put(1, 2, 5, 'stonecutter[facing=east]')
    h.put(1, 2, 7, 'anvil[facing=east]')
    h.put(13, 1, 5, 'crafting_table')
    h.put(13, 1, 7, 'smithing_table')
    for x in (4, 10):
        h.box((x, 0, 3), (x, 0, 9), 'yellow_concrete')
    h.box((10, 7, 7), (12, 7, 8), 'gray_concrete')
    h.vent(10, 7, 8)
    result[h.name] = h

    h = House('supply_shed', 11, 9, '军需装卸棚 · 钢灰货台')
    h.box((0, 0, 0), (10, 0, 8), 'smooth_stone')
    for x in (0, 10):
        for z in (1, 8):
            h.box((x, 1, z), (x, 4, z), 'polished_andesite')
    h.box((0, 1, 8), (10, 3, 8), 'green_terracotta')
    h.box((0, 5, 1), (10, 5, 8), 'smooth_stone')
    h.box((0, 6, 1), (10, 6, 1), 'stone_slab[type=bottom]')
    for x, z in ((2, 5), (3, 5), (2, 6), (3, 6), (7, 5), (8, 5), (7, 6), (8, 6)):
        h.crate(x, 1, z)
    for x in (2, 7):
        h.crate(x, 2, 6)
    h.put(5, 4, 7, 'glowstone')
    h.put(5, 4, 8, 'polished_andesite')
    result[h.name] = h

    h = House('watchtower', 7, 7, '混凝土警戒塔 · 观察室')
    h.box((0, 0, 0), (6, 0, 6), 'smooth_stone')
    for x in (1, 5):
        for z in (1, 5):
            h.box((x, 1, z), (x, 7, z), 'gray_concrete')
    h.box((1, 6, 1), (5, 6, 5), 'smooth_stone')
    for y in (7, 8):
        for x in range(1, 6):
            for z in (1, 5):
                h.put(x, y, z, 'light_gray_concrete' if y == 7 else 'gray_stained_glass')
        for z in range(2, 5):
            for x in (1, 5):
                h.put(x, y, z, 'light_gray_concrete' if y == 7 else 'gray_stained_glass')
    h.box((0, 9, 0), (6, 9, 6), 'smooth_stone')
    h.put(3, 6, 2, 'air')
    for y in range(1, 8):
        h.put(3, y, 3, 'gray_concrete')
        h.put(3, y, 2, 'ladder[facing=north]')
    h.put(3, 10, 5, 'lightning_rod[facing=up,powered=false]')
    result[h.name] = h

    h = House('aid_station', 9, 9, '战地医务室 · 灰白预制房').shell('white_concrete')
    for x in (2, 6):
        h.bunk(x, 5, 'white')
    h.bench(4, 6)
    h.put(1, 1, 3, 'crafting_table')
    h.put(4, 4, 1, 'lime_terracotta')
    result[h.name] = h

    h = House('checkpoint', 7, 5, '基地警卫岗 · 宽门岗亭').shell('light_gray_concrete', 3)
    for x in (1, 2, 4, 5):
        h.put(x, 2, 1, 'gray_stained_glass')
    h.put(1, 1, 3, 'polished_andesite')
    h.put(1, 2, 3, 'heavy_weighted_pressure_plate[power=0]')
    result[h.name] = h

    h = House('radar_hut', 11, 9, '通信机房 · 短波天线').shell('gray_concrete')
    for x in (2, 4, 6, 8):
        h.box((x, 1, 7), (x, 3, 7), 'black_concrete')
        h.put(x, 2, 7, 'lime_terracotta' if x % 4 else 'gray_terracotta')
    h.bench(3, 4)
    # A seven-block faceted radome gives radar sites a clear military silhouette.
    # Vanilla concrete geometry only: no functional radar, inventory or block entity.
    h.box((4, 6, 4), (6, 7, 6), 'polished_andesite')
    h.box((3, 8, 3), (7, 8, 7), 'smooth_stone')
    for y, radius in ((9, 2), (10, 3), (11, 3), (12, 2), (13, 1)):
        for dx in range(-radius, radius + 1):
            for dz in range(-radius, radius + 1):
                if dx * dx + dz * dz <= radius * radius + 1:
                    h.put(5 + dx, y, 5 + dz, 'light_gray_concrete' if y == 9 else 'white_concrete')
    h.put(1, 6, 2, 'polished_andesite')
    h.put(1, 7, 2, 'lightning_rod[facing=up,powered=false]')
    result[h.name] = h

    h = House('mess_hall', 13, 9, '勤务餐厅 · 砂灰长屋').shell('light_gray_terracotta')
    for x in (3, 8):
        for z in (4, 6):
            h.bench(x, z)
            h.put(x + 1, 1, z, 'polished_andesite_stairs[facing=west,half=bottom,shape=straight]')
    h.box((2, 1, 7), (10, 1, 7), 'smooth_stone')
    h.put(2, 2, 7, 'crafting_table')
    h.box((9, 6, 7), (9, 7, 7), 'polished_andesite')
    h.put(9, 8, 7, 'iron_trapdoor[facing=north,half=bottom,open=false,powered=false]')
    result[h.name] = h
    return result


PLANS = {
    'PAC': ['command_house', 'radar_hut', 'supply_shed', 'watchtower'],
    'DEPOT': ['workshop', 'supply_shed', 'aid_station', 'barracks'],
    'STRIKE': ['command_house', 'barracks', 'mess_hall', 'aid_station'],
    'RADAR': ['radar_hut', 'command_house', 'supply_shed', 'watchtower'],
    'COASTAL': ['barracks', 'radar_hut', 'supply_shed', 'watchtower'],
}
TITLES = {'PAC': '防空阵地', 'DEPOT': '装备保障基地', 'STRIKE': '战区指挥基地', 'RADAR': '雷达勤务基地', 'COASTAL': '海防警戒基地'}


def compound(kind, variant, buildings):
    h = House(f'compound_{kind.lower()}_{variant}', 39, 37, f'{TITLES[kind]} · 紧凑军用院区 {variant + 1}', 14)
    h.box((0, 0, 0), (38, 0, 36), 'light_gray_concrete')
    # A shared hardstand. Only low vegetation may be cleared by the production preflight.
    h.box((1, 1, 1), (37, 4, 35), 'air')
    for x in range(39):
        for z in (0, 36):
            if z == 0 and 16 <= x <= 22:
                continue
            h.put(x, 1, z, 'gray_concrete')
            for y in (2, 3):
                h.put(x, y, z, 'iron_bars[east=true,west=true]')
    for z in range(1, 36):
        for x in (0, 38):
            h.put(x, 1, z, 'gray_concrete')
            for y in (2, 3):
                h.put(x, y, z, 'iron_bars[north=true,south=true]')
    # Concrete piers and a single seven-block gate. The clear approach lane is five wide.
    for x, z in [(x, z) for x in range(0, 39, 6) for z in (0, 36)] + [(x, z) for x in (0, 38) for z in range(0, 37, 6)]:
        if z == 0 and 15 <= x <= 23:
            continue
        h.box((x, 1, z), (x, 3, z), 'light_gray_concrete')
        h.put(x, 4, z, 'stone_slab[type=bottom]')
    for x in (15, 23):
        h.box((x, 1, 0), (x, 5, 0), 'gray_concrete')
        h.put(x, 6, 0, 'glowstone')
        h.put(x, 7, 0, 'stone_slab[type=bottom]')
    for x in range(16, 23):
        h.put(x, 0, 0, 'yellow_concrete' if x % 2 else 'black_concrete')
    for x in (16, 22):
        h.box((x, 0, 1), (x, 0, 7), 'yellow_concrete')
    # Two marked equipment bays in the front apron, not lawns or ornamental paths.
    for x in (26, 31, 35):
        h.box((x, 0, 2), (x, 0, 6), 'yellow_concrete')
    h.box((26, 0, 6), (35, 0, 6), 'yellow_concrete')
    for z in range(9, 34, 4):
        h.put(20, 0, z, 'white_concrete')

    ids = list(PLANS[kind])
    if variant == 1:
        ids[0], ids[1] = ids[1], ids[0]
    elif variant == 2:
        ids[2], ids[3] = ids[3], ids[2]
    metadata = []
    for slot, id in enumerate(ids + ['checkpoint']):
        source = buildings[id]
        quarter = 2 if variant == 1 and slot in (2, 3) else 0
        if slot == 4:
            ox, oz = 9, 2
        else:
            ox = 19 - source.w if slot % 2 == 0 else 22
            oz = 19 - source.d if slot < 2 else 22
        for (x, y, z), state in source.b.items():
            rx, rz = rotate_pos(x, z, source.w, source.d, quarter)
            h.put(ox + rx, y, oz + rz, rotate_state(state, quarter))
        ex, ez = rotate_pos(source.entrance[0], source.entrance[2], source.w, source.d, quarter)
        metadata.append({'id': id, 'origin': [ox, 0, oz], 'rotation': quarter,
                         'bounds': [ox, oz, ox + source.w - 1, oz + source.d - 1],
                         'entrance': [ox + ex, 0, oz + ez]})
    h.metadata = {'layoutRevision': 2, 'nodeType': kind, 'variant': variant,
                  'buildings': metadata,
                  'courtyard': {'bounds': [1, 1, 37, 35], 'surfaceY': 0, 'material': 'minecraft:light_gray_concrete'},
                  'gate': {'entrance': [19, 0, 0], 'facing': 'north', 'width': 7, 'clearX': [16, 22], 'roadWidth': 5},
                  'coordinateConvention': 'Building origins are rotated footprint minima; quarter turns clockwise about +Y; entrance faces local -Z.'}
    return h


def build():
    OUT.mkdir(parents=True, exist_ok=True)
    buildings = modules()
    catalog = [h.save() for h in buildings.values()]
    for kind in PLANS:
        for variant in range(3):
            catalog.append(compound(kind, variant, buildings).save())
    ART.mkdir(exist_ok=True)
    (ART / 'catalog.json').write_text(json.dumps({'schema': 1, 'style': 'compact military compounds', 'entries': catalog}, ensure_ascii=False, indent=2) + '\n')
    print('Generated', len(buildings), 'military modules and', len(catalog) - len(buildings), '39 x 37 compounds; legacy unchanged.')


if __name__ == '__main__':
    build()
