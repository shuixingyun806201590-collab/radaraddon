# Require exact neutral paths and events, including every concrete variation.
from hashlib import sha256
import json
from pathlib import Path

MAIN = Path(__file__).resolve().parents[2] / 'src/main'
ASSETS = MAIN / 'resources/assets/radaraddon'
SOUNDS = ASSETS / 'sounds'
JAVA = MAIN / 'java/com/yourname/radaraddon'
GROUPS = [
    # event, asset stem, count, range, duration limits in seconds
    ('assault_whistle', 'assault_whistle', 4, 64, .05, 5),
    ('assault_whistle_far', 'assault_whistle_far', 3, 160, .05, 5),
    ('assault_whistle_trench', 'assault_whistle', 4, 112, .05, 5),
    ('assault_whistle_trench_far', 'assault_whistle_far', 3, 336, .05, 5),
    ('infantry_charge_roar', 'assault_charge_roar', 3, 96, 4, 5),
    ('infantry_impact_metal', 'bullet_impact_metal', 4, 48, .01, .75),
    ('infantry_ricochet_hard', 'bullet_ricochet_hard', 4, 48, .01, .75),
    ('infantry_impact_dirt', 'bullet_impact_dirt', 3, 48, .01, .75),
    ('infantry_impact_wood', 'bullet_impact_wood', 3, 48, .01, .75),
    ('infantry_impact_foliage', 'bullet_impact_foliage', 3, 48, .01, .55),
    ('infantry_impact_body', 'bullet_impact_body', 3, 48, .06, .12),
]


def check_assets():
    events = json.loads((ASSETS / 'sounds.json').read_text(encoding='utf8'))
    registry = (JAVA / 'init/ModSounds.java').read_text(encoding='utf8')
    paths = set()
    hashes = set()

    def clip(path, minimum, maximum):
        file = SOUNDS / (path + '.ogg')
        raw = file.read_bytes()
        header = raw.index(b'\x01vorbis')
        last = raw.rindex(b'OggS')
        assert raw[:4] == b'OggS' and raw[last + 5] & 4 and raw[header + 11] == 1, path
        assert int.from_bytes(raw[header + 12:header + 16], 'little') == 48000, path
        duration = int.from_bytes(raw[last + 6:last + 14], 'little') / 48000
        assert minimum <= duration <= maximum, (path, duration)
        comments = raw.index(b'\x03vorbis') + 7
        comments += 4 + int.from_bytes(raw[comments:comments + 4], 'little')
        assert not int.from_bytes(raw[comments:comments + 4], 'little'), path
        paths.add(file)
        hashes.add(sha256(raw).digest())
        return 'radaraddon:' + path

    for key, prefix, count, reach, minimum, maximum in GROUPS:
        assert f'{key.upper()} = registerFixed("{key}", {reach}f);' in registry, key
        assert events[key]['sounds'] == [
            dict(name=clip(f'infantry/{prefix}_{i}', minimum, maximum), stream=False, attenuation_distance=reach)
            for i in range(1, count + 1)
        ], key
    for key, count in [('kill', 1), ('headshot_kill', 1), ('vehicle', 2), ('vehicle_air', 2)]:
        name = 'ui.hitmarker_' + key
        assert f'HITMARKER_{key.upper()} = register("{name}");' in registry, key
        assert events[name]['sounds'] == [
            clip(f'ui/hitmarker_{key}_{i}', .02, .45 if key.startswith('vehicle') else 3) for i in range(1, count + 1)
        ], key
    assert 'TRENCH_CHARGE_BELL = registerFixed("trench_charge_bell", 288f);' in registry
    assert events['trench_charge_bell']['sounds'] == [
        dict(name=clip('infantry/trench_charge_bell', 3.8, 4.1), stream=False, attenuation_distance=288)]
    for key, reach in [('stun_grenade_bang', 96), ('stun_grenade_ring', 16)]:
        assert f'{key.upper()} = registerFixed("{key}", {reach}f);' in registry, key
        assert events[key]['sounds'] == [
            dict(name=clip(f'infantry/{key}', .08, 4), stream=False, attenuation_distance=reach)]
    assert len(paths) == len(hashes) == 39
    originals = ['radaraddon:ui/hitmarker_hit_1', 'radaraddon:ui/hitmarker_hit_2']
    assert events['ui.hitmarker_hit']['sounds'] == originals
    assert [sha256((SOUNDS / (s.split(':')[1] + '.ogg')).read_bytes()).hexdigest() for s in originals] == [
        '674fd956ae189810af45f51df8500fe02d7cc1941efd311429617fc6b44d86cd',
        '3d1139879227e6699e4b2940d60b550d5a9be58b3af21773c150344dd4a541d2',
    ]
    for kind in ('hit', 'kill'):
        assert events['ui.hitmarker_friendly_' + kind]['sounds'] == [
            dict(name='radaraddon:ui.hitmarker_hit', type='event')]
    assert not (SOUNDS / 'assault_whistle.ogg').exists()
    assert not list((SOUNDS / 'ui').glob('hitmarker_friendly*.ogg'))
    assert 'HitSfxEvent.ORIGIN_SOLDIER, 40.0, null, dir' in (JAVA / 'campaign/soldier/SoldierFire.java').read_text('utf8')
    assert 'e.origin == HitSfxEvent.ORIGIN_SOLDIER && !e.kind.flyby()' in (JAVA / 'client/HitSfxClient.java').read_text('utf8')
    print('PASS 39 distinct mono 48 kHz Vorbis assets, neutral names, timings, registry and original hit aliases')


if __name__ == '__main__':
    check_assets()
