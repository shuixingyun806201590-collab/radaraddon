#!/usr/bin/env python3
"""ROULETTE-1 「磷光轮盘」 offline checks: compiles the real RouletteGame / RouletteView / RouletteItem / RouletteConfig /
RouletteOp (plus RouletteRules) with a FriendlyByteBuf stand-in and runs tools/ai/roulette-tests/RouletteChecks.java.
Does not claim: Forge compile, the screen, packets in game. Usage: python tools/ai/test_roulette1.py [--root <checkout>]"""
import pathlib, shutil, subprocess, sys, tempfile
from test_strike1_bomb_contract import S as STRIKE_STUBS

REPO = pathlib.Path(__file__).resolve().parents[2]
S = {k: STRIKE_STUBS[k] for k in ('net/minecraft/network/FriendlyByteBuf.java', 'net/minecraft/core/BlockPos.java')}
PROD = ['RouletteConfig.java', 'RouletteItem.java', 'RouletteOp.java', 'RouletteGame.java', 'RouletteView.java', 'RouletteRules.java']


def main() -> int:
    args = sys.argv[1:]
    root = pathlib.Path(args[args.index('--root') + 1]).resolve() if '--root' in args else REPO
    src = root / 'src/main/java/com/yourname/radaraddon/roulette'
    work = pathlib.Path(tempfile.mkdtemp(prefix='roul1-'))
    try:
        sd = work / 'src'
        for rel, body in S.items():
            p = sd / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(body, encoding='utf-8')
        sources = [str(p) for p in sd.rglob('*.java')] + [str(src / f) for f in PROD if (src / f).exists()]
        sources.append(str(REPO / 'tools/ai/roulette-tests/RouletteChecks.java'))
        out = work / 'out'
        out.mkdir()
        r = subprocess.run(['javac', '-encoding', 'UTF-8', '-nowarn', '-d', str(out), *sources], capture_output=True, text=True)
        if r.returncode != 0:
            err = (r.stdout + r.stderr).strip().splitlines()
            print('\n'.join(err[:30]))
            print(f'FAIL: javac ({len(err)} lines)')
            return 1
        return subprocess.run(['java', '-cp', str(out), 'com.yourname.radaraddon.roulette.RouletteChecks']).returncode
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
