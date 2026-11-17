"""Giant rotary cannon (ROT-2, art only): the ROT-1 heavy rotary cannon at three times the size (3x3 block cross-section).

User 11-17: "再做一个巨型的这个" -> 3x3 cross-section; gun body only this round (no mount yet); big-calibre dedicated ammunition,
fed from the same army-green multi-block ammo box, scaled up (a 2x2 big outlet on top of a box group).

How: the ROT-1 generator's own part functions (build_rotary.py) are called on a model that scales every coordinate by 3 about
the bore pivot as the part is added, so every part keeps its purpose, contacts and animation pivots.  Atlas tiles are allocated
at the scaled face size, i.e. the native 16 texels per block on a 2048 atlas: the painters draw lips, seams and bolts in pixels,
so the big faces get finer detail, not 3x blown-up texels.  Added only at this size: a middle support band on every 3-block
barrel segment, and a full 3-block drum (no CBC turntable under it to clear).

Run:  python -X utf8 art/cbc_rotary_cannon_20261117/build_giant.py [--quick]    (CBC_JAR / CREATE_JAR as for build_rotary.py,
      only for the normal-size comparison picture).  Output: docs/ai/assets/cbc_rotary_cannon_20261117/giant/
"""
from pathlib import Path
import sys, os, json, copy, math, inspect
import numpy as np
from PIL import Image, ImageDraw

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import build_rotary as R                 # noqa: E402  (normal-size generator: parts, painters, renderer, exporters)

s = R.s
K = 3.0                                  # giant / normal
GSIZE = 2048                             # atlas: 16 texels per block at 3x the surface
N = 2                                    # barrel segments (3 blocks each)
OUT = R.ROOT / 'docs/ai/assets/cbc_rotary_cannon_20261117/giant'
AXG = R.AX                               # the bore pivot stays at (0, AX, 0); the giant just grows around it
FIRE_POINT = (0.0, -R.BARREL_R * K)
FEED_PITCH = R.FEED_PITCH * K            # 0.39: one big round per barrel per revolution
PORT_BIG = 2                             # big outlet spans 2x2 box tops

R.OUT = OUT                              # R.save / R.obj write here
s.SIZE = GSIZE
R.ATLAS_SIZE = GSIZE
for _fn in ('render_fx', 'obj', 'check_uv'):     # these hard-code the 512 normal atlas
    exec(inspect.getsource(getattr(R, _fn)).replace('512', 'ATLAS_SIZE'), R.__dict__)


class ScaledModel(s.Model):
    """s.Model that scales coordinates by k about a pivot as parts are added; tiles are allocated at the scaled face size."""

    def __init__(self, k, pivot):
        super().__init__()
        self.k, self.pivot = k, np.array(pivot, float)

    def sc(self, p):
        return tuple(float(v) for v in (np.asarray(p, float) - self.pivot) * self.k + self.pivot)

    def group(self, name, parent=None, origin=(0, 0, 0), rotation=(0, 0, 0)):
        return super().group(name, parent, self.sc(origin), rotation)

    def box(self, name, lo, hi, parent, style='body', rotation=(0, 0, 0), origin=None, faces=None):
        return super().box(name, self.sc(lo), self.sc(hi), parent, style, rotation, None if origin is None else self.sc(origin), faces)


_vmesh = R.vmesh


def _scaled_vmesh(m, name, vertices, polygons, parent, style, capstyle=None):
    if isinstance(m, ScaledModel):
        vertices = [m.sc(v) for v in vertices]
    return _vmesh(m, name, vertices, polygons, parent, style, capstyle)


R.vmesh = _scaled_vmesh                  # R.prism / hexagon / octagon / frustum8 all end here


# ---------------------------------------------------------------- model
def segment(m, g, i):
    """ROT-1 barrel segment + (giant only) a middle support band: a bare 3-block barrel run needs one."""
    lo, hi = -1.5 - i, -.5 - i
    grp = m.group(f'barrel_module_{i}', g, origin=(0, AXG, (lo + hi) / 2))
    rotor = m.group(f'rotor_segment_{i}', grp, origin=(0, AXG, 0))
    R.barrels(m, f'seg{i}', lo, hi, rotor)
    R.hexagon(m, f'seg{i}_clamp', .45, lo, lo + .09, rotor)
    mid = (lo + hi) / 2
    R.hexagon(m, f'seg{i}_band', .44, mid - .03, mid + .03, rotor)
    return grp


