"""Offline model of how a TAOV AI aircraft flies (user 10-25: "解析透控制学和taov"; tools/ai/ace_viewer.html replays it).

Three layers, each marked by how much we know (report docs/ai/reports/2026-10-25-taov-ai-control.md):
- blueprint_flight_params(): the ai_flight knobs TAOV stores in a blueprint (read, not guessed).
- measure(): what the TAOV-flown parts of an AceTrace NDJSON show (trajectory fit; SAMPLE = 5 ticks, so rates are coarse).
- step(): the flight law. LAW says which one: "provisional" = first-order fit to the traces below, to be replaced by the
  AIAirForceInducer.aiAirControlLinear / wm() port once docs/ai/reports/2026-10-25-taov-decompile-notes.md exists (card
  docs/ai/tasks/2026-10-25-taov-decompile-notes.md). Never present a provisional result as TAOV's own.

Units: m (= blocks), m/s, rad/s; one server tick = TICK s. Plain functions and dicts, no game dependency.
"""
import json
import math
import struct
import sys
from pathlib import Path

LAW = "provisional"
TICK = 0.05
PHYS_TICK = 1.0 / 60.0  # VS physics step; ControlCraft's controllers use ts = 0.01667
G = 10.0  # VS gravity (ControlCraft SpatialSchedule adds +10 m/s^2 up to hover)

# ai_flight saveloads keys (blueprint NBT, all doubles except manual)
FLIGHT_KEYS = ("ideal_speed", "speed", "max_yaw_omega", "max_pitch_omega", "max_twist_omega", "general_gain", "gain_yaw",
               "gain_pitch", "gain_aggressive_roll", "gain_leveling_roll", "angle_tolerance", "gain_velocity",
               "max_delta_velocity", "w2v_extra_drag", "basic_fwd_drag", "manual")

# Trajectory fit of the provisional law (measure() on tools/ai/fixtures/ace, see test_taov_flight_model.py):
# speed approaches its target first-order at SPEED_K per second, never faster than max_delta_velocity per server tick
# (07:49 launch: 26-30 m/s^2 = 1.4 x 20); the velocity vector follows the nose within a tick (1.7 degrees median lag).
SPEED_K = 1.2
W2V_K = 20.0


# ---------------------------------------------------------------- blueprint
def _plain(t):
    if isinstance(t, tuple) and len(t) == 2 and isinstance(t[0], int):
        v = t[1]
        if isinstance(v, dict):
            return {a: _plain(b) for a, b in v.items()}
        if isinstance(v, list):
            return [_plain(x) for x in v]
        return v
    return t


def _value(x):
    v = x.get("value") if isinstance(x, dict) else x
    if isinstance(v, (bytes, bytearray)) and len(v) == 8:
        return struct.unpack(">d", v)[0]
    if isinstance(v, (bytes, bytearray)) and len(v) == 4:
        return struct.unpack(">f", v)[0]
    return v


def blueprint_flight_params(path):
    """The ai_flight knobs of a TAOV blueprint .nbt (first ai_flight block), as {key: float}."""
    sys.path.insert(0, str(Path(__file__).resolve().parent))
    import jar_ai_blueprint as jb
    _, bp = jb.read_nbt(Path(path).read_bytes())
    tags = _plain(bp["schematicsContent"][1]["saved_be_tags"])
    for tag in tags.values():
        if isinstance(tag, dict) and tag.get("id") == "taov_core:ai_flight":
            loads = tag.get("saveloads", {})
            return {k: float(_value(loads[k])) for k in FLIGHT_KEYS if k in loads}
    return None


# ---------------------------------------------------------------- traces
def load_trace(path):
    """fly rows of an AceTrace NDJSON, one per tick (early traces wrote each tick once per dimension)."""
    seen, out = set(), []
    for line in Path(path).read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        r = json.loads(line)
        if r.get("k") != "fly" or r["t"] in seen:
            continue
        seen.add(r["t"])
        out.append(r)
    return out


def norm(v):
    return math.sqrt(sum(c * c for c in v))


def angle(a, b):
    na, nb = norm(a), norm(b)
    if na < 1e-9 or nb < 1e-9:
        return float("nan")
    return math.acos(max(-1.0, min(1.0, sum(x * y for x, y in zip(a, b)) / (na * nb))))


def heading(n):
    return math.atan2(n[0], n[2])


def _wrap(a):
    while a > math.pi:
        a -= 2 * math.pi
    while a < -math.pi:
        a += 2 * math.pi
    return a


def _quantile(xs, q):
    xs = sorted(x for x in xs if x == x)
    return xs[min(len(xs) - 1, int(q * len(xs)))] if xs else float("nan")


def pairs(trace, t_from=0.0, max_dt=0.3):
    """Consecutive TAOV-flown samples: (t, dt, speed, accel, nose rate, path rate, nose-velocity angle, yaw rate)."""
    out = []
    t0 = trace[0]["t"] if trace else 0
    for a, b in zip(trace, trace[1:]):
        if a.get("s") != "taov" or b.get("s") != "taov" or (a["t"] - t0) * TICK < t_from:
            continue
        dt = (b["t"] - a["t"]) * TICK
        if not 0 < dt <= max_dt:
            continue
        va, vb = norm(a["v"]), norm(b["v"])
        out.append(((a["t"] - t0) * TICK, dt, (va + vb) / 2, (vb - va) / dt, angle(a["n"], b["n"]) / dt,
                    angle(a["v"], b["v"]) / dt if va > 5 else float("nan"),
                    angle(a["n"], a["v"]) if va > 5 else float("nan"),
                    abs(_wrap(heading(b["n"]) - heading(a["n"]))) / dt))
    return out


