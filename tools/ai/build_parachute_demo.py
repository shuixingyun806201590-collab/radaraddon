"""PC-1 / PC-2 canopy demo (user 11-10: "做降落伞 ... 建模动画又要好看流畅"; 11-11: the square one is a paraglider - a
parachute is round, and an airdrop too): an animated page with three modes - the round paratrooper parachute, the
cargo airdrop, the paraglider - drawn from the same numbers as the
game - SHAPE_JS below is ParachuteMath + ParachuteShape + RoundShape line for line (test_parachute runs both and compares
them), the canopies built every frame from them (smooth shading, the dye tinting the mod's canopy fabric, the lines).
A block-built helicopter crosses; a jumper steps out and pulls the round canopy (bag, streamer, the apex filling first,
the swing, the risers turning it, touchdown, the canopy falling over and lying flat), or a crate is thrown out (the
static line, the cargo canopy, the chest standing on the ground), or a jumper flies the paraglider (turns that bank, a
dive, brakes, a flare). PC-4 (user 11-12 "火箭反推的降落伞 主要应用在vs坦克实体 降落"): a block-built tank hung under the
helicopter is let go and lands under the retro chute pack - RM below is RetroMath line for line (test_retro_chute compares
them): the fast fall deploys the cluster a size up, it rights the tank, the probes hang; from its own sink it works out
when to light the retro rockets (no lower than 80 m: 8 m/s, 10 s ahead, one even burn to the ground), their flame and
smoke the bread arsenal's own particle frames; it rests, the canopies are let go. Colours, speed, camera; "fly it yourself" hands the keys (W S A D, space) to the
viewer. Not a game screenshot.
Run: python tools/ai/build_parachute_demo.py --out <file.html>            (artifact page: three.js from the CDN)
     python tools/ai/build_parachute_demo.py --out <file.html> --three <dir>  (stand-alone, libraries inlined)
"""
from pathlib import Path
import argparse
import json
import base64
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_gantry_demo import CDN, RES  # noqa: E402

