"""LZ-1 assets and source contracts (pure Python, reads the repository):
- art copied unchanged (textures byte-equal to the art PNGs; meshes = the art OBJ split by Blockbench bone, every triangle once);
- BeamPdGeometry pivots / hinges / emitter = the bbmodel group origins / 16; door angle, deploy / stow / glow / scan timings
  and angles = animations.json; renderer chain signs as the art (left door +105, right -105 about +Y);
- kill model anchored on the CIWS source (hit counts, bomb test); weather 0.5 / 0.25 and the lance's 0.75 / 0.5 untouched;
- registry ids new and appended only, resources present (blockstate, models, loot, recipe, lang, pickaxe tag);
- no new packet / channel, no new sound event (sounds reuse the light lance's registered events), top-level classes only.
Each mutant (a text change in a production file) must fail. Run: python tools/ai/test_beam_pd_assets.py
"""
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / 'src/main/java/com/yourname/radaraddon'
RES = ROOT / 'src/main/resources'
ART = ROOT / 'docs/ai/assets/compact_laser_20261105'
sys.path.insert(0, str(Path(__file__).resolve().parent))
import import_beam_pd as imp  # noqa: E402


class Fail(Exception):
    pass


def check(ok, msg):
    if not ok:
        raise Fail(msg)


def num(src, name):
    m = re.search(r'\b' + name + r'\s*=\s*([-0-9.]+)', src)
    check(m is not None, 'constant ' + name)
    return float(m.group(1))


FILES = {
    'geo': J / 'beampd/BeamPdGeometry.java', 'tun': J / 'beampd/BeamPdTuning.java', 'ren': J / 'beampd/client/BeamPdRenderer.java',
    'turn': J / 'beampd/client/BeamPdTurn.java', 'kill': J / 'beampd/BeamPdKill.java', 'ciws': J / 'block/entity/CiwsBlockEntity.java',
    'crc': J / 'combat/CombatRangeConfig.java', 'wm': J / 'beam/BeamWeatherMath.java', 'reg': J / 'beampd/BeamPdRegistry.java',
    'beams': J / 'beampd/client/BeamPdBeams.java', 'mod': J / 'RadarAddonMod.java', 'be': J / 'beampd/BeamPdBlockEntity.java',
}


