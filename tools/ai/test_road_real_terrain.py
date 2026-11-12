#!/usr/bin/env python3
"""User 11-12 ("你看还能怎么跑吧 怎么升级 用各种各样地形去测试"): the road planner and builder on real 1.20.1 ground
(tools/ai/road-tests/RoadRealChecks.java over tools/ai/road-tests/terrain/rd-*.bin.gz, dumped from the vanilla generator by
terrain/RoadTerrainDump: a strait, an open sea, an archipelago, a river, a swamp, frozen sea, a cliff coast, mountains). Every scene:
joined, no ferry, sea bridges in straight stretches with their ramps where designed, a channel over long water, nodes on the ground,
grade, nothing blocked, the op budget, no bare fill face, no hole in a deck, step slabs, dressing off the road.
Mutants (what the bench found and the builder now does): the old shore walls, bank edges and column ties must fail. Findings not
mended yet are listed OPEN (RoadRealChecks.OPEN: a steep mountainside's batter), not failed. Needs a JDK."""
import os, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ROAD = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/road'
TESTS = ROOT / 'tools/ai/road-tests'
FAILS = []
# RoadParams mutations: 53 shore-face (a 2-high face over a shore strip not walled), 54 short-bank (bank edges bare over falling
# ground, no wall where the bank fills nothing), 55 soft-tie (a viaduct deck's outer row left to a ground sample: a hole)
MUTATIONS = {53: 'no sheer fill face', 54: 'no sheer fill face', 55: 'no hole in a deck'}


def check(ok, what):
    print(('PASS ' if ok else 'FAIL ') + what)
    if not ok:
        FAILS.append(what)


def main():
    with tempfile.TemporaryDirectory(prefix='road-real-') as tmp:
        files = [str(p) for p in sorted(ROAD.glob('*.java'))] + [str(p) for p in sorted(TESTS.glob('*.java'))]
        c = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-d', tmp, *files], capture_output=True, text=True)
        if c.returncode != 0:
            print(c.stdout + c.stderr)
            return 1

        def run(*extra):
            return subprocess.run(['java', '-Xmx6g', '-Xss8m', '-cp', tmp, 'RoadRealChecks', str(TESTS / 'terrain'), *extra], capture_output=True, text=True, cwd=str(ROOT))

        r = run()
        out = r.stdout + r.stderr
        sys.stdout.write(''.join(l + '\n' for l in out.splitlines() if not l.startswith(('Picked up', '  log'))))
        check(r.returncode == 0 and 'failed=0' in out, 'RoadRealChecks: every real scene planned and built within the gates')
        for m, what in MUTATIONS.items():
            q = run('--mutation', str(m))
            hit = any(l.strip().startswith('FAIL') and what in l for l in q.stdout.splitlines())   # a failure, not a known OPEN line
            check(q.returncode != 0 and hit, 'mutation %d caught (%s)' % (m, what))
    print('ALL PASS' if not FAILS else '%d FAILED' % len(FAILS))
    return 1 if FAILS else 0


if __name__ == '__main__':
    sys.exit(main())