# ParachuteMath + ParachuteShape, ported line for line (keep in step: test_parachute compares them on sample inputs)
SHAPE_JS = r'''
const PM = (() => {
  const DEPLOY_TICKS = 24, GRAVITY = 0.08, AIR_DRAG = 0.98, GLIDE = 0.30, SINK = 0.20, DIVE_GLIDE = 0.40, DIVE_SINK = 0.27,
    BRAKE_GLIDE = 0.14, BRAKE_SINK = 0.15, TURN_MAX = 4.0, TURN_FOLLOW = 0.25, TURN_SINK = 0.08, FLARE_SINK = 0.04,
    FLARE_SPEND = 0.05, FLARE_REGAIN = 0.01, FLARE_IN = 0.25, STALL_SINK = 0.32, FOLLOW = 0.16, MAX_PULL = 0.25, MIN_SINK = 0.05,
    ROUND_SINK = 0.25, ROUND_DRIFT = 0.06, ROUND_SLIP = 0.13, ROUND_HOLD = 0.0, ROUND_TURN = 1.6, ROUND_TURN_SINK = 0.02, CARGO_SINK = 0.30, CLUSTER_SINK = 0.27,
    OPEN_DRAG = 0.6, DRAG_FROM = 0.10, FOLLOW_MAX = 0.7, BAG_TICKS = 2,
    HARD_LANDING = 0.42, LANDING_DAMAGE = 25.0;
  const VX = 0, VY = 1, VZ = 2, YAW = 3, YAW_RATE = 4, FLARE = 5, FLARE_IN_NOW = 6;
  const clamp = (v, lo, hi) => v < lo ? lo : v > hi ? hi : v, lerp = (a, b, t) => a + (b - a) * t;
  const wrap = d => { const x = (d + 180) % 360; return (x < 0 ? x + 360 : x) - 180; };
  const toRad = d => d * Math.PI / 180;
  function start(vx, vy, vz, yaw) { return [vx, vy, vz, yaw, 0, 1, 0]; }
  function open(ticks) { const p = clamp((ticks - BAG_TICKS) / (DEPLOY_TICKS - BAG_TICKS), 0, 1); return 1 - (1 - p) * (1 - p); }
  function step(s, forward, strafe, jump, ticks) {
    const o = open(ticks);
    const rateGoal = -clamp(strafe, -1, 1) * TURN_MAX * o;
    s[YAW_RATE] += (rateGoal - s[YAW_RATE]) * TURN_FOLLOW;
    s[YAW] = wrap(s[YAW] + s[YAW_RATE]);
    const flaring = jump && o > 0.99;
    s[FLARE_IN_NOW] += ((flaring ? 1 : 0) - s[FLARE_IN_NOW]) * FLARE_IN;
    if (flaring) s[FLARE] = Math.max(0, s[FLARE] - FLARE_SPEND); else s[FLARE] = Math.min(1, s[FLARE] + FLARE_REGAIN);
    const f = clamp(forward, -1, 1);
    let glide = f >= 0 ? lerp(GLIDE, DIVE_GLIDE, f) : lerp(GLIDE, BRAKE_GLIDE, -f);
    let sink = f >= 0 ? lerp(SINK, DIVE_SINK, f) : lerp(SINK, BRAKE_SINK, -f);
    sink += TURN_SINK * Math.min(1, Math.abs(s[YAW_RATE]) / TURN_MAX);
    const flare = s[FLARE_IN_NOW];
    if (flaring && s[FLARE] <= 0) { sink = lerp(sink, STALL_SINK, flare); glide *= 1 - 0.7 * flare; }
    else { const k = flare * Math.min(1, s[FLARE] * 4); sink = lerp(sink, FLARE_SINK, k); glide *= 1 - 0.6 * k; }
    if (flare < 0.05) sink = Math.max(sink, MIN_SINK);
    const yr = toRad(s[YAW]);
    return pull(s, -Math.sin(yr) * glide, -sink, Math.cos(yr) * glide, o);
  }
  function stepRound(s, forward, strafe, ticks) {
    const o = open(ticks);
    const rateGoal = -clamp(strafe, -1, 1) * ROUND_TURN * o;
    s[YAW_RATE] += (rateGoal - s[YAW_RATE]) * TURN_FOLLOW;
    s[YAW] = wrap(s[YAW] + s[YAW_RATE]);
    s[FLARE_IN_NOW] = 0;
    const f = clamp(forward, -1, 1);
    const drift = f >= 0 ? lerp(ROUND_DRIFT, ROUND_SLIP, f) : lerp(ROUND_DRIFT, ROUND_HOLD, -f);
    const sink = ROUND_SINK + ROUND_TURN_SINK * Math.min(1, Math.abs(s[YAW_RATE]) / ROUND_TURN);
    const yr = toRad(s[YAW]);
    return pull(s, -Math.sin(yr) * drift, -sink, Math.cos(yr) * drift, o);
  }
  const stepCargo = (s, ticks) => pull(s, 0, -CARGO_SINK, 0, open(ticks));
  const stepCluster = (s, ticks) => pull(s, 0, -CLUSTER_SINK, 0, open(ticks));
  function pull(s, gx, gy, gz, o) {
    const fx = s[VX] * AIR_DRAG, fy = (s[VY] - GRAVITY) * AIR_DRAG, fz = s[VZ] * AIR_DRAG;
    const dx = gx - s[VX], dy = gy - s[VY], dz = gz - s[VZ], miss = Math.sqrt(dx * dx + dy * dy + dz * dz);
    const follow = Math.min(FOLLOW_MAX, FOLLOW + OPEN_DRAG * Math.max(0, miss - DRAG_FROM));
    const cx = s[VX] + dx * follow, cy = s[VY] + dy * follow, cz = s[VZ] + dz * follow;
    let ex = (cx - fx) * o, ey = (cy - fy) * o, ez = (cz - fz) * o; const e = Math.sqrt(ex * ex + ey * ey + ez * ez);
    if (e > MAX_PULL) { const k = MAX_PULL / e; ex *= k; ey *= k; ez *= k; }
    s[VX] = fx + ex; s[VY] = fy + ey; s[VZ] = fz + ez;
    return s;
  }
  const landingDamage = sink => sink <= HARD_LANDING ? 0 : (sink - HARD_LANDING) * LANDING_DAMAGE;
  const bank = r => clamp(-r * 7, -32, 32);
  return { start, open, step, stepRound, stepCargo, stepCluster, landingDamage, bank, wrap, DEPLOY_TICKS, VX, VY, VZ, YAW, YAW_RATE, FLARE };
})();
const PS = (() => {
  const CELLS = 9, LINE = 4.6, ARC = 38.0, CHORD = 2.6, THICK = 0.44, CAMBER = 0.045, FORWARD = 0.35, SHOULDER = 1.45,
    BAG_TICKS = 6.0, INFLATE_FROM = 4.0, FULL_TICKS = 22.0, OUTWARD = 0.35, FLAT_HALF = 1.9, FLAT_Z = 2.6;
  const CX = 0, CY = 1, CZ = 2, ANGLE = 3, WIDTH = 4, CHORD_LEN = 5, THICKNESS = 6, FILL = 7, PHASE = 8, ACROSS = 9;
  const clamp = (v, lo, hi) => v < lo ? lo : v > hi ? hi : v, lerp = (a, b, t) => a + (b - a) * t, toRad = d => d * Math.PI / 180;
  const rawThickness = x => { x = clamp(x, 0, 1); return Math.sqrt(x) * Math.pow(1 - x, 1.15); };
  let TP_NORM = 0; for (let i = 1; i < 1000; i++) TP_NORM = Math.max(TP_NORM, rawThickness(i / 1000));
  const backOut = q => { const c1 = 0.9, c3 = c1 + 1, t = q - 1; return q <= 0 ? 0 : 1 + c3 * t * t * t + c1 * t * t; };
  const cubicOut = q => { const t = 1 - q; return 1 - t * t * t; };
  const smooth = q => q * q * (3 - 2 * q);
  const across = i => (i - (CELLS - 1) / 2) / ((CELLS - 1) / 2);
  const inflation = d => clamp((d - INFLATE_FROM) / (FULL_TICKS - INFLATE_FROM), 0, 1);
  const fill = (i, d) => backOut(clamp((inflation(d) - OUTWARD * Math.abs(across(i))) / (1 - OUTWARD), 0, 1));
  function cell(i, deploy, time, collapse) {
    const u = across(i), inf = inflation(deploy), e = fill(i, deploy), c = smooth(clamp(collapse, 0, 1));
    let spread = 0.18 + 0.82 * cubicOut(inf); spread *= 1 + 0.45 * c;
    const r = lerp(LINE * 0.86, LINE, cubicOut(inf)) * (1 - 0.5 * c);
    const angle = u * ARC * spread, a = toRad(angle);
    let width = r * toRad(2 * ARC / (CELLS - 1)) * spread * (0.42 + 0.58 * Math.min(1, e)) * 1.03;
    const breathe = 1 + 0.012 * Math.sin(time * 0.31 + i * 0.55) * Math.min(1, e);
    width *= breathe * (1 - 0.3 * c * (0.6 + 0.4 * Math.sin(i * 2.7 + 1)));
    const chord = CHORD * (0.55 + 0.45 * Math.min(1, e)) * (1 - 0.12 * c);
    const thick = THICK * Math.max(0.08, e) * (1 - 0.88 * c);
    return [r * Math.sin(a), r * Math.cos(a), FORWARD, angle, width, chord, thick, e, i * 1.3, u];
  }
  function point(cl, span, x, top, time) {
    const chord = cl[CHORD_LEN], thick = cl[THICKNESS], tp = rawThickness(x) / TP_NORM, pillow = 1 - span * span;
    let ly = CAMBER * chord * 4 * x * (1 - x);
    if (top) ly += thick * tp * (0.62 + 0.16 * pillow); else ly -= thick * tp * (0.22 + 0.06 * pillow);
    ly += 0.035 * Math.sin(time * 0.9 + cl[PHASE]) * x * x * Math.min(1, cl[FILL]);
    const lz = chord * (0.5 - x), lx = span * cl[WIDTH] * 0.5;
    const a = toRad(cl[ANGLE]), ca = Math.cos(a), sa = Math.sin(a);
    return [cl[CX] + lx * ca + ly * sa, cl[CY] - lx * sa + ly * ca, cl[CZ] + lz];
  }
  function bag(deploy) {
    if (deploy >= BAG_TICKS) return null;
    const k = cubicOut(clamp(deploy / BAG_TICKS, 0, 1));
    return [0, lerp(-0.15, LINE * 0.86, k), lerp(-0.32, FORWARD, k), 0.42 * (1 - 0.3 * k)];
  }
  const riser = side => [0.22 * side, 0, -0.05];
  function frame(p, pitch, bank) {
    const a = toRad(pitch), ca = Math.cos(a), sa = Math.sin(a);
    const y = p[1] * ca - p[2] * sa, z = p[1] * sa + p[2] * ca;
    const b = toRad(bank), cb = Math.cos(b), sb = Math.sin(b);
    return [p[0] * cb + y * sb, -p[0] * sb + y * cb, z];
  }
  const collapsePitch = c => 75 * smooth(clamp(c / 0.7, 0, 1));
  const drape = c => smooth(clamp((c - 0.25) / 0.75, 0, 1));
  function flat(cl, span, x, top) {
    const u = cl[ACROSS], fold = 0.10 * (0.5 + 0.5 * Math.sin(u * 5.3 + x * 6.1 + cl[PHASE])) * (1 - 0.5 * span * span);
    return [u * FLAT_HALF + span * cl[WIDTH] * 0.5, -SHOULDER + (top ? 0.07 : 0.03) + fold, FLAT_Z + (x - 0.5) * cl[CHORD_LEN] * 0.9];
  }
  function place(cl, span, x, top, time, pitch, bank, collapse, dr) {
    const p = frame(point(cl, span, x, top, time), pitch + collapsePitch(collapse), bank);
    if (dr <= 0) return p;
    const f = flat(cl, span, x, top);
    return [lerp(p[0], f[0], dr), lerp(p[1], f[1], dr), lerp(p[2], f[2], dr)];
  }
  return { cell, point, bag, riser, frame, collapsePitch, drape, flat, place, fill, CELLS, LINE, SHOULDER, INFLATE_FROM, BAG_TICKS };
})();
const RS = (() => {
  const GORES = 24, RADIUS = 3.6, LINE = 6.0, CROWN = 2.75, VENT = 0.17, SKIRT = 2.0, BAG_TICKS = 6.0, INFLATE_FROM = 5.0, STREAM_TICKS = 4.0,
    FILL_FROM = 8.0, FULL_TICKS = 26.0, APEX_FIRST = 0.45, BULGE = 0.07, SCALLOP = 0.12, SKIN = 0.02, FLAT_W = 1.8, FLAT_Z = 1.9, FLAT_LEN = 3.6;
  const clamp = (v, lo, hi) => v < lo ? lo : v > hi ? hi : v, lerp = (a, b, t) => a + (b - a) * t;
  const backOut = q => { const c1 = 0.9, c3 = c1 + 1, t = q - 1; return q <= 0 ? 0 : 1 + c3 * t * t * t + c1 * t * t; };
  const cubicOut = q => { const t = 1 - q; return 1 - t * t * t; };
  const smooth = q => q * q * (3 - 2 * q);
  const RSPH = SKIRT > Math.PI / 2 ? RADIUS : RADIUS / Math.sin(SKIRT), SQUASH = CROWN / (RSPH * (Math.cos(VENT) - Math.cos(SKIRT)));
  const SKIRT_R = RSPH * Math.sin(SKIRT), SKIRT_Y = Math.sqrt(LINE * LINE - SKIRT_R * SKIRT_R);
  let SLANT = 0; { let px = 0, py = 0; for (let k = 0; k <= 64; k++) { const phi = VENT + (SKIRT - VENT) * k / 64.0, x = RSPH * Math.sin(phi), y = RSPH * Math.cos(phi) * SQUASH;
    if (k > 0) SLANT += Math.hypot(x - px, y - py); px = x; py = y; } }
  const inflation = d => clamp((d - FILL_FROM) / (FULL_TICKS - FILL_FROM), 0, 1);
  const fill = (s, d) => backOut(clamp((inflation(d) - APEX_FIRST * s) / (1 - APEX_FIRST), 0, 1));
  function point(gore, u, s, outer, deploy, time, collapse) {
    const th = 2 * Math.PI * (gore + u) / GORES;
    const e = fill(s, deploy), fe = Math.min(1, e), c = smooth(clamp(collapse, 0, 1));
    const phi = VENT + (SKIRT - VENT) * s, across = Math.sin(Math.PI * u);
    let rOpen = RSPH * Math.sin(phi) * (1 + BULGE * across * Math.sqrt(s));
    let yOpen = SKIRT_Y + RSPH * (Math.cos(phi) - Math.cos(SKIRT)) * SQUASH + SCALLOP * across * smooth(clamp((s - 0.8) / 0.2, 0, 1));
    const breathe = Math.sin(time * 0.21);
    rOpen *= 1 + 0.025 * breathe * fe;
    rOpen += 0.04 * s * s * Math.sin(3 * th + time * 0.37) * fe;
    yOpen -= 0.06 * breathe * fe;
    const q = smooth(clamp((deploy - INFLATE_FROM) / STREAM_TICKS, 0, 1));
    const skirtStream = lerp(LINE * 0.95, LINE * 0.98, q);
    const rStream = 0.12 + 0.08 * (1 - s), yStream = skirtStream + (1 - s) * SLANT * 0.9 * q;
    let r = lerp(rStream, rOpen, e), y = lerp(yStream, yOpen, fe);
    r *= (1 - 0.45 * c) * (1 - 0.25 * c * (0.5 + 0.5 * Math.sin(gore * 2.3 + s * 3)));
    y = SKIRT_Y + (y - SKIRT_Y) * (1 - 0.6 * c) - 1.2 * c;
    if (!outer) { r -= SKIN; y -= SKIN * 0.5; }
    return [r * Math.sin(th), y, r * Math.cos(th)];
  }
  function flat(gore, u, s, outer, ground) {
    const th = 2 * Math.PI * (gore + u) / GORES, w = FLAT_W * (0.35 + 0.65 * s);
    const fold = 0.10 * (0.5 + 0.5 * Math.sin(th * 4 + s * 6)) * (0.3 + 0.7 * s);
    const layer = 0.10 * (0.5 + 0.5 * Math.cos(th));
    return [w * Math.sin(th), ground + (outer ? 0.04 : 0.02) + layer + fold, FLAT_Z + (1 - s) * FLAT_LEN + 0.25 * Math.cos(th) * s];
  }
  const collapsePitch = c => 80 * smooth(clamp(c / 0.6, 0, 1));
  const drape = c => smooth(clamp((c - 0.2) / 0.8, 0, 1));
  function place(gore, u, s, outer, deploy, time, pitch, bank, collapse, dr, ground) {
    const p = PS.frame(point(gore, u, s, outer, deploy, time, collapse), pitch + collapsePitch(collapse), bank);
    if (dr <= 0) return p;
    const f = flat(gore, u, s, outer, ground);
    return [lerp(p[0], f[0], dr), lerp(p[1], f[1], dr), lerp(p[2], f[2], dr)];
  }
  function swing(time, deploy) { const k = Math.min(1, inflation(deploy)); return [5 * Math.sin(time * 0.16) * k, 3.5 * Math.sin(time * 0.11 + 1) * k]; }
  function bag(deploy) {
    if (deploy >= BAG_TICKS) return null;
    const k = cubicOut(clamp(deploy / BAG_TICKS, 0, 1));
    return [0, lerp(-0.15, LINE * 0.95, k), lerp(-0.32, 0, k), 0.42 * (1 - 0.3 * k)];
  }
  const riser = (sx, sz) => [0.2 * sx, 0.3, 0.08 * sz];
  function riserOf(gore) { const th = 2 * Math.PI * gore / GORES; return [Math.sin(th) >= -1e-9 ? 1 : -1, Math.cos(th) >= -1e-9 ? 1 : -1]; }
  // a cluster of three (a heavy airdrop)
  const CLUSTER = 3, CLUSTER_SCALE = 1.0, CLUSTER_TILT = 18.0, CLUSTER_EXT = 4.5, CONFLUENCE = 1.6, CLUSTER_STAGGER = 3.0, CONTACT_GAP = 0.08;
  function keepToThird(k, p) {
    const h = 2 * Math.PI * k / CLUSTER, sh = Math.sin(h), ch = Math.cos(h);
    const q = Math.max(CONTACT_GAP, p[0] * sh + p[2] * ch); let w = p[0] * ch - p[2] * sh;
    const lim = Math.max(0, Math.sqrt(3) * q - 2 * CONTACT_GAP);
    if (Math.abs(w) > lim) w = Math.sign(w) * lim;
    return [q * sh + w * ch, p[1], q * ch - w * sh];
  }
  const clusterDeploy = (k, d) => d - k * CLUSTER_STAGGER, clusterTime = (k, t) => t + k * 7.3;
  const clusterTilt = (k, t, c) => CLUSTER_TILT + 2 * Math.sin(clusterTime(k, t) * 0.13 + k * 2.1) + collapsePitch(c);
  function clusterFrame(k, p, tiltDeg) {
    const x = p[0] * CLUSTER_SCALE, y = p[1] * CLUSTER_SCALE + CLUSTER_EXT, z = p[2] * CLUSTER_SCALE;
    const a = tiltDeg * Math.PI / 180, ca = Math.cos(a), sa = Math.sin(a);
    const y1 = y * ca - z * sa, z1 = y * sa + z * ca;
    const f = 2 * Math.PI * k / CLUSTER, cf = Math.cos(f), sf = Math.sin(f);
    return [x * cf + z1 * sf, y1 + CONFLUENCE, -x * sf + z1 * cf];
  }
  function clusterFlat(k, gore, u, s, outer, ground) {
    const f = flat(gore, u, s, outer, 0), x = f[0] * CLUSTER_SCALE, z = f[2] * CLUSTER_SCALE + 0.6;
    const a = 2 * Math.PI * k / CLUSTER, ca = Math.cos(a), sa = Math.sin(a);
    return [x * ca + z * sa, ground + f[1], -x * sa + z * ca];
  }
  function clusterPlace(k, gore, u, s, outer, deploy, time, pitch, bank, collapse, dr, ground) {
    const p = point(gore, u, s, outer, clusterDeploy(k, deploy), clusterTime(k, time), collapse);
    const q = PS.frame(keepToThird(k, clusterFrame(k, p, clusterTilt(k, time, collapse))), pitch, bank);
    if (dr <= 0) return q;
    const f = clusterFlat(k, gore, u, s, outer, ground);
    return [lerp(q[0], f[0], dr), lerp(q[1], f[1], dr), lerp(q[2], f[2], dr)];
  }
  function clusterLink(k, time, pitch, bank, collapse, ground) {
    const p = PS.frame(clusterFrame(k, [0, 0, 0], clusterTilt(k, time, collapse)), pitch, bank);
    if (ground > -1e9) p[1] = lerp(p[1], ground, smooth(clamp(collapse, 0, 1)));
    return p;
  }
  function clusterBag(k, deploy, time, pitch, bank) {
    const d = clusterDeploy(k, deploy);
    if (d >= BAG_TICKS) return null;
    const q = cubicOut(clamp(d / BAG_TICKS, 0, 1));
    const end = PS.frame(clusterFrame(k, [0, LINE * 0.95, 0], clusterTilt(k, time, 0)), pitch, bank);
    return [lerp(0, end[0], q), lerp(0.4, end[1], q), lerp(0, end[2], q), 0.42 * CLUSTER_SCALE * (1 - 0.3 * q)];
  }
  return { point, flat, collapsePitch, drape, place, swing, bag, riser, riserOf, fill, GORES, INFLATE_FROM, SKIRT_Y, CROWN,
    CLUSTER, CONFLUENCE, clusterDeploy, clusterPlace, clusterFlat, clusterLink, clusterBag, LINE, BAG_TICKS, STREAM_TICKS, FULL_TICKS };
})();
// PC-4 RetroMath, line for line (test_retro_chute compares them on sample inputs): SI units, m = blocks, s, kg, N
const RM = (() => {
  const G = 10.0, DESIGN_SINK = 8.0, DESIGN_MASS = 60000.0, DEPLOY_TICKS = 30, BAG_TICKS = 4, MAX_PULL_G = 4.0,
    A_FIRE = 4.0, A_MAX = 40.0, FIRE_MARGIN = 0.4, STOP_SPEED = 0.3, BURN_TICKS = 600, MIN_FIRE_HEIGHT = 80.0, FALL_TRIGGER = -12.0, MIN_HEIGHT = 20.0,
    FALL_TICKS = 5, TOUCH = 0.15, TOUCH_SPEED = 0.2, LAND_SPEED = 0.5, TOUCH_TICKS = 5, UPRIGHT_KP = 2.0, UPRIGHT_KD = 2.8;
  const clamp = (v, lo, hi) => v < lo ? lo : v > hi ? hi : v;
  function sink(mass) { return DESIGN_SINK * Math.sqrt(Math.max(1.0, mass / DESIGN_MASS)); }
  function open(ticks) { const p = clamp((ticks - BAG_TICKS) / (DEPLOY_TICKS - BAG_TICKS), 0.0, 1.0); return 1.0 - (1.0 - p) * (1.0 - p); }
  function drag(v, mass, o) {
    const speed = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    if (speed < 1.0E-6 || o <= 0.0) return [0.0, 0.0, 0.0];
    const vt = sink(mass);
    const f = Math.min(mass * G * (speed / vt) * (speed / vt) * o, mass * G * (1.0 + MAX_PULL_G));
    return [-v[0] / speed * f, -v[1] / speed * f, -v[2] / speed * f];
  }
  function shouldDeploy(fastTicks, height) { return fastTicks >= FALL_TICKS && height >= MIN_HEIGHT; }
  function fireLead(vy) { const v = Math.abs(vy); return Math.max(v / (2.0 * A_FIRE), MIN_FIRE_HEIGHT / Math.max(v, STOP_SPEED)); }
  function shouldFire(vy, height) { return vy < -STOP_SPEED && height / -vy <= fireLead(vy) + FIRE_MARGIN / -vy; }
  function thrust(mass, vy, height, dragUp) {
    if (vy >= -STOP_SPEED) return 0.0;
    const need = (vy * vy - LAND_SPEED * LAND_SPEED) / (2.0 * Math.max(height, 0.05));
    return clamp(mass * (G + need) - dragUp, 0.0, mass * (G + A_MAX));
  }
  function rocket(mass, vy, height, dragUp) { return shouldFire(vy, height) ? thrust(mass, vy, height, dragUp) : 0.0; }
  function touched(height, vy) { return height <= TOUCH && vy > -TOUCH_SPEED; }
  function inertia(mass, sx, sy, sz) { const h = Math.max(sy, 1.0), w = Math.max(Math.min(sx, sz), 1.0); return mass * (h * h + w * w) / 12.0; }
  function upright(up, omega, inert) {
    const cos = clamp(up[1], -1.0, 1.0), angle = Math.acos(cos);
    let ax = 0.0, ay = 0.0, az = 0.0;
    if (angle > 0.01) {
      const cx = -up[2], cz = up[0], len = Math.sqrt(cx * cx + cz * cz);
      if (len > 1.0E-9) { ax = cx / len * angle; az = cz / len * angle; }
    }
    const k = Math.max(inert, 1.0);
    return [(UPRIGHT_KP * ax - UPRIGHT_KD * omega[0]) * k, (UPRIGHT_KP * ay - UPRIGHT_KD * omega[1]) * k, (UPRIGHT_KP * az - UPRIGHT_KD * omega[2]) * k];
  }
  return { G, DESIGN_SINK, DESIGN_MASS, DEPLOY_TICKS, BAG_TICKS, A_FIRE, FIRE_MARGIN, STOP_SPEED, BURN_TICKS, MIN_FIRE_HEIGHT, FALL_TRIGGER, TOUCH_TICKS,
    sink, open, drag, shouldDeploy, fireLead, shouldFire, thrust, rocket, touched, inertia, upright };
})();
'''

