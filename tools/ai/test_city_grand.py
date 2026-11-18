#!/usr/bin/env python3
"""CITY-42 (user 11-16 "可能还需要你做几个百货商场之类的 类似于斯大林格勒战役"): the big buildings of a city fought over street by street
(campaign/city/CityGrand, CityPlanner.grandFor; tools/ai/city-tests/CityGrandChecks.java) over CityChecks' 12 scenes: the templates
(a flight and lamps on every storey, the basements dug out, the department store's corner rounded under its rotunda; their doors and
stairs by CityInteriorChecks), the capital's department store on a corner, a store, two blocks of flats and a mill, a big town's store
and block, all apart. CITY-44 (user 11-17 "还需要你做更多的美术建筑", campaign/city/CityArt) over the same scenes: the showpieces'
templates (storeys, lamps, the spire, the portico's door, the onions and the bell, the silos full), the capital's Gothic store,
theatre, House of Specialists and cathedral, a big town's theatre and cathedral, none in a small town. CITY-45: the capital's ruins and its showpieces' squares. Then the
mutants (CityParams 61, 62, 63, 65) must fail. Needs a JDK; ten minutes or so."""
import os, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CITY = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/city'
RAIL = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/rail'
TESTS = ROOT / 'tools/ai/city-tests'
SCENES = 'plain,hill,coast,riverside,mc-river,mc-river-hills,mc-coast,mc-hills,valley,capital,bay,estuary'
FAILS = []

# mutation number, scenes, what its failure must say, the planner version to plan them as (None: the current)
# CITY-46: from v51 the capital's blocks are as wide as the department store, side streets on both its hands: its corner rule holds by
# itself there and is checked on the v50 capital, where it still decides (towns built before v51 are planned again as v50)
MUTANTS = {
    'no-grand': (61, 'capital', "CITY-42 the capital's big buildings", None),
    'grand-no-corner': (62, 'capital', 'CITY-42 the department store on a corner', 50),
    'no-art': (63, 'capital', "CITY-44 the capital's showpieces", None),
    'no-ruins': (65, 'capital', "CITY-45 the capital's ruins", None),
}


def check(ok, what):
    print(('PASS ' if ok else 'FAIL ') + what)
    if not ok:
        FAILS.append(what)


def main():
    with tempfile.TemporaryDirectory(prefix='city-grand-') as tmp:
        files = [str(p) for p in sorted(CITY.glob('*.java')) + sorted(RAIL.glob('*.java')) + sorted(TESTS.glob('*.java'))]
        c = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-d', tmp, *files], capture_output=True, text=True)
        if c.returncode != 0:
            sys.stdout.write(c.stdout + c.stderr)
            return 1
        cp = tmp + os.pathsep + str(ROOT / 'src/main/resources')
        java = ['java', '-Xmx6g', '-Xss16m', '-Djava.awt.headless=true', '-cp', cp, 'CityChecks', tmp + '/prev']
        r = subprocess.run(java + ['--no-preview'], capture_output=True, text=True, cwd=str(ROOT), env={**os.environ, 'CITY_ONLY': SCENES})
        for line in r.stdout.splitlines():
            if 'CITY-42' in line or 'CITY-44' in line or 'CITY-45' in line or 'grand templates' in line or 'FAIL' in line:
                print(line[:220])
        check(r.returncode == 0, 'CityChecks over the 12 scenes with the big buildings and the showpieces')
        for name, (m, scenes, what, version) in MUTANTS.items():
            env = {**os.environ, 'CITY_ONLY': scenes}
            if version:
                env['CITY_VERSION'] = str(version)
                r = subprocess.run(java + ['--no-preview'], capture_output=True, text=True, cwd=str(ROOT), env=env)
                check(r.returncode == 0, 'the same scenes pass as v%d plans them (%s)' % (version, scenes))
            r = subprocess.run(java + ['--mutation', str(m)], capture_output=True, text=True, cwd=str(ROOT), env=env)
            check(r.returncode != 0 and what in r.stdout, 'grand mutant caught: ' + name + (' (v%d)' % version if version else ''))
    print('ALL PASS' if not FAILS else str(len(FAILS)) + ' FAILED')
    return 0 if not FAILS else 1


if __name__ == '__main__':
    sys.exit(main())