def ammo_item(m):
    """Item: one big-calibre round with its link (item-local 0..1 block, drawn at item size, not scaled)."""
    g = m.group('giant_ammo')
    box_ = lambda *a, **k: R.box(m, *a, **k)
    box_('gammo_case', (.33, .24, .06), (.67, .58, .62), g, 'brass')
    box_('gammo_rim', (.31, .22, .04), (.69, .60, .08), g, 'brass')
    tip = [(x, y, z) for z, r in [(.62, .17), (.95, .035)] for x, y in [(.5 - r, .41 - r), (.5 + r, .41 - r), (.5 + r, .41 + r), (.5 - r, .41 + r)]]
    R.vmesh(m, 'gammo_tip', tip, [[3, 2, 1, 0], [4, 5, 6, 7], [0, 1, 5, 4], [1, 2, 6, 5], [2, 3, 7, 6], [3, 0, 4, 7]], g, 'tip')
    box_('gammo_band', (.32, .23, .55), (.68, .59, .60), g, 'link')          # driving band
    box_('gammo_link', (.28, .19, .24), (.72, .63, .34), g, 'link')          # belt link clip
    return g


def model(n=N):
    R.DRUM_END = 1.5                     # full 3-block drum (normal: 1.32, set by the CBC turntable at 60 deg)
    m = ScaledModel(K, (0, AXG, 0))
    m.atlas = R.Atlas()
    gun = m.group('gun', origin=(0, AXG, 0))
    R.receiver(m, gun)
    R.drum(m, gun)
    for i in range(n):
        segment(m, gun, i)
    R.muzzle(m, gun, n)
    m.pivot = np.zeros(3)
    R.belt_link_model(m)                 # 3x link: round 0.78 long, 0.30 thick
    m.k = 1.0
    ammo_item(m)
    return m


# ---------------------------------------------------------------- animation (no yaw/pitch groups: no mount this round)
def motion(d, demo_len=10.0):
    clip = s.rig.clip
    rot = R.rotor_names(d)
    hide = {'lamp_glow': {'scale': [(0, [.001] * 3)]}}
    scale_keys = lambda keys: [(t, [v[0] * K, v[1] * K, v[2] * K]) for t, v in keys]
    spin = {r: {'rotation': [(0, [0, 0, 0]), (5, [0, 0, 5 * R.SPIN_DEG_S])]} for r in rot}
    feed = {f'round_{i:02d}': {'position': scale_keys(R.belt_keys(lambda t: 6 * R.FEED_PITCH * t * R.SPIN_DEG_S / 360, [0, 5], i))}
            for i in range(R.BELT_ROUNDS)}
    clip(d, 'fire', 5, {**spin, **feed, **hide})['loop'] = 'loop'
    up = [(0, 1, 0, R.SPIN_DEG_S)]
    clip(d, 'spin_up', 1, {**{r: {'rotation': [(t, [0, 0, R.profile(t, up)]) for t in np.linspace(0, 1, 11)]} for r in rot}, **hide})
    clip(d, 'jam_clear', 2, {'clear_lever': {'rotation': [(0, [0, 0, 0]), (.5, [-40, 0, 0]), (1, [0, 0, 0]), (1.5, [-40, 0, 0]), (2, [0, 0, 0])]},
                             'lamp_glow': {'scale': [(0, [1] * 3), (2, [1] * 3)]}})['loop'] = 'loop'
    phases = [(1.5, 2.5, 0, R.SPIN_DEG_S), (2.5, 5.5, R.SPIN_DEG_S, R.SPIN_DEG_S), (5.5, 5.75, R.SPIN_DEG_S, 0)]
    total = R.profile(10, phases)
    extra = (1800 - total % 1800) % 1800
    phases.append((6.5, 8.5, extra / 2, extra / 2))
    times = np.round(np.arange(0, demo_len + 1e-9, .05), 3)
    channels = {r: {'rotation': [(float(t), [0, 0, R.profile(t, phases)]) for t in times]} for r in rot}
    for i in range(R.BELT_ROUNDS):
        channels[f'round_{i:02d}'] = {'position': scale_keys(R.belt_keys(lambda t: R.profile(t, phases) / 360 * 6 * R.FEED_PITCH, [0, demo_len], i))}
    channels['clear_lever'] = {'rotation': [(0, [0, 0, 0]), (6.0, [0, 0, 0]), (6.5, [-40, 0, 0]), (7.0, [0, 0, 0]), (7.5, [-40, 0, 0]), (8.0, [0, 0, 0]), (10, [0, 0, 0])]}
    channels['lamp_glow'] = {'scale': [(0, [.001] * 3), (5.49, [.001] * 3), (5.5, [1] * 3), (8.5, [1] * 3), (8.51, [.001] * 3), (10, [.001] * 3)]}
    a = clip(d, 'demonstration', demo_len, channels)
    a['loop'] = 'loop'
    return a


