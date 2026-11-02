#!/usr/bin/env python3
"""Packs the prototype views and a texture atlas (cut from the local 1.20.1 client jar, preview only) into the page template."""
import base64, io, json, sys
from PIL import Image

TEX = sys.argv[1]          # .../assets/minecraft/textures/block
data = json.load(open(sys.argv[2]))
template = open(sys.argv[3], encoding='utf-8').read()
out = sys.argv[4]

# block -> (top, side, bottom, tint, kind) ; kind: o opaque, c cutout, t translucent
T = {
    'grass_block': ('grass_block_top', 'grass_block_side', 'dirt', '#7cb350', 'o'),
    'oak_leaves': ('oak_leaves',) * 3 + ('#5a9e35', 'c'),
    'water': ('water_still',) * 3 + ('#3f6fd6', 't'),
    'glass': ('glass',) * 3 + (None, 't'),
    'quartz_block': ('quartz_block_top', 'quartz_block_side', 'quartz_block_bottom', None, 'o'),
    'oak_log': ('oak_log_top', 'oak_log', 'oak_log_top', None, 'o'),
    'spruce_log': ('spruce_log_top', 'spruce_log', 'spruce_log_top', None, 'o'),
    'dark_oak_log': ('dark_oak_log_top', 'dark_oak_log', 'dark_oak_log_top', None, 'o'),
    'dark_oak_door_lower': ('dark_oak_door_bottom',) * 3 + (None, 'c'),
    'dark_oak_door_upper': ('dark_oak_door_top',) * 3 + (None, 'c'),
    'spruce_door_lower': ('spruce_door_bottom',) * 3 + (None, 'c'),
    'spruce_door_upper': ('spruce_door_top',) * 3 + (None, 'c'),
    'iron_bars': ('iron_bars',) * 3 + (None, 'c'),
    'chain': ('chain',) * 3 + (None, 'c'),
    'lantern': ('lantern',) * 3 + (None, 'c'),
    'lightning': ('lightning_rod',) * 3 + (None, 'c'),
    'roof_red': ('mangrove_planks',) * 3 + (None, 'o'),
    'stone_bricks_road': ('stone_bricks',) * 3 + (None, 'o'),
    'interior': ('gray_concrete',) * 3 + ('#585c63', 'o'),
    'interior_lit': ('white_concrete',) * 3 + ('#f0cf86', 'o'),
    'flowerbox': ('flowering_azalea_leaves', 'dark_oak_planks', 'dark_oak_planks', None, 'c'),
    'jungle_door_lower': ('jungle_door_bottom',) * 3 + (None, 'c'),
    'jungle_door_upper': ('jungle_door_top',) * 3 + (None, 'c'),
    'warped_trapdoor': ('warped_trapdoor',) * 3 + (None, 'c'),
    'crimson_trapdoor': ('crimson_trapdoor',) * 3 + (None, 'c'),
    'birch_trapdoor': ('birch_trapdoor',) * 3 + (None, 'c'),
    'dark_oak_trapdoor': ('dark_oak_trapdoor',) * 3 + (None, 'c'),
    'spruce_trapdoor': ('spruce_trapdoor',) * 3 + (None, 'c'),
    'iron_trapdoor': ('iron_trapdoor',) * 3 + (None, 'c'),
    'rail': ('rail', 'rail', 'rail', None, 'c'),
    'stripped_dark_oak_log': ('stripped_dark_oak_log_top', 'stripped_dark_oak_log', 'stripped_dark_oak_log_top', None, 'o'),
    'polished_blackstone_button': ('polished_blackstone',) * 3 + (None, 'o'),
    # RD-3 city v3: interiors, yards, parks
    'dirt_path': ('dirt_path_top', 'dirt_path_side', 'dirt', None, 'o'),
    'bed_head': ('white_wool', 'oak_planks', 'oak_planks', None, 'o'),
    'bed_red': ('red_wool', 'oak_planks', 'oak_planks', None, 'o'),
    'bed_blue': ('blue_wool', 'oak_planks', 'oak_planks', None, 'o'),
    'bed_green': ('green_wool', 'oak_planks', 'oak_planks', None, 'o'),
    'bed_yellow': ('yellow_wool', 'oak_planks', 'oak_planks', None, 'o'),
    'bed_white': ('white_wool', 'oak_planks', 'oak_planks', None, 'o'),
    'barrel': ('barrel_top', 'barrel_side', 'barrel_bottom', None, 'o'),
    'bookshelf': ('oak_planks', 'bookshelf', 'oak_planks', None, 'o'),
    'smoker': ('smoker_top', 'smoker_side', 'smoker_bottom', None, 'o', 'smoker_front'),
    'furnace': ('furnace_top', 'furnace_side', 'furnace_top', None, 'o', 'furnace_front'),
    'crafting_table': ('crafting_table_top', 'crafting_table_side', 'oak_planks', None, 'o', 'crafting_table_front'),
    'loom': ('loom_top', 'loom_side', 'loom_bottom', None, 'o', 'loom_front'),
    'cauldron': ('cauldron_top', 'cauldron_side', 'cauldron_bottom', None, 'c'),
    'cauldron_water': ('cauldron_top', 'cauldron_side', 'cauldron_bottom', None, 'c'),
    'hay_block': ('hay_block_top', 'hay_block_side', 'hay_block_top', None, 'o'),
    'pumpkin': ('pumpkin_top', 'pumpkin_side', 'pumpkin_top', None, 'o'),
    'melon': ('melon_top', 'melon_side', 'melon_top', None, 'o'),
    'composter': ('composter_top', 'composter_side', 'composter_bottom', None, 'c'),
    'cake': ('cake_top', 'cake_side', 'cake_bottom', None, 'o'),
    'pot_red': ('poppy', 'flower_pot', 'flower_pot', None, 'c'),
    'pot_fern': ('birch_sapling', 'flower_pot', 'flower_pot', None, 'c'),
    'pot_azalea': ('allium', 'flower_pot', 'flower_pot', None, 'c'),
    'farmland': ('farmland_moist', 'dirt', 'dirt', None, 'o'),
    'wheat': ('wheat_stage7',) * 3 + (None, 'c'),
    'carrots': ('carrots_stage3',) * 3 + (None, 'c'),
    'potatoes': ('potatoes_stage3',) * 3 + (None, 'c'),
    'beetroots': ('beetroots_stage3',) * 3 + (None, 'c'),
    'red_tulip': ('red_tulip',) * 3 + (None, 'c'), 'orange_tulip': ('orange_tulip',) * 3 + (None, 'c'),
    'pink_tulip': ('pink_tulip',) * 3 + (None, 'c'), 'white_tulip': ('white_tulip',) * 3 + (None, 'c'),
    'poppy': ('poppy',) * 3 + (None, 'c'), 'allium': ('allium',) * 3 + (None, 'c'), 'cornflower': ('cornflower',) * 3 + (None, 'c'),
    'azure_bluet': ('azure_bluet',) * 3 + (None, 'c'),
    'sugar_cane': ('sugar_cane',) * 3 + ('#8fd15f', 'c'),
    'lily_pad': ('lily_pad',) * 3 + ('#2f8a3a', 'c'),
    'azalea_leaves': ('azalea_leaves',) * 3 + (None, 'c'),
    'quartz_pillar': ('quartz_pillar_top', 'quartz_pillar', 'quartz_pillar_top', None, 'o'),
    'mailbox': ('red_concrete',) * 3 + (None, 'o'),
    'street_sign': ('blue_concrete',) * 3 + (None, 'o'),
    'poster': ('yellow_terracotta',) * 3 + (None, 'o'),
    'bell': ('gold_block',) * 3 + (None, 'o'),
    'bike': ('polished_blackstone',) * 3 + (None, 'o'),
    'string': ('white_wool',) * 3 + (None, 'o'),
    'oak_door_lower': ('oak_door_bottom',) * 3 + (None, 'c'),
    'oak_door_upper': ('oak_door_top',) * 3 + (None, 'c'),
    # city v4
    'smooth_quartz': ('quartz_block_bottom',) * 3 + (None, 'o'),
    'iron_door_lower': ('iron_door_bottom',) * 3 + (None, 'c'), 'iron_door_upper': ('iron_door_top',) * 3 + (None, 'c'),
    'crimson_door_lower': ('crimson_door_bottom',) * 3 + (None, 'c'), 'crimson_door_upper': ('crimson_door_top',) * 3 + (None, 'c'),
    'candle_gold': ('gold_block',) * 3 + (None, 'o'),
    'cod': ('spruce_planks',) * 3 + (None, 'o'), 'salmon': ('spruce_planks',) * 3 + (None, 'o'),
    'moss_carpet': ('moss_block',) * 3 + (None, 'o'),
    'sand': ('sand',) * 3 + (None, 'o'),
}
EXTRA = ['chain']

