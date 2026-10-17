"""ACM offline PRE-TRAINING: evolve the maneuver part of AcmGenome over thousands of seeded duels in minutes.

What it does
  * compiles the REAL pure classes (ai/acm contract + AcmGenome/AcmGenomes/AcmTierBook, ai/acm/maneuver,
    ai/acm/train state machine / fitness / evolution) plus tools/ai/acm/AcmDuelSim.java (the point-mass duel
    simulator shared with test_acm_a3a4) and tools/ai/acm/AcmOfflineTrain.java;
  * runs the same (mu+lambda) training loop as the in-game `/radar_acm train` (AcmTrainState), except that every
    "round" is a simulated 1v1 WVR duel (half vs the previous champion, half vs a pure-pursuit baseline standing in
    for the legacy brain) and only AcmGenome.MANEUVER_SUBSET is bred (persona + BFM/energy thresholds);
  * writes a tiers.json in the shipped format (ace = best, veteran = 2nd, rookie = 3rd).

IMPORTANT: sim != game. No missiles, radar, RWR, terrain, TAOV dynamics or real loadouts. The missile/defense
thresholds stay at their defaults. Use the result as a starting point, test it in game via
<world>/radaraddon/acm/tiers.json + `/radar_acm tier reload`, and confirm with bench rounds / in-game training
before shipping it as src/main/resources/data/radaraddon/acm/tiers.json.

Usage
  python3 tools/ai/acm_train_offline.py [--generations 30] [--population 12] [--duels 24] [--seed 1]
                                        [--heldout 400] [--out build/acm-offline/tiers.json] [--jdk <JDK 17>]
JDK: --jdk, then JAVA_HOME, then PATH (javac/java, with or without .exe).
"""
from __future__ import annotations

import argparse
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
ACM = SRC / 'ai/acm'
CONTRACT = ['AcmSelf', 'AcmContact', 'AcmThreatView', 'AcmCommand', 'AcmManeuverHook', 'AcmManeuvers', 'AcmUnits',
            'AcmGenome', 'AcmGenomes', 'AcmTierBook', 'AcmJson', 'AcmTier']
TRAIN = ['AcmRng', 'AcmRoundResult', 'AcmFitness', 'AcmTrainRanges', 'AcmTrainModes', 'AcmTrainHall',
         'AcmPromotion', 'AcmEvolution', 'AcmTrainConfig', 'AcmTrainPlan', 'AcmTrainState']
TOOLS = [ROOT / 'tools/ai/acm/AcmDuelSim.java', ROOT / 'tools/ai/acm/AcmOfflineTrain.java']


def tool(name: str) -> str:
    """--jdk, then JAVA_HOME, then PATH; with or without .exe (W1/EW-10 convention)."""
    jdk = None
    if '--jdk' in sys.argv:
        jdk = sys.argv[sys.argv.index('--jdk') + 1]
    jdk = jdk or os.environ.get('JAVA_HOME')
    if jdk:
        for cand in (name, name + '.exe'):
            path = Path(jdk) / 'bin' / cand
            if path.exists():
                return str(path)
    found = shutil.which(name)
    if found:
        return found
    raise SystemExit('No ' + name + ' found; pass --jdk <JDK 17> or set JAVA_HOME')


def sources(overrides: dict | None = None) -> dict:
    """{relative path under src/: text}; overrides maps a file name to replacement text (mutation demos)."""
    overrides = overrides or {}
    out = {}

    def add(rel: str, path: Path):
        out[rel] = overrides.get(path.name, path.read_text(encoding='utf-8'))

    for n in CONTRACT:
        add(f'com/yourname/radaraddon/ai/acm/{n}.java', ACM / f'{n}.java')
    for p in sorted((ACM / 'maneuver').glob('*.java')):
        add(f'com/yourname/radaraddon/ai/acm/maneuver/{p.name}', p)
    for n in TRAIN:
        add(f'com/yourname/radaraddon/ai/acm/train/{n}.java', ACM / 'train' / f'{n}.java')
    for p in TOOLS:
        add(p.name, p)
    return out