# ---------------------------------------------------------------- validation
def validate(d, n):
    rep = {}
    rest = {e['name']: e for e in s.scene(d)}
    pairs = [('receiver_lid', 'receiver_case'), ('drum_front_ring', 'receiver_case'), ('drum_shell', 'drum_front_ring'), ('drum_rear_cone', 'drum_shell'),
             ('drum_rear_ring', 'drum_rear_cone'), ('conveyor_end_cap', 'conveyor_housing'), ('loading_door', 'drum_rear_ring'), ('door_hinge', 'loading_door'),
             ('door_handle', 'loading_door'), ('conveyor_housing', 'drum_shell'), ('conveyor_housing', 'chute_floor'), ('chute_floor', 'receiver_lid'),
             ('feeder_housing', 'receiver_lid'), ('chute_wall_l', 'chute_floor'), ('chute_wall_r', 'chute_floor'), ('drive_motor', 'receiver_lid'),
             ('motor_end_cap', 'drive_motor'), ('gear_case', 'drive_motor'), ('gear_case', 'rotor_bearing'), ('power_elbow', 'drive_motor'),
             ('power_conduit', 'power_elbow'), ('power_conduit', 'trunnion_cap_1'), ('trunnion_cap_1', 'receiver_case'), ('trunnion_cap_-1', 'receiver_case'),
             ('rotor_bearing', 'receiver_case'), ('rotor_flange', 'rotor_bearing'), ('eject_chute', 'receiver_case'), ('lever_base', 'receiver_lid'),
             ('lever_arm', 'lever_base'), ('lever_grip', 'lever_arm'), ('lamp_base', 'drive_motor'), ('lamp_lens', 'lamp_base'), ('gauge_case', 'drum_shell'),
             ('belt_inlet', 'drum_shell'), ('belt_inlet_lip', 'belt_inlet'), ('gauge_face', 'gauge_case'), ('seg0_barrel_0', 'rotor_flange'),
             ('muzzle_clamp', 'muz_barrel_0')]
    for i in range(n):
        pairs += [(f'seg{i}_clamp', f'seg{i}_barrel_2'), (f'seg{i}_band', f'seg{i}_barrel_2'),
                  (f'seg{i}_barrel_4', f'seg{i + 1}_barrel_4' if i + 1 < n else 'muz_barrel_4')]
    bad = [p for p in pairs if not R.touching(R.aabb(rest[p[0]]), R.aabb(rest[p[1]]))]
    assert not bad, bad
    rep['contacts_checked'] = len(pairs)
    weapon = [e for e in s.scene(d) if e['name'] in rest and not e['name'].startswith(('blink_', 'gammo_'))]
    pts = np.concatenate([e['_points'] for e in weapon]) / 16
    rep['bounds_blocks'] = [pts.min(0).round(3).tolist(), pts.max(0).round(3).tolist()]
    rep['size_blocks'] = (pts.max(0) - pts.min(0)).round(3).tolist()
    rep['half_width_blocks'] = round(float(abs(pts[:, 0]).max()), 3)
    assert rep['half_width_blocks'] <= 1.5 + 1e-6
    core = [e for e in weapon if not e['name'].startswith(('drive_motor', 'motor_end', 'lamp', 'lever', 'gear_case', 'feeder', 'chute', 'power', 'round_', 'eject'))]
    cp = np.concatenate([e['_points'] for e in core]) / 16
    rep['core_cross_section_y'] = [round(float(cp[:, 1].min()), 3), round(float(cp[:, 1].max()), 3)]
    rep['top_fittings_above_3x3_blocks'] = round(float(pts[:, 1].max() - (AXG + 1.5)), 3)
    for a in d['animations']:
        if a.get('loop') == 'loop':
            s0 = {e['name']: e['_points'] for e in s.scene(d, a, 0)}
            s1 = {e['name']: e['_points'] for e in s.scene(d, a, a['length'])}
            moved = [k for k in s0 if not np.allclose(s0[k], s1[k], atol=1e-3)]
            assert not moved, (a['name'], moved[:5])
    demo = next(a for a in d['animations'] if a['name'] == 'demonstration')
    worst = 0.0
    for t in np.linspace(0, demo['length'], 41):
        sc = {e['name']: e['_points'] for e in s.scene(d, demo, t)}
        for k in range(6):
            chain = [f'seg{i}_barrel_{k}' for i in range(n)] + [f'muz_barrel_{k}']
            for a_, b_ in zip(chain, chain[1:]):
                pa = sc[a_][np.argsort(sc[a_][:, 2])[:4]]
                pb = sc[b_][np.argsort(sc[b_][:, 2])[-4:]]
                worst = max(worst, float(np.abs(np.sort(pa[:, :2], axis=0) - np.sort(pb[:, :2], axis=0)).max()) / 16)
    rep['barrel_seam_max_offset_blocks'] = round(worst, 5)
    assert worst < 1e-3, worst
    fire = next(a for a in d['animations'] if a['name'] == 'fire')
    g = lambda v, c=0.0: c + (v - c) * K
    for t in np.linspace(0, 5, 51):
        for name, p in {e['name']: e['_points'] / 16 for e in s.scene(d, fire, t)}.items():
            if name.startswith('round_') and name.endswith('_case'):
                lo, hi = p.min(0), p.max(0)
                assert lo[2] >= g(-.38) - 1e-6 and hi[2] <= g(R.DRUM_END - .24) + 1e-6, ('round outside chute+housings', name, t)
                assert lo[0] >= g(-.46) - 1e-6 and hi[0] <= g(-.10) + 1e-6, (name, t)
                assert lo[1] >= g(3.045, AXG) - 1e-6, (name, t)
    rep['feed_rounds_stay_in_chute'] = True
    rep['parts'] = len([e for e in weapon if not e['name'].startswith('round_')])
    rep['clips'] = [a['name'] for a in d['animations']]
    return rep


