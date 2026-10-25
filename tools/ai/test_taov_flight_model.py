"""tools/ai/taov_flight_model.py = TAOV 0.7.21's flight law (user 10-25 "解析透控制学和taov").

- Blueprint knobs are read from the real FV-80 / noxes blueprints.
- The law's mechanisms, straight from the decompiled AIAirForceInducer / AirController: level flight at idealSpeed holds
  height; at rest it cannot turn and sinks 8 m/s^2; turn rate never above the wm() caps (and (v / 0.75 ideal)^2 below that);
  a hard turn settles maxDeltaVelocity under the commanded speed; an omega x v spike makes TAOV skip the whole step; a tiny
  maxPitchOmega multiplies the yaw / roll caps; a straight-up command gives no torque.
- Replay: the 07:49 trace (blueprint knobs, TAOV flying) from 2.5 s, the model steered at the recorded nose, stays close.
- The JavaScript copy in tools/ai/ace_viewer.html (block taov_flight_model) flies the same as the Python (node).
"""
import json
import math
import re
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools/ai"))
import taov_flight_model as m  # noqa: E402

PASS = FAIL = 0
BP = ROOT / "src/main/resources/data/radaraddon/ai_schematics"
FIX = ROOT / "tools/ai/fixtures/ace"


def check(ok, what):
    global PASS, FAIL
    if ok:
        PASS += 1
        print("PASS", what)
    else:
        FAIL += 1
        print("FAIL", what)


fv = m.blueprint_flight_params(BP / "default-FV-80.nbt")
noxes = m.blueprint_flight_params(BP / "default-noxes2.nbt")
check(fv == noxes and fv["ideal_speed"] == 48 and fv["max_yaw_omega"] == 1 and fv["max_pitch_omega"] == 1
      and fv["max_delta_velocity"] == 1.4 and fv["gain_velocity"] == 15 and fv["angle_tolerance"] == 40,
      "FV-80 and noxes2 share TAOV's ai_flight tune: ideal 48 m/s, yaw/pitch omega 1.0, max delta-v 1.4, velocity gain 15")
check(m.LAW == "taov-0.7.21", "the law is TAOV 0.7.21's, ported")

# --- mechanisms
cruise = m.simulate(fv, lambda s, t: ((0.0, 0.0, 1.0), 48.0), 5.0, m.new_state(vel=(0.0, 0.0, 48.0)))
check(abs(cruise[-1]["p"][1] - 200.0) < 0.05 and abs(m.norm(cruise[-1]["v"]) - 48.0) < 0.05,
      "level at idealSpeed: anti-gravity 10 cancels gravity, speed held")
rest = m.new_state()
p = m.flight_params(fv)
m.command(rest, p, (1.0, 0.0, 0.0), 48.0)
v0 = list(rest["v"])
m.physics_step(rest, p)
acc = [(rest["v"][i] - v0[i]) / m.PHYS_TICK for i in range(3)]
check(abs(acc[1] + 8.0) < 1e-9 and abs(acc[2] - 1.4 * 15) < 1e-9 and m.norm(rest["w"]) == 0.0,
      f"at rest: sinks 8 m/s^2, drives {acc[2]:.0f} m/s^2 forward (1.4 x 15), cannot turn (wm = 0)")
turn = m.simulate(fv, lambda s, t: ((1.0, 0.0, 0.0), 48.0), 8.0, m.new_state(vel=(0.0, 0.0, 48.0)))
cap = math.hypot(1.0, 1.0)
body = [m._qrot(m._qconj(s["q"]), s["w"]) for s in turn]
peak = [max(abs(b[i]) for b in body) for i in range(3)]
t90 = next(s["t"] for s in turn if m._dot(s["nose"], [1.0, 0.0, 0.0]) > 0.99)
check(peak[0] <= cap + 1e-6 and peak[1] <= cap + 1e-6 and peak[2] <= 8.0 * cap + 1e-6 and peak[0] > 0.99 * cap and t90 < 1.5,
      f"90-degree turn: banks (roll {peak[2]:.1f} rad/s) and pulls at the pitch cap {peak[0]:.3f} = hypot(1,1); yaw {peak[1]:.2f}; done in {t90:.2f} s")
slow = m.new_state(vel=(0.0, 0.0, 30.0))
check(abs(m.caps(slow, p)[2] - (30.0 / (0.75 * 48.0)) ** 2 * cap) < 1e-12, "below 0.75 x idealSpeed the cap falls with (v / 36)^2")
circle = m.simulate(fv, lambda s, t: (m._cross([0.0, 1.0, 0.0], m.nose_of(s)), 48.0), 12.0, m.new_state(vel=(0.0, 0.0, 48.0)))
late = [m.norm(s["v"]) for s in circle[-60:]]
check(abs(sum(late) / len(late) - (48.0 - 1.4)) < 1.0, f"hard turn settles near speed - maxDeltaVelocity ({sum(late) / len(late):.1f} m/s)")
spike = m.new_state(vel=(0.0, 0.0, 130.0), omega=(0.0, 10.0, 0.0))
force, torque, why = m.control(spike, p)
check(why == "force" and force == [0.0, 0.0, 0.0], "omega x v of 1300 m/s^2: TAOV logs 'excessive force' and applies nothing (no anti-gravity either)")
tiny = m.flight_params(dict(fv, max_pitch_omega=0.05))
lim = m.caps(m.new_state(vel=(0.0, 0.0, 48.0)), tiny)
check(abs(lim[2] - math.hypot(0.05, 1.0)) < 1e-12 and abs(lim[1] - 1.0 * lim[2] / 0.05) < 1e-9 and abs(lim[0] - 8.0 * lim[2] / 0.05) < 1e-9,
      f"max pitch omega 0.05: pitch cap stays {lim[2]:.2f}, yaw cap becomes {lim[1]:.0f}, roll {lim[0]:.0f} rad/s")
