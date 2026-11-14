#!/usr/bin/env python3
"""CITY-36 (user 11-13 "研究一下怎么做自然景观 ... 学习一定要全面"): the land round every town as its biome has it
(campaign/city/CityNature, tools/ai/city-tests/CityNatureChecks.java) over CityChecks' scenes and every real 1.20.1 site in
city-tests/terrain (desert, badlands, snowy, jungle, swamp, savanna, cherry, windswept ...; the climate by the site's name):
nature only on the land as it lay, everything it plants holds, the biome's own plants, turf and hedges, enough of it.
Then the mutants (CityParams 47-50) must fail on the scenes named. Needs a JDK; a few minutes."""
import os, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CITY = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/city'
RAIL = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/rail'
TESTS = ROOT / 'tools/ai/city-tests'
FAILS = []

# mutation number, scenes, what its failure must say
MUTANTS = {
    'no-nature': (47, ['plain'], 'wood round the town'),
    'nature-anywhere': (48, ['plain'], 'only on the land as it lay'),
    'one-climate': (49, ['mc-desert'], "the biome's own"),
    'grass-turf': (50, ['mc-desert', 'mc-badlands'], "turf columns not"),
}


def check(ok, what):
    print(('PASS ' if ok else 'FAIL ') + what)
    if not ok:
        FAILS.append(what)


def main():
    with tempfile.TemporaryDirectory(prefix='city-nature-') as tmp:
        files = [str(p) for p in sorted(CITY.glob('*.java')) + sorted(RAIL.glob('*.java')) + sorted(TESTS.glob('*.java'))]
        c = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-d', tmp, *files], capture_output=True, text=True)
        if c.returncode != 0:
            sys.stdout.write(c.stdout + c.stderr)
            return 1
        cp = tmp + os.pathsep + str(ROOT / 'src/main/resources')
        java = ['java', '-Xmx6g', '-Xss8m', '-cp', cp, 'CityNatureChecks']
        r = subprocess.run(java + sys.argv[1:], capture_output=True, text=True, cwd=str(ROOT))
        sys.stdout.write(r.stdout[-6000:])
        check(r.returncode == 0, 'CityNatureChecks: the land round every town as its biome has it')
        if len(sys.argv) > 1:
            return 0 if not FAILS else 1
        for name, (m, scenes, what) in MUTANTS.items():
            r = subprocess.run(java + ['--mutation', str(m), *scenes], capture_output=True, text=True, cwd=str(ROOT))
            check(r.returncode != 0 and what in r.stdout, 'nature mutant caught: ' + name)
    print('ALL PASS' if not FAILS else str(len(FAILS)) + ' FAILED')
    return 0 if not FAILS else 1


if __name__ == '__main__':
    sys.exit(main())