# ---------------------------------------------------------------- big outlet on the ammo box (2x2 box tops)
QUAD = {'nw': (0, 0), 'ne': (1, 0), 'sw': (0, 1), 'se': (1, 1)}       # (x, z) quarter of the 2x2 outlet


def port_big_scene(m, corner):
    """Render dicts: the 32x32 outlet texture laid over the 2x2 box tops whose min corner (mounted coords) is `corner`."""
    u0, v0, _, _ = m.atlas.tile('crate_port', 32, 32)
    res = []
    for q, (qx, qz) in QUAD.items():
        x, y, z = corner[0] + qx, corner[1], corner[2] + qz
        lo, hi = np.array([x, y, z]) * 16, np.array([x + 1, y + R.OVER * 1.5, z + 1]) * 16
        pts = np.array([[lo[0], lo[1], lo[2]], [hi[0], lo[1], lo[2]], [hi[0], hi[1], lo[2]], [lo[0], hi[1], lo[2]],
                        [lo[0], lo[1], hi[2]], [hi[0], lo[1], hi[2]], [hi[0], hi[1], hi[2]], [lo[0], hi[1], hi[2]]], float)
        res.append(dict(name=f'crate_port_big_{q}', _points=pts, faces={'up': [u0 + 16 * qx, v0 + 16 * qz, u0 + 16 * qx + 16, v0 + 16 * qz + 16]},
                        group='visual', face_indices={'up': s.core.FACES['up']}))
    return res


