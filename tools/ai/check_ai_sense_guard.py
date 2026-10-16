"""Fail if AI code reads emitter tables outside ai/AiRwrSense.java."""
from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SCAN = (
    'src/main/java/com/yourname/radaraddon/ai',
    'src/main/java/com/yourname/radaraddon/deadlystrike',
    'src/main/java/com/yourname/radaraddon/wingman',
    'src/main/java/com/yourname/radaraddon/carrier',
    'src/main/java/com/yourname/radaraddon/arena/ai',
)
EXCEPTION = 'ai/AiRwrSense.java'
CALL = re.compile(
    r'RadiatingEmitterIndex\.(?:all|worldPos|shipHasRadiating|findAlternateOnShip)\('
    r'|EwRwrSampler\.(?:sample|nearestInCue)\('
    r'|SensorIlluminateIndex\.highest\('
    r'|RadarRegistry\.(?:getIlluminators|isShipIlluminated|getTrackingRadars)\('
    r'|ScanExposureRegistry\.getExposure\('
)
STATIC = re.compile(
    r'import\s+static\s+[\w.]*\b(?:RadiatingEmitterIndex|EwRwrSampler|SensorIlluminateIndex'
    r'|RadarRegistry|ScanExposureRegistry)\b'
)


def strip_comments(text: str) -> list[str]:
    lines = []
    block = False
    for raw in text.splitlines():
        out = []
        i = 0
        while i < len(raw):
            if block:
                end = raw.find('*/', i)
                if end < 0:
                    i = len(raw)
                    break
                block = False
                i = end + 2
                continue
            if raw.startswith('//', i):
                break
            if raw.startswith('/*', i):
                block = True
                i += 2
                continue
            out.append(raw[i])
            i += 1
        lines.append(''.join(out))
    return lines


def scan(root: Path) -> list[str]:
    hits = []
    for rel in SCAN:
        folder = root / rel
        if not folder.exists():
            continue
        for path in folder.rglob('*.java'):
            posix = path.as_posix()
            if posix.endswith(EXCEPTION):
                continue
            shown = path.relative_to(root).as_posix()
            for number, line in enumerate(strip_comments(path.read_text(encoding='utf-8')), 1):
                if CALL.search(line) or STATIC.search(line):
                    hits.append(f'FAIL {shown}:{number}: {line.strip()}')
    return hits


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root', type=Path, default=ROOT)
    args = parser.parse_args()
    hits = scan(args.root)
    if hits:
        print('\n'.join(hits))
        return 1
    print('OK ai sense guard')
    return 0


if __name__ == '__main__':
    sys.exit(main())