# Create 0.5.1.j and Create Big Cannons 5.8.2 (the versions this project builds against), cut from the mod jars, preview only.
# 'c:' / 'b:' pick the mod, '@x0,y0,x1,y1' a region of a texture sheet.
MODS = {'c': 'create', 'b': 'createbigcannons'}
MODTEX = __import__('os').path.join(__import__('os').path.dirname(__import__('os').path.abspath(__file__)), '..', 'modtex', 'assets')
C, B = 'c:', 'b:'
def col(a, b, c=None, tint=None, kind='o', front=None):
    e = (a, b, c or a, tint, kind)
    return e + ((front,) if front else ())
STONE = 'c:palettes/stone_types/'
T.update({
    'create:andesite_casing': col(C + 'andesite_casing', C + 'andesite_casing'),
    'create:brass_casing': col(C + 'brass_casing', C + 'brass_casing'),
    'create:copper_casing': col(C + 'copper_casing', C + 'copper_casing'),
    'create:railway_casing': col(C + 'railway_casing', C + 'railway_casing_side'),
    'create:industrial_iron_block': col(C + 'industrial_iron_block_top', C + 'industrial_iron_block'),
    'create:andesite_alloy_block': col(C + 'andesite_block', C + 'andesite_block'),
    'create:brass_block': col(C + 'brass_block', C + 'brass_block'), 'create:zinc_block': col(C + 'zinc_block', C + 'zinc_block'),
    'create:shaft': col(C + 'axis_top', C + 'axis'),
    'create:cogwheel': col(C + 'large_cogwheel@0,0,16,16', C + 'cogwheel@0,0,16,16', C + 'axis'),
    'create:large_cogwheel': col(C + 'large_cogwheel@0,0,16,16', C + 'cogwheel@0,0,16,16', C + 'axis'),
    'create:gearbox': col(C + 'gearbox_top', C + 'gearbox'),
    'create:encased_chain_drive': col(C + 'encased_chain_drive_end', C + 'encased_chain_drive'),
    'create:metal_girder': col(C + 'girder@16,16,32,32', C + 'girder@0,0,16,16'),
    'create:fluid_pipe': col(C + 'pipes@16,16,32,32', C + 'pipes@0,16,16,32'),
    'create:fluid_tank': col(C + 'fluid_tank_top', C + 'fluid_tank'),
    'create:fluid_tank_window': col(C + 'fluid_tank_top', C + 'fluid_tank_window'),
    'create:belt': col(C + 'belt', C + 'belt/andesite_belt_casing', C + 'belt'),
    'create:mechanical_press': col(C + 'mechanical_press_top', C + 'mechanical_press_side', C + 'mechanical_press_bottom'),
    'create:mechanical_mixer': col(C + 'mechanical_press_top', C + 'mixer_base_side', C + 'mechanical_press_bottom'),
    'create:millstone': col(C + 'millstone', C + 'millstone'),
    'create:basin': col(C + 'basin@16,16,32,32', C + 'basin@0,0,16,16'),
    'create:depot': col(C + 'depot_top', C + 'depot_side'),
    'create:encased_fan': col(C + 'fan_side', C + 'fan_side', front=C + 'fan_casing'),
    'create:steam_engine': col(C + 'engine@16,0,32,16', C + 'engine@0,16,16,32'),
    'create:blaze_burner': col(C + 'blaze_heater_brazier', C + 'blaze_heater_brazier'),
    'create:item_vault': col(C + 'vault/vault_top_small', C + 'vault/vault_side_small', C + 'vault/vault_bottom_small', front=C + 'vault/vault_front_small'),
    'create:windmill_bearing': col(C + 'bearing_top', C + 'windmill_bearing_side'),
    'create:mechanical_bearing': col(C + 'bearing_top', C + 'mechanical_bearing_side'),
    'create:white_sail': col(C + 'sail/canvas_white', C + 'sail/canvas_white'),
    'create:sail_frame': col(C + 'sail/frame', C + 'sail/frame', kind='c'),
    'create:andesite_scaffolding': col(C + 'scaffold/andesite_scaffold', C + 'scaffold/andesite_scaffold', kind='c'),
    'create:copper_scaffolding': col(C + 'scaffold/copper_scaffold', C + 'scaffold/copper_scaffold', kind='c'),
    'create:andesite_bars': col(C + 'bars/andesite_bars', C + 'bars/andesite_bars', kind='c'),
    'create:brass_bars': col(C + 'bars/brass_bars', C + 'bars/brass_bars', kind='c'),
    'create:andesite_ladder': col(C + 'ladder_andesite', C + 'ladder_andesite', kind='c'),
    'create:framed_glass': col(C + 'palettes/framed_glass', C + 'palettes/framed_glass', kind='t'),
    'create:horizontal_framed_glass': col(C + 'palettes/horizontal_framed_glass', C + 'palettes/horizontal_framed_glass', kind='t'),
    'create:tiled_glass': col(C + 'palettes/tiled_glass', C + 'palettes/tiled_glass', kind='t'),
    'create:ornate_iron_window': col(C + 'palettes/ornate_iron_window', C + 'palettes/ornate_iron_window', kind='t'),
    'create:oak_window': col(C + 'palettes/oak_window', C + 'palettes/oak_window', kind='t'),
    'create:spruce_window': col(C + 'palettes/spruce_window', C + 'palettes/spruce_window', kind='t'),
    'create:dark_oak_window': col(C + 'palettes/dark_oak_window', C + 'palettes/dark_oak_window', kind='t'),
    'create:train_door_lower': col(C + 'train_door_bottom', C + 'train_door_bottom', kind='c'),
    'create:train_door_upper': col(C + 'train_door_top', C + 'train_door_top', kind='c'),
    'create:andesite_door_lower': col(C + 'andesite_door_bottom', C + 'andesite_door_bottom', kind='c'),
    'create:andesite_door_upper': col(C + 'andesite_door_top', C + 'andesite_door_top', kind='c'),
    'create:placard': col(C + 'placard', C + 'placard'),
    'create:rope_pulley': col(C + 'pulley_top', C + 'pulley_casing'),
    'create:rope': col(C + 'pulley_rope', C + 'pulley_rope', kind='c'),
    'create:pulley_magnet': col(C + 'pulley_magnet', C + 'pulley_magnet'),
    'create:chute': col(C + 'chute', C + 'chute'),
    'create:rose_quartz_lamp': col(C + 'rose_quartz_lamp', C + 'rose_quartz_lamp'),
    'create:fluid_valve': col(C + 'fluid_valve', C + 'fluid_valve'),
})
for c in ('copper', 'exposed_copper', 'weathered_copper', 'oxidized_copper'):
    T['create:%s_shingles' % c] = col(C + 'copper/%s_shingles' % c, C + 'copper/%s_shingles' % c)
    T['create:%s_tiles' % c] = col(C + 'copper/%s_tiles' % c, C + 'copper/%s_tiles' % c)
