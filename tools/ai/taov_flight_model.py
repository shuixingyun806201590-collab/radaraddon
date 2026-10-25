"""Offline model of how a TAOV AI aircraft flies (user 10-25: "解析透控制学和taov"; tools/ai/ace_viewer.html replays it).

Three layers, each marked by how much we know (report docs/ai/reports/2026-10-25-taov-ai-control.md):
- blueprint_flight_params(): the ai_flight knobs TAOV stores in a blueprint (read, not guessed).
- measure(): what the TAOV-flown parts of an AceTrace NDJSON show (trajectory fit; SAMPLE = 5 ticks, so rates are coarse).
- control() / physics_step() / simulate(): TAOV 0.7.21's own flight law (AIAirForceInducer.aiAirControlLinear +
  AirController), ported from the decompiled jar (LAW). tools/ai/ace_viewer.html carries the same code in JavaScript
  (block "taov_flight_model"; test_taov_flight_model.py runs both and compares).

Units: m (= blocks), m/s, rad/s; one server tick = TICK s. Plain functions and dicts, no game dependency.
"""
import json
import math
import struct
import sys
from pathlib import Path

LAW = "taov-0.7.21"
TICK = 0.05
PHYS_TICK = 1.0 / 60.0  # VS physics step (ControlCraft / TAOV controllers assume ts = 0.01667)
G = 10.0  # VS gravity (ControlCraft SpatialSchedule adds +10 m/s^2 up to hover)

# ai_flight saveloads keys (blueprint NBT, all doubles except manual)
FLIGHT_KEYS = ("ideal_speed", "speed", "max_yaw_omega", "max_pitch_omega", "max_twist_omega", "general_gain", "gain_yaw",
               "gain_pitch", "gain_aggressive_roll", "gain_leveling_roll", "angle_tolerance", "gain_velocity",
               "max_delta_velocity", "w2v_extra_drag", "basic_fwd_drag", "manual")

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


# ---------------------------------------------------------------- law: TAOV 0.7.21, ported line by line
# Source (decompiled, branch research/taov-controlcraft-ai-20261025@36b8bfea, docs/ai/reference/decompiled/):
#   taov-0.7.21 .../foundation/vs/attachments/AIAirForceInducer.java  aiAirControlLinear, wm, wf, mInducedDrag, wInducedDrag, spline
#   taov-0.7.21 .../foundation/ai/context/air/AirController.java     nextView, computeRYP, coerceZ, safeNorm
#   taov-0.7.21 .../blocks/ai_flight/AIFlightBlockEntity.java        defaults; setSpeed = min(idealSpeed, s); direction kept until rewritten
#   controlcraft-2.25.6 .../utils/MathUtils.java                     clamp, lerp, reverseLerp, safeDiv, nonNan
# Java double semantics are kept (NaN propagation, x/0 = Infinity); TAOV applies this every VS physics step (PHYS_TICK).
# Not modelled: the real inertia tensor (TAOV scales torque by I00 only; pass inertia_ratio to try one), crash branch, other
# forces on the hull (ControlCraft flaps / jets, collisions, ground).
RATE_GAIN = 30.0          # torque = (omega_target - omega) * 30 * I00
WM_KNEE = 0.75            # full turn rate from 0.75 x idealSpeed forward speed, (v / knee)^2 below
WF_V_KNEE = 0.5           # mInducedDrag speed knee
WF_W_KNEE = 0.8           # wInducedDrag turn-rate knee (x wm)
ANTI_GRAV = (2.0, 10.0)   # upward m/s^2 at rest .. at idealSpeed
EXCESSIVE = 1000.0        # |F|/m or |tau|/I00 above this: TAOV logs and applies nothing that step
DEFAULTS = {"general_gain": 0.7, "gain_yaw": 3.0, "gain_pitch": 8.0, "gain_aggressive_roll": 15.0, "gain_leveling_roll": 3.0,
            "angle_tolerance": 40.0, "max_twist_omega": 8.0, "max_yaw_omega": 1.0, "max_pitch_omega": 1.2, "ideal_speed": 0.0,
            "max_delta_velocity": 1.0, "gain_velocity": 10.0, "w2v_extra_drag": 0.05, "basic_fwd_drag": 0.05, "speed": 0.0}


