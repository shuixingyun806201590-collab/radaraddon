"""Offline WEZ (launch envelope) generator for the ACM brain (PL-008 A2).

Reads the missile numbers straight from the Java source (MissileFlightProfiles p(...) blocks,
CombatRangeConfig, AamProfile semantics) so the table cannot silently drift from the kernel tables, then
integrates a point-mass speed model per tick and writes
src/main/resources/data/radaraddon/acm/wez.json.

Model / assumptions (flagged for numeric review, PL-008 "Astra 复核"):
  * Speed only along the path, matching FlightKernelWork's aero branch:
      powered: v += thrustAt(age) - dragCoeff*rho*v^2, capped at maxSpeed + launch-platform speed
      coast:   v -= dragCoeff*rho*v^2 and v <= v_burnout * coastDrag^n
    rho = FlightKernelWork.density(y) = clamp(1 - (y-63)/2300, 0.58, 1). Climb costs g*sin(gamma), g = 0.025 b/t^2.
  * Straight collision-course flight (the missile always flies to the future intercept point); guidance/turn
    losses are folded into a 1.05 path factor. Induced drag and the AI structural-G cut are ignored.
  * Launch speed = own speed + 0.5 b/t; base altitude 200 (own), target at 200 + altDiff.
  * Kill criteria: intercept reached with missile speed >= max(minControlSpeed, 1.0) b/t, path length within the
    flight envelope (MissileBurnout.envelope = CombatRangeConfig *_FLY) and within 1200 ticks.
  * Rmax: target holds speed/heading (aspect 0 = flying at the shooter, 180 = straight away).
    Rne: target reacts after 20 ticks by turning straight away at 1.15x its speed (afterburner) - the
    "no escape" range; always <= Rmax for the same cell.
  * Seeker limits (IR lock range 600, radar lock / illumination) are NOT in the table: fire control applies them.

Usage: python3 tools/ai/acm_wez_gen.py [--check]   (--check: regenerate in memory and compare with the file)
"""
from __future__ import annotations

import argparse
import json
import math
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
OUT = ROOT / 'src/main/resources/data/radaraddon/acm/wez.json'

AXES = {
    'ownSpeed': [1.5, 2.5, 3.5],
    'altDiff': [-300.0, -150.0, 0.0, 150.0, 300.0],
    'aspect': [0.0, 45.0, 90.0, 135.0, 180.0],
    'tgtSpeed': [1.5, 2.5, 3.5],
}
BASE_ALT = 200.0
PATH_FACTOR = 1.05
LAUNCH_ADD = 0.5
GRAVITY = 0.025
HORIZON = 1200
REACT_TICKS = 20
RUN_MUL = 1.15

KINDS = {
    # json key: (AamKind in MissileFlightProfiles.resolve, flight envelope constant)
    'IR_FOX2': ('IR_FOX2', 'CLOSE_AAM_FLY'),
    'SARH_FOX1': ('SARH_FOX1', 'MEDIUM_AAM_FLY'),
    'ARH_FOX3_MED': ('ARH_FOX3_MED', 'MEDIUM_RADAR_A_FLY'),
    'ARH_FOX3_MED_2': ('ARH_FOX3_MED_2', 'MEDIUM_RADAR_D_FLY'),
    'ARH_FOX3_FAR': ('ARH_FOX3_FAR', 'FAR_AAM_FLY'),
}


def java_constants(path: Path) -> dict[str, str]:
    text = path.read_text(encoding='utf-8')
    out = {}
    for m in re.finditer(r'public\s+static\s+final\s+(?:double|float|int)\s+(\w+)\s*=\s*([^;]+);', text):
        out[m.group(1)] = m.group(2).strip()
    return out


def evaluate(expr: str, consts: dict[str, str], depth: int = 0) -> float:
    expr = expr.strip()
    if depth > 8:
        raise ValueError('constant recursion: ' + expr)
    m = re.fullmatch(r'FlightAeroCoeff\.balance\((.+),(.+)\)', expr)
    if m:
        t = evaluate(m.group(1), consts, depth + 1)
        v = evaluate(m.group(2), consts, depth + 1)
        return t / (v * v) if v > 1e-6 else 0.0
    expr = re.sub(r'(\d)[fFdD]\b', r'\1', expr)
    m = re.fullmatch(r'(?:\w+\.)?([A-Z_][A-Z0-9_]*)', expr)
    if m and m.group(1) in consts:
        return evaluate(consts[m.group(1)], consts, depth + 1)
    if re.fullmatch(r'[0-9.eE+\-*/ ()]+', expr):
        return float(eval(expr, {'__builtins__': {}}))  # numeric literal arithmetic only
    if expr in ('true', 'false'):
        return 1.0 if expr == 'true' else 0.0
    raise ValueError('cannot evaluate ' + expr)