def compile_to(tmp: Path, overrides: dict | None = None) -> Path:
    src = tmp / 'src'
    out = tmp / 'out'
    out.mkdir(parents=True, exist_ok=True)
    files = []
    for rel, text in sources(overrides).items():
        p = src / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text, encoding='utf-8')
        files.append(str(p))
    r = subprocess.run([tool('javac'), '--release', '17', '-encoding', 'UTF-8', '-nowarn', '-d', str(out), *files],
                       capture_output=True, text=True)
    if r.returncode != 0:
        raise SystemExit('javac failed\n' + r.stdout + r.stderr)
    return out


def run_offline(generations: int, population: int, duels: int, seed: int, out: Path, heldout: int,
                overrides: dict | None = None) -> dict:
    """Compiles, runs, parses. Returns {gens: [(best, mean)], heldout_default, heldout_champion, duels, seconds, tiers}."""
    with tempfile.TemporaryDirectory() as d:
        classes = compile_to(Path(d), overrides)
        r = subprocess.run([tool('java'), '-cp', str(classes), 'AcmOfflineTrain', str(generations), str(population),
                            str(duels), str(seed), str(out), str(heldout)], capture_output=True, text=True)
    if r.returncode != 0:
        raise SystemExit('offline training failed\n' + r.stdout + r.stderr)
    res = {'gens': [], 'stdout': r.stdout}
    for line in r.stdout.splitlines():
        m = re.match(r'GEN (\d+) best (\S+) mean (\S+)', line)
        if m:
            res['gens'].append((float(m.group(2)), float(m.group(3))))
        m = re.match(r'HELDOUT default (\S+) champion (\S+)', line)
        if m:
            res['heldout_default'] = float(m.group(1))
            res['heldout_champion'] = float(m.group(2))
        m = re.match(r'DUELS (\d+) seconds (\S+)', line)
        if m:
            res['duels'] = int(m.group(1))
            res['seconds'] = float(m.group(2))
        if line.startswith('TIERS '):
            res['tiers'] = line[6:].strip()
        if line.startswith('CHAMPION '):
            res['champion'] = line[9:].strip()
    return res


def main() -> int:
    ap = argparse.ArgumentParser(description='ACM offline pre-training (sim != game; see module doc).')
    ap.add_argument('--generations', type=int, default=30)
    ap.add_argument('--population', type=int, default=12)
    ap.add_argument('--duels', type=int, default=24, help='duels per candidate per generation')
    ap.add_argument('--seed', type=int, default=1)
    ap.add_argument('--heldout', type=int, default=400, help='unseen duels to compare default vs champion')
    ap.add_argument('--out', type=Path, default=ROOT / 'build/acm-offline/tiers.json')
    ap.add_argument('--jdk', default=None, help='JDK 17 home (else JAVA_HOME / PATH)')
    a = ap.parse_args()
    res = run_offline(a.generations, a.population, a.duels, a.seed, a.out, a.heldout)
    for i, (best, mean) in enumerate(res['gens']):
        print(f'gen {i:3d}  best {best:8.3f}  mean {mean:8.3f}')
    print(f"held-out fitness ({a.heldout} unseen duels): default {res['heldout_default']:.3f} -> champion "
          f"{res['heldout_champion']:.3f}")
    print(f"{res['duels']} training duels in {res['seconds']:.1f} s")
    print('champion genome: ' + res.get('champion', '?'))
    print('wrote ' + res['tiers'])
    print('PRE-TRAIN ONLY (sim != game). Try in game: copy to <world>/radaraddon/acm/tiers.json, '
          '/radar_acm tier reload, then bench/train in game before shipping it as '
          'src/main/resources/data/radaraddon/acm/tiers.json.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