for st in ('limestone', 'scoria', 'scorchia', 'ochrum', 'asurine', 'crimsite', 'veridium', 'andesite', 'granite', 'diorite', 'dripstone', 'deepslate', 'tuff', 'calcite'):
    T['create:cut_%s' % st] = col(STONE + 'cut/%s_cut' % st, STONE + 'cut/%s_cut' % st)
    T['create:cut_%s_bricks' % st] = col(STONE + 'brick/%s_cut_brick' % st, STONE + 'brick/%s_cut_brick' % st)
    T['create:small_%s_bricks' % st] = col(STONE + 'small_brick/%s_cut_small_brick' % st, STONE + 'small_brick/%s_cut_small_brick' % st)
    T['create:polished_cut_%s' % st] = col(STONE + 'polished/%s_cut_polished' % st, STONE + 'polished/%s_cut_polished' % st)
    T['create:layered_%s' % st] = col(STONE + 'cap/%s_cut_cap' % st, STONE + 'layered/%s_cut_layered' % st)
    T['create:%s_pillar' % st] = col(STONE + 'cap/%s_cut_cap' % st, STONE + 'pillar/%s_cut_pillar' % st)
for c in ('red', 'blue', 'green', 'black', 'brown', 'white', 'yellow'):
    T['create:%s_seat' % c] = col(C + 'seat/top_%s' % c, C + 'seat/side_%s' % c, C + 'seat/bottom')