def split_args(s: str) -> list[str]:
    out, depth, cur = [], 0, ''
    for ch in s:
        if ch == '(':
            depth += 1
        elif ch == ')':
            depth -= 1
        if ch == ',' and depth == 0:
            out.append(cur)
            cur = ''
        else:
            cur += ch
    if cur.strip():
        out.append(cur)
    return [a.strip() for a in out]


P_FIELDS = ['turn', 'thrust', 'maxSpeed', 'minSpeed', 'maxDive', 'gravity', 'topAttack', 'boostTicks',
            'burnTicks', 'boostMul', 'poweredDrag', 'coastDrag', 'turnLoss', 'gMid', 'gTerminal',
            'minControlSpeed', 'dragCoeff', 'inducedCoeff']


def profile(kind: str, consts: dict[str, str]) -> dict[str, float]:
    text = (SRC / 'MissileFlightProfiles.java').read_text(encoding='utf-8')
    key = 'if (kind == AamKind.' + kind + ')'
    at = text.find(key)
    if at < 0:
        raise ValueError('no profile block for ' + kind)
    start = text.find('return p(', at) + len('return p(')
    depth, i = 1, start
    while depth:
        if text[i] == '(':
            depth += 1
        elif text[i] == ')':
            depth -= 1
        i += 1
    args = split_args(text[start:i - 1])
    if len(args) != len(P_FIELDS):
        raise ValueError('unexpected p(...) arity for ' + kind)
    return {name: evaluate(a, consts) for name, a in zip(P_FIELDS, args)}


def load_specs() -> dict[str, dict[str, float]]:
    consts = {}
    consts.update(java_constants(SRC / 'combat/CombatRangeConfig.java'))
    consts.update(java_constants(SRC / 'flight/FlightAeroCoeff.java'))
    specs = {}
    for key, (kind, fly) in KINDS.items():
        p = profile(kind, consts)
        p['maxFly'] = evaluate(fly, consts)
        specs[key] = p
    return specs


def density(y: float) -> float:
    d = 1.0 - max(0.0, y - 63.0) / 2300.0
    return min(1.0, max(0.58, d))


def thrust_at(s: dict, age: int) -> float:
    if age >= s['burnTicks']:
        return 0.0
    mul = max(1.0, s['boostMul']) if age < s['boostTicks'] else 1.0
    return s['thrust'] * mul


def intercept(s: dict, own_speed: float, rng: float, alt_diff: float, aspect: float, tgt_speed: float,
              evade: bool) -> bool:
    """True when the missile reaches the target with enough speed (see module docstring)."""
    v = own_speed + LAUNCH_ADD
    stack = own_speed
    burnout = v
    flown = 0.0
    # target frame: shooter at origin, target at (rng, alt_diff, 0); aspect 0 = target flying toward -x.
    tx, ty, tz = rng, alt_diff, 0.0
    a = math.radians(aspect)
    tvx, tvz = -math.cos(a) * tgt_speed, math.sin(a) * tgt_speed
    for t in range(HORIZON):
        if evade and t == REACT_TICKS:
            h = math.hypot(tx, tz)
            run = tgt_speed * RUN_MUL
            tvx, tvz = (tx / h * run, tz / h * run) if h > 1e-6 else (run, 0.0)
        tx += tvx
        tz += tvz
        dist = math.sqrt(tx * tx + ty * ty + tz * tz) * PATH_FACTOR
        sin_climb = (ty / dist) if dist > 1e-6 else 0.0
        rho = density(BASE_ALT + alt_diff * 0.5)
        if t == s['burnTicks']:
            burnout = v
        powered = t < s['burnTicks']
        v += thrust_at(s, t)
        v -= s['dragCoeff'] * rho * v * v
        v -= GRAVITY * sin_climb
        if powered:
            v = min(v, s['maxSpeed'] + stack)
        else:
            v = min(v, burnout * s['coastDrag'] ** (t - s['burnTicks']))
        v = max(0.0, v)
        flown += v
        if flown > s['maxFly']:
            return False
        if flown >= dist:
            return v >= max(s['minControlSpeed'], 1.0)
        if not powered and v < max(s['minControlSpeed'], 1.0):
            return False
    return False


