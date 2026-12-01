"""Archive the complete three-case functional batch; never re-run a game or grant acceptance."""
import argparse
import copy
import csv
import gzip
import hashlib
import json
import re
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parent


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def rows(path):
    with path.open(encoding='utf8', newline='') as file:
        return list(csv.DictReader(file))


def summarize(run):
    ground = rows(run / 'ground-player.csv')
    measured = [r for r in ground if r['phase'] != 'approach']
    assert measured and all('ERROR' not in str(r) for r in ground)
    client = rows(run / 'chunk-client.csv')
    client_text = (run / 'enemy-client.txt').read_text(encoding='utf8')
    server_text = (run / 'enemy-server.txt').read_text(encoding='utf8')
    requests = [line for line in client_text.splitlines() if line.startswith('FIRE_REQUEST ')]
    targets = {int(re.search(r'target=(\d+)', line)[1]) for line in requests}
    rounds = {}
    for line in server_text.splitlines():
        if not line.startswith('ROUND '):
            continue
        fields = dict(re.findall(r'(\w+)=([^ ]+)', line))
        target = int(fields['target'])
        if target in targets:
            rounds.setdefault(fields['id'], {'type': fields['type'], 'target': target, 'firstAge': int(fields['age'])})
    phases = {}
    for phase in ('down1', 'low1', 'up1', 'high1'):
        part = [r for r in client if r['phase'] == phase]
        if not part:
            continue
        phases[phase] = {
            'firstTick': int(part[0]['worldTick']), 'lastTick': int(part[-1]['worldTick']),
            'firstArrivals': int(part[0]['arrivals']), 'lastArrivals': int(part[-1]['arrivals']),
            'arrivalsDelta': int(part[-1]['arrivals']) - int(part[0]['arrivals']),
        }
    return {
        'ground': {
            'samples': len(measured), 'networkPlayers': sorted({int(r['players']) for r in measured}),
            'worldPlayerEntities': sorted({int(r['worldPlayerEntities']) for r in measured}),
            'allConnected': all(r['connected'] == 'true' for r in measured),
            'expected13': sorted({int(r['expected13']) for r in measured}),
            'missing13Max': max(int(r['missing13']) for r in measured),
            'nativeExpected': sorted({int(r['nativeViewExpected']) for r in measured}),
            'nativeMissingMin': min(int(r['nativeViewMissing']) for r in measured),
            'nativeMissingMax': max(int(r['nativeViewMissing']) for r in measured),
            'deliveredFirst': int(measured[0]['delivered']), 'deliveredLast': int(measured[-1]['delivered']),
            'forgottenFirst': int(measured[0]['forgotten']), 'forgottenLast': int(measured[-1]['forgotten']),
            'retainedFirst': int(measured[0]['retained']), 'retainedLast': int(measured[-1]['retained']),
            'states': sorted({r['groundState'] for r in measured}),
        },
        'pilotArrivals': phases,
        'enemy': {
            'errors': [line for line in server_text.splitlines() if line.startswith('ERROR')],
            'prepared': [line for line in server_text.splitlines() if line.startswith('PREPARED')],
            'activated': [line for line in server_text.splitlines() if line.startswith('ACTIVATE')],
            'screens': [line for line in client_text.splitlines() if line.startswith('SCREEN')],
            'fireRequests': requests,
            'roundsWithRequestedTarget': rounds,
            'note': 'A request and sampled projectile do not prove impact, damage, or clear onscreen visibility. Inspect original screenshots and logs.',
        },
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('destination', type=Path)
    args = parser.parse_args()
    manifest = json.loads((ROOT / 'counter-series.json').read_text(encoding='utf8'))
    assert [r['label'] for r in manifest['runs']] == ['candidate', 'base', 'off']
    for name, expected in manifest['files'].items():
        assert digest(ROOT / name) == expected, name
    output = copy.deepcopy(manifest)
    dest = args.destination.resolve()
    dest.mkdir(parents=True, exist_ok=True)
    receipts = {}
    for entry in output['runs']:
        run = Path(entry['run'])
        assert (run / 'session.txt').read_text(encoding='utf8').startswith('result=END')
        target = dest / entry['label']
        target.mkdir(exist_ok=True)
        entry['run'] = entry['label']
        entry['sourceRunId'] = run.name
        entry['settings'].pop('privateDesktop', None)
        entry['settings']['javaExe'] = '<production Java 21 executable; see javaSha256>'
        entry['summary'] = summarize(run)
        for name in ('ground-player.csv', 'chunk-server.csv', 'chunk-client.csv', 'ticks.csv', 'enemy-server.txt', 'enemy-client.txt', 'counter-window.txt', 'session.txt'):
            path = run / name
            raw = path.read_bytes()
            receipts[entry['label'] + '/' + name] = digest(path)
            compressed = name.endswith('.csv') or name == 'enemy-server.txt'
            (target / (name + ('.gz' if compressed else ''))).write_bytes(gzip.compress(raw, mtime=0) if compressed else raw)
        images = target / 'enemy-photos'
        images.mkdir(exist_ok=True)
        for path in sorted((run / 'enemy-photos').glob('*.png')):
            shutil.copyfile(path, images / path.name)
            receipts[entry['label'] + '/enemy-photos/' + path.name] = digest(path)
    (dest / 'series.json').write_text(json.dumps(output, ensure_ascii=False, indent=2) + '\n', encoding='utf8')
    (dest / 'raw-sha256.json').write_text(json.dumps(receipts, indent=2) + '\n', encoding='utf8')
    for row in output['runs']:
        print(row['label'], json.dumps(row['summary'], ensure_ascii=False))


if __name__ == '__main__':
    main()