def run(src):
    bb = json.loads((ART / 'compact_laser.bbmodel').read_text(encoding='utf-8'))
    anim = json.loads((ART / 'animations.json').read_text(encoding='utf-8'))
    # ---- art copied unchanged, meshes = art OBJ by bone
    for part in imp.PARTS:
        check((RES / f'assets/radaraddon/textures/sam/{part}.png').read_bytes() == (ART / 'compact_laser.png').read_bytes(), part + ' texture = art')
    check((RES / 'assets/radaraddon/textures/sam/beam_pd_emissive.png').read_bytes() == (ART / 'compact_laser_emissive.png').read_bytes(), 'emissive = art')
    of = imp.bones(bb)
    objs = imp.objects((ART / 'compact_laser.obj').read_text(encoding='utf-8'))
    total = 0
    for part, (bone, origin) in imp.PARTS.items():
        q = json.loads((RES / f'assets/radaraddon/sam_models/{part}.json').read_text(encoding='utf-8'))['nodes'][0]['q']
        want = [imp.quad(t, origin) for n, tris in objs.items() if of[n] == bone for t in tris]
        check(q == want, part + ' mesh = art OBJ triangles of bone ' + bone + ' in its frame')
        total += len(q)
    check(total == sum(len(t) for t in objs.values()), 'every art triangle drawn once')
    check(len(bb['elements']) == 56, 'art v2 (56 elements)')
    # ---- pivots / hinges / emitter = bbmodel group origins / 16
    groups = {}

    def walk(children):
        for c in children:
            if isinstance(c, dict):
                groups[c['name']] = [v / 16 for v in c['origin']]
                walk(c['children'])
    walk(bb['outliner'])
    g = src['geo']
    piv = num(g, 'PIVOT_Y')
    check(abs(piv - groups['pitch'][1]) < 1e-9 and imp.PIVOT[1] == piv, 'pitch pivot')
    check(abs(num(g, 'HINGE_X') - groups['shutter_right'][0]) < 1e-9 and abs(-num(g, 'HINGE_X') - groups['shutter_left'][0]) < 1e-9, 'hinge x')
    check(abs(num(g, 'HINGE_Z') - groups['shutter_left'][2]) < 1e-9, 'hinge z')
    check('HINGE_Y = 1.55 - PIVOT_Y' in g and abs(1.55 - groups['shutter_left'][1]) < 1e-9, 'hinge y')
    check('EMIT_Y = 1.55 - PIVOT_Y' in g and abs(num(g, 'EMIT_Z') - groups['emitter_glow'][2]) < 1e-9 and abs(1.55 - groups['emitter_glow'][1]) < 1e-9, 'emitter')
    # ---- animation numbers
    clips = {a['name']: a for a in anim['animations']}

    def keys(clip, bone, channel):
        for a in clips[clip]['animators'].values():
            if a['name'] == bone:
                return [(k['time'], k['data_points'][0]) for k in a['keyframes'] if k['channel'] == channel]
        return []
    t = src['tun']
    check(round(clips['deploy']['length'] * 20) == num(t, 'DEPLOY_TICKS'), 'deploy 0.7 s')
    check(round(clips['stow']['length'] * 20) == num(t, 'STOW_TICKS'), 'stow 1 s')
    glow = keys('track_fire', 'emitter_glow', 'scale')
    check(round(glow[1][0] * 20) == num(t, 'GLOW_TICKS') and glow[1][1]['x'] == 1 and glow[0][1]['x'] == 0.001, 'glow 0.2 s')
    open_l = keys('deploy', 'shutter_left', 'rotation')[-1][1]['y']
    open_r = keys('deploy', 'shutter_right', 'rotation')[-1][1]['y']
    check(abs(open_l) == num(g, 'DOOR_OPEN_DEG') and open_l == -open_r, 'door angle 105')
    # Blockbench stores the build script's +105 (left) as -105: the game's right-hand +Y turn for the left door is +105.
    check(open_l < 0 and 'p.mulPose(Axis.YP.rotationDegrees(-side * BeamPdGeometry.DOOR_OPEN_DEG * open));' in src['ren']
          and 'side < 0 ? "beam_pd_door_l" : "beam_pd_door_r"' in src['ren'], 'door signs (left +105, right -105)')
    scan_y = [k[1]['y'] for k in keys('scan', 'yaw', 'rotation')]
    scan_p = [abs(k[1]['x']) for k in keys('scan', 'pitch', 'rotation')]
    check(clips['scan']['length'] * 20 == num(src['turn'], 'SCAN_TICKS') and max(scan_y) == 45 and min(scan_y) == -45, 'scan 6 s, yaw +-45')
    check('return new float[]{-45f + 90f * tri, 5f + 13f * tri};' in src['turn'] and min(scan_p) == 5 and max(scan_p) == 18, 'scan pitch 5..18')
    check('p.mulPose(Axis.XP.rotationDegrees(s[1]));' in src['ren'] and 'p.translate(0, BeamPdGeometry.PIVOT_Y, 0);' in src['ren'], 'pitch chain as SeaRAM')
    # ---- CIWS anchor and weather
    for k, c in (('NEED_MISSILE', 'CIWS_HITS_MISSILE'), ('NEED_SHELL', 'CIWS_HITS_SHELL'), ('NEED_BOMB', 'CIWS_HITS_BOMB')):
        check(num(t, k) == num(src['crc'], c), k + ' = ' + c)
    ciws_bomb = src['ciws'][src['ciws'].index('private static boolean isBombThreat'):]
    ciws_bomb = ciws_bomb[:ciws_bomb.index('\n    }')]
    check('(n.contains("bomb") || n.contains("jdam") || n.contains("highresistance")) && !n.contains("cruise")' in src['kill']
          and 'n.contains("bomb") || n.contains("jdam") || n.contains("highresistance"))\n                && !n.contains("cruise")' in ciws_bomb, 'bomb test = CIWS')
    check('RAIN = 0.5, THUNDER = 0.25;' in t and 'RAIN = 0.75;' in src['wm'] and 'THUNDER = 0.5;' in src['wm'], 'weather numbers (lance untouched)')
    check('BeamWeather.factor(sl, pos, BeamPdTuning.RAIN, BeamPdTuning.THUNDER)' in src['be'], 'turret uses the shared weather rule with its own numbers')
    # ---- registry / resources
    r = src['reg']
    for reg in ('BLOCKS.register("beam_pd"', 'ITEMS.register("beam_pd"', 'BES.register("beam_pd"', 'MENUS.register("beam_pd"'):
        check(reg in r, reg)
    check('com.yourname.radaraddon.beampd.BeamPdRegistry.register(bus);' in src['mod'], 'registered on the mod bus')
    # The id is new and owned by beampd alone (was: absent on origin/integrate, which fails once LZ-1 is merged).
    owners = subprocess.run(['git', '-C', str(ROOT), 'grep', '-l', 'register("beam_pd"', 'HEAD', '--', 'src/main/java'],
                            capture_output=True, text=True).stdout.split()
    check(owners and all('/beampd/' in o for o in owners), 'beam_pd is registered only by the beampd package ' + str(owners))
    a = RES / 'assets/radaraddon'
    for f in [a / 'blockstates/beam_pd.json', a / 'models/block/beam_pd.json', a / 'models/item/beam_pd.json',
              RES / 'data/radaraddon/loot_tables/blocks/beam_pd.json', RES / 'data/radaraddon/recipes/beam_pd.json']:
        check(f.is_file(), str(f))
    for lang in ('zh_cn', 'en_us'):
        d = json.loads((a / f'lang/{lang}.json').read_text(encoding='utf-8'))
        check('block.radaraddon.beam_pd' in d and 'block.radaraddon.beam_pd.tooltip' in d, lang)
    check('radaraddon:beam_pd' in json.loads((RES / 'data/minecraft/tags/blocks/mineable/pickaxe.json').read_text())['values'], 'pickaxe tag')
    # ---- no new packet / sound, sounds exist, top-level classes
    pd = {p: p.read_text(encoding='utf-8') for p in (J / 'beampd').rglob('*.java')}
    allpd = '\n'.join(pd.values())
    check('SimpleChannel' not in allpd and 'registerMessage' not in allpd and 'SOUND_EVENTS' not in allpd and 'createVariableRangeEvent' not in allpd,
          'no packet / channel / sound registration')
    sounds = json.loads((a / 'sounds.json').read_text(encoding='utf-8'))
    for k in ('SND_FIRE_START', 'SND_FIRE_LOOP', 'SND_STOP', 'SND_IMPACT'):
        check('LanceRegistry.' + k in src['beams'], 'uses ' + k)
    for n in ('light_lance_fire_start', 'light_lance_fire_loop', 'light_lance_stop', 'light_lance_impact'):
        check(n in sounds, 'sound ' + n)
    for p, s in pd.items():
        tops = re.findall(r'^(?:public |final |abstract )*(?:class|interface|enum|record) ', s, re.M)
        inner = re.findall(r'^[ \t]+(?:public |private |protected |static |final )*(?:class|interface|enum|record) \w', s, re.M)
        anon = re.findall(r'new [A-Z]\w*(?:<[^>]*>)?\([^)]*\)\s*\{', s)
        check(len(tops) == 1 and not inner and not anon, p.name + ': one top-level type, no nested / anonymous classes')


