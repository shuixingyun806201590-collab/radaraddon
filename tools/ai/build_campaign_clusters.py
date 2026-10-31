#!/usr/bin/env python3
"""Build R4 individual military buildings, without rewriting historical resources.

Each JSON is a real vanilla-block structure with its own floor and entrance. The
runtime groups these independent buildings; this generator does not add a common
platform, perimeter, roads, weapon positions, inventories or reward entities.
"""
import json
from pathlib import Path

from build_campaign_nodes import House

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'src/main/resources/data/radaraddon/campaign_structures/clusters'
CATALOG = ROOT / 'art/campaign_nodes/cluster_catalog.json'


class Module(House):
    def __init__(self, name, width, height, depth, title, role, tags, entrance=None):
        super().__init__(name, width, depth, title, height)
        if entrance is not None:
            self.entrance = entrance
        roof_tags = {'stepped_roof', 'offset_equipment_roof', 'gable_roof', 'lean_to_roof',
                     'earth_cover', 'equipment_roof', 'split_roof', 'flat_canopy', 'offset_canopy'}
        self.metadata = {'type': 'cluster_module', 'role': role, 'tags': tags,
                         'walkTargets': [], 'doorways': [],
                         'roofStyle': next(tag for tag in tags if tag in roof_tags)}

    def room(self, x0, z0, x1, z1, wall='light_gray_concrete', top=4, floor=0):
        self.box((x0, floor, z0), (x1, floor, z1), 'smooth_stone')
        self.box((x0 + 1, floor + 1, z0 + 1), (x1 - 1, top, z1 - 1), 'air')
        for z in (z0, z1):
            self.box((x0, floor + 1, z), (x1, top, z), wall)
            self.box((x0, floor + 1, z), (x1, floor + 1, z), 'gray_concrete')
        for x in (x0, x1):
            self.box((x, floor + 1, z0), (x, top, z1), wall)
            self.box((x, floor + 1, z0), (x, floor + 1, z1), 'gray_concrete')
        return self

    def door(self, x, z=1, floor=0):
        for y, half in ((floor + 1, 'lower'), (floor + 2, 'upper')):
            self.put(x, y, z, f'dark_oak_door[facing=north,half={half},hinge=left,open=false,powered=false]')
        self.put(x, floor + 3, z, 'green_terracotta')
        self.metadata['doorways'].append([x, floor, z])

    def approach(self, x=None, width=1, stop=1):
        x = self.entrance[0] if x is None else x
        self.box((x - width // 2, 0, 0), (x + width // 2, 0, stop), 'polished_andesite')
        self.box((x - width // 2, 1, 0), (x + width // 2, 3, max(0, stop - 1)), 'air')

    def windows(self, x0, z0, x1, z1, y=3):
        for x in range(x0 + 2, x1 - 1, 3):
            for z in (z0, z1):
                self.put(x, y, z, 'gray_stained_glass')
        for z in range(z0 + 2, z1 - 1, 3):
            for x in (x0, x1):
                self.put(x, y, z, 'gray_stained_glass')

    def target(self, x, z, floor=0):
        self.metadata['walkTargets'].append([x, floor, z])

    def flat_roof(self, x0, z0, x1, z1, y):
        self.box((x0, y, z0), (x1, y, z1), 'smooth_stone')
        for x in range(x0, x1 + 1):
            for z in (z0, z1):
                self.put(x, y + 1, z, 'stone_slab[type=bottom]')

    def gable_roof(self, y=4, wall='light_gray_terracotta'):
        for x in range(self.w):
            roof = y + min(x, self.w - 1 - x)
            for z in range(1, self.d):
                self.put(x, roof, z, 'gray_concrete')
                if z in (1, self.d - 1):
                    for fill in range(y, roof):
                        self.put(x, fill, z, wall)
            if x != self.w // 2:
                facing = 'east' if x < self.w // 2 else 'west'
                self.box((x, roof, 1), (x, roof, self.d - 1),
                         f'stone_brick_stairs[facing={facing},half=bottom,shape=straight]')

    def save(self):
        doc = self.document()
        (OUT / (self.name + '.json')).write_text(json.dumps(doc, ensure_ascii=False, separators=(',', ':')) + '\n')
        return {'id': 'clusters/' + self.name, 'title': self.title, 'size': doc['size'],
                'entrance': self.entrance, 'role': doc['role'], 'tags': doc['tags'],
                'roofStyle': doc['roofStyle'], 'blocks': len(self.b)}


def modules():
    result = []
    h = Module('command_l', 15, 11, 15, '作战楼 · 双层L形指挥机房', 'command',
               ['l_plan', 'stepped_roof', 'two_storey'], [4, 0, 0])
    h.room(0, 1, 8, 14, top=4).room(8, 7, 14, 14, wall='light_gray_terracotta', top=3)
    h.box((8, 1, 9), (8, 3, 12), 'air')
    h.windows(0, 1, 8, 14)
    h.windows(8, 7, 14, 14, y=2)
    h.flat_roof(0, 1, 8, 6, 5)
    h.flat_roof(9, 7, 14, 14, 4)
    h.room(0, 7, 8, 14, top=8, floor=5)
    h.windows(0, 7, 8, 14, y=7)
    h.flat_roof(0, 7, 8, 14, 9)
    # The upper operations room is physically reachable via a supported ladder.
    for y in range(1, 7):
        h.put(7, y, 9, 'ladder[facing=west]')
        h.put(8, y, 9, 'gray_concrete')
    h.door(4)
    h.approach()
    for x in (2, 3, 5):
        h.bench(x, 11)
    h.box((10, 1, 12), (12, 2, 12), 'gray_concrete')
    h.box((2, 6, 12), (5, 6, 12), 'polished_andesite')
    h.put(3, 7, 12, 'lime_terracotta')
    h.target(4, 5)
    h.target(11, 10)
    h.target(4, 10, 5)
    h.metadata['verticalAccess'] = [[7, 0, 9, 5]]
    result.append(h)

    h = Module('command_compact', 11, 8, 11, '值班指挥室 · 偏置设备顶', 'command',
               ['single_storey', 'offset_equipment_roof'])
    h.room(0, 1, 10, 10, top=4).windows(0, 1, 10, 10)
    h.flat_roof(0, 1, 10, 10, 5)
    h.box((6, 6, 6), (9, 6, 9), 'gray_concrete')
    h.box((6, 7, 6), (9, 7, 9), 'stone_slab[type=bottom]')
    h.door(5)
    h.approach()
    for x in (2, 3, 7, 8):
        h.bench(x, 7)
    h.box((1, 1, 4), (1, 3, 5), 'black_concrete')
    h.put(1, 2, 4, 'lime_terracotta')
    h.target(5, 7)
    result.append(h)

    h = Module('barracks_long', 9, 9, 19, '轮班营房 · 狭长双坡屋', 'barracks',
               ['long_narrow', 'gable_roof', 'large'])
    h.room(0, 1, 8, 18, 'light_gray_terracotta', top=3)
    h.windows(0, 1, 8, 18, y=2)
    h.gable_roof()
    h.door(4)
    h.approach()
    for z in (4, 8, 12, 15):
        for x in (1, 7):
            h.bunk(x, z)
    h.box((0, 3, 1), (0, 3, 18), 'green_terracotta')
    h.box((8, 3, 1), (8, 3, 18), 'green_terracotta')
    h.target(4, 9)
    h.target(4, 16)
    result.append(h)

    h = Module('barracks_short', 11, 7, 9, '短班宿舍 · 低檐预制房', 'barracks',
               ['short_wide', 'lean_to_roof', 'small'])
    h.room(0, 1, 10, 8, 'green_terracotta', top=3)
    h.windows(0, 1, 10, 8, y=2)
    for z in range(1, 9):
        roof = 4 + (z - 1) // 3
        h.box((0, roof, z), (10, roof, z), 'smooth_stone')
        for x in (0, 10):
            h.box((x, 4, z), (x, roof - 1, z), 'green_terracotta')
        if z == 8:
            h.box((0, 4, z), (10, roof - 1, z), 'green_terracotta')
    h.door(5)
    h.approach()
    for x in (2, 4, 7, 8):
        h.bunk(x, 5)
    h.target(5, 4)
    result.append(h)

    h = Module('garage_twin', 17, 10, 13, '重装备车库 · 双开间高门洞', 'workshop',
               ['two_high_bays', 'stepped_roof', 'large'], [4, 0, 0])
    h.room(0, 1, 16, 12, 'light_gray_concrete', top=6)
    h.flat_roof(0, 1, 16, 12, 7)
    h.box((8, 1, 1), (8, 6, 9), 'gray_concrete')
    for mid in (4, 12):
        h.box((mid - 2, 1, 1), (mid + 2, 5, 1), 'air')
        h.box((mid - 2, 6, 1), (mid + 2, 6, 1), 'green_terracotta')
        h.approach(mid, 5)
        h.metadata['doorways'].append([mid, 0, 1])
        for x in (mid - 2, mid + 2):
            h.box((x, 0, 2), (x, 0, 10), 'yellow_concrete')
        h.target(mid, 7)
    h.box((9, 8, 6), (14, 8, 10), 'gray_concrete')
    h.box((9, 9, 6), (14, 9, 10), 'stone_slab[type=bottom]')
    h.bench(1, 10)
    h.put(15, 1, 10, 'smithing_table')
    h.put(15, 2, 10, 'anvil[facing=north]')
    h.target(8, 10)
    result.append(h)

    h = Module('repair_canopy', 13, 8, 11, '野战维修棚 · 开放侧面斜顶', 'workshop',
               ['open_sides', 'lean_to_roof', 'small'])
    h.box((0, 0, 0), (12, 0, 10), 'polished_andesite')
    h.box((1, 1, 1), (11, 5, 9), 'air')
    for x in (0, 12):
        for z in (1, 9):
            h.box((x, 1, z), (x, 6, z), 'gray_concrete')
    h.box((0, 1, 10), (12, 2, 10), 'green_terracotta')
    for x in range(13):
        h.box((x, 5 + x // 5, 1), (x, 5 + x // 5, 10), 'smooth_stone')
    for x in (3, 9):
        h.box((x, 0, 2), (x, 0, 8), 'yellow_concrete')
    for x in (2, 3, 4):
        h.bench(x, 9)
    h.put(10, 1, 9, 'crafting_table')
    h.metadata['doorways'] = [[6, 0, 1]]
    h.target(6, 7)
    result.append(h)

    h = Module('supply_bunker', 15, 7, 13, '防护军需库 · 低矮覆土库房', 'supply',
               ['low_earth_berm', 'earth_cover', 'recessed_entry', 'large'])
    h.room(3, 2, 11, 11, 'gray_concrete', top=2)
    h.box((3, 3, 2), (11, 3, 11), 'gray_concrete')
    # Two clear interior blocks under a buried roof; the actual mound reaches
    # only y=4. Side/rear terraces meet the roof without a pale perimeter band.
    for x in range(15):
        for z in range(2, 13):
            crest = min(x, 14 - x, 13 - z, 4)
            if 4 <= x <= 10 and 3 <= z <= 10:
                h.put(x, crest, z, 'grass_block[snowy=false]')
            elif z != 2 or x not in (6, 7, 8):
                h.box((x, 0, z), (x, crest - 1, z), 'coarse_dirt')
                h.put(x, crest, z, 'grass_block[snowy=false]')
                # Rear wall terraces are lower than the original roof plane.
                if crest < 3 and 3 <= x <= 11 and z == 11:
                    h.b.pop((x, 3, z), None)
    # A small recessed concrete portal is the only exposed roof fascia.
    h.box((5, 3, 1), (9, 3, 1), 'light_gray_concrete')
    for x in (5, 9):
        h.box((x, 0, 1), (x, 2, 1), 'gray_concrete')
    h.door(7, 2)
    h.approach(7, 3, 2)
    for x in (4, 5, 9, 10):
        for z in (5, 8, 9):
            h.crate(x, 1, z)
    h.target(7, 6)
    h.target(7, 10)
    result.append(h)

    h = Module('supply_store', 9, 9, 11, '前沿军需间 · 高脊窄库', 'supply',
               ['high_narrow', 'gable_roof', 'small'])
    h.room(0, 1, 8, 10, 'light_gray_terracotta', top=3)
    h.gable_roof(wall='green_terracotta')
    h.door(4)
    h.approach()
    for x in (1, 2, 6, 7):
        for z in (4, 7, 8):
            h.crate(x, 1, z)
            if z == 8:
                h.crate(x, 2, z)
    h.target(4, 8)
    result.append(h)

    h = Module('signals_room', 9, 9, 9, '短波通信间 · 小雷达罩与短杆', 'signals',
               ['equipment_roof', 'small_radome', 'short_mast'])
    h.room(0, 1, 8, 8, 'gray_concrete', top=3)
    h.flat_roof(0, 1, 8, 8, 4)
    h.box((3, 5, 4), (5, 5, 6), 'polished_andesite')
    for y, radius in ((6, 2), (7, 2), (8, 1)):
        for dx in range(-radius, radius + 1):
            for dz in range(-radius, radius + 1):
                if dx * dx + dz * dz <= radius * radius + 1:
                    h.put(4 + dx, y, 5 + dz, 'light_gray_concrete' if y == 6 else 'white_concrete')
    h.box((7, 5, 2), (7, 7, 2), 'iron_bars[north=true,south=true]')
    h.put(7, 8, 2, 'lightning_rod[facing=up,powered=false]')
    h.door(4)
    h.approach()
    for x in (1, 2, 6, 7):
        h.box((x, 1, 6), (x, 3, 6), 'black_concrete')
        h.put(x, 2, 6, 'lime_terracotta' if x % 2 else 'gray_terracotta')
    h.target(4, 5)
    result.append(h)

    h = Module('mess_kitchen', 15, 8, 11, '勤务食堂 · 分体炊事间', 'service',
               ['split_volume', 'split_roof', 'chimney', 'large'], [4, 0, 0])
    h.room(0, 1, 9, 10, 'light_gray_terracotta', top=3)
    h.room(9, 4, 14, 10, 'light_gray_concrete', top=4)
    h.box((9, 1, 6), (9, 2, 8), 'air')
    h.windows(0, 1, 9, 10, y=2)
    h.flat_roof(0, 1, 8, 10, 4)
    h.flat_roof(9, 4, 14, 10, 5)
    h.box((12, 6, 8), (12, 7, 8), 'polished_andesite')
    h.door(4)
    h.approach()
    for x in (2, 6):
        for z in (5, 8):
            h.bench(x, z)
            h.put(x + 1, 1, z, 'polished_andesite_stairs[facing=west,half=bottom,shape=straight]')
    h.box((11, 1, 9), (13, 1, 9), 'smooth_stone')
    h.put(13, 2, 9, 'crafting_table')
    h.target(4, 7)
    h.target(11, 7)
    result.append(h)

    h = Module('aid_post', 9, 7, 9, '值勤医务室 · 前檐小站', 'service',
               ['flat_canopy', 'small'])
    h.room(0, 2, 8, 8, 'light_gray_concrete', top=3)
    h.windows(0, 2, 8, 8, y=2)
    h.flat_roof(0, 2, 8, 8, 4)
    h.box((2, 3, 0), (6, 3, 1), 'smooth_stone')
    h.box((2, 6, 5), (3, 6, 6), 'stone_slab[type=bottom]')
    h.box((2, 5, 5), (3, 5, 6), 'polished_andesite')
    h.door(4, 2)
    h.approach(4, 3, 2)
    h.put(4, 3, 2, 'lime_terracotta')
    for x in (1, 7):
        h.bunk(x, 5, 'white')
    h.target(4, 6)
    result.append(h)

    h = Module('sentry', 7, 7, 7, '路侧门岗 · 观察窗与偏置檐', 'checkpoint',
               ['glazed_front', 'offset_canopy'])
    h.room(0, 1, 6, 6, 'gray_concrete', top=3)
    h.flat_roof(0, 0, 6, 6, 4)
    h.box((0, 5, 0), (1, 5, 6), 'smooth_stone')
    h.put(0, 6, 5, 'stone_slab[type=bottom]')
    for x in (1, 2, 4, 5):
        h.put(x, 2, 1, 'gray_stained_glass')
    for z in (2, 3, 4):
        h.put(0, 2, z, 'gray_stained_glass')
        h.put(6, 2, z, 'gray_stained_glass')
    h.door(3)
    h.approach()
    h.bench(1, 4)
    h.target(3, 4)
    result.append(h)
    return result


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    rows = [h.save() for h in modules()]
    CATALOG.write_text(json.dumps({'schema': 1, 'revision': 4, 'type': 'cluster_modules',
                                  'modules': rows}, ensure_ascii=False, indent=2) + '\n')
    print('Generated', len(rows), 'R4 independent modules; historical resources untouched')


if __name__ == '__main__':
    main()
