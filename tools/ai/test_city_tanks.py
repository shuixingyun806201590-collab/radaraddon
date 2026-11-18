#!/usr/bin/env python3
"""CITY-46 (user 11-17 "扩大街道 还是感觉街道不够宽 导致ai坦克之类的寻路困难"; reference scenes TK-020): the town's streets as a tank sees
them (tools/ai/city-tests/CityTankChecks.java) over CityChecks' 12 scenes - a T-72's centre fits on 97% of every street's middle, all of
that joined to the square, it turns on the spot on 90% - with every other production check of those scenes. Then the mutant (CityParams
66, the streets as wide as v50 laid them: 11 and 15) must fail. With --maps DIR the tank maps (PNG and the blocks in the way, by scene) are
written there too. Needs a JDK; twenty minutes or so."""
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
    'narrow-streets': (66, 'plain,coast', 'CITY-46 the streets wide enough for a tank'),
}


def check(ok, what):
    print(('PASS ' if ok else 'FAIL ') + what)
    if not ok:
        FAILS.append(what)


def main():
    maps = None
    if len(sys.argv) > 2 and sys.argv[1] == '--maps':
        maps = Path(sys.argv[2]).resolve()
        maps.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='city-tanks-') as tmp:
        files = [str(p) for p in sorted(CITY.glob('*.java')) + sorted(RAIL.glob('*.java')) + sorted(TESTS.glob('*.java'))]
        c = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-d', tmp, *files], capture_output=True, text=True)
        if c.returncode != 0:
            sys.stdout.write(c.stdout + c.stderr)
            return 1
        cp = tmp + os.pathsep + str(ROOT / 'src/main/resources')
        java = ['java', '-Xmx6g', '-Xss16m', '-Djava.awt.headless=true', '-cp', cp, 'CityChecks', tmp + '/prev']
        env = {**os.environ, 'CITY_ONLY': SCENES}
        if maps:
            env['TANK_MAP'] = str(maps / 'tank')
        r = subprocess.run(java + ['--no-preview'], capture_output=True, text=True, cwd=str(ROOT), env=env)
        for line in r.stdout.splitlines():
            if 'CITY-46' in line or 'FAIL' in line:
                print(line[:220])
        check(r.returncode == 0, 'CityChecks over the 12 scenes, the tank check with them')
        for name, (m, scenes, what) in MUTANTS.items():
            r = subprocess.run(java + ['--mutation', str(m)], capture_output=True, text=True, cwd=str(ROOT), env={**os.environ, 'CITY_ONLY': scenes})
            check(r.returncode != 0 and what in r.stdout, 'tank mutant caught: ' + name)
    print('ALL PASS' if not FAILS else str(len(FAILS)) + ' FAILED')
    return 0 if not FAILS else 1


if __name__ == '__main__':
    sys.exit(main())