def launch(trace):
    """The first take-off from rest: (time s, speed m/s) samples until the speed stops rising (TAOV-flown only)."""
    out, t0, started = [], None, False
    for r in trace:
        if r.get("s") != "taov":
            break
        sp = norm(r["v"])
        if not started and sp < 2.0:
            t0, started = r["t"], True
        if started:
            out.append(((r["t"] - t0) * TICK, sp))
            if len(out) > 4 and sp < out[-2][1] - 0.5:
                break
    return out


def measure(trace, t_from=0.0):
    """What the TAOV-flown samples show: cruise speed, launch accel cap and first-order speed gain, nose rate p90 above
    20 m/s, nose-velocity lag, yaw rate at standstill (rad, rad/s, m/s, m/s^2)."""
    p = pairs(trace, t_from)
    cruise = _quantile([s for _, _, s, acc, *_ in p if s > 20 and abs(acc) < 2], 0.5)
    up = launch(trace)
    acc = [((b[1] - a[1]) / (b[0] - a[0]), a[1]) for a, b in zip(up, up[1:]) if b[0] > a[0]]
    capped = [x for x, sp in acc if cruise - sp > 24]
    gains = [x / (cruise - sp) for x, sp in acc if 5 < cruise - sp < 20]
    return {"samples": len(p), "cruise": cruise, "launch_accel": _quantile(capped, 0.5), "speed_k": _quantile(gains, 0.5),
            "nose_rate_p90": _quantile([x[4] for x in p if x[2] > 20], 0.9),
            "lag_median": _quantile([x[6] for x in p if x[2] > 20], 0.5),
            "slow_yaw_median": _quantile([x[7] for x in p if x[2] < 3], 0.5)}


# ---------------------------------------------------------------- law
def new_state(pos=(0.0, 200.0, 0.0), vel=(0.0, 0.0, 0.0), nose=(0.0, 0.0, 1.0)):
    return {"p": list(pos), "v": list(vel), "n": list(nose), "t": 0.0}


def _rotate_toward(a, b, max_angle):
    """Unit vector a turned toward unit vector b by at most max_angle (radians)."""
    th = angle(a, b)
    if not th == th or th <= max_angle or th < 1e-9:
        return list(b)
    k = [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]
    kn = norm(k)
    if kn < 1e-9:
        return list(a)
    k = [c / kn for c in k]
    c, s = math.cos(max_angle), math.sin(max_angle)
    kxa = [k[1] * a[2] - k[2] * a[1], k[2] * a[0] - k[0] * a[2], k[0] * a[1] - k[1] * a[0]]
    kda = sum(x * y for x, y in zip(k, a))
    r = [a[i] * c + kxa[i] * s + k[i] * kda * (1 - c) for i in range(3)]
    rn = norm(r)
    return [x / rn for x in r]


def step(state, direction, params, ideal_speed=None):
    """One server tick of the provisional law: nose turns toward `direction` at most max(yaw, pitch) omega (no yaw at
    standstill, as the traces show); speed goes first-order toward ideal_speed, at most max_delta_velocity per tick; the
    velocity vector swings toward the nose. No gravity or ground yet: the traces show TAOV holding the speed and the
    velocity on the nose even in a 40-degree dive; how it does so (thrust vs gravity) waits for the decompile notes."""
    d = list(direction)
    dn = norm(d)
    d = [c / dn for c in d] if dn > 1e-9 else list(state["n"])
    v = state["v"]
    speed = norm(v)
    cap = max(params["max_yaw_omega"], params["max_pitch_omega"])
    if speed < 1.0:
        # no yaw at standstill: keep heading, pitch only
        h = math.hypot(state["n"][0], state["n"][2]) or 1.0
        hz = [state["n"][0] / h, 0.0, state["n"][2] / h]
        el = math.atan2(d[1], math.hypot(d[0], d[2]))
        d = [hz[0] * math.cos(el), math.sin(el), hz[2] * math.cos(el)]
        cap = params["max_pitch_omega"]
    n = _rotate_toward(state["n"], d, cap * TICK)
    target = params.get("ideal_speed", 48.0) if ideal_speed is None else ideal_speed
    dv = max(-params["max_delta_velocity"], min(params["max_delta_velocity"], SPEED_K * (target - speed) * TICK))
    speed = max(0.0, speed + dv)
    vdir = [c / norm(v) for c in v] if norm(v) > 1e-6 else list(n)
    lag = angle(vdir, n)
    vdir = _rotate_toward(vdir, n, min(1.0, W2V_K * TICK) * (lag if lag == lag else 0.0))
    nv = [c * speed for c in vdir]
    p = [state["p"][i] + nv[i] * TICK for i in range(3)]
    return {"p": p, "v": nv, "n": n, "t": state["t"] + TICK}


def simulate(params, direction_of, seconds, state=None, ideal_speed=None):
    """Fly `seconds` with direction_of(state) -> desired direction; returns the list of states (one per tick)."""
    s = state or new_state()
    out = [s]
    for _ in range(int(round(seconds / TICK))):
        s = step(s, direction_of(s), params, ideal_speed)
        out.append(s)
    return out


if __name__ == "__main__":
    for arg in sys.argv[1:]:
        if arg.endswith(".nbt"):
            print(arg, blueprint_flight_params(arg))
        else:
            print(arg, measure(load_trace(arg)))
