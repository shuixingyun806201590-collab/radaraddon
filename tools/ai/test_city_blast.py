#!/usr/bin/env python3
"""User 11-12 ("你看还能怎么跑吧 怎么升级 用各种各样地形去测试"): CITY-33's mending over whole towns on every kind of ground
(tools/ai/city-tests/CityBlastChecks.java): each scene's town - synthetic and the real 1.20.1 sites in city-tests/terrain - is
built, bombed 60 times (houses, streets, quays, bridges), players' blocks in it and built into its craters, water run into holes;
then mended at 24 and 48 Minecraft hours as CampaignCityRepair does and checked against itself before the bombs: every block back,
no player's block given back, none built since moved, no scaffolding left or ever in the way, the paving back at 24 hours, the
houses hit scaffolded, street paving judged ground and house blocks a building's (CityRepair.kind).
Mutants of CityRepair.kind must fail on a few scenes. Needs a JDK; a few minutes."""
import os, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CITY = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/city'
RAIL = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/rail'
TESTS = ROOT / 'tools/ai/city-tests'
FAILS = []

MUTANTS = {
    # the run up to the surface capped at 4, as the rule's second form (fill deeper than 4 under a street a building's)
    'shallow-run': ('while (top < y + 32 && w.solid(x, top + 1, z)) top++;', 'while (top < y + 4 && w.solid(x, top + 1, z)) top++;', ['mc-hills', 'mc-coast'], 'judged ground'),
    # no room test: thick party walls of row houses judged ground
    'no-room': ('if (w.air(x + dx, k, z + dz) && !open(w, x + dx, k, z + dz)) return BUILDING;', '{}', ['plain', 'mc-river'], "a building's"),
    # out of doors only when nothing covers the column itself: paving under cornices, balconies, awnings a building's
    'own-cover-only': ('return open >= 3 ? GROUND : BUILDING;', 'return BUILDING;', ['hill', 'coast'], 'paving back'),
    # no room looked for under a block: flat roofs of slabs, tiles and a glazed band judged ground
    'no-room-under': ('public static final int ROOM_UNDER = 4;', 'public static final int ROOM_UNDER = 0;', ['mc-river', 'capital'], "a building's"),
}


def check(ok, what):
    print(('PASS ' if ok else 'FAIL ') + what)
    if not ok:
        FAILS.append(what)


def run(mutant=None, scenes=()):
    with tempfile.TemporaryDirectory(prefix='city-blast-') as tmp:
        tmp = Path(tmp)
        files = []
        for p in sorted(CITY.glob('*.java')) + sorted(RAIL.glob('*.java')):
            if mutant and p.name == 'CityRepair.java':
                a, b = MUTANTS[mutant][0], MUTANTS[mutant][1]
                s = p.read_text(encoding='utf-8')
                assert s.count(a) == 1, 'mutant ' + mutant + ': its pattern is stale'
                q = tmp / 'src' / p.name
                q.parent.mkdir(exist_ok=True)
                q.write_text(s.replace(a, b), encoding='utf-8')
                files.append(str(q))
            else:
                files.append(str(p))
        files += [str(p) for p in sorted(TESTS.glob('*.java'))]
        c = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-d', str(tmp / 'classes'), *files], capture_output=True, text=True)
        if c.returncode != 0:
            return c
        cp = str(tmp / 'classes') + os.pathsep + str(ROOT / 'src/main/resources')
        return subprocess.run(['java', '-Xmx6g', '-Xss8m', '-cp', cp, 'CityBlastChecks', *scenes], capture_output=True, text=True, cwd=str(ROOT))


def main():
    r = run()
    out = r.stdout + r.stderr
    sys.stdout.write(''.join(l + '\n' for l in out.splitlines() if not l.startswith(('Picked up', '  log'))))
    check(r.returncode == 0 and 'failed=0' in out, 'CityBlastChecks: every town bombed and mended back as it was')
    for name, (_, _, scenes, what) in MUTANTS.items():
        m = run(name, scenes)
        check(m.returncode != 0 and what in m.stdout, 'kind mutant caught: ' + name)
    print('ALL PASS' if not FAILS else '%d FAILED' % len(FAILS))
    return 1 if FAILS else 0


if __name__ == '__main__':
    sys.exit(main())
