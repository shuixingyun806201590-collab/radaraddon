#!/usr/bin/env python3
"""CITY-43 (user 11-17 "234做了吧"; the container's survey of the old templates: 83 dark inside, 89 with blocks that fall): every
template's patch (campaign/city/CityLights: lamps where it is dark inside, banners turned or taken down, lanterns chained, paths and
plants where they stay) and the houses of a v50 town with their patches (tools/ai/city-tests/CityLightChecks.java) over CityChecks'
12 scenes. Then the mutant (CityParams 64, no patches) must fail. Needs a JDK; ten minutes or so."""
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
    'no-lights': (64, 'plain', "CITY-43 the houses' lamps in the plan"),
}


def check(ok, what):
    print(('PASS ' if ok else 'FAIL ') + what)
    if not ok:
        FAILS.append(what)


def main():
    with tempfile.TemporaryDirectory(prefix='city-lights-') as tmp:
        files = [str(p) for p in sorted(CITY.glob('*.java')) + sorted(RAIL.glob('*.java')) + sorted(TESTS.glob('*.java'))]
        c = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-d', tmp, *files], capture_output=True, text=True)
        if c.returncode != 0:
            sys.stdout.write(c.stdout + c.stderr)
            return 1
        cp = tmp + os.pathsep + str(ROOT / 'src/main/resources')
        java = ['java', '-Xmx6g', '-Xss16m', '-Djava.awt.headless=true', '-cp', cp, 'CityChecks', tmp + '/prev']
        r = subprocess.run(java + ['--no-preview'], capture_output=True, text=True, cwd=str(ROOT), env={**os.environ, 'CITY_ONLY': SCENES})
        for line in r.stdout.splitlines():
            if 'CITY-43' in line or 'FAIL' in line:
                print(line[:220])
        check(r.returncode == 0, 'CityChecks over the 12 scenes with the templates patched')
        for name, (m, scenes, what) in MUTANTS.items():
            r = subprocess.run(java + ['--mutation', str(m)], capture_output=True, text=True, cwd=str(ROOT), env={**os.environ, 'CITY_ONLY': scenes})
            check(r.returncode != 0 and what in r.stdout, 'lights mutant caught: ' + name)
    print('ALL PASS' if not FAILS else str(len(FAILS)) + ' FAILED')
    return 0 if not FAILS else 1


if __name__ == '__main__':
    sys.exit(main())