def max_range(s: dict, own_speed: float, alt_diff: float, aspect: float, tgt_speed: float, evade: bool) -> float:
    lo, hi = 0.0, 14000.0
    if not intercept(s, own_speed, 60.0, alt_diff, aspect, tgt_speed, evade):
        return 0.0
    for _ in range(22):
        mid = (lo + hi) / 2.0
        if intercept(s, own_speed, mid, alt_diff, aspect, tgt_speed, evade):
            lo = mid
        else:
            hi = mid
    return lo


def build(radar_only: bool = False) -> dict:
    specs = load_specs()
    kinds = {}
    for key, s in specs.items():
        if radar_only and key == 'IR_FOX2':
            continue
        rmax, rne = [], []
        for own in AXES['ownSpeed']:
            for alt in AXES['altDiff']:
                for asp in AXES['aspect']:
                    for tgt in AXES['tgtSpeed']:
                        a = max_range(s, own, alt, asp, tgt, False)
                        b = min(a, max_range(s, own, alt, asp, tgt, True))
                        rmax.append(round(a))
                        rne.append(round(b))
        kinds[key] = {'rmax': rmax, 'rne': rne,
                      'source': {k: round(v, 6) for k, v in s.items() if k in (
                          'thrust', 'maxSpeed', 'boostTicks', 'burnTicks', 'boostMul', 'coastDrag', 'dragCoeff',
                          'minControlSpeed', 'maxFly')}}
    return {
        'version': 1,
        'generator': 'tools/ai/acm_wez_gen.py',
        'units': 'blocks; speeds blocks/tick; aspect deg (0 = target nose on shooter, 180 = flying away)',
        'order': 'ownSpeed, altDiff, aspect, tgtSpeed (row-major, last axis fastest)',
        'review': 'numbers pending GPT 6 Astra review (PL-008)',
        'assumptions': [l.strip() for l in (__doc__ or '').split('Model / assumptions')[1].split('Usage:')[0]
                        .strip().splitlines() if l.strip()],
        'axes': AXES,
        'kinds': kinds,
    }


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('--check', action='store_true', help='fast: source numbers in wez.json match the Java')
    ap.add_argument('--full', action='store_true', help='with --check: regenerate every cell and compare')
    ap.add_argument('--radar-only', action='store_true', help='update or check radar rows without changing the independent IR table')
    args = ap.parse_args()
    if args.check:
        if not OUT.exists():
            print('FAIL wez.json missing')
            return 1
        shipped = json.loads(OUT.read_text(encoding='utf-8'))
        specs = load_specs()
        for key, s in specs.items():
            if args.radar_only and key == 'IR_FOX2':
                continue
            src = shipped['kinds'].get(key, {}).get('source', {})
            if not src:
                print(f'FAIL wez.json missing source for {key}')
                return 1
            for k, v in src.items():
                if abs(s[k] - v) > 1e-6:
                    print(f'FAIL wez.json stale: {key}.{k} shipped {v} source {s[k]}; rerun acm_wez_gen.py')
                    return 1
        rows = {k: v for k, v in shipped['kinds'].items() if not args.radar_only or k != 'IR_FOX2'}
        if args.full and build(args.radar_only)['kinds'] != rows:
            print('FAIL wez.json cells differ from a fresh run')
            return 1
        print('OK wez.json matches source numbers')
        return 0
    data = build(args.radar_only)
    if args.radar_only:
        shipped = json.loads(OUT.read_text(encoding='utf-8'))
        if shipped['axes'] != data['axes']:
            raise ValueError('cannot partially update a different WEZ grid')
        shipped['kinds'].update(data['kinds'])
        data = shipped
    text = json.dumps(data, ensure_ascii=False, indent=1) + '\n'
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(text, encoding='utf-8')
    print('wrote', OUT.relative_to(ROOT), 'kinds', ', '.join(data['kinds']))
    return 0


if __name__ == '__main__':
    sys.exit(main())