def main():
    src = {k: p.read_text(encoding='utf-8') for k, p in FILES.items()}
    run(src)
    mutants = [
        ('tun', 'DEPLOY_TICKS = 14', 'DEPLOY_TICKS = 10'),
        ('tun', 'STOW_TICKS = 20', 'STOW_TICKS = 30'),
        ('tun', 'NEED_MISSILE = 16', 'NEED_MISSILE = 12'),
        ('tun', 'RAIN = 0.5, THUNDER = 0.25;', 'RAIN = 0.5, THUNDER = 0.3;'),
        ('geo', 'PIVOT_Y = 1.53125;', 'PIVOT_Y = 1.5;'),
        ('geo', 'EMIT_Z = -0.791;', 'EMIT_Z = -0.9;'),
        ('geo', 'DOOR_OPEN_DEG = 105f;', 'DOOR_OPEN_DEG = 90f;'),
        ('ren', 'rotationDegrees(-side * BeamPdGeometry.DOOR_OPEN_DEG * open)', 'rotationDegrees(side * BeamPdGeometry.DOOR_OPEN_DEG * open)'),
        ('turn', 'return new float[]{-45f + 90f * tri, 5f + 13f * tri};', 'return new float[]{-30f + 60f * tri, 5f + 13f * tri};'),
        ('kill', '&& !n.contains("cruise")', ''),
        ('beams', 'LanceRegistry.SND_IMPACT', 'LanceRegistry.SND_OVERLOAD'),
        ('be', 'BeamWeather.factor(sl, pos, BeamPdTuning.RAIN, BeamPdTuning.THUNDER)', 'BeamWeather.factor(sl, pos)'),
    ]
    caught = 0
    for k, old, new in mutants:
        assert src[k].count(old) >= 1, (k, old)
        m = dict(src)
        m[k] = src[k].replace(old, new)
        try:
            run(m)
        except Fail:
            caught += 1
        else:
            raise SystemExit('MUTANT SURVIVED: %s %s' % (k, old))
    print('PASS beam pd assets; %d/%d mutants caught' % (caught, len(mutants)))


if __name__ == '__main__':
    try:
        main()
    except Fail as e:
        raise SystemExit('FAIL ' + str(e))