PAGE = r'''<title>降落伞</title>
<meta name="claude:viewport-fit-sides" content="cover">
<link rel="preconnect" href="https://fonts.googleapis.com">
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Barlow+Condensed:wght@500;600;700&family=IBM+Plex+Mono:wght@400;500&family=Noto+Sans+SC:wght@400;500;700&display=swap">
<style>
/* Layout: the sky fills the view edge to edge; a control rail on the right (under the view on phones). */
:root {
  --bg: #e6ebee; --panel: #f4f6f7; --fg: #1b1f22; --muted: #57606a; --line: #cfd6dc; --chip: #e0e6ea;
  --accent: #8a6a0b; --accent-fill: #d8a72a; --olive: #4e5539; --olive-ink: #f1f3ec; --now: #4e5539;
  --sky-top: #6f9fd0; --sky-bottom: #dbe7f0; --label-bg: rgba(27, 31, 34, .84); --label-fg: #f4f6f7;
  --font-display: "Barlow Condensed", "Noto Sans SC", system-ui, sans-serif;
  --font-body: "Noto Sans SC", system-ui, sans-serif;
  --font-mono: "IBM Plex Mono", ui-monospace, monospace;
}
@media (prefers-color-scheme: dark) { :root:not([data-theme="light"]) {
  --bg: #101316; --panel: #171b1f; --fg: #e3e7ea; --muted: #99a3ad; --line: #283038; --chip: #20262c;
  --accent: #e6b84a; --accent-fill: #d8a72a; --olive: #7d8a58; --olive-ink: #101316; --now: #b9c58f;
  --sky-top: #24364a; --sky-bottom: #5d6d7c; --label-bg: rgba(241, 243, 236, .9); --label-fg: #101316; color-scheme: dark } }
:root[data-theme="dark"] {
  --bg: #101316; --panel: #171b1f; --fg: #e3e7ea; --muted: #99a3ad; --line: #283038; --chip: #20262c;
  --accent: #e6b84a; --accent-fill: #d8a72a; --olive: #7d8a58; --olive-ink: #101316; --now: #b9c58f;
  --sky-top: #24364a; --sky-bottom: #5d6d7c; --label-bg: rgba(241, 243, 236, .9); --label-fg: #101316; color-scheme: dark }
html, body { height: 100%; }
body { background: var(--bg); color: var(--fg); font-family: var(--font-body); font-size: 14px; line-height: 1.55; }
.app { display: grid; grid-template-columns: minmax(0, 1fr) 352px; height: 100%; }
.view { position: relative; min-width: 0; min-height: 0; overflow: hidden; background: linear-gradient(var(--sky-top), var(--sky-bottom)); }
.view canvas { display: block; width: 100%; height: 100%; touch-action: none; outline: none; }
.hud { position: absolute; left: max(12px, env(safe-area-inset-left, 0px)); top: max(12px, env(safe-area-inset-top, 0px));
  display: flex; gap: 6px; flex-wrap: wrap; pointer-events: none; max-width: calc(100% - 24px); }
.hud span { font: 600 14px/1 var(--font-display); letter-spacing: .04em; padding: 6px 9px; border-radius: 3px;
  background: var(--label-bg); color: var(--label-fg); font-variant-numeric: tabular-nums; }
.hud .key { background: var(--accent-fill); color: #1b1f22; }
.toast { position: absolute; left: 50%; bottom: max(16px, env(safe-area-inset-bottom, 0px)); transform: translateX(-50%);
  background: var(--label-bg); color: var(--label-fg); padding: 8px 14px; border-radius: 4px; font-size: 13.5px; max-width: calc(100% - 32px); text-align: center; }
.panel { background: var(--panel); border-left: 1px solid var(--line); overflow-y: auto; padding-block: 22px 28px;
  padding-left: max(16px, env(safe-area-inset-left, 0px)); padding-right: max(16px, env(safe-area-inset-right, 0px));
  display: flex; flex-direction: column; gap: 18px; }
.eyebrow { margin: 0; font: 600 12px/1 var(--font-display); letter-spacing: .14em; text-transform: uppercase; color: var(--muted); }
h1 { margin: 6px 0 0; font: 700 34px/1 var(--font-display); letter-spacing: .02em; text-wrap: balance; }
.hazard { height: 6px; margin-top: 12px; background: repeating-linear-gradient(135deg, var(--accent-fill) 0 8px, #1b1f22 8px 16px); }
.lede { margin: 12px 0 0; color: var(--muted); }
.row { display: flex; gap: 8px; flex-wrap: wrap; align-items: center; }
button { font: 500 13.5px/1 var(--font-body); padding: 9px 12px; border-radius: 4px; border: 1px solid var(--line); background: var(--chip); color: var(--fg); cursor: pointer; }
button:hover { border-color: var(--muted); }
button[aria-pressed="true"] { background: var(--olive); border-color: var(--olive); color: var(--olive-ink); }
button:focus-visible, input:focus-visible { outline: 2px solid var(--accent); outline-offset: 2px; }
button.primary { background: var(--accent-fill); border-color: var(--accent-fill); color: #1b1f22; font-weight: 700; }
.views button, .modes button { flex: 1 1 auto; }
.modes button { font-weight: 700; }
.swatches { display: flex; gap: 8px; flex-wrap: wrap; }
.swatches button { width: 34px; height: 34px; padding: 0; border-radius: 50%; border: 2px solid var(--line); }
.swatches button[aria-pressed="true"] { border-color: var(--fg); box-shadow: 0 0 0 2px var(--panel) inset; }
.lab { display: flex; justify-content: space-between; align-items: baseline; gap: 8px; }
.lab b { font: 600 18px/1 var(--font-display); letter-spacing: .03em; }
.check { display: flex; align-items: center; gap: 8px; color: var(--muted); font-size: 13px; }
.stats { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px 14px; border-top: 1px solid var(--line); padding-top: 14px; }
.stats div { display: grid; gap: 4px; min-width: 0; }
.stats span:first-child { color: var(--muted); font-size: 12.5px; }
.num { font: 500 18px/1 var(--font-mono); font-variant-numeric: tabular-nums; }
.unit { color: var(--muted); font-family: var(--font-mono); font-size: 12.5px; }
.keys { margin: 0; padding: 14px 0 0; border-top: 1px solid var(--line); list-style: none; display: grid; gap: 6px; }
.keys li { display: grid; grid-template-columns: 96px 1fr; gap: 8px; align-items: baseline; }
.keys kbd { font: 500 12px/1 var(--font-mono); padding: 4px 6px; border-radius: 3px; background: var(--chip); border: 1px solid var(--line); text-align: center; }
.note { margin: 0; color: var(--muted); font-size: 12.5px; }
@media (max-width: 820px) {
  html, body { height: auto; }
  .app { grid-template-columns: 1fr; height: auto; }
  .view { height: 62vh; min-height: 340px; }
  .panel { border-left: 0; border-top: 1px solid var(--line); overflow: visible; }
}
</style>
<div class="app">
  <div class="view" id="view">
    <div class="hud" aria-live="polite"><span id="hud-phase">自由落体</span><span class="key" id="hud-key">—</span><span id="hud-alt">0 格</span></div>
    <div class="toast" id="toast" hidden></div>
  </div>
  <aside class="panel">
    <header>
      <p class="eyebrow">PC-4 · 伞兵伞 · 空投 · 重型空投 · 坦克伞降 · 滑翔伞</p>
      <h1>降落伞</h1>
      <div class="hazard" aria-hidden="true"></div>
      <p class="lede" id="lede"></p>
      <p class="note">伞的形状、动作和速度都和游戏里用同一套公式。</p>
    </header>
    <div class="row modes" role="group" aria-label="伞型">
      <button type="button" data-mode="round" aria-pressed="true">降落伞</button><button type="button" data-mode="cargo">物资空投</button><button type="button" data-mode="heavy">重型空投</button><button type="button" data-mode="tank">坦克伞降</button><button type="button" data-mode="glider">滑翔伞</button>
    </div>
    <div class="row">
      <button class="primary" id="play" type="button">暂停</button>
      <button id="restart" type="button">再跳一次</button>
      <span class="row" role="group" aria-label="播放速度">
        <button type="button" data-speed="0.5">0.5×</button><button type="button" data-speed="1" aria-pressed="true">1×</button><button type="button" data-speed="2">2×</button>
      </span>
    </div>
    <div>
      <div class="lab"><b>伞衣颜色</b><span class="unit" id="v-color"></span></div>
      <div class="swatches" role="group" aria-label="伞衣颜色" id="swatches"></div>
      <p class="note">游戏里像皮革一样用染料染伞包或空投伞，伞衣就是这个颜色。</p>
    </div>
    <label class="check"><input type="checkbox" id="manual"> 自己飞：开伞后用键盘操纵（先点一下画面）</label>
    <div class="row views" role="group" aria-label="视角">
      <button type="button" data-view="follow" aria-pressed="true">跟随</button>
      <button type="button" data-view="side">侧面</button>
      <button type="button" data-view="below">地面仰视</button>
      <button type="button" data-view="pov">第一人称</button>
    </div>
    <div class="stats">
      <div><span>离地</span><span><span class="num" id="s-alt">0</span> <span class="unit">格</span></span></div>
      <div><span>下降</span><span><span class="num" id="s-sink">0.0</span> <span class="unit">格/秒</span></span></div>
      <div><span>前进</span><span><span class="num" id="s-glide">0.0</span> <span class="unit">格/秒</span></span></div>
      <div><span>侧倾</span><span><span class="num" id="s-bank">0</span> <span class="unit">度</span></span></div>
    </div>
    <ul class="keys" id="keys"></ul>
    <p class="note">网页里的示意，不是游戏截图。直升机、人、箱子、坦克和地面是示意方块；伞衣布料贴图用的是模组里的。</p>
  </aside>
</div>
__LIB__
<script>
__SHAPE__
(function () {
const FABRIC = '__FABRIC__', FABRIC_ROUND = '__FABRIC_ROUND__';
const RETRO_PROBE = 1.5;                                                  // the probes: short altimeter heads (RetroCanopyRenderer.PROBE_LEN)
const BREAD_FX = __BREAD_FX__;                                            // the bread arsenal's rocket flame / smoke frames (RetroExhaust)
const view = document.getElementById('view');
const reduce = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
const renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true, preserveDrawingBuffer: true });
renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
renderer.shadowMap.enabled = true; renderer.shadowMap.type = THREE.PCFSoftShadowMap;
renderer.domElement.tabIndex = 0;
view.prepend(renderer.domElement);
const scene = new THREE.Scene();
scene.fog = new THREE.Fog(0xc9dbe8, 90, 260);
const cam = new THREE.PerspectiveCamera(46, 1, 0.05, 600);
const orbit = new THREE.OrbitControls(cam, renderer.domElement);
orbit.enableDamping = true; orbit.dampingFactor = 0.12; orbit.maxPolarAngle = Math.PI * 0.495; orbit.minDistance = 2; orbit.maxDistance = 160;
scene.add(new THREE.HemisphereLight(0xf2f6fa, 0x8f977c, 0.86));
const sun = new THREE.DirectionalLight(0xfff1d8, 0.8); sun.castShadow = true; sun.shadow.mapSize.set(2048, 2048); sun.shadow.bias = -0.0006;
Object.assign(sun.shadow.camera, { left: -30, right: 30, top: 30, bottom: -30, near: 1, far: 220 });
scene.add(sun); scene.add(sun.target);

function canvasTex(w, h, draw, rx, ry) {
  const c = document.createElement('canvas'); c.width = w; c.height = h; draw(c.getContext('2d'));
  const t = new THREE.CanvasTexture(c); t.magFilter = THREE.NearestFilter; t.minFilter = THREE.NearestFilter;
  t.wrapS = t.wrapT = THREE.RepeatWrapping; if (rx) t.repeat.set(rx, ry); return t;
}
// ground: fields, a dirt drop zone with a white cross, trees
const grass = canvasTex(32, 32, g => { for (let i = 0; i < 32; i++) for (let j = 0; j < 32; j++) {
  const r = ((i * 7 + j * 13 + (i * j) % 5) % 10) / 10; g.fillStyle = r < .3 ? '#5f8a3c' : r < .7 ? '#6a9845' : '#77a34d'; g.fillRect(i, j, 1, 1); } }, 160, 160);
const ground = new THREE.Mesh(new THREE.PlaneGeometry(400, 400), new THREE.MeshLambertMaterial({ map: grass }));
ground.rotation.x = -Math.PI / 2; ground.receiveShadow = true; scene.add(ground);
const dz = canvasTex(64, 64, g => { for (let i = 0; i < 64; i++) for (let j = 0; j < 64; j++) { const r = ((i * 5 + j * 11) % 7) / 7;
  g.fillStyle = r < .4 ? '#7a5a3a' : r < .8 ? '#866443' : '#6c4f33'; g.fillRect(i, j, 1, 1); }
  g.fillStyle = '#ece8df'; g.fillRect(28, 4, 8, 56); g.fillRect(4, 28, 56, 8); });
const zone = new THREE.Mesh(new THREE.PlaneGeometry(16, 16), new THREE.MeshLambertMaterial({ map: dz }));
zone.rotation.x = -Math.PI / 2; zone.position.set(40, 0.01, 0); zone.receiveShadow = true; scene.add(zone);
const leafMat = new THREE.MeshLambertMaterial({ color: 0x3f6d2c }), trunkMat = new THREE.MeshLambertMaterial({ color: 0x6b4d2e });
const trees = [];
for (const [x, z, h] of [[18, -22, 5], [62, 19, 6], [10, 26, 4], [78, -14, 5], [-12, -8, 6], [52, -30, 5], [90, 24, 6], [30, 34, 5], [-40, 20, 5], [-30, -26, 6]]) {
  const t = new THREE.Group(); t.position.set(x, 0, z); scene.add(t); trees.push(t);
  const tr = new THREE.Mesh(new THREE.BoxGeometry(1, h, 1), trunkMat); tr.position.set(0, h / 2, 0); tr.castShadow = true; t.add(tr);
  const lf = new THREE.Mesh(new THREE.BoxGeometry(5, 3, 5), leafMat); lf.position.set(0, h + 1, 0); lf.castShadow = lf.receiveShadow = true; t.add(lf); }

// the helicopter: olive blocks (a stand-in for a player's VS ship), rotors turning
const olive = canvasTex(16, 16, g => { g.fillStyle = '#4e5539'; g.fillRect(0, 0, 16, 16); g.fillStyle = '#5c6444'; g.fillRect(1, 1, 14, 1); g.fillRect(1, 1, 1, 14);
  g.fillStyle = '#3f4530'; g.fillRect(1, 14, 14, 1); g.fillRect(14, 1, 1, 14); g.fillStyle = '#2b2f22'; g.fillRect(0, 0, 16, 1); g.fillRect(0, 0, 1, 16); g.fillRect(15, 0, 1, 16); g.fillRect(0, 15, 16, 1); });
const hullMat = new THREE.MeshLambertMaterial({ map: olive }), glassMat = new THREE.MeshLambertMaterial({ color: 0x9fc4d8, transparent: true, opacity: 0.55 });
const darkMat = new THREE.MeshLambertMaterial({ color: 0x2b2e2a });
const heli = new THREE.Group(); scene.add(heli);
const unit = new THREE.BoxGeometry(1, 1, 1);
function block(x, y, z, m) { const b = new THREE.Mesh(unit, m || hullMat); b.position.set(x + .5, y + .5, z + .5); b.castShadow = true; heli.add(b); }
for (let x = -3; x <= 3; x++) for (let z = -1; z <= 1; z++) { block(x, -1, z); block(x, 2, z); }
for (let x = -3; x <= 3; x++) for (let y = 0; y <= 1; y++) for (const z of [-1, 1]) { if (z === 1 && (x === 0 || x === 1)) continue; block(x, y, z, x === 3 && y === 1 ? glassMat : hullMat); }
for (let z = -1; z <= 1; z++) { block(-3, 0, z); block(-3, 1, z); block(4, 0, z); block(4, 1, z, glassMat); }
for (let x = -2; x <= 0; x++) block(x, 3, 0);
for (let x = -9; x <= -4; x++) block(x, 1, 0);
block(-9, 2, 0); block(-9, 3, 0);
const rotor = new THREE.Group(); rotor.position.set(-0.5, 4.85, 0.5); heli.add(rotor);
for (let k = 0; k < 4; k++) { const b = new THREE.Mesh(new THREE.BoxGeometry(6.5, 0.12, 0.45), darkMat); b.position.x = 3.4; const arm = new THREE.Group(); arm.rotation.y = k * Math.PI / 2; arm.add(b); rotor.add(arm); }

// the jumper: a blocky figure; arms up on the toggles (paraglider) or the risers (round canopy)
const man = new THREE.Group(); scene.add(man);
const uni = new THREE.MeshLambertMaterial({ color: 0x5d6447 }), skin = new THREE.MeshLambertMaterial({ color: 0xc89f7c }),
  helmet = new THREE.MeshLambertMaterial({ color: 0x3c4230 }), boot = new THREE.MeshLambertMaterial({ color: 0x262820 }), packMat = new THREE.MeshLambertMaterial({ color: 0x3d4430 });
function part(w, h, d, m, x, y, z, parent) { const p = new THREE.Mesh(new THREE.BoxGeometry(w, h, d), m); p.position.set(x, y, z); p.castShadow = true; (parent || man).add(p); return p; }
part(0.5, 0.72, 0.28, uni, 0, 1.08, 0); part(0.42, 0.42, 0.42, skin, 0, 1.66, 0); part(0.48, 0.18, 0.48, helmet, 0, 1.9, 0);
const pack = part(0.44, 0.5, 0.2, packMat, 0, 1.12, -0.24);
const legL = new THREE.Group(), legR = new THREE.Group(); legL.position.set(0.12, 0.72, 0); legR.position.set(-0.12, 0.72, 0); man.add(legL); man.add(legR);
part(0.24, 0.6, 0.26, uni, 0, -0.3, 0, legL); part(0.24, 0.6, 0.26, uni, 0, -0.3, 0, legR); part(0.25, 0.14, 0.32, boot, 0, -0.65, 0.03, legL); part(0.25, 0.14, 0.32, boot, 0, -0.65, 0.03, legR);
const armL = new THREE.Group(), armR = new THREE.Group(); armL.position.set(0.36, 1.4, 0); armR.position.set(-0.36, 1.4, 0); man.add(armL); man.add(armR);
part(0.2, 0.62, 0.22, uni, 0, -0.28, 0, armL); part(0.2, 0.62, 0.22, uni, 0, -0.28, 0, armR);

// the airdrop: a chest-like crate (the packed chest itself in the game), iron-bound
const crate = new THREE.Group(); scene.add(crate); crate.visible = false;
const wood = canvasTex(16, 16, g => { for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) { const r = ((x * 3 + y * 7) % 5) / 5;
  g.fillStyle = y % 5 === 0 ? '#6f5232' : r < .5 ? '#9a7448' : '#a77f50'; g.fillRect(x, y, 1, 1); }
  g.fillStyle = '#5b4228'; g.fillRect(0, 0, 16, 1); g.fillRect(0, 15, 16, 1); g.fillRect(0, 0, 1, 16); g.fillRect(15, 0, 1, 16);
  g.fillStyle = '#8d9196'; g.fillRect(7, 6, 2, 3); });
const crateBox = new THREE.Mesh(new THREE.BoxGeometry(0.98, 0.98, 0.98), new THREE.MeshLambertMaterial({ map: wood }));
crateBox.position.y = 0.49; crateBox.castShadow = true; crateBox.receiveShadow = true; crate.add(crateBox);
const ironMat = new THREE.MeshLambertMaterial({ color: 0x6d7176 });
for (const y of [0.12, 0.86]) { const band = new THREE.Mesh(new THREE.BoxGeometry(1.0, 0.07, 1.0), ironMat); band.position.y = y; crate.add(band); }
const crate2 = new THREE.Group(); crate.add(crate2); crate2.position.x = 1;          // a double chest's other half (the heavy airdrop)
// rigged as the reference photos' bundles: a skid board under it, white webbing straps over it, the packed chutes on top
const skidMat = new THREE.MeshLambertMaterial({ color: 0x7a5a36 }), strapMat = new THREE.MeshLambertMaterial({ color: 0xe8e6dc }), packMat2 = new THREE.MeshLambertMaterial({ color: 0x3a3d40 });
const rigging = new THREE.Group(); crate.add(rigging);
function riggingFor(pair) {
  rigging.clear();
  const x0 = -0.5, x1 = pair ? 1.5 : 0.5, z0 = -0.5, z1 = 0.5, cx = (x0 + x1) / 2, t = 0.025, w = 0.14;
  const box = (m, x, y, z, sx, sy, sz) => { const b = new THREE.Mesh(new THREE.BoxGeometry(sx, sy, sz), m); b.position.set(x + sx / 2, y + sy / 2, z + sz / 2); b.castShadow = true; rigging.add(b); return b; };
  box(skidMat, x0 - 0.06, -0.13, z0 - 0.06, x1 - x0 + 0.12, 0.13, z1 - z0 + 0.12);
  box(strapMat, x0 - t, 0.98, -w / 2, x1 - x0 + 2 * t, t, w); box(strapMat, cx - w / 2, 0.98, z0 - t, w, t, z1 - z0 + 2 * t);
  box(strapMat, x0 - t, 0, -w / 2, t, 1, w); box(strapMat, x1, 0, -w / 2, t, 1, w); box(strapMat, cx - w / 2, 0, z0 - t, w, 1, t); box(strapMat, cx - w / 2, 0, z1, w, 1, t);
  const n = pair ? 3 : 1, packs = [];
  for (let k = 0; k < n; k++) packs.push(box(packMat2, (n === 1 ? cx : cx + (k - 1) * 0.6) - 0.2, 1.0, -0.24, 0.4, 0.22, 0.48));
  return packs;
}
let packs = riggingFor(false);
{ const b2 = crateBox.clone(); crate2.add(b2); for (const y of [0.12, 0.86]) { const band = new THREE.Mesh(new THREE.BoxGeometry(1.0, 0.07, 1.0), ironMat); band.position.y = y; crate2.add(band); } }

// PC-4: a tank (olive blocks, a stand-in for a player's VS tank: 8 long, 5 wide, 3 high, 60 t), the retro chute pack on
// its rear deck; origin under the middle of its hull
const tank = new THREE.Group(); scene.add(tank); tank.visible = false;
const trackMat = new THREE.MeshLambertMaterial({ color: 0x2a2c28 }), metalMat = new THREE.MeshLambertMaterial({ color: 0x3b3e42 });
function tb(x, y, z, m) { const b = new THREE.Mesh(unit, m || hullMat); b.position.set(x + .5, y + .5, z); b.castShadow = b.receiveShadow = true; tank.add(b); return b; }
function tbox(m, x0, y0, z0, x1, y1, z1, parent) { const b = new THREE.Mesh(new THREE.BoxGeometry(x1 - x0, y1 - y0, z1 - z0), m);
  b.position.set((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2); b.castShadow = true; (parent || tank).add(b); return b; }
for (let x = -4; x <= 3; x++) { tb(x, 0, -2, trackMat); tb(x, 0, 2, trackMat); for (let z = -1; z <= 1; z++) tb(x, 0, z); for (let z = -2; z <= 2; z++) if (!(x === -3 && z === 0)) tb(x, 1, z); }
for (let x = -1; x <= 1; x++) for (let z = -1; z <= 1; z++) tb(x, 2, z);
tbox(metalMat, 2, 2.35, -0.15, 6.2, 2.65, 0.15);                        // the gun
tb(-3, 1, 0);                                                             // the deck under the pack
const tankPack = new THREE.Group(); tank.add(tankPack);                  // the pack block on the rear deck: tray, bundle, rocket
const canvasMat = new THREE.MeshLambertMaterial({ color: 0x4d5535 }), webMat = new THREE.MeshLambertMaterial({ color: 0x857c58 });
tbox(hullMat, -3 + 1 / 16, 2, -0.5 + 1 / 16, -2 - 1 / 16, 2 + 3 / 16, 0.5 - 1 / 16);
const tankBundle = new THREE.Group(); tank.add(tankBundle);
tbox(canvasMat, -3 + 2 / 16, 2 + 3 / 16, -0.5 + 2 / 16, -2 - 2 / 16, 2 + 11 / 16, 0.5 - 2 / 16, tankBundle);
tbox(webMat, -2.5 - 1 / 16, 2 + 3 / 16, -0.5 + 1.7 / 16, -2.5 + 1 / 16, 2 + 11.25 / 16, 0.5 - 1.7 / 16, tankBundle);
tbox(metalMat, -2.5 - 3 / 16, 2 + 11.3 / 16, -3 / 16, -2.5 + 3 / 16, 2 + 14.5 / 16, 3 / 16, tankBundle);
// the canopies' rocket pack (hangs under the confluence once out): a drum, a warning band, four nozzles
const rocket = new THREE.Group(); scene.add(rocket); rocket.visible = false;
tbox(canvasMat, -0.36, -0.85, -0.36, 0.36, -0.15, 0.36, rocket);
tbox(new THREE.MeshLambertMaterial({ color: 0xd8a72a }), -0.38, -0.62, -0.38, 0.38, -0.52, 0.38, rocket);
tbox(metalMat, -0.12, -0.15, -0.12, 0.12, 0, 0.12, rocket);
for (let n = 0; n < 4; n++) { const nx = n % 2 === 0 ? -0.2 : 0.2, nz = n < 2 ? -0.2 : 0.2; tbox(trackMat, nx - 0.09, -1.0, nz - 0.09, nx + 0.09, -0.85, nz + 0.09, rocket); }
// the ground probes under the hull's ends, the slings to the helicopter
const probes = [-3.4, 3.4].map(x => { const g = new THREE.Group(); g.position.set(x, 0, 0); tank.add(g);
  tbox(new THREE.MeshLambertMaterial({ color: 0x6b6e70 }), -0.035, -RETRO_PROBE, -0.035, 0.035, 0, 0.035, g); tbox(metalMat, -0.12, -RETRO_PROBE - 0.05, -0.12, 0.12, -RETRO_PROBE + 0.03, 0.12, g); return g; });
// PC-4 r5: the exhaust as RetroPlumeParticle draws it, on the bread arsenal's frames (rocketmissiletrail_3 1..8, newsmoke_2
// 4..27): flame sprites small and fast down each canted jet (3-5 ticks, growing, white-yellow to orange, full bright);
// smoke out of the flame tip that stops, swells, rises a little and drifts with the wind; tan dust blown out along the
// ground in a lobe a nozzle; translucent, fading over the last of their life
const fxTex = k => BREAD_FX[k].map(u => { const t = new THREE.TextureLoader().load(u); t.magFilter = t.minFilter = THREE.NearestFilter; return t; });
const FX = { flame: fxTex('flame'), smoke: fxTex('smoke') };
FX.dust = FX.smoke;
const fxPool = [];
for (let i = 0; i < 2000; i++) { const mat = new THREE.SpriteMaterial({ map: FX.smoke[0], transparent: true, depthWrite: false, alphaTest: 0.02, fog: true });
  const sp = new THREE.Sprite(mat); sp.visible = false; scene.add(sp); fxPool.push({ sp, live: false }); }
const FX_WIND = [Math.cos(0.6) * 0.03, Math.sin(0.6) * 0.03];            // RetroPlumeParticle.WIND, one way in the demo
function fxSpawn(kind, x, y, z, vx, vy, vz) {
  const p = fxPool.find(q => !q.live); if (!p) return;
  const speed = Math.hypot(vx, vy, vz), j = 0.85 + Math.random() * 0.3;
  let life, s0, s1, a0, col;
  if (kind === 'flame') { const k = Math.max(0.6, Math.min(1.3, speed / 1.1)); life = 3 + Math.floor(Math.random() * 3); s0 = 0.24 * k * j; s1 = 0.85 * k * j; a0 = 0.95; col = [1, 1, 1]; }
  else if (kind === 'smoke') { life = 60 + Math.floor(Math.random() * 30); s0 = 0.9 * j; s1 = 3.4 * j; a0 = 0.92; const g = 0.86 + Math.random() * 0.1; col = [g, g * 0.98, g * 0.95]; }
  else { life = 90 + Math.floor(Math.random() * 50); s0 = 0.7 * j; s1 = 4.0 * j; a0 = 0.85; const g = 0.9 + Math.random() * 0.1; col = [0.8 * g, 0.71 * g, 0.58 * g]; }
  Object.assign(p, { live: true, kind, age: 0, life, s0, s1, a0, q: s0, a: a0, pos: [x, y, z], prev: [x, y, z], v: [vx, vy, vz] });
  p.sp.material.color.setRGB(col[0], col[1], col[2]); p.sp.visible = true;
}
function fxTick() {
  for (const p of fxPool) { if (!p.live) continue;
    p.prev = p.pos.slice();
    if (p.age++ >= p.life) { p.live = false; p.sp.visible = false; continue; }
    const t = p.age / p.life;
    if (p.kind === 'flame') for (let i = 0; i < 3; i++) p.v[i] *= 0.82;
    else { const keep = p.kind === 'smoke' ? 0.96 : 0.9, rise = p.kind === 'smoke' ? 0.02 : 0.006;
      p.v[0] = p.v[0] * keep + FX_WIND[0] * (1 - keep); p.v[1] = p.v[1] * keep + rise * (1 - keep); p.v[2] = p.v[2] * keep + FX_WIND[1] * (1 - keep);
      if (p.v[1] < 0 && p.pos[1] + p.v[1] < 0.3) p.v[1] = 0; }              // the ground: spread along it, never into it
    for (let i = 0; i < 3; i++) p.pos[i] += p.v[i];
    p.q = p.s0 + (p.s1 - p.s0) * (1 - (1 - t) * (1 - t));
    p.a = t < 0.55 ? p.a0 : p.a0 * Math.max(0, 1 - (t - 0.55) / 0.45); }
}
function fxDraw(pt) {
  for (const p of fxPool) { if (!p.live) continue;
    const frames = FX[p.kind], f = Math.min(frames.length - 1, Math.floor(p.age * (frames.length - 1) / p.life));
    if (p.sp.material.map !== frames[f]) { p.sp.material.map = frames[f]; p.sp.material.needsUpdate = true; }
    p.sp.material.opacity = p.a; p.sp.scale.set(p.q * 2, p.q * 2, 1);
    p.sp.position.set(p.prev[0] + (p.pos[0] - p.prev[0]) * pt, p.prev[1] + (p.pos[1] - p.prev[1]) * pt, p.prev[2] + (p.pos[2] - p.prev[2]) * pt); }
}
function fxClear() { for (const p of fxPool) { p.live = false; p.sp.visible = false; } }
const slingGeo = new THREE.BufferGeometry(), slingPos = new Float32Array(8 * 3); slingGeo.setAttribute('position', new THREE.BufferAttribute(slingPos, 3));
const slings = new THREE.LineSegments(slingGeo, new THREE.LineBasicMaterial({ color: 0x3a3a36 })); slings.frustumCulled = false; scene.add(slings);

// the fabric: the mod's canopy texture, tinted by the dye
const fabric = new THREE.TextureLoader().load(FABRIC); fabric.magFilter = THREE.NearestFilter; fabric.minFilter = THREE.LinearMipmapLinearFilter;
// the round canopies' fabric: four narrow panels a drawn gore (the reference photos' fine radial seams)
const fabricRound = new THREE.TextureLoader().load(FABRIC_ROUND); fabricRound.magFilter = THREE.NearestFilter; fabricRound.minFilter = THREE.LinearMipmapLinearFilter;
const lineMat = new THREE.LineBasicMaterial({ color: 0xd2d2c8 });

// the paraglider: one geometry, rebuilt from PS every frame (smooth normals)
const SPANS = 4, CHORDS = 9, chordAt = k => Math.pow(k / CHORDS, 1.45);
const PER = (SPANS + 1) * (CHORDS + 1), CELLS = PS.CELLS;
const nVerts = CELLS * 2 * PER + 2 * 2 * (CHORDS + 1);
const pos = new Float32Array(nVerts * 3), col = new Float32Array(nVerts * 3), uv = new Float32Array(nVerts * 2), idx = [];
for (let c = 0; c < CELLS * 2; c++) { const base = c * PER;
  for (let a = 0; a < SPANS; a++) for (let k = 0; k < CHORDS; k++) { const i0 = base + a * (CHORDS + 1) + k, i1 = i0 + CHORDS + 1; idx.push(i0, i1, i1 + 1, i0, i1 + 1, i0 + 1); }
  for (let a = 0; a <= SPANS; a++) for (let k = 0; k <= CHORDS; k++) { const i = base + a * (CHORDS + 1) + k; uv[i * 2] = 0.5 * a / SPANS; uv[i * 2 + 1] = 1 - chordAt(k); } }
const RIB0 = CELLS * 2 * PER;
for (let r = 0; r < 2; r++) { const base = RIB0 + r * 2 * (CHORDS + 1);
  for (let k = 0; k < CHORDS; k++) { const t0 = base + k, b0 = base + CHORDS + 1 + k; idx.push(t0, t0 + 1, b0 + 1, t0, b0 + 1, b0); }
  for (let k = 0; k <= CHORDS; k++) { uv[(base + k) * 2] = 0; uv[(base + CHORDS + 1 + k) * 2] = 0.06; uv[(base + k) * 2 + 1] = uv[(base + CHORDS + 1 + k) * 2 + 1] = 1 - chordAt(k); } }
const geo = new THREE.BufferGeometry();
geo.setAttribute('position', new THREE.BufferAttribute(pos, 3)); geo.setAttribute('color', new THREE.BufferAttribute(col, 3));
geo.setAttribute('uv', new THREE.BufferAttribute(uv, 2)); geo.setIndex(idx);
const canopy = new THREE.Mesh(geo, new THREE.MeshLambertMaterial({ map: fabric, vertexColors: true, side: THREE.DoubleSide }));
canopy.castShadow = true; canopy.frustumCulled = false;
const rig = new THREE.Group(); scene.add(rig); rig.add(canopy);
const lineGeo = new THREE.BufferGeometry(); const LINES = (CELLS + 1) * 3 + 2 + 2;
const linePos = new Float32Array(LINES * 2 * 3); lineGeo.setAttribute('position', new THREE.BufferAttribute(linePos, 3));
const lines = new THREE.LineSegments(lineGeo, lineMat); lines.frustumCulled = false; rig.add(lines);
const bagMesh = new THREE.Mesh(new THREE.BoxGeometry(1, 1, 1), new THREE.MeshLambertMaterial({ color: 0x3d4430 })); bagMesh.castShadow = true; rig.add(bagMesh);

// the round canopy (a paratrooper's or an airdrop's): GORES gores, two skins, rebuilt from RS every frame
const RU = 3, RSN = 8, RG = RS.GORES, RPER = (RU + 1) * (RSN + 1);
const rVerts = RG * 2 * RPER;
const rpos = new Float32Array(rVerts * 3), rcol = new Float32Array(rVerts * 3), ruv = new Float32Array(rVerts * 2), ridx = [];
for (let c = 0; c < RG * 2; c++) { const base = c * RPER;
  for (let a = 0; a < RU; a++) for (let k = 0; k < RSN; k++) { const i0 = base + a * (RSN + 1) + k, i1 = i0 + RSN + 1; ridx.push(i0, i1, i1 + 1, i0, i1 + 1, i0 + 1); }
  for (let a = 0; a <= RU; a++) for (let k = 0; k <= RSN; k++) { const i = base + a * (RSN + 1) + k; ruv[i * 2] = 0.5 * a / RU; ruv[i * 2 + 1] = 1 - k / RSN; } }
const rgeo = new THREE.BufferGeometry();
rgeo.setAttribute('position', new THREE.BufferAttribute(rpos, 3)); rgeo.setAttribute('color', new THREE.BufferAttribute(rcol, 3));
rgeo.setAttribute('uv', new THREE.BufferAttribute(ruv, 2)); rgeo.setIndex(ridx);
const rcanopy = new THREE.Mesh(rgeo, new THREE.MeshLambertMaterial({ map: fabricRound, vertexColors: true, side: THREE.DoubleSide }));
rcanopy.castShadow = true; rcanopy.frustumCulled = false;
const rrig = new THREE.Group(); scene.add(rrig); rrig.add(rcanopy);
const rLineGeo = new THREE.BufferGeometry(); const rLinePos = new Float32Array((RG + 4) * 2 * 3); rLineGeo.setAttribute('position', new THREE.BufferAttribute(rLinePos, 3));
const rLines = new THREE.LineSegments(rLineGeo, lineMat); rLines.frustumCulled = false; rrig.add(rLines);
const rBag = new THREE.Mesh(new THREE.BoxGeometry(1, 1, 1), new THREE.MeshLambertMaterial({ color: 0x3d4430 })); rBag.castShadow = true; rrig.add(rBag);

// the heavy airdrop's cluster: three round canopies in one geometry, their lines, riser extensions and slings
const KV = RS.CLUSTER * RG * 2 * RPER;
const kpos = new Float32Array(KV * 3), kcol = new Float32Array(KV * 3), kuv = new Float32Array(KV * 2), kidx = [];
for (let c = 0; c < RS.CLUSTER * RG * 2; c++) { const base = c * RPER;
  for (let a = 0; a < RU; a++) for (let k = 0; k < RSN; k++) { const i0 = base + a * (RSN + 1) + k, i1 = i0 + RSN + 1; kidx.push(i0, i1, i1 + 1, i0, i1 + 1, i0 + 1); }
  for (let a = 0; a <= RU; a++) for (let k = 0; k <= RSN; k++) { const i = base + a * (RSN + 1) + k; kuv[i * 2] = 0.5 * a / RU; kuv[i * 2 + 1] = 1 - k / RSN; } }
const kgeo = new THREE.BufferGeometry();
kgeo.setAttribute('position', new THREE.BufferAttribute(kpos, 3)); kgeo.setAttribute('color', new THREE.BufferAttribute(kcol, 3));
kgeo.setAttribute('uv', new THREE.BufferAttribute(kuv, 2)); kgeo.setIndex(kidx);
const kcanopy = new THREE.Mesh(kgeo, new THREE.MeshLambertMaterial({ map: fabricRound, vertexColors: true, side: THREE.DoubleSide }));
kcanopy.castShadow = true; kcanopy.frustumCulled = false;
const krig = new THREE.Group(); scene.add(krig); krig.add(kcanopy);
const kLineGeo = new THREE.BufferGeometry(); const kLinePos = new Float32Array((RS.CLUSTER * (RG / 2 + 2) + 4) * 2 * 3); kLineGeo.setAttribute('position', new THREE.BufferAttribute(kLinePos, 3));
const kLines = new THREE.LineSegments(kLineGeo, lineMat); kLines.frustumCulled = false; krig.add(kLines);
const kBags = [0, 1, 2].map(() => { const b = new THREE.Mesh(new THREE.BoxGeometry(1, 1, 1), new THREE.MeshLambertMaterial({ color: 0x3d4430 })); b.castShadow = true; krig.add(b); return b; });

const COLORS = [['橄榄绿', 0x5a6640], ['黑色', 0x2d2f33], ['白色', 0xe9e9e4], ['红色', 0xb23a2e], ['蓝色', 0x2f5a9e], ['橙色', 0xd9772b], ['沙色', 0xbfa77a]];
let dye = COLORS[0][1];
const sw = document.getElementById('swatches');
function pickColor(i) { dye = COLORS[i][1]; document.getElementById('v-color').textContent = COLORS[i][0] + (i === MODES[mode].dye ? '（默认）' : '');
  sw.querySelectorAll('button').forEach((x, j) => x.setAttribute('aria-pressed', j === i ? 'true' : 'false')); }
COLORS.forEach(([name, c], i) => { const b = document.createElement('button'); b.type = 'button'; b.title = name; b.setAttribute('aria-label', name);
  b.style.background = '#' + c.toString(16).padStart(6, '0'); b.setAttribute('aria-pressed', i === 0 ? 'true' : 'false');
  b.addEventListener('click', () => pickColor(i)); sw.appendChild(b); });
const rgb = (c, k) => [((c >> 16) & 255) / 255 * k, ((c >> 8) & 255) / 255 * k, (c & 255) / 255 * k];

function buildCanopy(deploy, time, collapse, pitch, bank, ground, dr) {
  const showCells = deploy >= PS.INFLATE_FROM;
  canopy.visible = showCells;
  const cells = [];
  if (showCells) for (let i = 0; i < CELLS; i++) {
    const cl = PS.cell(i, deploy, time, collapse); cells.push(cl);
    for (let side = 0; side < 2; side++) { const top = side === 0, base = (i * 2 + side) * PER;
      const tint = rgb(dye, (i % 2 === 0 ? 1 : 0.82) * (top ? 1 : 0.8));
      for (let a = 0; a <= SPANS; a++) for (let k = 0; k <= CHORDS; k++) {
        const p = PS.place(cl, -1 + 2 * a / SPANS, chordAt(k), top, time, pitch, bank, collapse, dr); if (p[1] < ground + 0.004 * i) p[1] = ground + 0.004 * i;
        const v = base + a * (CHORDS + 1) + k; pos[v * 3] = p[0]; pos[v * 3 + 1] = p[1]; pos[v * 3 + 2] = p[2];
        const dark = !top && k === 0 ? 0.3 : 1; col[v * 3] = tint[0] * dark; col[v * 3 + 1] = tint[1] * dark; col[v * 3 + 2] = tint[2] * dark; } } }
  if (showCells) for (let r = 0; r < 2; r++) { const ci = r === 0 ? 0 : CELLS - 1, a = r === 0 ? 0 : SPANS, base = RIB0 + r * 2 * (CHORDS + 1), tint = rgb(dye, 0.88 * (ci % 2 === 0 ? 1 : 0.82));
    for (let k = 0; k <= CHORDS; k++) for (let s = 0; s < 2; s++) { const src = (ci * 2 + s) * PER + a * (CHORDS + 1) + k, dst = base + s * (CHORDS + 1) + k;
      pos[dst * 3] = pos[src * 3]; pos[dst * 3 + 1] = pos[src * 3 + 1]; pos[dst * 3 + 2] = pos[src * 3 + 2]; col[dst * 3] = tint[0]; col[dst * 3 + 1] = tint[1]; col[dst * 3 + 2] = tint[2]; } }
  geo.attributes.position.needsUpdate = true; geo.attributes.color.needsUpdate = true; geo.computeVertexNormals();
  let n = 0; const L = (a, b) => { linePos.set(a, n * 6); linePos.set(b, n * 6 + 3); n++; };
  const ris = [-1, 1].map(s => { const r = PS.riser(s); if (ground > -9) r[1] = r[1] + (ground - r[1]) * collapse; return r; });
  const bag = PS.bag(deploy);
  bagMesh.visible = !!bag;
  if (bag) { const c = PS.frame([bag[0], bag[1], bag[2]], pitch + PS.collapsePitch(collapse), bank); bagMesh.position.set(c[0], c[1], c[2]); bagMesh.scale.setScalar(bag[3]); ris.forEach(r => L(r, [c[0], c[1] - bag[3] / 2, c[2]])); }
  if (showCells) {
    for (let j = 0; j <= CELLS; j++) { const cl = cells[Math.min(j, CELLS - 1)], s = j < CELLS ? -1 : 1;
      for (const x of [0.10, 0.38, 0.68]) { const p = PS.place(cl, s, x, false, time, pitch, bank, collapse, dr); if (p[1] < ground) p[1] = ground; L(ris[p[0] >= 0 ? 1 : 0], p); } }
    if (collapse === 0) for (let side = 0; side < 2; side++) { const cl = cells[side === 0 ? 0 : CELLS - 1]; const p = PS.place(cl, side === 0 ? -1 : 1, 1, false, time, pitch, bank, 0, 0);
      L([(side === 0 ? -1 : 1) * 0.36, 0.78, 0.10], p); }
  }
  lineGeo.setDrawRange(0, n * 2); lineGeo.attributes.position.needsUpdate = true;
}

// risers[sx][sz] (sx, sz 0: -1, 1: +1): where each quarter's lines end
function buildRound(deploy, time, collapse, pitch, bank, ground, dr, risers) {
  const show = deploy >= RS.INFLATE_FROM;
  rcanopy.visible = show;
  if (show) for (let g = 0; g < RG; g++) for (let side = 0; side < 2; side++) {
    const outer = side === 0, base = (g * 2 + side) * RPER, tint = rgb(dye, (g % 2 === 0 ? 1 : 0.88) * (outer ? 1 : 0.72));
    for (let a = 0; a <= RU; a++) for (let k = 0; k <= RSN; k++) {
      const p = RS.place(g, a / RU, k / RSN, outer, deploy, time, pitch, bank, collapse, dr, ground); if (p[1] < ground) p[1] = ground;
      const v = base + a * (RSN + 1) + k; rpos[v * 3] = p[0]; rpos[v * 3 + 1] = p[1]; rpos[v * 3 + 2] = p[2];
      const hem = k === 0 || k === RSN ? 0.85 : 1; rcol[v * 3] = tint[0] * hem; rcol[v * 3 + 1] = tint[1] * hem; rcol[v * 3 + 2] = tint[2] * hem; } }
  rgeo.attributes.position.needsUpdate = true; rgeo.attributes.color.needsUpdate = true; rgeo.computeVertexNormals();
  let n = 0; const L = (a, b) => { rLinePos.set(a, n * 6); rLinePos.set(b, n * 6 + 3); n++; };
  const bag = RS.bag(deploy);
  rBag.visible = !!bag;
  if (bag) { const c = PS.frame([bag[0], bag[1], bag[2]], pitch, bank); rBag.position.set(c[0], c[1], c[2]); rBag.scale.setScalar(bag[3]);
    for (const sx of risers) for (const r of sx) L(r, [c[0], c[1] - bag[3] / 2, c[2]]); }
  if (show) for (let g = 0; g < RG; g++) { const p = RS.place(g, 0, 1, false, deploy, time, pitch, bank, collapse, dr, ground); if (p[1] < ground) p[1] = ground;
    const q = RS.riserOf(g); L(risers[q[0] > 0 ? 1 : 0][q[1] > 0 ? 1 : 0], p); }
  rLineGeo.setDrawRange(0, n * 2); rLineGeo.attributes.position.needsUpdate = true;
}

// the cluster over a heavy load: canopies, each one's lines to its link, the riser extensions, the slings to the load's corners
function buildCluster(deploy, time, collapse, pitch, bank, ground, dr, corners) {
  let n = 0; const L = (a, b) => { kLinePos.set(a, n * 6); kLinePos.set(b, n * 6 + 3); n++; };
  const c = collapse * collapse * (3 - 2 * collapse);
  const conf = PS.frame([0, ground > -9 ? RS.CONFLUENCE + (ground - RS.CONFLUENCE) * c : RS.CONFLUENCE, 0], pitch, bank);
  for (const k of corners) L(k, conf);
  for (let k = 0; k < RS.CLUSTER; k++) {
    const bag = RS.clusterBag(k, deploy, time, pitch, bank);
    kBags[k].visible = !!bag;
    if (bag) { kBags[k].position.set(bag[0], bag[1], bag[2]); kBags[k].scale.setScalar(bag[3]); L(conf, [bag[0], bag[1] - bag[3] / 2, bag[2]]); }
    const show = RS.clusterDeploy(k, deploy) >= RS.INFLATE_FROM;
    const link = RS.clusterLink(k, time, pitch, bank, collapse, ground > -9 ? ground : -1e10);
    if (show) L(conf, link);
    for (let g = 0; g < RG; g++) for (let side = 0; side < 2; side++) {
      const outer = side === 0, base = ((k * RG + g) * 2 + side) * RPER, tint = rgb(dye, (g % 2 === 0 ? 1 : 0.88) * (outer ? 1 : 0.72));
      for (let a = 0; a <= RU; a++) for (let j = 0; j <= RSN; j++) {
        const v = base + a * (RSN + 1) + j;
        const p = show ? RS.clusterPlace(k, g, a / RU, j / RSN, outer, deploy, time, pitch, bank, collapse, dr, ground) : [0, -50, 0];
        if (show && p[1] < ground) p[1] = ground;
        kpos[v * 3] = p[0]; kpos[v * 3 + 1] = p[1]; kpos[v * 3 + 2] = p[2];
        const hem = j === 0 || j === RSN ? 0.85 : 1; kcol[v * 3] = tint[0] * hem; kcol[v * 3 + 1] = tint[1] * hem; kcol[v * 3 + 2] = tint[2] * hem; } }
    if (show) for (let g = 0; g < RG; g += 2) { const p = RS.clusterPlace(k, g, 0, 1, false, deploy, time, pitch, bank, collapse, dr, ground); if (p[1] < ground) p[1] = ground; L(link, p); }
  }
  kgeo.attributes.position.needsUpdate = true; kgeo.attributes.color.needsUpdate = true; kgeo.computeVertexNormals();
  kLineGeo.setDrawRange(0, n * 2); kLineGeo.attributes.position.needsUpdate = true;
}

// ---- the jump (20 ticks a second, as the game) ----
const els = id => document.getElementById(id);
const MODES = {
  round: { dye: 0, freeFall: 20, lede: '圆形伞兵伞：从直升机跳出，空中右键伞包开伞。伞包拉出，伞衣先拉成一长条，顶部先鼓起成蘑菇形，再整个撑圆。下降约 5 格/秒，只能拉背带慢慢转向、前后微调，人在伞下轻轻摆动；着地后伞衣倒向前方，平铺在地上。',
    keys: [['右键伞包', '在空中开伞'], ['W / S', '拉前背带往前滑 / 拉后背带停住'], ['A / D', '拉左 / 右背带，慢慢转向'], ['按住潜行 1 秒', '割伞（伞衣飞走，人自由落体）']] },
  cargo: { dye: 6, freeFall: 0, lede: '物资空投：用物资空投伞把装好东西的箱子或木桶打包成空投物资箱，从舱门扔出去。掉下 10 格拉绳拉直、开伞（不会缠到直升机），垂直落下（约 6 格/秒），落地变回箱子，东西都在，伞衣塌在一旁。',
    keys: [['潜行右键箱子', '用物资空投伞打包：箱子连同里面的东西变成空投物资箱'], ['对空中右键', '从舱门扔出，掉下 10 格拉绳自动开伞'], ['对方块右键', '原地放回，不扔'], ['落地', '变回箱子；落在船甲板上或岩浆里则变成掉落的空投箱，不会烧毁也不会消失']] },
  heavy: { dye: 6, freeFall: 0, lede: '重型空投：三顶伞集束，吊一个大箱子（两半一起打包，落地原样放回）。三顶伞挨得很近、互相挤着（挤到的一面压平，照实拍照片），一顶比一顶晚一点打开，各自起伏；掉下 18 格才拉绳开伞，约 5.4 格/秒落下；落地后三顶伞各自倒向外侧，铺在大箱子周围。',
    keys: [['潜行右键大箱子', '用重型空投伞打包：大箱子两半连同东西一起变成空投物资箱'], ['对空中右键', '从舱门扔出，掉下 18 格拉绳，三顶伞先后打开'], ['对方块右键', '原地放回（两半都有地方才行）'], ['落地', '大箱子原样放回；放不下、落在船甲板上或岩浆里则变成掉落的空投箱，不会烧毁也不会消失']] },
  tank: { dye: 0, freeFall: 0, lede: '坦克伞降（火箭反推）：火箭反推伞包放在 VS 坦克的后甲板上。直升机吊着坦克，脱钩后坦克自由落体；下落超过 12 m/s、离地 20 m 以上时自动开伞，三顶大伞（比重型空投大一号）拉出，同时把歪着的车身慢慢扶正；约 8 m/s 稳定下降，车底垂下两根测高探头。反推火箭包挂在伞绳汇合点，离坦克顶部约 10 m，四根长吊索从那里拉到车体四角，火焰喷不到车上。伞包按自己的下降速度算出该提前几秒点火：至少离地 80 m 就开始反推减速（8 m/s 时提前 10 秒），越重下降越快、提前越多；伞绳上的反推火箭从此一路匀减速推到地面，越接近地面伞拉得越少、火箭推得越多，尾焰越来越大，最后约 0.5 m/s 轻轻落地；停稳后伞绳脱开，三顶伞倒在坦克周围。尾焰和烟用的是模组面包军火库现成的火箭粒子。',
    keys: [['放在坦克甲板上', '火箭反推伞包放在 VS 坦克（任何 VS 船）上'], ['自动开伞', '下落超过 12 m/s 持续 5 tick，且离地 20 m 以上'], ['红石脉冲', '立即开伞'], ['右键伞包', '显示状态'], ['重型空投伞右键', '用过的伞包重新装伞（伞衣颜色跟着染色）']] },
  glider: { dye: 0, freeFall: 20, lede: '滑翔伞：方形翼伞，空中右键开伞。伞衣从中间往两边鼓起，然后滑翔、俯冲、刹车、转弯侧倾，落地前拉平；着地后伞衣向前倾倒，平铺在地上。',
    keys: [['右键伞包', '在空中开伞'], ['W / S', '俯冲加速 / 刹车减速'], ['A / D', '左转 / 右转，伞衣跟着侧倾'], ['空格', '落地前拉平，约一秒几乎不降，按太久会失速'], ['按住潜行 1 秒', '割伞（伞衣飞走，人自由落体）']] },
};
const NAMES = { ride: '直升机上', fall: '自由落体', thrown: '扔出舱门', open: '开伞中', glide: '滑翔', descent: '下降', left: '左转', right: '右转', dive: '俯冲', brake: '刹车',
  slip: '前滑', hold: '后拉停住', flare: '拉平', landed: '着陆', down: '落地', firing: '反推点火', braked: '反推熄火' };
const KEYN = { '': '—', w: 'W', s: 'S', a: 'A', d: 'D', jump: '空格', use: '右键伞包', drop: '右键扔出' };
let mode = 'round', speed = 1, playing = true, manual = false, S;
const keys = {};
let HELI_Y = 80;                                                          // the tank is carried higher (setMode): it brakes from 80 m up
const EXIT_T = 40, STATIC_DROP = 10, CLUSTER_DROP = 18, STATIC_MAX = 40, DOOR = [0.5, 0, 1.6];
// PC-4: the tank (RetroCanopyEntity / RetroCanopyRenderer): 60 t, the pack's top, the slings' ends (the hull's corner
// blocks), its box; hung SLING under the helicopter until let go
const TANK = { mass: 60000, attach: [-2.5, 3.0, 0], corners: [[-3.9, 2, -2.4], [-3.9, 2, 2.4], [3.9, 2, -2.4], [3.9, 2, 2.4]], box: [8, 3, 5],
  iReal: 60000 * (64 + 9) / 12, SLING: 10, SCALE: 1.6, LIFT: 10.0 };
TANK.RAISE = TANK.LIFT - RS.CONFLUENCE * TANK.SCALE;                     // RetroCanopyEntity.LIFT / RAISE: the rocket pack 10 m over the pack
const isCargo = () => mode === 'cargo' || mode === 'heavy';
function say(t) { if (S.silent) return; const e = els('toast'); e.textContent = t; e.hidden = false; S.toastT = 60; }
function reset() {
  S = { t: 0, phase: 'ride', heliX: -70, man: new THREE.Vector3(-70, HELI_Y, 1.6), v: [0.45, 0, 0], yaw: -90, flight: null, deployT: -1, landedT: -1,
    bank: 0, prevBank: 0, pitch: 0, prevPitch: 0, key: '', toastT: 0, sink: 0, glide: 0, prev: null, silent: false, flaring: false, age: 0,
    tk: { v: [9, 0, 0], th: 0, prevTh: 0, w: 0, fast: 0, age: -1, st: 'fall', burn: 0, touch: 0, stT: 0, fireT: -1 } };
  fxClear();
  els('toast').hidden = true;
}
function input() {
  const t = S.deployT, round = mode === 'round';
  if (manual && t >= PM.DEPLOY_TICKS) {
    const f = (keys.KeyW ? 1 : 0) - (keys.KeyS ? 1 : 0), st = (keys.KeyA ? 1 : 0) - (keys.KeyD ? 1 : 0), j = !round && !!keys.Space;
    S.key = j ? 'jump' : st > 0 ? 'a' : st < 0 ? 'd' : f > 0 ? 'w' : f < 0 ? 's' : '';
    return [f, st, j];
  }
  let f = 0, st = 0, j = false;
  if (round) {
    // autopilot: drift, pull the left riser, slip forward, the right riser, hold over the drop zone
    if (t > 40 && t < 80) st = 1; else if (t > 100 && t < 130) f = 1; else if (t > 150 && t < 190) st = -1; else if (t > 215) f = -1;
  } else {
    // autopilot: straight, a left turn, a dive, a right turn back, brakes, a flare about twelve ticks over the ground
    const alt = S.man.y, sinkNow = S.flight ? -S.flight[PM.VY] : 0;
    if ((S.flaring || alt < 12 * sinkNow) && alt > 0.05 && t > PM.DEPLOY_TICKS) { j = true; S.flaring = true; }
    else if (t > 50 && t < 73) st = 1; else if (t > 100 && t < 125) f = 1; else if (t > 150 && t < 173) st = -1; else if (t > 215) f = -1;
  }
  S.key = t < PM.DEPLOY_TICKS ? 'use' : j ? 'jump' : st > 0 ? 'a' : st < 0 ? 'd' : f > 0 ? 'w' : f < 0 ? 's' : '';
  return [f, st, j];
}
function tick() {
  S.t++;
  fxTick();
  S.prevBank = S.bank; S.prevPitch = S.pitch; S.prev = S.man.clone();
  // the helicopter crosses at 9 blocks a second
  S.heliX += 0.45;
  const M = MODES[mode];
  if (S.phase === 'ride' && mode === 'tank') {
    S.man.set(S.heliX - 0.5, HELI_Y - 1 - TANK.SLING - 3, 0.5);
    if (S.t === EXIT_T) { S.phase = 'fall'; S.tk.w = -0.22; say('脱钩：坦克自由落体，车头往下栽'); }
  } else if (mode === 'tank' && S.phase !== 'landed' && S.phase !== 'ride') {
    tankTick();
  } else if (S.phase === 'ride') {
    S.man.set(S.heliX + DOOR[0], HELI_Y, DOOR[2]);
    if (S.t === EXIT_T) {
      if (isCargo()) { S.phase = 'thrown'; S.yaw = 0; S.flight = PM.start(0, 0.05, 0.45, 0); S.age = 0; S.openedAt = -1; S.throwY = S.man.y; S.key = 'drop'; say('对空中右键：空投物资箱扔出舱门'); }
      else { S.phase = 'fall'; S.v = [0.45, 0.1, 0.12]; say('跳出舱门'); }
    }
  } else if (S.phase === 'fall') {
    S.v[1] = (S.v[1] - 0.08) * 0.98; S.v[0] *= 0.98; S.v[2] *= 0.98;
    S.man.x += S.v[0]; S.man.y += S.v[1]; S.man.z += S.v[2];
    S.key = '';
    if (S.t === EXIT_T + M.freeFall) { S.phase = 'open'; S.deployT = 0; S.flight = PM.start(S.v[0], S.v[1], S.v[2], S.yaw); S.key = 'use'; say('空中右键伞包：开伞'); }
  } else if (S.phase !== 'landed' && isCargo()) {
    // the server's crate: free fall, the static line, then the cargo canopy straight down
    S.age++;
    if (S.openedAt < 0 && (S.man.y <= S.throwY - (mode === 'heavy' ? CLUSTER_DROP : STATIC_DROP) || S.age >= STATIC_MAX)) S.openedAt = S.age;
    S.deployT = S.openedAt < 0 ? -1 : S.age - S.openedAt;
    if (mode === 'heavy') PM.stepCluster(S.flight, S.deployT); else PM.stepCargo(S.flight, S.deployT);
    S.man.x += S.flight[PM.VX]; S.man.y += S.flight[PM.VY]; S.man.z += S.flight[PM.VZ];
    if (S.deployT === 0) say(mode === 'heavy' ? '拉绳拉直：三顶伞先后打开' : '拉绳拉直：开伞');
    S.key = S.deployT < 0 ? 'drop' : '';
    S.phase = S.deployT < 0 ? 'thrown' : S.deployT < PM.DEPLOY_TICKS ? 'open' : 'descent';
    S.sink = -S.flight[PM.VY] * 20; S.glide = Math.hypot(S.flight[PM.VX], S.flight[PM.VZ]) * 20;
    if (S.man.y <= 0) { S.man.y = 0; S.phase = 'landed'; S.landedT = 0; S.sink = S.glide = 0; say('落地：变回箱子，东西都在，伞衣塌在一旁'); }
  } else if (S.phase !== 'landed') {
    S.deployT++;
    const [f, st, j] = input();
    if (mode === 'round') PM.stepRound(S.flight, f, st, S.deployT); else PM.step(S.flight, f, st, j, S.deployT);
    S.man.x += S.flight[PM.VX]; S.man.y += S.flight[PM.VY]; S.man.z += S.flight[PM.VZ];
    S.yaw = S.flight[PM.YAW];
    S.bank += (PM.bank(S.flight[PM.YAW_RATE]) - S.bank) * 0.25;
    const pitchGoal = mode === 'round' ? 4 * f : (f > 0 ? 6 * f : 9 * f) - (j ? 12 : 0); S.pitch += (pitchGoal - S.pitch) * 0.15;
    S.sink = -S.flight[PM.VY] * 20; S.glide = Math.hypot(S.flight[PM.VX], S.flight[PM.VZ]) * 20;
    S.phase = S.deployT < PM.DEPLOY_TICKS ? 'open' : j ? 'flare' : st > 0 ? 'left' : st < 0 ? 'right'
      : f > 0 ? (mode === 'round' ? 'slip' : 'dive') : f < 0 ? (mode === 'round' ? 'hold' : 'brake') : mode === 'round' ? 'descent' : 'glide';
    if (S.man.y <= 0) { const hard = PM.landingDamage(-S.flight[PM.VY]); S.man.y = 0; S.phase = 'landed'; S.landedT = 0; S.sink = S.glide = 0;
      say(hard > 0 ? '着陆太猛：受伤 ' + hard.toFixed(1) : mode === 'round' ? '着陆：伞衣倒向前方平铺在地上，不掉血' : '着陆：伞衣塌下，人站稳，不掉血'); }
  } else {
    S.landedT++; S.bank *= 0.9; S.key = '';
    if (S.landedT > 110) reset();
  }
  if (S.toastT > 0 && --S.toastT === 0) els('toast').hidden = true;
}

// PC-4: one tick of the tank, as RetroCanopyEntity flies its ship (one force a tick, the physics in six substeps)
function tankTick() {
  const T = S.tk, m = TANK.mass, h = S.man.y;
  T.prevTh = T.th; T.stT++;
  if (T.age < 0) { T.fast = T.v[1] < RM.FALL_TRIGGER ? T.fast + 1 : 0;
    if (RM.shouldDeploy(T.fast, h)) { T.age = 0; T.st = 'open'; say('下落超过 12 m/s、离地 20 m 以上：伞包自动开伞'); } }
  else T.age++;
  S.deployT = T.age;
  let F = [0, -m * RM.G, 0], tau = 0;
  if (T.age >= 0) {
    const o = RM.open(T.age), d = RM.drag(T.v, m, o);
    // the rockets (RetroMath.rocket): lit when the time left to the ground at its own sink comes down to the lead
    const thrust = T.st !== 'braked' && T.age > RM.BAG_TICKS ? RM.rocket(m, T.v[1], h, d[1]) : 0;
    if (thrust > 0) {
      if (T.st !== 'firing') { T.st = 'firing'; T.flash = true; if (T.fireT < 0) { T.fireT = S.t;
        say('下降 ' + (-T.v[1]).toFixed(1) + ' m/s，按这个速度还剩 ' + (h / -T.v[1]).toFixed(1) + ' 秒着地：离地 ' + h.toFixed(1) + ' m 反推点火'); } }
      if (++T.burn > RM.BURN_TICKS) { T.st = 'braked'; T.stT = 0; }
    } else if (T.st === 'firing') { T.st = T.burn > 0 && T.v[1] >= -RM.STOP_SPEED ? 'braked' : 'open'; T.stT = 0; }
    T.throttle = thrust / (m * RM.G);
    if (T.st === 'firing') tankExhaust(T, h);
    F = [d[0], d[1] + thrust - m * RM.G, d[2]];
    tau = RM.upright([-Math.sin(T.th), Math.cos(T.th), 0], [0, 0, T.w], RM.inertia(m, TANK.box[0], TANK.box[1], TANK.box[2]))[2] * o;
    T.touch = RM.touched(h, T.v[1]) ? T.touch + 1 : 0;
    if (T.touch >= RM.TOUCH_TICKS && T.age > RM.DEPLOY_TICKS || T.st === 'braked' && T.stT > 40 && h < 2) {
      S.phase = 'landed'; S.landedT = 0; S.sink = S.glide = 0; say('停稳：伞绳脱开，三顶伞倒在坦克周围'); return; }
  }
  for (let s = 0; s < 6; s++) {
    const dt = 0.05 / 6;
    if (S.man.y > 0) { for (let i = 0; i < 3; i++) T.v[i] += F[i] / m * dt; S.man.x += T.v[0] * dt; S.man.y += T.v[1] * dt; S.man.z += T.v[2] * dt;
      T.w += tau / TANK.iReal * dt; T.th += T.w * dt; }
    if (S.man.y <= 0) { if (T.v[1] < -0.01) { T.touchV = -T.v[1]; say('着地 ' + T.touchV.toFixed(1) + ' m/s'); } S.man.y = 0; T.v = [0, 0, 0]; T.w = 0; T.th *= 0.8; }
  }
  S.phase = T.age < 0 ? 'fall' : T.st === 'firing' ? 'firing' : T.st === 'braked' ? 'braked' : T.age < RM.DEPLOY_TICKS ? 'open' : 'descent';
  S.sink = -T.v[1]; S.glide = Math.hypot(T.v[0], T.v[2]); S.bank = T.th * 180 / Math.PI; S.prevBank = T.prevTh * 180 / Math.PI;
}
// RetroExhaust, one tick (PC-4 r5): a cone of flame down each canted jet (more and faster the harder it pushes), smoke out
// of the flame tips (nozzle pairs taking turns), and once the jets reach the ground, dust blown out along it a lobe a nozzle
const RX = { CANT: 0.5, flameSpeed: t => 0.6 + 0.6 * Math.min(1, Math.max(0, t)), reach: t => 6 + 12 * Math.min(1, Math.max(0, t)),
  smoke: t => Math.min(1, Math.max(0.15, 0.1 + 1.2 * t)),
  extraSmoke: t => 2 + Math.round(2 * Math.min(1, Math.max(0, t))),   // r6 (user 11-14 "这个灰色的烟太少了"): as RetroExhaust.extraSmoke
  flames: t => 1 + Math.round(2 * Math.min(1, Math.max(0, t))) };
function tankExhaust(T, h) {
  const at = tankAt(TANK.attach, T.th, S.man), cx = at[0], cy = at[1] + TANK.LIFT - 1.0, cz = at[2];
  const out = Math.sin(RX.CANT) / Math.SQRT2, down = Math.cos(RX.CANT), thr = T.throttle, speed = RX.flameSpeed(thr), R = Math.random;
  if (T.flash) { T.flash = false;                                         // ignition: a burst, a ring of smoke pushed out all round
    for (let k = 0; k < 14; k++) { const a = R() * Math.PI * 2, s = 1.4 + R() * 0.4; fxSpawn('flame', cx, cy, cz, Math.cos(a) * 0.6 * s, -0.7 * s, Math.sin(a) * 0.6 * s); }
    for (let k = 0; k < 16; k++) { const a = k * Math.PI / 8 + R() * 0.5, s = 0.8 + R() * 0.4; fxSpawn('smoke', cx + Math.cos(a) * 0.5, cy - 0.6, cz + Math.sin(a) * 0.5, Math.cos(a) * s, -0.3 * s, Math.sin(a) * s); } }
  const smoke = RX.smoke(thr);
  for (let n = 0; n < 4; n++) { const sx = n % 2 === 0 ? -1 : 1, sz = n < 2 ? -1 : 1, dx = sx * out, dy = -down, dz = sz * out, nx = cx + sx * 0.2, nz = cz + sz * 0.2;
    for (let k = RX.flames(thr); k > 0; k--) { const s = speed * (0.9 + R() * 0.2), j = 0.06;
      fxSpawn('flame', nx + (R() - 0.5) * 0.1, cy, nz + (R() - 0.5) * 0.1, (dx + (R() - 0.5) * j) * s, (dy + (R() - 0.5) * j) * s, (dz + (R() - 0.5) * j) * s); }
    if (R() < smoke) { const s = 0.9 + 0.7 * speed, tip = 0.6 + 1.6 * speed + R() * s;
      fxSpawn('smoke', nx + dx * tip, cy + dy * tip, nz + dz * tip, (dx + (R() - 0.5) * 0.35) * s, dy * s, (dz + (R() - 0.5) * 0.35) * s); }
    for (let k = RX.extraSmoke(thr); k > 0; k--) { const s = (0.9 + 0.7 * speed) * (0.85 + 0.3 * R()), tip = 0.6 + 1.6 * speed + R() * s, w = 0.35 + 0.2 * R();
      fxSpawn('smoke', nx + dx * tip, cy + dy * tip, nz + dz * tip, (dx + (R() - 0.5) * w) * s, dy * s, (dz + (R() - 0.5) * w) * s); } }
  const drop = cy - 0, reach = RX.reach(thr);
  if (drop > 0 && drop < reach) { const near = 1 - drop / reach;
    for (let n = 0; n < 4; n++) { if (R() > 0.35 + 0.65 * near) continue;
      const sx = n % 2 === 0 ? -1 : 1, sz = n < 2 ? -1 : 1, lobe = Math.atan2(sz, sx) + (R() - 0.5) * 0.7, hit = drop * Math.tan(RX.CANT) + 0.6 + R() * 1.2, s = 0.3 + 0.55 * near;
      fxSpawn('dust', cx + Math.cos(lobe) * hit, 0.3, cz + Math.sin(lobe) * hit, Math.cos(lobe) * s, 0.03 + R() * 0.04, Math.sin(lobe) * s); } }
}
// a tank-local point, turned by its pitch th (about z) and put at p
const tankAt = (q, th, p) => [p.x + q[0] * Math.cos(th) - q[1] * Math.sin(th), p.y + q[0] * Math.sin(th) + q[1] * Math.cos(th), p.z + q[2]];

// ---- drawing ----
function draw(pt) {
  const hx = S.heliX - 0.45 * (1 - pt);
  heli.position.set(hx, HELI_Y, 0); heli.rotation.y = 0;
  rotor.rotation.y += reduce ? 0.02 : 0.55;
  const p = S.prev ? S.prev.clone().lerp(S.man, pt) : S.man.clone();
  const cargo = isCargo(), heavy = mode === 'heavy', round = mode === 'round', tk = mode === 'tank';
  const landed = S.phase === 'landed', collapse = landed ? Math.min(1, (S.landedT + pt) / 32) : 0;
  const deploy = S.deployT + (landed ? 0 : pt), time = S.t + pt;
  // the jumper: in the door (airdrop), falling, or hanging under the canopy
  if (cargo) { man.position.set(hx + DOOR[0], HELI_Y, DOOR[2] - 0.6); man.rotation.set(0, 0, 0); }
  else { man.position.copy(p); man.rotation.y = -S.yaw * Math.PI / 180; }
  const under = !cargo && S.deployT >= 0 && !landed, open = Math.min(1, Math.max(0, (S.deployT + pt) / 10));
  const freeFall = !cargo && S.phase === 'fall';
  const lean = PM.bank(S.flight ? S.flight[PM.YAW_RATE] : 0) / 32;
  armL.rotation.x = under ? (round ? -2.95 : -2.7) * open + Math.max(0, lean) * 0.55 : freeFall ? -2.2 : 0;
  armR.rotation.x = under ? (round ? -2.95 : -2.7) * open + Math.max(0, -lean) * 0.55 : freeFall ? -2.2 : 0;
  armL.rotation.z = under ? -(round ? 0.10 : 0.18) * open : freeFall ? -0.9 : 0; armR.rotation.z = under ? (round ? 0.10 : 0.18) * open : freeFall ? 0.9 : 0;
  legL.rotation.x = freeFall ? 0.5 : under ? (round ? 0.04 : -0.04) : 0; legR.rotation.x = freeFall ? 0.5 : under ? (round ? 0.04 : 0.1) : 0;
  man.rotation.x = freeFall ? 1.2 : 0;
  pack.visible = cargo || S.deployT < 0;
  man.visible = !tk;
  // the crate (the chest it carries stands there once landed)
  crate.visible = cargo && S.phase !== 'ride'; crate2.visible = heavy; rigging.visible = !landed;
  for (const pk of packs) pk.visible = S.deployT < 0;
  if (crate.visible) { crate.position.set(p.x, p.y, p.z); crate.rotation.y = 0; }
  // the canopies
  rig.visible = mode === 'glider' && S.deployT >= 0;
  rrig.visible = !rig.visible && S.deployT >= 0 && (round || cargo) && !heavy;
  krig.visible = (heavy || tk) && S.deployT >= 0; krig.scale.setScalar(tk ? TANK.SCALE : 1);
  drawTank(tk, p, pt, landed, collapse, deploy, time);
  const bank = S.prevBank + (S.bank - S.prevBank) * pt, pitch = S.prevPitch + (S.pitch - S.prevPitch) * pt;
  if (rig.visible) {
    rig.position.set(p.x, p.y + PS.SHOULDER, p.z); rig.rotation.y = -S.yaw * Math.PI / 180;
    buildCanopy(deploy, time, collapse, pitch, bank, landed ? -PS.SHOULDER + 0.03 : -99, landed ? PS.drape(collapse) : 0);
  }
  if (rrig.visible) {
    const swing = RS.swing(time, deploy), calm = (cargo ? 0.6 : 1) * (1 - collapse);
    const risers = [-1, 1].map(sx => [-1, 1].map(sz => cargo ? [0.45 * sx, 0, 0.45 * sz] : RS.riser(sx, sz)));
    const up = cargo ? 1.0 : PS.SHOULDER, ground = landed ? -up + 0.03 : -99;
    if (landed) for (const a of risers) for (const r of a) r[1] = r[1] + (ground - r[1]) * collapse;
    rrig.position.set(p.x, p.y + up, p.z); rrig.rotation.y = -S.yaw * Math.PI / 180;
    buildRound(deploy, time, collapse, cargo ? swing[0] * calm : pitch + swing[0] * calm, cargo ? swing[1] * calm : bank + swing[1] * calm,
      ground, landed ? RS.drape(collapse) : 0, risers);
  }
  if (krig.visible && heavy) {
    // over the middle of the double chest's top, unturned (it stands as it will be put down)
    const swing = RS.swing(time, deploy), calm = 0.36 * (1 - collapse), ground = landed ? -1 + 0.03 : -99;
    krig.position.set(p.x + 0.5, p.y + 1, p.z); krig.rotation.y = 0;
    const corners = [[-0.95, 0, -0.45], [-0.95, 0, 0.45], [0.95, 0, -0.45], [0.95, 0, 0.45]];
    buildCluster(deploy, time, collapse, swing[0] * calm, swing[1] * calm, ground, landed ? RS.drape(collapse) : 0, corners);
  }
  els('hud-phase').textContent = tk && S.phase === 'ride' ? '吊运中' : NAMES[landed && cargo ? 'down' : S.phase]; els('hud-key').textContent = KEYN[S.key] || '—'; els('hud-alt').textContent = Math.max(0, p.y).toFixed(0) + ' 格';
  els('s-alt').textContent = Math.max(0, p.y).toFixed(1); els('s-sink').textContent = S.phase === 'fall' && !tk ? (-S.v[1] * 20).toFixed(1) : S.sink.toFixed(1);
  els('s-glide').textContent = S.glide.toFixed(1); els('s-bank').textContent = S.bank.toFixed(0);
  sun.position.set(p.x - 30, p.y + 70, p.z + 25); sun.target.position.copy(p);
}

// PC-4: the tank, its pack, the cluster a size up on the slings to its corner blocks, the rocket pack, probes, the exhaust
function drawTank(tk, p, pt, landed, collapse, deploy, time) {
  tank.visible = tk; slings.visible = tk && S.phase === 'ride';
  fxDraw(pt);
  if (!tk) { rocket.visible = false; return; }
  const T = S.tk, th = T.prevTh + (T.th - T.prevTh) * pt;
  tank.position.copy(p); tank.rotation.set(0, 0, th);
  tankBundle.visible = S.deployT < 0;
  probes.forEach(g => g.visible = S.deployT >= 0 && !landed);
  probes.forEach(g => g.rotation.z = -th);                                // they hang straight down
  if (slings.visible) { let n = 0; for (const c of TANK.corners) { const w = tankAt(c, th, p);
    slingPos.set([S.heliX - 0.45 * (1 - pt) - 0.5 + c[0] * 0.3, HELI_Y - 1, 0.5 + c[2] * 0.3], n * 6); slingPos.set(w, n * 6 + 3); n++; }
    slingGeo.attributes.position.needsUpdate = true; }
  rocket.visible = S.deployT >= 0;
  if (S.deployT >= 0) {
    const k = TANK.SCALE, at = tankAt(TANK.attach, th, p), swing = RS.swing(time, deploy), calm = 0.3 * (1 - collapse);
    const R = TANK.RAISE, pitch = swing[0] * calm, bank = swing[1] * calm, ground = landed ? (0 - at[1] - R) / k + 0.03 : -99;
    krig.position.set(at[0], at[1] + R, at[2]); krig.rotation.y = 0;           // the cluster RAISE over the pack: long slings
    const corners = TANK.corners.map(c => { const w = tankAt(c, th, p); return [(w[0] - at[0]) / k, (w[1] - at[1] - R) / k, (w[2] - at[2]) / k]; });
    buildCluster(deploy, time, collapse, pitch, bank, ground, landed ? RS.drape(collapse) : 0, corners);
    const c = collapse * collapse * (3 - 2 * collapse);
    const conf = PS.frame([0, ground > -9 ? RS.CONFLUENCE + (ground - RS.CONFLUENCE) * c : RS.CONFLUENCE, 0], pitch, bank);
    rocket.position.set(at[0] + conf[0] * k, at[1] + R + conf[1] * k, at[2] + conf[2] * k);
  }
}

// ---- camera ----
let camMode = 'follow', snap = true;
const goal = new THREE.Vector3(), look = new THREE.Vector3();
function shot(pt) {
  const p = S.prev ? S.prev.clone().lerp(S.man, pt) : S.man; const yaw = -S.yaw * Math.PI / 180;
  const fwd = new THREE.Vector3(Math.sin(yaw), 0, Math.cos(yaw)), side = new THREE.Vector3(fwd.z, 0, -fwd.x);
  const big = mode !== 'glider', huge = mode === 'heavy', tk = mode === 'tank', early = S.phase === 'ride' || S.phase === 'fall' || (big && S.deployT < 22);
  if (tk && camMode !== 'free') {
    const k = Math.min(1, Math.max(0, S.deployT + pt) / 20);
    if (camMode === 'follow') { goal.copy(p).add(new THREE.Vector3(-30 - 8 * k, 4 + 8 * k, 34 + 20 * k)); look.copy(p).add(new THREE.Vector3(0, 3 + 14 * k, 0)); }
    else if (camMode === 'side') { goal.copy(p).add(new THREE.Vector3(4, 14, 66)); look.copy(p).add(new THREE.Vector3(0, 16, 0)); }
    else if (camMode === 'below') { goal.set(zone.position.x + 18, 1.7, zone.position.z + 24); look.copy(p).add(new THREE.Vector3(0, 10, 0)); }
    else { goal.copy(p).add(new THREE.Vector3(0.2, 3.6, 0.6)); look.copy(p).add(new THREE.Vector3(-1, 20, 1)); }
    return;
  }
  // the door and the opening from the side (the streamer and the helicopter both in view), then behind
  if (camMode === 'follow' && early) { const k = big ? Math.min(1, Math.max(0, S.deployT + pt) / 8) : 0;
    goal.copy(p).add(new THREE.Vector3(-7, -2 + 2 * k, 24 + 4 * k)); look.copy(p).add(new THREE.Vector3(0, 0.5 + 4 * k, 0)); }
  else if (camMode === 'follow' && huge) { goal.copy(p).add(new THREE.Vector3(-21, 4, 26)); look.copy(p).add(new THREE.Vector3(0.5, 7, 0)); }
  else if (camMode === 'follow') { goal.copy(p).addScaledVector(fwd, big ? -13 : -10).addScaledVector(side, big ? 7 : 6).add(new THREE.Vector3(0, big ? 5.5 : 4.5, 0));
    look.copy(p).add(new THREE.Vector3(0, big ? 4 : 3.2, 0)); }
  else if (camMode === 'side') { goal.copy(p).add(new THREE.Vector3(4, huge ? 5 : 3.5, huge ? 32 : big ? 27 : 22)); look.copy(p).add(new THREE.Vector3(0, huge ? 5 : big ? 3.8 : 3, 0)); }
  else if (camMode === 'below') { goal.set(zone.position.x + 12, 1.7, zone.position.z + 14); look.copy(p).add(new THREE.Vector3(0, 3, 0)); }
  else if (isCargo()) { goal.set(S.heliX + DOOR[0], HELI_Y + 1.6, DOOR[2] + 0.6); look.copy(p).add(new THREE.Vector3(0, 0.5, 0)); }
  else { goal.copy(p).add(new THREE.Vector3(0, 1.65, 0)).addScaledVector(fwd, 0.05); look.copy(p).add(new THREE.Vector3(0, big ? 7 : 5.5, 0)).addScaledVector(fwd, big ? 1.2 : 2.2); }
}
orbit.addEventListener('start', () => { if (camMode !== 'pov') { camMode = 'free'; setPressed('[data-view]', null); } });
function setPressed(sel, el) { document.querySelectorAll(sel).forEach(b => b.setAttribute('aria-pressed', b === el ? 'true' : 'false')); }
document.querySelectorAll('[data-view]').forEach(b => b.addEventListener('click', () => { camMode = b.dataset.view; setPressed('[data-view]', b); snap = true; }));
document.querySelectorAll('[data-speed]').forEach(b => b.addEventListener('click', () => { speed = +b.dataset.speed; setPressed('[data-speed]', b); }));
const playBtn = els('play');
playBtn.addEventListener('click', () => { playing = !playing; playBtn.textContent = playing ? '暂停' : '播放'; });
els('restart').addEventListener('click', () => { reset(); snap = true; playing = true; playBtn.textContent = '暂停'; });
els('manual').addEventListener('change', e => { manual = e.target.checked; if (manual) renderer.domElement.focus(); });
addEventListener('keydown', e => { if (!manual) return; if (['KeyW', 'KeyA', 'KeyS', 'KeyD', 'Space'].includes(e.code)) { keys[e.code] = true; e.preventDefault(); } });
addEventListener('keyup', e => { keys[e.code] = false; });
addEventListener('blur', () => { for (const k in keys) keys[k] = false; });
function size() { const w = view.clientWidth, h = view.clientHeight; renderer.setSize(w, h, false); renderer.domElement.style.width = w + 'px'; renderer.domElement.style.height = h + 'px'; cam.aspect = w / h; cam.updateProjectionMatrix(); }
size(); addEventListener('resize', size);
// a mode: its words, its keys, its colour; the drop zone where its scripted flight lands, no tree in it
const TREE_AT = trees.map(t => t.position.clone());
function setMode(m) {
  mode = m; HELI_Y = m === 'tank' ? 200 : 80; setPressed('[data-mode]', document.querySelector(`[data-mode="${m}"]`));
  const M = MODES[m]; els('lede').textContent = M.lede;
  const ul = els('keys'); ul.textContent = '';
  for (const [k, t] of M.keys) { const li = document.createElement('li'), kb = document.createElement('kbd'), sp = document.createElement('span'); kb.textContent = k; sp.textContent = t; li.append(kb, sp); ul.append(li); }
  const cg = m === 'cargo' || m === 'heavy' || m === 'tank', man = els('manual'); man.disabled = cg; if (cg) { man.checked = false; manual = false; }
  els('restart').textContent = cg ? '再投一次' : '再跳一次';
  packs = riggingFor(m === 'heavy');
  pickColor(M.dye);
  reset(); S.silent = true; while (S.phase !== 'landed' && S.t < 3000) tick();
  zone.position.set(S.man.x, 0.01, S.man.z);
  const clear = m === 'tank' ? 64 : 18;                                   // the tank's camera stands far back: keep its line clear
  trees.forEach((t, i) => { t.position.copy(TREE_AT[i]); const dx = t.position.x - zone.position.x, dz = t.position.z - zone.position.z, d = Math.hypot(dx, dz);
    if (d < clear - 4) t.position.set(zone.position.x + dx / (d || 1) * clear, 0, zone.position.z + dz / (d || 1) * clear); });
  reset(); for (let i = 0; i < 30; i++) tick(); snap = true;
}
document.querySelectorAll('[data-mode]').forEach(b => b.addEventListener('click', () => { setMode(b.dataset.mode); playing = true; playBtn.textContent = '暂停'; }));
setMode('round');
// for checking a moment: seek to tick n of a mode, paused
window.parachuteDemo = { phase: () => S.phase, seek(n, m) { if (m && m !== mode) setMode(m); reset(); S.silent = true; for (let i = 0; i < n; i++) tick(); S.silent = false; playing = false; playBtn.textContent = '播放'; acc = 0; snap = true; } };
let acc = 0, last = performance.now();
function frame(now) {
  const dt = Math.min(0.1, (now - last) / 1000); last = now;
  if (playing) { acc += dt * 20 * speed; while (acc >= 1) { acc -= 1; tick(); } }
  const pt = playing ? acc : 0;
  draw(pt);
  if (camMode !== 'free') { shot(pt); const k = snap ? 1 : 1 - Math.pow(0.004, dt); cam.position.lerp(goal, k); orbit.target.lerp(look, k); snap = false; }
  orbit.update(); renderer.render(scene, cam);
  requestAnimationFrame(frame);
}
requestAnimationFrame(frame);
})();
</script>'''


