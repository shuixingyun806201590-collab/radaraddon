"""tools/ai/taov_flight_model.py against what is known about TAOV flight (user 10-25 "解析透控制学和taov").

- Blueprint knobs are read from the real FV-80 / noxes blueprints (not guessed).
- The two ace traces (tools/ai/fixtures/ace, 10-25 07:49 untuned, 08:16 with the ace's speed/turn tune) show the anchors the
  provisional law must reproduce: cruise = ideal_speed, launch acceleration capped at max_delta_velocity per tick, nose
  rate within max omega (rad/s), no yaw at standstill, velocity within a few degrees of the nose.
- The provisional law replays the 07:49 launch. When TAOV's own law is ported (LAW != "provisional"), these anchors stay.
"""
import math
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
      and fv["max_delta_velocity"] == 1.4 and fv["general_gain"] == 0.7 and fv["angle_tolerance"] == 40,
      "FV-80 and noxes2 share TAOV's ai_flight tune: ideal 48 m/s, yaw/pitch omega 1.0, max delta-v 1.4, gain 0.7, tolerance 40")

untuned = m.measure(m.load_trace(FIX / "ace_20261025_074941.ndjson"))
tuned = m.measure(m.load_trace(FIX / "ace_20261025_081605.ndjson"))
check(abs(untuned["cruise"] - fv["ideal_speed"]) < 2.0, f"untuned cruise {untuned['cruise']:.1f} m/s = ideal_speed")
cap = fv["max_delta_velocity"] / m.TICK
check(abs(untuned["launch_accel"] - cap) < 0.2 * cap, f"launch accel {untuned['launch_accel']:.1f} m/s^2 = max_delta_velocity per tick ({cap:.0f})")
check(untuned["nose_rate_p90"] <= 1.05 * fv["max_yaw_omega"] < tuned["nose_rate_p90"] <= 3.6,
      f"nose rate p90 {untuned['nose_rate_p90']:.2f} rad/s within omega 1.0 untuned, {tuned['nose_rate_p90']:.2f} with the ace tune (3.6 / 2.0): omega is rad/s")
check(untuned["slow_yaw_median"] < 0.05 and tuned["slow_yaw_median"] < 0.05, "no yaw at standstill")
check(untuned["lag_median"] < math.radians(5) and tuned["lag_median"] < math.radians(5), "velocity stays within a few degrees of the nose")

# provisional law: launch from rest and turns
fly = m.simulate(fv, lambda s: (0.0, 0.0, 1.0), 4.0)
speeds = [m.norm(s["v"]) for s in fly]
check(abs(speeds[-1] - 48) < 1.0, f"model cruises at ideal_speed ({speeds[-1]:.1f})")
check(max(b - a for a, b in zip(speeds, speeds[1:])) <= fv["max_delta_velocity"] + 1e-9, "model never gains more than max_delta_velocity in a tick")
up = m.launch(m.load_trace(FIX / "ace_20261025_074941.ndjson"))
err = max(abs(sp - speeds[min(len(speeds) - 1, int(round(t / m.TICK)))]) for t, sp in up if t <= 2.5)
check(err < 6.0, f"model replays the 07:49 launch speed within {err:.1f} m/s")
turn = m.simulate(fv, lambda s: (1.0, 0.0, 0.0), 3.0, state=m.new_state(vel=(0.0, 0.0, 48.0)))
t90 = next(i for i, s in enumerate(turn) if m.angle(s["n"], (1.0, 0.0, 0.0)) < 1e-3) * m.TICK
check(abs(t90 - (math.pi / 2) / fv["max_yaw_omega"]) <= m.TICK, f"model turns 90 degrees at the omega cap ({t90:.2f} s)")
still = m.simulate(fv, lambda s: (1.0, 0.0, 0.0), 1.0, state=m.new_state(), ideal_speed=0.0)
check(m.angle(still[-1]["n"], (0.0, 0.0, 1.0)) < 1e-6, "model does not yaw while parked (speed target 0)")
check(m.LAW in ("provisional", "taov-0.7.21"), f"law is labelled ({m.LAW})")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} taov_flight_model {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