def flight_params(knobs=None):
    """AIFlightBlockEntity knobs: its field defaults overlaid with blueprint values (blueprint_flight_params)."""
    out = dict(DEFAULTS)
    for k, v in (knobs or {}).items():
        if k in out:
            out[k] = float(v)
    return out


def _isnan(x):
    return x != x


def _jmin(a, b):
    return float("nan") if _isnan(a) or _isnan(b) else min(a, b)


def _jmax(a, b):
    return float("nan") if _isnan(a) or _isnan(b) else max(a, b)


def _clamp(x, lo, hi):
    return _jmax(lo, _jmin(hi, x))


def _clamp_abs(x, m):
    m = abs(m)
    return _clamp(x, -m, m)


def _lerp(t, a, b):
    return a + t * (b - a)


def _rlerp(a, b, v):
    return 0.0 if a == b else (v - a) / (b - a)


def _jdiv(x, y):
    """Java double division."""
    if y == 0.0:
        if x == 0.0 or _isnan(x):
            return float("nan")
        return math.copysign(float("inf"), x) * (math.copysign(1.0, y))
    return x / y


def _safe_div(x, y):
    if abs(y) < 1.0e-10 and abs(x) < 1.0e-10:
        return 0.0
    if abs(y) < 1.0e-10:
        return 1.0e20 if x > 0.0 else -1.0e20
    return x / y


def _assert_between(v, lo, hi):
    if v < lo or v > hi:
        raise ValueError(f"Value {v} out of range [{lo}, {hi}]")


def _add(a, b):
    return [a[0] + b[0], a[1] + b[1], a[2] + b[2]]


def _sub(a, b):
    return [a[0] - b[0], a[1] - b[1], a[2] - b[2]]


def _mul(a, k):
    return [a[0] * k, a[1] * k, a[2] * k]


def _dot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def _cross(a, b):
    return [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]


def _len(a):
    return math.sqrt(_dot(a, a))


def _nonnan(v):
    return [0.0, 0.0, 0.0] if any(_isnan(c) for c in v) else list(v)


def _jangle(a, b):
    """JOML Vector3d.angle."""
    den = math.sqrt(_dot(a, a) * _dot(b, b))
    c = _dot(a, b) / den if den != 0.0 else float("nan")
    c = c if c < 1 else 1.0
    c = c if c > -1 else -1.0
    return math.acos(c) if not _isnan(c) else float("nan")


# quaternions (w, x, y, z), ship -> world
def _qmul(a, b):
    aw, ax, ay, az = a
    bw, bx, by, bz = b
    return [aw * bw - ax * bx - ay * by - az * bz, aw * bx + ax * bw + ay * bz - az * by,
            aw * by - ax * bz + ay * bw + az * bx, aw * bz + ax * by - ay * bx + az * bw]


def _qconj(q):
    return [q[0], -q[1], -q[2], -q[3]]


def _qrot(q, v):
    r = _qmul(_qmul(q, [0.0, v[0], v[1], v[2]]), _qconj(q))
    return [r[1], r[2], r[3]]


def _qnorm(q):
    n = math.sqrt(sum(c * c for c in q))
    return [c / n for c in q]