def bread_fx():
    """PC-4 r5: the bread arsenal's particle frames the retro exhaust uses, as data URIs - as particles/retro_*.json name
    them: rocketmissiletrail_3 1..8 (the flame), newsmoke_2 4..27 (smoke and dust)."""
    tex = RES / "textures/particle"
    uri = lambda n: "data:image/png;base64," + base64.b64encode((tex / f"{n}.png").read_bytes()).decode()
    return {"flame": [uri(f"rocketmissiletrail_3_{i}") for i in range(1, 9)], "smoke": [uri(f"newsmoke_2_{i}") for i in range(4, 28)]}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    ap.add_argument("--three", help="directory with three.min.js + OrbitControls.js: inline them and write a full document")
    a = ap.parse_args()
    fabric = "data:image/png;base64," + base64.b64encode((RES / "textures/entity/parachute_canopy.png").read_bytes()).decode()
    fabric_round = "data:image/png;base64," + base64.b64encode((RES / "textures/entity/round_canopy.png").read_bytes()).decode()
    lib = CDN
    if a.three:
        d = Path(a.three)
        lib = "<script>" + (d / "three.min.js").read_text(encoding="utf-8") + "</script>\n<script>" + \
              (d / "OrbitControls.js").read_text(encoding="utf-8") + "</script>"
    html = PAGE.replace("__LIB__", lib).replace("__SHAPE__", SHAPE_JS).replace("__FABRIC__", fabric).replace("__FABRIC_ROUND__", fabric_round)
    html = html.replace("__BREAD_FX__", json.dumps(bread_fx()))
    if a.three:
        html = ('<!doctype html><html lang="zh"><head><meta charset="utf-8"><meta name="viewport" '
                'content="width=device-width, initial-scale=1, viewport-fit=cover"><style>body{margin:0}</style></head><body>'
                + html + "</body></html>")
    Path(a.out).write_text(html, encoding="utf-8")
    print("written", a.out, len(html) // 1024, "KiB")


if __name__ == "__main__":
    main()
