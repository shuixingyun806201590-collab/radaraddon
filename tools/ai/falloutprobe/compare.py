"""Read-only check against the installed, sealed pre-fallout reference package."""
import argparse
import hashlib
import json
from pathlib import Path
from zipfile import ZipFile


CLASSES = 'com/yourname/radaraddon/'
ASSETS = 'assets/radaraddon/'
PREFIXES = tuple(CLASSES + sub for sub in (
    'bread/', 'munitions/', 'campaign/', 'client/NukeBurst', 'client/NukeSpectacleRenderer',
    'network/NukeSpectaclePacket',
)) + tuple(ASSETS + sub for sub in ('sounds/fallout/boom.ogg', 'sounds/nuke', 'textures/particle/nuke'))
REQUIRED = (
    'bread/procedures/Nuke_dynamite_explodeProcedure', 'munitions/NukeDetonationGuard',
    'munitions/TaovNukeStrike', 'munitions/WeaponSpectacle', 'client/NukeBurst',
    'client/NukeSpectacleRenderer', 'network/NukeSpectaclePacket',
)


def check(ok, message):
    if not ok:
        raise ValueError(message)


def inspect(path, label):
    with path.open('rb') as f:
        sha = hashlib.sha256()
        for chunk in iter(lambda: f.read(1024 * 1024), b''):
            sha.update(chunk)
    with ZipFile(path) as z:
        info = dict(s.split('=', 1) for s in z.read('radaraddon/build.properties').decode().splitlines() if '=' in s)
        print(label, info['commit'], sha.hexdigest())
        check(info.get('dirty') == 'false', 'unsealed or dirty build')
        return sha.hexdigest()


def compare(baseline, candidate, receipt):
    check(not baseline.samefile(candidate), 'reference package must be separate')
    inspect(baseline, 'reference')
    digest = inspect(candidate, 'candidate')
    if receipt:
        result = json.loads(receipt.read_text(encoding='utf-8-sig'))
        check(result.get('ok') is True and result.get('jar_sha256') == digest, 'wrong TK-017 package')
    with ZipFile(baseline) as old, ZipFile(candidate) as new:
        names = {n for n in old.namelist() if n.startswith(PREFIXES) and not n.endswith('/')}
        check(all(CLASSES + key + '.class' in names for key in REQUIRED), 'wrong reference classes')
        check(ASSETS+'sounds/fallout/boom.ogg' in names, 'missing original boom')
        entries = set(new.namelist())
        check(len(entries) == len(new.namelist()), 'duplicate package entries')
        delta = sorted(n for n in names if n not in entries or old.read(n) != new.read(n))
        print('preserved files', len(names), 'changed', len(delta))
        check(not delta, f'review changed files {delta[:8]}')
        for name in entries:
            check(not name.endswith(('fallout_cloud.png', '/geiger.ogg')) and
                  not name.startswith(('falloutprobe/', 'rainprobe/')), 'unexpected asset or test class '+name)
        old_events, events = (json.loads(z.read(ASSETS+'sounds.json')) for z in (old, new))
        for name in old_events:
            if name == 'fallout.boom' or 'nuke' in name:
                check(events.get(name) == old_events[name], 'changed original sound '+name)
        for i in range(1, 7):
            key = 'fallout.geiger' + ('_' + str(i) if i > 1 else '')
            clip = 'fallout/geiger_click_' + str(i)
            check(events[key]['sounds'] == ['radaraddon:'+clip], 'unexpected click '+key)
            check(new.read(ASSETS+'sounds/'+clip+'.ogg').startswith(b'OggS'), 'missing clip '+clip)
        check(new.read(ASSETS+'sounds/fallout/pressure.ogg').startswith(b'OggS'), 'missing pressure')
    print('PASS. Six independent clicks and additive pressure. No legacy cloud texture or probe.')


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('reference', type=Path)
    parser.add_argument('candidate', type=Path)
    parser.add_argument('--receipt', type=Path)
    args = parser.parse_args()
    compare(args.reference, args.candidate, args.receipt)