up = m.new_state(vel=(0.0, 0.0, 48.0))
m.command(up, p, (0.0, 1.0, 0.0), 48.0)
force, torque, why = m.control(up, p)
check(torque == [0.0, 0.0, 0.0] and why is None, "straight-up command: JOML lookAlong gives NaN, TAOV applies no torque")

# --- replay: 07:49, blueprint knobs, TAOV flying; model steered at the recorded nose one sample ahead
tr = m.load_trace(FIX / "ace_20261025_074941.ndjson")
t0 = tr[0]["t"]
rows = [((r["t"] - t0) * m.TICK, r) for r in tr]


def nose_at(t, lead=0.25):
    tt = t + lead
    for (ta, a), (tb, b) in zip(rows, rows[1:]):
        if ta <= tt <= tb:
            f = (tt - ta) / (tb - ta) if tb > ta else 0.0
            return [a["n"][i] * (1 - f) + b["n"][i] * f for i in range(3)]
    return rows[-1][1]["n"]


start = next(r for t, r in rows if t >= 2.5)
ts = (start["t"] - t0) * m.TICK
sim = m.simulate(fv, lambda s, t: (nose_at(t + ts), 48.0), 7.0,
                 m.new_state(pos=start["p"], vel=start["v"], nose=start["n"], wing=start["w"]))
errs = []
for t, r in rows:
    if ts <= t <= ts + 7.0:
        s = sim[int(round((t - ts) / m.TICK))]
        pitch_r = math.asin(max(-1.0, min(1.0, r["n"][1])))
        pitch_s = math.asin(max(-1.0, min(1.0, s["nose"][1])))
        errs.append((abs(m.norm(r["v"]) - m.norm(s["v"])), abs(r["v"][1] - s["v"][1]), abs(math.degrees(pitch_r - pitch_s))))
worst = [max(e[i] for e in errs) for i in range(3)]
check(worst[0] < 2.5 and worst[1] < 5.0 and worst[2] < 6.0,
      f"07:49 replay 2.5-9.5 s: speed within {worst[0]:.1f} m/s, climb rate {worst[1]:.1f} m/s, pitch {worst[2]:.1f} deg")

# --- the viewer's JavaScript copy flies the same
viewer = (ROOT / "tools/ai/ace_viewer.html").read_text(encoding="utf-8")
mm = re.search(r"// BEGIN taov_flight_model\n(.*?)// END taov_flight_model", viewer, re.S)
node = shutil.which("node")
if not mm or not node:
    check(False, "viewer carries the taov_flight_model block and node is available")
else:
    script = mm.group(1) + r"""
const knobs = JSON.parse(process.argv[1]);
const run = (cmd, secs, init) => TAOV.simulate(knobs, cmd, secs, TAOV.newState(init));
const a = run((s, t) => [[1, 0, 0], 48], 6, { vel: [0, 0, 48] });
const b = run((s, t) => [[Math.sin(t), 0.2, Math.cos(t)], 40 + 5 * Math.sin(t)], 6, { vel: [0, -3, 30], nose: [0.3, -0.1, 1] });
const c = run((s, t) => [[0, 0, 1], 48], 2, {});
console.log(JSON.stringify([a, b, c].map(r => r.map(x => [x.p, x.v, x.w]))));
"""
    out = subprocess.run([node, "-e", script, json.dumps(fv)], capture_output=True, text=True)
    if out.returncode != 0:
        check(False, "viewer model runs under node: " + out.stderr[-400:])
    else:
        js = json.loads(out.stdout)
        cmds = [(lambda s, t: ((1.0, 0.0, 0.0), 48.0), 6, dict(vel=(0.0, 0.0, 48.0))),
                (lambda s, t: ((math.sin(t), 0.2, math.cos(t)), 40 + 5 * math.sin(t)), 6, dict(vel=(0.0, -3.0, 30.0), nose=(0.3, -0.1, 1.0))),
                (lambda s, t: ((0.0, 0.0, 1.0), 48.0), 2, {})]
        diff = 0.0
        for (cmd, secs, init), jr in zip(cmds, js):
            pr = m.simulate(fv, cmd, secs, m.new_state(**init))
            for x, y in zip(pr, jr):
                for a_, b_ in zip(x["p"] + x["v"] + x["w"], y[0] + y[1] + y[2]):
                    diff = max(diff, abs(a_ - b_))
        check(diff < 1e-6, f"viewer JavaScript and Python fly the same (max difference {diff:.2e})")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} taov_flight_model {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
