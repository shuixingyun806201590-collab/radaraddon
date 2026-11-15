#!/usr/bin/env python3
"""CITY-40 (user 11-15 "我觉得你还是要继续精进": the capital's street walls half built): its grid's blocks deep enough for two rows
of houses back to back (CityPlanner.crowded) and a turned house's door in a bay on a diagonal front (CityPlanner.angledLot;
tools/ai/city-tests/CityBlockChecks.java) over CityChecks' 12 scenes: the capital's frontage 60 % built and more, each of its four
diagonal avenues 45 % and more. Then the mutants (CityParams 57, 58) must fail. Needs a JDK; ten minutes or so."""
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
    'thin-blocks': (57, 'capital', "CITY-40 the capital's street walls"),
    'no-door-bay': (58, 'capital', 'CITY-40 the four diagonal avenues'),
}


def check(ok, what):
    print(('PASS ' if ok else 'FAIL ') + what)
    if not ok:
        FAILS.append(what)


def main():
    with tempfile.TemporaryDirectory(prefix='city-blocks-') as tmp:
        files = [str(p) for p in sorted(CITY.glob('*.java')) + sorted(RAIL.glob('*.java')) + sorted(TESTS.glob('*.java'))]
        c = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-d', tmp, *files], capture_output=True, text=True)
        if c.returncode != 0:
            sys.stdout.write(c.stdout + c.stderr)
            return 1
        cp = tmp + os.pathsep + str(ROOT / 'src/main/resources')
        java = ['java', '-Xmx6g', '-Xss16m', '-Djava.awt.headless=true', '-cp', cp, 'CityChecks', tmp + '/prev']
        r = subprocess.run(java + ['--no-preview'], capture_output=True, text=True, cwd=str(ROOT), env={**os.environ, 'CITY_ONLY': SCENES})
        for line in r.stdout.splitlines():
            if 'CITY-40' in line or 'FAIL' in line or 'door bays' in line:
                print(line[:220])
        check(r.returncode == 0, 'CityChecks over the 12 scenes with the capital\'s whole blocks and door bays')
        for name, (m, scenes, what) in MUTANTS.items():
            r = subprocess.run(java + ['--mutation', str(m)], capture_output=True, text=True, cwd=str(ROOT), env={**os.environ, 'CITY_ONLY': scenes})
            check(r.returncode != 0 and what in r.stdout, 'block mutant caught: ' + name)
    print('ALL PASS' if not FAILS else str(len(FAILS)) + ' FAILED')
    return 0 if not FAILS else 1


if __name__ == '__main__':
    sys.exit(main())