def quat_from_axes(right, up, fwd):
    """Rotation whose columns are the ship's +X (right wing), +Y (up), +Z (nose) in world space."""
    m00, m01, m02 = right[0], up[0], fwd[0]
    m10, m11, m12 = right[1], up[1], fwd[1]
    m20, m21, m22 = right[2], up[2], fwd[2]
    tr = m00 + m11 + m22
    if tr > 0:
        s = math.sqrt(tr + 1.0) * 2
        q = [0.25 * s, (m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s]
    elif m00 > m11 and m00 > m22:
        s = math.sqrt(1.0 + m00 - m11 - m22) * 2
        q = [(m21 - m12) / s, 0.25 * s, (m01 + m10) / s, (m02 + m20) / s]
    elif m11 > m22:
        s = math.sqrt(1.0 + m11 - m00 - m22) * 2
        q = [(m02 - m20) / s, (m01 + m10) / s, 0.25 * s, (m12 + m21) / s]
    else:
        s = math.sqrt(1.0 + m22 - m00 - m11) * 2
        q = [(m10 - m01) / s, (m02 + m20) / s, (m12 + m21) / s, 0.25 * s]
    return _qnorm(q)


def quat_from_nose(nose, wing=None):
    f = list(nose)
    fl = _len(f)
    f = _mul(f, 1.0 / fl) if fl > 1e-9 else [0.0, 0.0, 1.0]
    if wing is None or _len(wing) < 1e-9:
        wing = _cross([0.0, 1.0, 0.0], f)
        if _len(wing) < 1e-9:
            wing = [1.0, 0.0, 0.0]
    r = _sub(wing, _mul(f, _dot(wing, f)))
    r = _mul(r, 1.0 / _len(r))
    u = _cross(f, r)
    return quat_from_axes(r, u, f)


def new_state(pos=(0.0, 200.0, 0.0), vel=(0.0, 0.0, 0.0), nose=(0.0, 0.0, 1.0), wing=None, omega=(0.0, 0.0, 0.0)):
    """Hull state: world position / velocity (m/s) / angular velocity (rad/s), ship->world rotation q; plus the AirController."""
    return {"p": list(pos), "v": list(vel), "w": list(omega), "q": quat_from_nose(nose, wing), "t": 0.0,
            "target": [0.0, 0.0, 1.0], "manual": False, "ryp": [0.0, 0.0, 0.0]}


def nose_of(state):
    return _qrot(state["q"], [0.0, 0.0, 1.0])


def command(state, params, direction=None, speed=None):
    """What a pilot writes on a server tick: AIFlightBlockEntity.overrideTargetDirection(nonNan(d)) and setSpeed (<= idealSpeed)."""
    if direction is not None:
        state["target"] = _nonnan(list(direction))
    if speed is not None:
        params["speed"] = min(params["ideal_speed"], speed)


# AirController
def coerce_z(v):
    if v[2] > 0.0:
        return list(v)
    yz = math.sqrt(v[1] * v[1] + v[2] * v[2])
    sgn = 0.0 if v[1] == 0.0 else math.copysign(1.0, v[1])
    return [v[0], yz * sgn, 0.0]


def compute_ryp(view_sc, q, p):
    g = p["general_gain"]
    cv = coerce_z(view_sc)
    yaw = p["gain_yaw"] * g * cv[0]
    pitch = -p["gain_pitch"] * g * cv[1]
    ag_roll = -p["gain_aggressive_roll"] * g * cv[0]
    lv_roll = -p["gain_leveling_roll"] * g * _qrot(q, [1.0, 0.0, 0.0])[1]
    ang = _jangle(cv, [0.0, 0.0, 1.0])
    rate = _clamp(_rlerp(0.0, math.radians(p["angle_tolerance"]), ang), 0.0, 1.0)
    return [_lerp(rate, lv_roll, ag_roll), yaw, pitch]


def next_view(state, p):
    if state["manual"]:
        return
    d = list(state["target"])
    if _dot(d, d) < 1.0e-8:
        d = [0.0, 0.0, 1.0]
    else:
        d = _mul(d, 1.0 / _len(d))
    if d[0] == 0.0 and d[2] == 0.0:  # JOML lookAlong(d, up) with d parallel to up: NaN rotation
        state["ryp"] = [float("nan")] * 3
        return
    v_sc = _qrot(_qconj(state["q"]), d)
    state["ryp"] = compute_ryp(_mul(v_sc, 1.0 / _len(v_sc)), state["q"], p)


# AIAirForceInducer
def wm_scalar(v, vm, vth, wm0):
    r = abs(_safe_div(_clamp_abs(v, vm), vm))
    _assert_between(r, 0.0, 1.0)
    _assert_between(vth, 0.0, 1.0)
    return (r / vth) ** 2 * wm0 if r < vth else wm0


def wm(state, p):
    vm = p["ideal_speed"]
    vz = _clamp(_qrot(_qconj(state["q"]), state["v"])[2], 0.0, vm)
    return wm_scalar(vz, vm, WM_KNEE, math.hypot(p["max_pitch_omega"], p["max_yaw_omega"]))


def m_induced_drag(vr, vth, extra, base):
    _assert_between(vr, 0.0, 1.0)
    _assert_between(vth, 0.0, 1.0)
    rate1 = (vr - vth) / (1.0 - vth)
    return _lerp(vr, 0.0, base) if vr < vth else _lerp(rate1, base, base + extra)


def spline(x, x0, y0, x1, y1, x2, y2):
    _assert_between(x, x0, x2)
    h0, h1 = x1 - x0, x2 - x1
    d0, d1 = (y1 - y0) / h0, (y2 - y1) / h1
    m0 = m2 = 0.0
    m1 = 3.0 * (d1 - d0) / (h0 + h1)
    if x0 <= x < x1:
        dx = x - x0
        return y0 + (d0 - h0 * (2.0 * m0 + m1) / 6.0) * dx + m0 / 2.0 * dx * dx + (m1 - m0) / (6.0 * h0) * dx ** 3
    if x1 <= x <= x2:
        dx = x - x1
        return y1 + (d1 - h1 * (2.0 * m1 + m2) / 6.0) * dx + m1 / 2.0 * dx * dx + (m2 - m1) / (6.0 * h1) * dx ** 3
    raise ValueError("unreachable code being reached, why?")


def w_induced_drag(w, wmax, wth1, ri1):
    wth0 = wth1 * 2.0 / 3.0
    ri0 = ri1 / 3.0
    _assert_between(w, 0.0, wmax)
    _assert_between(wth0, 0.0, wmax)
    _assert_between(wth1, 0.0, wmax)
    return spline(w, 0.0, 0.0, wth0, ri0, wth1, ri1) if w < wth1 else ri1


def wf(state, p):
    w2s = _qconj(state["q"])
    wxy = _qrot(w2s, state["w"])
    wxy[2] = 0.0
    ideal = p["ideal_speed"]
    vz = _clamp(_qrot(w2s, state["v"])[2], 0.0, ideal)
    vr = abs(_safe_div(vz, ideal))
    wmax = wm(state, p)
    w = _clamp(_len(wxy), 0.0, wmax)
    return w_induced_drag(w, wmax, wmax * WF_W_KNEE, m_induced_drag(vr, WF_V_KNEE, p["w2v_extra_drag"], p["gain_velocity"]))


def caps(state, p):
    """|roll|, |yaw|, |pitch| limits of the commanded angular velocity right now (rad/s)."""
    wmax = wm(state, p)
    return [_jdiv(p["max_twist_omega"] * wmax, p["max_pitch_omega"]), _jdiv(p["max_yaw_omega"] * wmax, p["max_pitch_omega"]), wmax]


def control(state, p, mass=1.0, inertia=1.0):
    """aiAirControlLinear: (force, torque, why) in world space; why = None, "force", "torque" (excessive: nothing applied) or
    the error an assertion raised (TAOV throws on the physics thread; nothing applied)."""
    q, v, w = state["q"], state["v"], state["w"]
    w2s = _qconj(q)
    v_sc = _qrot(w2s, v)
    w_sc = _qrot(w2s, w)
    vz = v_sc[2]
    try:
        next_view(state, p)
        wmax = wm(state, p)
        wdrag = wf(state, p)
    except ValueError as e:
        return [0.0, 0.0, 0.0], [0.0, 0.0, 0.0], "assert: " + str(e)
    grav_ratio = _clamp_abs(abs(_jdiv(vz, p["ideal_speed"])), 1.0)
    anti_grav = _lerp(grav_ratio, ANTI_GRAV[0], ANTI_GRAV[1])
    lim = [_jdiv(p["max_twist_omega"] * wmax, p["max_pitch_omega"]), _jdiv(p["max_yaw_omega"] * wmax, p["max_pitch_omega"]), wmax]
    ryp = [_clamp_abs(state["ryp"][i], lim[i]) for i in range(3)]
    wdrag_z = [0.0, 0.0, _clamp_abs(0.0 - vz, p["max_delta_velocity"]) * mass * wdrag]
    drive_z = [0.0, 0.0, _clamp_abs(p["speed"] - vz, p["max_delta_velocity"]) * mass * p["gain_velocity"]]
    turn = _mul(_cross(w_sc, v_sc), mass)
    turn[2] = 0.0
    drag_xy = _mul(v_sc, -1.0 * p["basic_fwd_drag"] * mass * _len(v_sc))
    drag_xy[2] = 0.0
    tw_sc = [ryp[2], ryp[1], ryp[0]]
    torque = _mul(_sub(_qrot(q, tw_sc), w), RATE_GAIN * inertia)
    force = _add(_qrot(q, _add(_add(_add(drive_z, wdrag_z), drag_xy), turn)), [0.0, mass * anti_grav, 0.0])
    if _len(force) / mass > EXCESSIVE:
        return [0.0, 0.0, 0.0], [0.0, 0.0, 0.0], "force"
    if _len(torque) / inertia > EXCESSIVE:
        return [0.0, 0.0, 0.0], [0.0, 0.0, 0.0], "torque"
    return _nonnan(force), _nonnan(torque), None


def physics_step(state, p, dt=PHYS_TICK, inertia_ratio=(1.0, 1.0, 1.0)):
    """One VS physics step: TAOV's force/torque, gravity, semi-implicit Euler. Mass drops out (every term scales with it);
    inertia_ratio = ship-frame (Ixx, Iyy, Izz) / I00 (TAOV scales all torque by I00). Returns why (see control)."""
    force, torque, why = control(state, p)
    a = _add(force, [0.0, -G, 0.0])
    if inertia_ratio == (1.0, 1.0, 1.0):
        alpha = torque
    else:
        t_sc = _qrot(_qconj(state["q"]), torque)
        alpha = _qrot(state["q"], [t_sc[i] / inertia_ratio[i] for i in range(3)])
    state["v"] = _add(state["v"], _mul(a, dt))
    state["w"] = _add(state["w"], _mul(alpha, dt))
    state["p"] = _add(state["p"], _mul(state["v"], dt))
    wq = [0.0] + state["w"]
    dq = _qmul(wq, state["q"])
    state["q"] = _qnorm([state["q"][i] + 0.5 * dt * dq[i] for i in range(4)])
    state["t"] += dt
    return why


def simulate(params, command_of, seconds, state=None, inertia_ratio=(1.0, 1.0, 1.0)):
    """Fly `seconds`: command_of(state, t) -> (direction or None, speed or None) on every server tick (TICK), TAOV's law on
    every physics step. Returns one snapshot per server tick: dict(t, p, v, w, nose, why) with why = steps skipped or failed."""
    p = flight_params(params)
    s = state or new_state()
    out = []
    steps = int(round(TICK / PHYS_TICK))
    for _ in range(int(round(seconds / TICK)) + 1):
        d, sp = command_of(s, s["t"])
        command(s, p, d, sp)
        out.append({"t": s["t"], "p": list(s["p"]), "v": list(s["v"]), "w": list(s["w"]), "q": list(s["q"]), "nose": nose_of(s),
                    "ryp": list(s["ryp"]), "why": []})
        for _ in range(steps):
            why = physics_step(s, p, PHYS_TICK, inertia_ratio)
            if why:
                out[-1]["why"].append(why)
    return out


if __name__ == "__main__":
    for arg in sys.argv[1:]:
        if arg.endswith(".nbt"):
            print(arg, blueprint_flight_params(arg))
        else:
            print(arg, measure(load_trace(arg)))