def export_port_big_json(m):
    """Art handoff for the big outlet: 32x32 texture + four quarter models + the multipart lines to add (proposal: a new
    `big_port` property none/nw/ne/sw/se on rotary_ammo_box; the existing six connections + `port` stay as they are)."""
    root = OUT / 'game_json'
    tex_dir, mod_dir = root / 'textures/block/rotary_ammo_box', root / 'models/block/rotary_ammo_box'
    tex_dir.mkdir(parents=True, exist_ok=True)
    mod_dir.mkdir(parents=True, exist_ok=True)
    u, v, _, _ = m.atlas.tile('crate_port', 32, 32)
    m.atlas.image.crop((u, v, u + 32, v + 32)).save(tex_dir / 'port_big.png')
    lines = []
    for q, (qx, qz) in QUAD.items():
        model_ = {'textures': {'particle': 'radaraddon:block/rotary_ammo_box/side', 'port_big': 'radaraddon:block/rotary_ammo_box/port_big'},
                  'render_type': 'minecraft:cutout',
                  'elements': [{'from': [0, 16, 0], 'to': [16, 16 + round(R.OVER * 1.5 * 16, 4), 16],
                                'faces': {'up': {'uv': [8 * qx, 8 * qz, 8 * qx + 8, 8 * qz + 8], 'texture': '#port_big', 'cullface': 'up'}}}]}
        (mod_dir / f'port_big_{q}.json').write_text(json.dumps(model_, indent=1), encoding='utf-8')
        lines.append({'when': {'up': 'false', 'big_port': q}, 'apply': {'model': f'radaraddon:block/rotary_ammo_box/port_big_{q}'}})
    (root / 'blockstate_multipart_additions.json').write_text(json.dumps({
        'note': 'PROPOSAL, art only: append these entries to blockstates/rotary_ammo_box.json multipart and add property big_port '
                '(none/nw/ne/sw/se). The game picks a 2x2 of exposed tops in the group nearest the giant gun and sets the four quarters.',
        'multipart_additions': lines}, ensure_ascii=False, indent=1), encoding='utf-8')
    return len(lines)


# ---------------------------------------------------------------- exports
MODULE_DELTA = {'receiver_module': [1.5, -(AXG - 1.5), 1.5], 'drum_module': [1.5, -(AXG - 1.5), -1.5]}