CB = B + 'cannon_barrel/'; CC = B + 'cannon_chamber/'
for m in ('cast_iron', 'bronze', 'steel', 'built_up_steel', 'nethersteel'):
    T['createbigcannons:%s_cannon_barrel' % m] = col(CB + '%s_cannon_barrel_end' % m, CB + '%s_cannon_barrel_side' % m)
    T['createbigcannons:%s_cannon_chamber' % m] = col(CC + '%s_cannon_chamber_end' % m, CC + '%s_cannon_chamber_side' % m)
for m in ('cast_iron', 'bronze', 'steel'):
    a = B + 'autocannon/%s_autocannon' % m
    T['createbigcannons:%s_autocannon_barrel' % m] = col(a + '@16,0,32,16', a + '@0,0,16,16')
    T['createbigcannons:%s_autocannon_breech' % m] = col(a + '@16,16,32,32', a + '@0,16,16,32')
    T['createbigcannons:%s_autocannon_recoil_spring' % m] = col(a + '@16,0,32,16', a + '@8,0,24,16')
T.update({
    'createbigcannons:cast_iron_cannon_end': col(B + 'cannon_end/cast_iron_cannon_end_top', B + 'cannon_end/cast_iron_cannon_end_side', B + 'cannon_end/cast_iron_cannon_end_bottom'),
    'createbigcannons:steel_screw_breech': col(B + 'screw_breech/steel_screw_breech_top', B + 'screw_breech/steel_screw_breech_side', B + 'screw_breech/steel_screw_breech_bottom'),
    'createbigcannons:cast_iron_sliding_breech': col(B + 'sliding_breech/cast_iron_sliding_breech_inside', B + 'sliding_breech/cast_iron_sliding_breech_side'),
    'createbigcannons:steel_sliding_breech': col(B + 'sliding_breech/steel_sliding_breech_inside', B + 'sliding_breech/steel_sliding_breech_side'),
    'createbigcannons:cannon_mount': col(B + 'cannon_mount/cannon_mount_top', B + 'cannon_mount/cannon_mount_side_shaft'),
    'createbigcannons:yaw_controller': col(B + 'cannon_mount/rotating_mount_plate', B + 'cannon_mount/yaw_controller_side'),
    'createbigcannons:cannon_carriage': col(B + 'cannon_carriage/top@0,0,16,16', B + 'cannon_carriage/side@0,0,16,16', B + 'cannon_carriage/bottom'),
    'createbigcannons:cast_iron_block': col(B + 'cast_iron_block', B + 'cast_iron_block'),
    'createbigcannons:nethersteel_block': col(B + 'nethersteel_block', B + 'nethersteel_block'),
    'createbigcannons:traffic_cone': col(B + 'traffic_cone@16,0,32,16', B + 'traffic_cone@16,0,32,16', kind='c'),
    'createbigcannons:he_shell': col(B + 'projectile/he_shell_top', B + 'projectile/he_shell', B + 'projectile/he_shell_bottom'),
    'createbigcannons:ap_shell': col(B + 'projectile/ap_shell_top', B + 'projectile/ap_shell', B + 'projectile/ap_shell_bottom'),
    'createbigcannons:shrapnel_shell': col(B + 'projectile/shrapnel_shell_top', B + 'projectile/shrapnel_shell', B + 'projectile/shrapnel_shell_bottom'),
    'createbigcannons:big_cartridge': col(B + 'big_cartridge_filled', B + 'big_cartridge_side', B + 'big_cartridge_bottom'),
    'createbigcannons:powder_charge': col(B + 'powder_charge_top', B + 'powder_charge'),
})


