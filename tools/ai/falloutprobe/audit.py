"""Audit the private TK-017 archive. Full run by default. Manual image review remains mandatory."""
from collections import Counter
from pathlib import Path
from PIL import Image
import argparse
import csv
import json
import re

# Each entry corresponds to one Board camera. Use an independent list so a
# skipped camera, unavailable callback or incomplete capture cannot vanish here.
CAMERAS = (
    ('01-drizzle', '', '-b', '-c'),
    ('02-storm', '', '-b', '-c'),
    ('02-storm-up', '', '-b', '-c', '-eave', '-tree'),
    ('03-black-rain', '', '-b', '-c'),
    ('03-city-high', ''), ('03-city-down', ''), ('03-local-ceiling', ''),
    ('04-night', ''), ('04-night-sky', ''),
    ('05-zgc', '-005', '-065', '-125'),
    ('03-outside-clear', ''), ('03-outside-cap', '', '-plus80'), ('03-outside-high', ''),
    ('06-pre', ''), ('06-detonation', '-flash', '-arrival', '-column'),
    ('06-wilson', '', '-plus200'),
)
STAGES = dict(all=range(16), rain=range(4), sky=(3, 4, 5, 6, 7, 8, 10, 11, 12),
              heap=(9,), blast=(13, 14, 15))


def require(condition, message):
    # Keep validation operative even when Python disables assertions.
    if not condition:
        raise ValueError(message)


def entries(lines, prefix):
    return [line for line in lines if line.split(' ', 2)[2].startswith(prefix)]


def only(lines, prefix):
    matches = entries(lines, prefix)
    require(len(matches) == 1, f'expected one {prefix!r} record, got {len(matches)}')
    return matches[0]


def millis(line):
    return int(line.split()[1])


def value(line, key):
    match = re.search(r'(?:^|\s)' + re.escape(key) + r'=(\[[^\]]*\]|[^\s;]+)', line)
    require(match, f'missing {key} in {line[:140]}')
    return match[1]


def number(line, key):
    return int(value(line, key))


def exact_names(actual, expected, label, ordered=False):
    seen, want = Counter(actual), Counter(expected)
    require(seen == want, f'{label} missing {list((want-seen).elements())}, '
                          f'extra/duplicate {list((seen-want).elements())}')
    if ordered:
        require(list(actual) == list(expected), f'{label} out of order')