def export(m, full, d):
    groups = {g['name']: g for g in s.rig.groups(d['outliner'])}
    ids_of = lambda grp: {c for g in s.rig.groups([grp]) for c in g['children'] if isinstance(c, str)}
    moving = {'receiver_module': ['rotor_receiver', 'feed_belt', 'clear_lever', 'lamp_glow'], 'drum_module': ['gauge_needle'],
              'barrel_module_0': ['rotor_segment_0'], 'muzzle_module': ['rotor_muzzle']}
    deltas = dict(MODULE_DELTA, barrel_module_0=[1.5, -(AXG - 1.5), 4.5], muzzle_module=[1.5, -(AXG - 1.5), 4.5 + 3 * N])
    files = {'receiver_module': 'receiver', 'drum_module': 'drum', 'barrel_module_0': 'barrel', 'muzzle_module': 'muzzle'}
    layout = {}
    tex = 'giant_rotary_cannon'
    for gname, short in files.items():
        root = groups[gname]
        all_ids, mov_ids = ids_of(root), set()
        for mv in moving[gname]:
            sub = R.subset(d, lambda e, ids=ids_of(groups[mv]): e['uuid'] in ids)
            sub['animations'] = []
            R.obj(R.translated(sub, deltas[gname]), f'giant_{short}_{mv}', tex)
            mov_ids |= ids_of(groups[mv])
            pivot = (np.array(groups[mv]['origin']) / 16 + deltas[gname]).round(5).tolist()
            layout.setdefault(short, {}).setdefault('moving', {})[mv] = {'obj': f'giant_{short}_{mv}.obj', 'pivot_module_local': pivot}
        static = R.translated(R.subset(d, lambda e: e['uuid'] in all_ids - mov_ids), deltas[gname])
        R.obj(static, f'giant_{short}_static', tex)
        whole = R.translated(R.subset(d, lambda e: e['uuid'] in all_ids and e['name'] != 'lamp_lit'), deltas[gname])
        pts = np.concatenate([e['_points'] for e in s.scene(whole)]) / 16
        layout[short].update({'static': f'giant_{short}_static.obj', 'translation_blocks': deltas[gname],
                              'bounds_module_local': [pts.min(0).round(3).tolist(), pts.max(0).round(3).tolist()], 'parts': len(whole['elements'])})
    for root, name in [('giant_ammo', 'giant_ammo_item'), ('belt_link', 'giant_belt_link')]:
        part = R.only(full, (root,))
        R.obj(part, name, tex)
        R.save(m, part, name)
    n_port = export_port_big_json(m)
    inlet = {e['name']: e['_points'] / 16 for e in s.scene(R.translated(d, deltas['drum_module']))}
    (OUT / 'giant_modular_layout.json').write_text(json.dumps({
        'status': 'ART ONLY (ROT-2a). No mount, registration, assembly, feed, firing or heat in the game yet.',
        'scale': 'ROT-1 x3: cross-section 3x3 blocks; drive motor, lamp and feed chute stand above the 3x3 like the normal gun\'s do above its block',
        'axis': 'forward -Z; bore axis through the centre block of each 3x3x3 module',
        'chain_rear_to_front': ['drum (closed end, 3 blocks)', 'receiver (trunnion module, 3x3x3)', 'barrel segment x N (3 blocks each, repeatable)', 'muzzle (open end, 3 blocks)'],
        'module_local': 'each OBJ is in its own 3x3x3 module frame (0..3), pivot (1.5,1.5,1.5) = bore axis',
        'rotor': 'all rotor_* parts turn together about the bore axis; six barrels',
        'feed_belt': f'{R.BELT_ROUNDS} big rounds in the chute, pitch {FEED_PITCH:.2f}; wrap points hidden in the feeder and drum housings as on ROT-1',
        'fire_point': {'offset_from_bore_axis_blocks': [FIRE_POINT[0], round(FIRE_POINT[1], 4)],
                       'muzzle_module_local_front': [1.5 + FIRE_POINT[0], round(1.5 + FIRE_POINT[1], 4), 0.0]},
        'ammo': {'round': 'case 0.78 long, 0.30 thick (ROT-1 round x3); item giant_ammo_item.obj (one round + link, item-local 0..1)',
                 'ground_belt_link': f'giant_belt_link.obj (round axis = local X, travel = local Z, centred), one link every {FEED_PITCH:.2f} block',
                 'ammo_box': f'same rotary_ammo_box block; a 2x2 big outlet ({n_port} quarter models, game_json/) instead of the 1-block port',
                 'drum_inlet_mouth_drum_module_local': inlet['belt_inlet_lip'].mean(0).round(4).tolist()},
        'mount': 'not modelled this round (user 11-17: gun body only). Trunnion caps on both sides are the future mount interface.',
        'modules': layout,
        'textures': {'base': 'giant_rotary_cannon.png (2048, 16 texels/block)', 'heat_warm': 'giant_rotary_cannon_heat_warm.png',
                     'heat_hot': 'giant_rotary_cannon_heat_hot.png', 'emissive': 'giant_rotary_cannon_emissive.png (lamp only)'}},
        ensure_ascii=False, indent=2), encoding='utf-8')


# ---------------------------------------------------------------- previews
LIFT = 2.0                                # previews: gun pivot raised as if on a 2-block mount (mount not modelled)


