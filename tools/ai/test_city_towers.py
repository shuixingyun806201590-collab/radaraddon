#!/usr/bin/env python3
"""CITY-38 (user 11-13 "研究一下怎么做 ... 高层建筑"): the town's high buildings (campaign/city/CityTowers,
tools/ai/city-tests/CityTowerChecks.java) over CityChecks' 12 scenes: the tower templates (storeys, a flight and lamps on each, a
stair house onto the roof, glass, four manners; their doors and stairs by CityInteriorChecks), the capital's and the big towns'
towers near the middle and apart. Then the mutant (CityParams 54) must fail. Needs a JDK; ten minutes or so."""
import os, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CITY = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/city'
RAIL = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/rail'
TESTS = ROOT / 'tools/ai/city-tests'
SCENES = 'plain,hill,coast,riverside,mc-river,mc-river-hills,mc-coast,mc-hills,valley,capital,bay,estuary'
FAILS = []

# mutation number, scenes, what its failure must say
MUTANTS = {
    'no-towers': (54, 'capital', 'CITY-38 high buildings'),
}


def check(ok, what):
    print(('PASS ' if ok else 'FAIL ') + what)
    if not ok:
        FAILS.append(what)


def main():
    with tempfile.TemporaryDirectory(prefix='city-towers-') as tmp:
        files = [str(p) for p in sorted(CITY.glob('*.java')) + sorted(RAIL.glob('*.java')) + sorted(TESTS.glob('*.java'))]
        c = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-d', tmp, *files], capture_output=True, text=True)
        if c.returncode != 0:
            sys.stdout.write(c.stdout + c.stderr)
            return 1
        cp = tmp + os.pathsep + str(ROOT / 'src/main/resources')
        java = ['java', '-Xmx6g', '-Xss8m', '-Djava.awt.headless=true', '-cp', cp, 'CityChecks', tmp + '/prev']
        r = subprocess.run(java + ['--no-preview'], capture_output=True, text=True, cwd=str(ROOT), env={**os.environ, 'CITY_ONLY': SCENES})
        for line in r.stdout.splitlines():
            if ' towers ' in line or 'tower templates' in line or 'FAIL' in line or 'production' in line:
                print(line[:220])
        check(r.returncode == 0, 'CityChecks over the 12 scenes with the high buildings')
        for name, (m, scenes, what) in MUTANTS.items():
            r = subprocess.run(java + ['--mutation', str(m)], capture_output=True, text=True, cwd=str(ROOT), env={**os.environ, 'CITY_ONLY': scenes})
            check(r.returncode != 0 and what in r.stdout, 'tower mutant caught: ' + name)
    print('ALL PASS' if not FAILS else str(len(FAILS)) + ' FAILED')
    return 0 if not FAILS else 1


if __name__ == '__main__':
    sys.exit(main())
