"""Fail if AI code reads emitter tables outside ai/AiRwrSense.java.

The ACM brain package (ai/acm, PL-008) is held to a stricter rule: besides the emitter tables it may not
enumerate all ships for targeting, read missile target NBT, use the RwrScan / DsAirSense inbound shortcuts,
or touch any emitter / illumination registry at all.
Its maneuver layer (ai/acm/maneuver, PL-008 A3/A4) must additionally stay world-blind: it only sees the
contract types the ACM brain hands it, so no Minecraft / VS / ship-cache / entity access and no mod imports
outside ai.acm.
"""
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

ACM_DIR = 'ai/acm/'
ACM_CALL = re.compile(
    r'RadiatingEmitterIndex|EwRwrSampler|SensorIlluminateIndex|RadarRegistry|ScanExposureRegistry'
    r'|getAllShips\('
    r'|"(?:ai_)?target_ship"'
    r'|getPersistentData\('
    r'|RwrScan\.'
    r'|DsAirSense\.'
)
ACM_MANEUVER_DIR = 'ai/acm/maneuver/'
ACM_MANEUVER_CALL = re.compile(
    r'\bnet\.minecraft|\bnet\.minecraftforge|org\.valkyrienskies'
    r'|\bimport\s+com\.yourname\.radaraddon\.(?!ai\.acm\.)'
    r'|\b(?:ServerLevel|VsShipCache|VS2ReflectionHelper|ActiveMissileIndex|getEntities|IffRegistry'
    r'|AirborneRadarBlockEntity|EchoRingCache|BvrRadarGate)\b'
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
            acm = ACM_DIR in posix
            maneuver = ACM_MANEUVER_DIR in posix
            for number, line in enumerate(strip_comments(path.read_text(encoding='utf-8')), 1):
                if CALL.search(line) or STATIC.search(line) or (acm and ACM_CALL.search(line)) \
                        or (maneuver and ACM_MANEUVER_CALL.search(line)):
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
