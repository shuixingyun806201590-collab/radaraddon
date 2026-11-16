#!/usr/bin/env python3
"""CITY-41 (user 11-16 "可以 那就照你的来": the blocks' yards built on): the workshops, stables and storehouses in the yards behind the
houses (campaign/city/CityYards, CityPlanner.yards; tools/ai/city-tests/CityYardChecks.java) over CityChecks' 12 scenes: the capital
30 and more of all three kinds, every one's door reached from a carriageway over paved ground, lit on every floor, clear of the
houses and the water. Then the mutants (CityParams 59, 60) must fail. Needs a JDK; ten minutes or so."""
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
    'no-yards': (59, 'capital', "CITY-41 the capital's yards built on"),
    'no-yard-path': (60, 'capital', 'CITY-41 every yard building'),
}


def check(ok, what):
    print(('PASS ' if ok else 'FAIL ') + what)
    if not ok:
        FAILS.append(what)


def main():
    with tempfile.TemporaryDirectory(prefix='city-yards-') as tmp:
        files = [str(p) for p in sorted(CITY.glob('*.java')) + sorted(RAIL.glob('*.java')) + sorted(TESTS.glob('*.java'))]
        c = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-d', tmp, *files], capture_output=True, text=True)
        if c.returncode != 0:
            sys.stdout.write(c.stdout + c.stderr)
            return 1
        cp = tmp + os.pathsep + str(ROOT / 'src/main/resources')
        java = ['java', '-Xmx6g', '-Xss16m', '-Djava.awt.headless=true', '-cp', cp, 'CityChecks', tmp + '/prev']
        r = subprocess.run(java + ['--no-preview'], capture_output=True, text=True, cwd=str(ROOT), env={**os.environ, 'CITY_ONLY': SCENES})
        for line in r.stdout.splitlines():
            if 'CITY-41' in line or 'FAIL' in line:
                print(line[:220])
        check(r.returncode == 0, 'CityChecks over the 12 scenes with the yards built on')
        for name, (m, scenes, what) in MUTANTS.items():
            r = subprocess.run(java + ['--mutation', str(m)], capture_output=True, text=True, cwd=str(ROOT), env={**os.environ, 'CITY_ONLY': scenes})
            check(r.returncode != 0 and what in r.stdout, 'yard mutant caught: ' + name)
    print('ALL PASS' if not FAILS else str(len(FAILS)) + ' FAILED')
    return 0 if not FAILS else 1


if __name__ == '__main__':
    sys.exit(main())
