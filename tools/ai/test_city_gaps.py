#!/usr/bin/env python3
"""CITY-39 (user 11-14 "这个效果不太行" over the map of an island capital: whole sectors of it green, no street there): the gap
streets and the ravine filled before the grade (campaign/city/CityPlanner.gapStreets, CityGrading.grade step 0c;
tools/ai/city-tests/CityGapChecks.java) over CityChecks' 12 scenes, the ravine town and the bay capital on real ground
(terrain/mc-capital-bay): no patch of a town's ground far from every street, the ground round a ravine graded as it lay, the bay
capital 420 houses and more. Then the mutants (CityParams 55, 56) must fail. Needs a JDK; fifteen minutes or so."""
import os, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CITY = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/city'
RAIL = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/rail'
TESTS = ROOT / 'tools/ai/city-tests'
SCENES = 'plain,hill,coast,riverside,mc-river,mc-river-hills,mc-coast,mc-hills,valley,capital,bay,estuary,ravine,mc-capital-bay'
FAILS = []

# mutation number, scenes, what its failure must say
MUTANTS = {
    # CITY-46: from v51 (streets 4 wider) the bay capital without its gap streets falls short of its houses (399 of 420), its
    # largest far patch 309: either of the bay capital's CITY-39 gates
    'no-gap-streets': (55, 'mc-capital-bay', 'mc-capital-bay: CITY-39'),
    'ravine-cone': (56, 'ravine', 'CITY-39 a dry ravine filled'),
}


def check(ok, what):
    print(('PASS ' if ok else 'FAIL ') + what)
    if not ok:
        FAILS.append(what)


def main():
    with tempfile.TemporaryDirectory(prefix='city-gaps-') as tmp:
        files = [str(p) for p in sorted(CITY.glob('*.java')) + sorted(RAIL.glob('*.java')) + sorted(TESTS.glob('*.java'))]
        c = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-d', tmp, *files], capture_output=True, text=True)
        if c.returncode != 0:
            sys.stdout.write(c.stdout + c.stderr)
            return 1
        cp = tmp + os.pathsep + str(ROOT / 'src/main/resources')
        java = ['java', '-Xmx6g', '-Xss16m', '-Djava.awt.headless=true', '-cp', cp, 'CityChecks', tmp + '/prev']
        r = subprocess.run(java + ['--no-preview'], capture_output=True, text=True, cwd=str(ROOT), env={**os.environ, 'CITY_ONLY': SCENES})
        for line in r.stdout.splitlines():
            if 'gap streets' in line or 'ravine:' in line or 'bay capital:' in line or 'FAIL' in line:
                print(line[:220])
        check(r.returncode == 0, 'CityChecks over the 12 scenes, the ravine town and the bay capital with the gap streets')
        for name, (m, scenes, what) in MUTANTS.items():
            r = subprocess.run(java + ['--mutation', str(m)], capture_output=True, text=True, cwd=str(ROOT), env={**os.environ, 'CITY_ONLY': scenes})
            check(r.returncode != 0 and what in r.stdout, 'gap mutant caught: ' + name)
    print('ALL PASS' if not FAILS else str(len(FAILS)) + ' FAILED')
    return 0 if not FAILS else 1


if __name__ == '__main__':
    sys.exit(main())