def tex(name):
    crop = None
    if '@' in name:
        name, c = name.split('@'); crop = tuple(int(v) for v in c.split(','))
    if name[:2] in ('c:', 'b:'):
        path = f'{MODTEX}/{MODS[name[0]]}/textures/block/{name[2:]}.png'
    else:
        path = f'{TEX}/{name}.png'
    im = Image.open(path).convert('RGBA')
    if crop: im = im.crop(crop)
    else: im = im.crop((0, 0, im.width, im.width))      # first frame of an animation strip
    return im.resize((16, 16), Image.NEAREST) if im.size != (16, 16) else im


blocks = sorted({b for v in data['views'] for b in v['blocks']})
tiles, info = [], {}
for b in blocks:
    w = b.replace('_carpet', '_wool') if b.endswith('_carpet') else b
    e = T.get(b, (w, w, w, None, 'o'))
    top, side, bot, tint, kind = e[:5]
    ids = []
    for t in (top, side, bot) + tuple(e[5:6]):
        if t not in tiles: tiles.append(t)
        ids.append(tiles.index(t))
    info[b] = {'t': ids, 'tint': tint, 'k': kind}
for t in EXTRA:
    if t not in tiles: tiles.append(t)
cols = 16
rows = (len(tiles) + cols - 1) // cols
atlas = Image.new('RGBA', (cols * 16, rows * 16), (0, 0, 0, 0))
for i, t in enumerate(tiles):
    atlas.paste(tex(t), ((i % cols) * 16, (i // cols) * 16))
buf = io.BytesIO()
atlas.save(buf, 'PNG')
payload = {'views': data['views'], 'info': info, 'atlas': [cols, rows], 'chainTile': tiles.index('chain')}
html = template.replace('__ATLAS__', 'data:image/png;base64,' + base64.b64encode(buf.getvalue()).decode())
html = html.replace('__DATA__', json.dumps(payload, ensure_ascii=False, separators=(',', ':')).replace('</', '<\\/'))
open(out, 'w', encoding='utf-8').write(html)
print(out, len(html) // 1024, 'KiB,', len(tiles), 'textures')