def bg_of(im):
    """The renderer's sky gradient for an image of this size (for compositing separately rendered scenes)."""
    w, h = im.size
    yy = np.arange(h)[:, None]
    g = np.stack([220 - (12 * yy // h), 227 - (12 * yy // h), 230 - (12 * yy // h)], axis=-1) + np.zeros((1, w, 1), int)
    return g.astype('uint8')


def composite(images):
    base = np.asarray(images[0].convert('RGB')).copy()
    bg = bg_of(images[0])
    for im in images[1:]:
        a = np.asarray(im.convert('RGB'))
        fg = np.any(a != bg, axis=-1)
        base[fg] = a[fg]
    return Image.fromarray(base)


def placeholder(m, lo, hi, name, style='steel'):
    """Untextured-looking stand-in box (render dict) mapped to one painted tile."""
    u, v, U, V = m.atlas.tile(style, 16, 16)
    lo, hi = np.array(lo) * 16, np.array(hi) * 16
    pts = np.array([[lo[0], lo[1], lo[2]], [hi[0], lo[1], lo[2]], [hi[0], hi[1], lo[2]], [lo[0], hi[1], lo[2]],
                    [lo[0], lo[1], hi[2]], [hi[0], lo[1], hi[2]], [hi[0], hi[1], hi[2]], [lo[0], hi[1], hi[2]]], float)
    return dict(name=name, _points=pts, faces={f: [u, v, U, V] for f in R.DIRS}, group='visual', face_indices=dict(s.core.FACES))


def mannequin(m, x, z):
    """1.8-block human-height reference (plain grey blocks)."""
    return [placeholder(m, (x - .3, 0, z - .15), (x + .3, .75, z + .15), 'ref_legs', 'iron'),
            placeholder(m, (x - .3, .75, z - .15), (x + .3, 1.4, z + .15), 'ref_body', 'iron'),
            placeholder(m, (x - .25, 1.4, z - .25), (x + .25, 1.8, z + .25), 'ref_head', 'steel')]


def lifted(d, dy=LIFT):
    return R.translated(d, [0, dy, 0])


def previews(m, full, d, heat, quick):
    tex = m.atlas.image
    gun = lifted(d)
    stand = [placeholder(m, (-1.5, 0, -1.5), (1.5, AXG + LIFT - 1.56, 1.5), 'stand_placeholder', 'iron')]
    boxes = [(x, y, z) for x in (-6, -5, -4) for y in (0, 1) for z in (2, 3)]
    crates = R.crate_scene(m, boxes, (99, 99, 99)) + port_big_scene(m, (-5, 2, 2))
    # Belt from the big outlet to the drum inlet (same curve rule as ROT-1, giant links at 0.39 pitch).
    sc = s.scene(gun)
    p3, out = R.inlet_mouth(sc)
    p0 = np.array([-4.0, 2.03, 3.0])                     # big outlet centre, belt leaves straight up
    pts, arc = R.belt_path(p0, p3, out, R.keepout(sc))
    belt = R.belt_boxes(R.link_scene(full), R.belt_frames(pts, arc, 0.0, FEED_PITCH))
    world = crates + belt + stand
    R.caption(R.render(gun, tex, [1, .55, -1.2], (1400, 900), extra=stand), '巨型转管机炮（3×3 截面）',
              'ROT-1 原样放大 3 倍 · 贴图仍是每格 16 像素（2048 图集）· 炮管段每节 3 格 · 灰色立柱只是占位，炮座下一轮再做').save(OUT / 'preview.png')
    R.caption(R.render(gun, tex, [-1.0, .62, .55], (1400, 900), extra=world), '大口径专用弹 · 同款弹药箱',
              '多方块弹药箱顶上开 2×2 大出弹口；弹链节距 0.39 格，弹壳长 0.78、粗 0.30；接弹鼓左下进弹口').save(OUT / 'preview_feed.png')
    sheet = Image.new('RGB', (1600, 1320))
    for i, (view, title, sub) in enumerate([([0, .001, -1], '正面', '六管 + 炮口六角箍'), ([1, .001, 0], '右侧', '驱动电机 / 齿轮箱 / 电缆进右耳轴'),
                                             ([-1, .001, 0], '左侧', '供弹槽 / 余弹表 / 进弹口'), ([.6, .9, 1], '后上方', '装弹门 / 输弹罩 / 解卡拨杆 / 警示灯')]):
        sheet.paste(R.caption(R.render(d, tex, view, (800, 580)), title, sub), ((i % 2) * 800, (i // 2) * 660))
    sheet.save(OUT / 'multiview.png')
    rec = R.subset(d, lambda e: not e['name'].startswith(('seg', 'muz')) and e['name'] != 'lamp_lit')
    R.caption(R.render(rec, tex, [-.9, .9, .5], (1200, 800)), '机匣与供弹（巨型）',
              '同 ROT-1 结构：输弹罩 → 敞口供弹槽 → 供弹口；顶部电机 → 齿轮箱；解卡拨杆 + 警示灯；大面上的螺栓、焊缝按像素画，不是放大的像素').save(OUT / 'receiver_detail.png')
    row = Image.new('RGB', (1800, 520))
    for i, (h, title) in enumerate([(0, '冷'), (.5, '连射发热'), (1, '过热卡壳')]):
        im = R.render_fx(d, tex, [1, .55, -1.1], (600, 440), heat=h, hot_image=heat['heat_hot'])
        row.paste(R.caption(im, title, '只有炮管与管口换色'), (i * 600, 0))
    row.save(OUT / 'heat_states.png')
    # Scale: normal ROT-1 on its CBC mount, the giant (raised on the placeholder), a 1.8-block human reference.
    R.DRUM_END = 1.32
    nm = R.model(R.N_DEFAULT)
    R.DRUM_END = 1.5
    nd = R.translated(R.only(copy.deepcopy(nm.data('normal')), R.GUN_ROOTS), [5.0, 0, -1.0])
    ref = mannequin(m, 3.2, -1.0)
    allpts = np.concatenate([e['_points'] for e in s.scene(gun) + stand + ref + s.scene(nd)])
    view = [1, .35, -1.0]
    a = R.render(gun, tex, view, (1600, 760), extra=stand + ref, bounds=allpts)
    b = R.render(nd, nm.atlas.image, view, (1600, 760), bounds=allpts)
    R.caption(composite([a, b]), '尺寸对比', '左前：普通版在 CBC 炮座上 · 中：1.8 格高的人形参照 · 右后：巨型版（3×3 截面，约 15 格长，灰色立柱只是占位）').save(OUT / 'scale_comparison.png')
    items = Image.new('RGB', (1280, 560))
    items.paste(R.caption(R.render(R.only(full, ('giant_ammo',)), tex, [1, .8, -1.1], (640, 480)), '大口径专用弹（物品）', '一发弹 + 链节 · 黄铜弹壳 + 钢弹头 + 弹带'), (0, 0))
    items.paste(R.caption(R.render(R.only(full, ('belt_link',)), tex, [1, .8, -1.1], (640, 480)), '弹链节（地面弹链用）', '普通版的 3 倍：弹壳 0.78 × 0.30 格'), (640, 0))
    items.save(OUT / 'ammo_item_and_link.png')
    R.caption(R.render(crates, tex, [1, .8, -1.1], (1000, 700)), '弹药箱 · 2×2 大出弹口', '同一个多方块弹药箱；巨型炮用顶上 2×2 的大出弹口（4 块各画四分之一）').save(OUT / 'ammo_box_big_port.png')
    if quick:
        return
    demo = next(x for x in d['animations'] if x['name'] == 'demonstration')
    times = np.arange(0, 10, .2)
    bounds = np.concatenate([e['_points'] for e in s.scene(d)])
    frames = []
    for t in times:
        state = '待机' if t < 1.5 else '电机预转' if t < 2.5 else '射击（炮管发热，供弹槽里的大口径弹往前走）' if t < 5.5 else '过热卡壳：转管停住、警示灯亮、拨杆解卡' if t < 8.5 else '复位'
        im = R.render_fx(d, tex, [-.55, .5, -1.0], (1000, 600), demo, t, bounds=bounds, heat=R.heat_at(t), hot_image=heat['heat_hot'])
        frames.append(R.caption(im, '巨型转管机炮 · 动作演示', state))
    frames[0].save(OUT / 'animation.gif', save_all=True, append_images=frames[1:], duration=200, loop=0, optimize=True)
    contact = Image.new('RGB', (1500, 680))
    for i, k in enumerate([3, 11, 18, 27, 36, 47]):
        contact.paste(frames[k].resize((500, 340)), ((i % 3) * 500, (i // 3) * 340))
    contact.save(OUT / 'animation_contact_sheet.png')


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    quick = '--quick' in sys.argv
    m = model()
    full = copy.deepcopy(m.data('giant_rotary_cannon'))
    d = R.only(full, ('gun',))
    motion(d)
    R.check_uv(d)
    report = validate(d, N)
    m.atlas.image.save(OUT / 'giant_rotary_cannon.png')
    heat = R.heat_textures(m.atlas)
    heat['heat_warm'].save(OUT / 'giant_rotary_cannon_heat_warm.png')
    heat['heat_hot'].save(OUT / 'giant_rotary_cannon_heat_hot.png')
    R.mask(m.atlas, ('lamp_lit',)).save(OUT / 'giant_rotary_cannon_emissive.png')
    R.save(m, d, 'giant_rotary_cannon')
    export(m, full, d)
    (OUT / 'validation.json').write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps(report, ensure_ascii=False))
    previews(m, full, d, heat, quick)
    print('ASSETS', OUT)


if __name__ == '__main__':
    main()