def check_image(file, size, name):
    require(file.is_file() and not file.is_symlink(), f'missing original {file}')
    with Image.open(file) as img:
        require(img.format == 'PNG' and img.size == size, f'{name} format or size mismatch')
        img.verify()
    with Image.open(file) as img:
        img.load()
        if name in ('04-night', '04-night-sky'):
            w, h = img.size
            sky = img.crop((w*2//5, h//50, w*3//5, h//4)).convert('RGB')
            minima = [low for low, _ in sky.getextrema()]
            black = sum(sky.getpixel((x, y)) == (0, 0, 0)
                        for y in range(sky.height) for x in range(sky.width))
            print(name, 'sky RGB minima', minima, 'black pixels', black)
            require(not black and all(a >= b for a, b in zip(minima, (13, 12, 11))),
                    f'{name} central sky patch below threshold, review original')


def audit_pictures(root, lines, ids):
    expected = {CAMERAS[i][0] + suffix: i for i in ids for suffix in CAMERAS[i][1:]}
    exact_names([s.split()[3] for s in entries(lines, 'scene ')], [CAMERAS[i][0] for i in ids], 'scene', True)
    records = entries(lines, 'PHOTO ')
    exact_names([s.split()[3] for s in records], expected.keys(), 'PHOTO', True)
    exact_names([s.split()[3] for s in entries(lines, 'SAVED ')], expected.keys(), 'SAVED')
    exact_names([p.stem for p in (root/'screenshots').glob('*.png')], expected.keys(), 'PNG')
    for label, subset in [('AUDIO', range(4)), ('NORTH', range(4)), ('FALLOUT', range(3, 13))]:
        named = [s.split()[3] for s in entries(lines, label+' ') if not s.split()[3].startswith('x=')]
        exact_names(named, [name for name, idx in expected.items() if idx in subset], label)

    photos = {}
    last_frame = last_cloud = -1
    for line in records:
        name, size = line.split()[3:5]
        idx = expected[name]
        photos[name] = line
        check_image(root/'screenshots'/(name+'.png'), tuple(map(int, size.split('x'))), name)
        frame, clouds = number(line, 'frame'), number(line, 'cloudFrames')
        require(frame > last_frame and clouds > last_cloud and value(line, 'cloud') == 'true'
                and number(line, 'gl') == 0, f'{name} GL error or missing fresh cloud frame')
        last_frame, last_cloud = frame, clouds
        require(number(line, 'day') == (18000 if idx in (7, 8) else 6000), f'{name} wrong day/night')
        if idx <= 3:
            audio = only(lines, 'AUDIO '+name+' ')
            require(number(audio, 'tracks') > 0, f'{name} no active rain sound')
            if not name.endswith(('-tree', '-eave')):
                require(value(line, 'rainDraw') == value(line, 'wet') == 'true'
                        and float(value(line, 'shelter')) < .05, f'{name} precipitation not exposed')
            rain, storm = float(value(line, 'rain')), float(value(line, 'storm'))
            if idx == 0:
                require(.15 <= rain <= .23 and storm < .1 and float(value(line, 'coverage')) > .65
                        and value(line, 'impact') == 'true', f'{name} drizzle, sky or impacts missing')
            else:
                require(rain >= .9 and storm >= .75, f'{name} not in storm')
        if 3 <= idx <= 12:
            remaining = number(only(lines, 'FALLOUT '+name+' '), 'remaining')
            require((remaining > 0) == (idx not in (9, 10)), f'{name} far zone state')
            ash = float(value(line, 'ash'))
            require(ash >= .8 if idx <= 8 else ash < .01, f'{name} wrong local fallout')
    print('Intact original PNGs', len(photos))
    return photos


def audit_heap(lines, photos):
    begin, end = only(lines, 'HEAP_BEGIN '), only(lines, 'HEAP_END ')
    wall = millis(end) - millis(begin)
    require(wall >= 125000, f'heap wall duration only {wall} ms')
    for key in ('ticks', 'parts', 'clouds'):
        require(number(end, key) > 0, 'no heap '+key)
    require(number(end, 'critical') == number(end, 'emptyDrawWindows') == 0, 'heap degradation')
    require(not any('level=2' in s for s in entries(lines, '[FarMeshMemory] ')+[begin]),
            'level 2 memory event')
    reports = entries(lines, '[FarMeshMemory] [HeapProbe] ')
    require(reports and value(reports[-1], 'finished') == 'true' and
            all(value(s, 'finished') == 'false' for s in reports[:-1]), 'missing or premature heap finish')
    elapsed = number(reports[-1], 'tMs')
    require(125000 <= elapsed <= wall+1 and number(reports[0], 'tMs') < 1000, 'heap monotonic clock mismatch')
    windows = entries(lines, 'heap witness ')
    require(len(windows) >= 20, 'fewer than 20 real draw windows')
    for group, key in ((windows, 't'), (reports, 'tMs')):
        times = [number(s, key) for s in group]
        require(all(a < b for a, b in zip(times, times[1:])) and
                max(b-a for a, b in zip([0]+times, times+[wall])) < 10000,
                'missing or non-monotonic heap evidence for '+key)
    counts = [number(s, 'samples') for s in reports]
    require(counts[0] == 1 and all(a < b for a, b in zip(counts, counts[1:])), 'heap sample sequence')
    for line in reports:
        require(number(line, 'criticalHits') == number(line, 'realOSOverrides') == 0, 'heap/OS pressure')
    for line in reports + windows:
        require(number(line, 'level') in (0, 1) and value(line, 'emergency') == 'false'
                and number(line, 'freeRamMiB') >= 2048, 'critical pressure or insufficient free RAM')
    require(any(value(s, 'heapMiB') == '14400/15000' for s in reports), 'no 96% simulation sample')
    for key in ('drawsDelta', 'resident', 'meshParts'):
        minimum = min(number(s, key) for s in windows)
        require(minimum > 0, 'no far objects or mesh during '+key)
        print(key, 'minimum per observation window', minimum)
    previous = -1
    for seconds in (5, 65, 125):
        photo = photos[f'05-zgc-{seconds:03d}']
        stamp = millis(photo) - millis(begin)
        require(seconds*1000-1000 <= stamp <= min(wall, seconds*1000+10000),
                f'heap screenshot {seconds}s actually taken at {stamp}ms')
        draws = number(photo, 'objectDraws')
        require(draws > previous and number(photo, 'parts') > 0, 'stale foreground or far mesh evidence')
        previous = draws
    print('Heap', value(begin, 'realCollector'), 'simulated 96%, wall/monotonic ms', wall, elapsed,
          'samples', counts[-1], 'max gap ms', number(reports[-1], 'maxGapMs'), 'windows', len(windows))


def audit_audio(root, lines, ids):
    summary = only(lines, 'GEIGER scene=END ')
    with (root/'geiger-ticks.tsv').open(encoding='utf8', newline='') as file:
        reader = csv.DictReader(file, delimiter='\t')
        require(reader.fieldnames == ['clientTick', 'scene', 'variants'], 'invalid geiger header')
        rows = list(reader)
    ticks = [int(row['clientTick']) for row in rows]
    require(ticks == sorted(set(ticks)), 'duplicate or unordered geiger ticks')
    batches = [row['variants'] for row in rows]
    require(all(re.fullmatch('[1-6]{1,3}', batch) for batch in batches), 'invalid geiger batch')
    clips = ''.join(batches)
    require(all(a != b for a, b in zip(clips, clips[1:])), 'repeated geiger variant')
    require(number(summary, 'batches') == len(rows) and number(summary, 'maxPerClientTick') ==
            max(map(len, batches), default=0), 'geiger tick totals disagree')
    require(number(summary, 'badSource') == number(summary, 'repeats') == 0, 'invalid source or repeated sound')
    requested, played = ([int(n) for n in value(summary, k).strip('[]').split(',')]
                         for k in ('requests', 'sources'))
    require(requested == [clips.count(str(i)) for i in range(1, 7)] and len(played) == 6,
            'geiger variant totals disagree')
    if 3 in ids:
        require(all(0 < s <= r for s, r in zip(played, requested)), 'missing geiger sound sources')
        lo, hi = map(float, value(summary, 'pitch').split('..'))
        volume, peak = map(float, value(summary, 'volume').split('..'))
        require(.92 <= lo < hi <= 1.08 and 0 < volume < peak, 'geiger pitch or volume')
        print('Geiger requests/sources', sum(requested), sum(played), 'per variant', played,
              'unconfirmed', sum(requested)-sum(played), 'client tick span', ticks[-1]-ticks[0]+1)
        # A rain-only task can still have its final asynchronous AL callback in flight.
        # Full runs have a 125s heap segment after fallout and must reconcile every click.
        if 9 in ids:
            require(requested == played, 'full run has unconfirmed Geiger sources')
    else:
        require(not clips and not any(played), 'geiger clicks outside fallout scene')

    for name in ('boom', 'pressure'):
        require(value(summary, name) == ('1/1' if 14 in ids else '0/0'), f'unexpected {name} counts')
    if 14 in ids:
        blast = only(lines, 'DIRECT_BREAD_EXECUTE ')
        require(abs(float(value(blast, 'distance'))-350) < 2, 'blast distance differs from fixture')
        if entries(lines, 'PRESSURE_CLOCK '):
            clock = only(lines, 'PRESSURE_CLOCK ')
            age = number(clock, 'clientArrival') - number(clock, 'clientStart')
            require(abs(float(value(clock, 'metres')) - 350) < 2 and
                    number(clock, 'requiredTicks') == 21 and age == number(clock, 'actualTicks') >= 21,
                    'bad pressure clock')
            print('Pressure scheduled for 21 ticks, observed age', age, 'client world ticks')
        for name in ('boom', 'pressure'):
            request = only(lines, 'PLAY_REQUEST radaraddon:fallout.'+name+' ')
            source = only(lines, 'PLAY_SOURCE radaraddon:fallout/'+name+' ')
            delay = millis(request)-millis(blast)
            require(number(request, 'count') == number(source, 'count') == 1 and
                    number(request, 'tick') <= number(source, 'tick') and
                    millis(source) >= millis(request) and delay > 0 and
                    float(value(source, 'volume')) > 0 and float(value(source, 'pitch')) > 0,
                    'missing or invalid '+name+' audio dispatch')
            print(name, 'wall ms to request', delay, 'source client tick', number(source, 'tick'))


def audit(root, stage='all'):
    root = Path(root)
    lines = (root/'checks.txt').read_text('utf8').splitlines()
    require(lines and all(re.match(r'^\d+ \d+ \S', line) for line in lines), 'invalid check record')
    begin, end = only(lines, 'BEGIN '), only(lines, 'END checks=')
    receipt = json.loads((root/'receipt.json').read_text(encoding='utf-8-sig'))
    require(receipt.get('ok') is True and receipt.get('task_id') == value(begin, 'task'),
            'missing or mismatched successful TK-017 receipt')
    require(re.fullmatch('[A-Fa-f0-9]{64}', receipt.get('jar_sha256', '')), 'missing candidate hash')
    print('Pool', receipt['task_id'], receipt['jar_sha256'])
    actual = value(begin, 'stage')
    require(actual == stage, f'requested {stage}, archive is {actual}. Partial runs cannot certify all scenes')
    require(lines[0] == begin and lines[-1] == end and end.endswith(' CAPTURE_OK')
            and number(end, 'issues') == 0 and number(end, 'checks') > 0 and
            not any(' CHECK_FAILED ' in s or ' FAIL ' in s for s in lines), 'incomplete or failed capture')
    ids = STAGES[stage]
    photos = audit_pictures(root, lines, ids)
    if 9 in ids:
        audit_heap(lines, photos)
    audit_audio(root, lines, ids)
    if 14 in ids:
        for suffix in ('flash', 'arrival', 'column'):
            record = photos['06-detonation-'+suffix]
            require(number(record, 'burst') > 0, 'no original burst in '+suffix)
            if suffix != 'flash':
                require(number(record, 'timelines') > 0, 'no weather impulse in '+suffix)
            print(suffix, 'server ticks at capture', number(record, 'ticks'))
    print('FULL capture records verified' if stage == 'all' else f'PARTIAL {stage} only. Full run not verified')
    print('Manual review still required for rain, terrain, sky, distant silhouettes, flash timing and cloud motion.')


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('task_output', type=Path)
    parser.add_argument('--stage', choices=STAGES, default='all', help='Default requires all 32 originals')
    args = parser.parse_args()
    try:
        audit(args.task_output, args.stage)
    except (OSError, ValueError, KeyError, IndexError, TypeError, csv.Error) as failure:
        parser.exit(1, f'INCOMPLETE {failure}\n')
