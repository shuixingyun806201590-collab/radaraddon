#!/usr/bin/env python3
"""Stronghold ace (user 10-25): spawn rule, hooks, figures. The figure check models CampaignAce.pose in Python with JOML's
quaternion conventions (rotationY world yaw; rotateX/rotateZ right-multiplied = local axes) and asserts each figure's shape."""
import math
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
C = ROOT / "src/main/java/com/yourname/radaraddon/campaign"
camp = (C / "CampaignAce.java").read_text(encoding="utf-8")
ace = (C / "AcePilot.java").read_text(encoding="utf-8")
man = (C / "AceManeuver.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(ok, msg):
    global PASS, FAIL
    if ok:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


check("AcmUnits.toTaovSpeed(applied.speed)" in ace and "measured.length()" in ace
      and "private static final Map<Long, AceFlightEnvelope> FLIGHT" in ace,
      "ace actuator uses per-hull state, measured native speed and one unit conversion")
check("if (fig == null && !flying(sid) && rival != null) dogfight" in ace
      and "flares(l, sid, pos, vel, nose);" in ace and "cooldown(sid, AceManeuver.ROLL, now);" in ace,
      "newly started figure is not overwritten; fast evasion retains flares and cooldown")
start_body = ace[ace.index("private static void start("):ace.index("/** One tick of a figure")]
check(start_body.index("figureAllowed") < start_body.index("VsPhysics.setStatic(ship, true)")
      and "static final double EXIT_SPEED_MAX = 92;" in ace,
      "high-speed script admission precedes static handoff; low-speed exit stays independent of cruise")


def rd(n):
    return (C / n).read_text(encoding="utf-8")


check("if (in.isEmpty() || s.wave < CampaignSiege.WAVES || s.aceWave == s.wave) return;" in camp and "s.aceWave = s.wave;" in camp,
      "one ace per stronghold, at the final wave")
check("u.hp = CampaignKind.FIGHTER.hp * HP_MULT;" in camp and "HP_MULT = 2, REWARD_MULT = 3" in camp
      and "int bounty=u.ace?CampaignAce.REWARD_MULT:CampaignFront.nukeBomber(d,u)?NukeMission.KILL_MULT:1;" in rd("CampaignRewards.java"), "twice the hit points, three times the bounty")
check('if(ace)t.putBoolean("ace",true);' in rd("CampaignUnit.java") and 'u.ace=t.getBoolean("ace");' in rd("CampaignUnit.java")
      and 't.putInt("aceWave",aceWave);' in rd("CampaignSite.java") and 's.aceWave=t.getInt("aceWave");' in rd("CampaignSite.java"),
      "ace flag and ace wave saved (additive keys; old saves read false / 0)")
check("CampaignAce.site(l,d,s,in);" in rd("CampaignFront.java") and "if(u.ace)CampaignAce.tick(l,d,u,ship);" in rd("CampaignBodies.java")
      and "public static void onUnload(LevelEvent.Unload e) {" in ace and "else if(u.ace)VsPhysics.setStatic(ship,false);" in rd("CampaignWreck.java"),
      "hooked into the siege, the live-unit tick, level unload and the shot-down fall")
check("VsPhysics.setStatic(ship, true);" in ace and "if (ticked == null || now - ticked > STALE) {" in ace and "forget(sid);\n\t\t\tVsPhysics.setStatic(ship, false);" in ace
      and "end(l, sid, ship, m, false);" in ace,
      "figures hold the hull static and always give it back (also after a restart mid-figure)")
check("next.y < l.getHeight(Heightmap.Types.MOTION_BLOCKING, col.getX(), col.getZ()) + 12" in ace and "agl < MIN_AGL" in ace
      and "agl > splitDepth(vel.length()) + 40" in ace, "never flies a figure into the ground; split-S only with the loop depth to spare")
check("DecoyCloudIndex.spawn(l, at, v, com.yourname.radaraddon.guidance.aam.CountermeasureCloud.TYPE_FLARE, sid);" in ace
      and "dist / closing < MISSILE_TTI" in ace, "defensive roll with flares when a missile arrives within 2.5 s")
check("->" not in ace.replace("case AceManeuver.COBRA ->", "").replace("case AceManeuver.KULBIT ->", "").replace("case AceManeuver.ROLL ->", "")
      .replace("case AceManeuver.SPLIT_S ->", "").replace("default ->", "") and "::" not in ace, "no lambdas in the tick path")

root = ROOT / "src/main/resources/data/radaraddon"
check('BLUEPRINT = "default:" + AcePilot.BLUEPRINT_NAME;' in camp and 'BLUEPRINT_NAME = "FV-80";' in ace
      and (root / "ai_schematics/default-FV-80.nbt").exists() and "default-FV-80.nbt" in (root / "ai_schematics/index.txt").read_text(encoding="utf-8")
      and '"name":"FV-80"' in (root / "ai_vehicles/bundled.json").read_text(encoding="utf-8"), "the ace is the user's FV-80, bundled in the jar (/cai spawn default FV-80)")
check("com.yourname.radaraddon.campaign.AcePilot.note(lvl, id, name);" in (ROOT / "src/main/java/com/yourname/radaraddon/ai/AiFarKeep.java").read_text(encoding="utf-8")
      and "if (now - row.getValue() > 200 || CampaignBodies.member(l, sid)) {" in ace and "nearestFoe(l, VsPhysics.worldPos(ship), sid)" in ace and "ps == 0 || ps == self ? null" in ace
      and "Object foe = ship != null && VsPhysics.worldPos(ship) != null ? ship : p;" in ace and "if (foe instanceof Entity e)" in ace
      and "AcePilot.nearestFoe(l, u.pos, u.shipId)" in camp,
      "a /cai-spawned FV-80 flies the figures against the nearest player (their VS vehicle, else on foot); campaign aces are not flown twice")
spar = (ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/DsNoxesSpar.java").read_text(encoding="utf-8")
ghost = (ROOT / "src/main/java/com/yourname/radaraddon/ai/BvrAirGhost.java").read_text(encoding="utf-8")
check(not re.search(r"\bace\(", spar) and "AiInfoName" not in spar and "FV-80" not in spar,
      "user 10-25 layered upgrade: DsNoxesSpar back to 10-23 (no FV-80 rival branch, no live-label read); ace hostility comes from the feud layer")
check("String blueprint = AiInfoName.of(ship);" in ghost and "AcePilot.BLUEPRINT_NAME.equals(blueprint)" in ghost
      and "AcePilot.note(sl, myId, blueprint);" in ghost and "AiContraptions.ensure(sl, myId, blueprint);" in ghost
      and "hunter" not in ghost and "AiContraptions.strip" not in ghost and "AcePilot.drop" not in ghost and "AiGunWhy" not in ghost
      and ghost.index("AiContraptions.ensure(sl, myId") < ghost.index("if (!shouldRun(sl, pos, myId, gt)) return;"),
      "the every-tick ai_air hook notes the FV-80 by its live blueprint; every other hull runs exactly as on 10-23")
check("boost = d > BOOST_MIN && nose.dot(rel.scale(1 / d)) > BOOST_CONE;" in ace and "if (boost) VsPhysics.applyForce(" in ace
      and "GAP = 60, COOLDOWN = 220" in ace
      and "if (ahead < -.2 && dist < NATIVE_FOE_RANGE && (dist >= CHASE_RANGE || closing <= 0 && dist > REVERSE_MIN)) {" in ace,
      "afterburner only with the foe ahead and far; figures more often; reversal onto a foe left behind or after an overshoot")
trace = (ROOT / "src/main/java/com/yourname/radaraddon/campaign/AceTrace.java").read_text(encoding="utf-8")
check('AceTrace.fly(l, sid, "taov", -1, pos, vel, nose, local(ship, 1, 0, 0), aglNow, foe, fp, foeVel(foe, fp), boost);' in ace
      and 'AceTrace.event(l, sid, "start "' in ace and 'AceTrace.event(l, sid, "end "' in ace and "AceTrace.close();" in ace
      and '"ace_" + LocalDateTime.now().format(FILE_TS) + ".ndjson"' in trace and "->" not in trace and "::" not in trace
      and "(now - m.start) % AceTrace.FIGURE_SAMPLE == 0" in ace and r'append(",\"w\":")' in trace,
      "flight trace logs/radaraddon/ace_*.ndjson: position, velocity, nose, wing, foe (every 5 ticks, every 2 in a figure); figure start / end")
# the 3D viewer (tools/ai/ace_viewer.html) simulates the figures with a port of AcePilot.pose: its constants and formulas must stay in step
viewer = (ROOT / "tools/ai/ace_viewer.html").read_text(encoding="utf-8")
maneuver = (ROOT / "src/main/java/com/yourname/radaraddon/campaign/AceManeuver.java").read_text(encoding="utf-8")
lengths = re.search(r"LENGTH = \{([^}]*)\}", maneuver).group(1).replace(" ", "")
same = [
    "peak * (1 - smooth((t - .55) / .45))", "s * (.4 + .35 * smooth((t - .55) / .45))", "s * (1 - .65 * Math.sin(Math.PI * t))",
    "Math.PI * smooth(Math.min(1, t / .25))", "s * (1 + .2 * smooth(t))", "Math.PI * smooth(Math.min(1, t / .7))", "s * (1 - .2 * smooth(t))",
    "side.multiplyScalar(-r * w * Math.sin(phi))".replace("side.multiplyScalar", "side.scale"),
]
check("const LENGTH = [" + lengths.replace(",", ", ") + "];" in viewer
      and "COBRA_PITCH = " + re.search(r"COBRA_PITCH = (\d+)", ace).group(1) + "," in viewer
      and "FIGURE_SPEED_MAX = " + re.search(r"FIGURE_SPEED_MAX = (\d+)", ace).group(1) + ", GUN_FROM = " + re.search(r"GUN_FROM = ([.\d]+)", ace).group(1) + ", CHASE_RANGE = " + re.search(r"CHASE_RANGE = (\d+)", ace).group(1) + "," in viewer
      and "(m.type == AceManeuver.COBRA || m.type == AceManeuver.KULBIT) && t > GUN_FROM" in ace and "(type === 0 || type === 1) && t > GUN_FROM" in viewer
      and all(f in ace for f in same) and all(f.replace("side.scale", "side.multiplyScalar") in viewer for f in same)
      and 'o.k === "fly"' in viewer and 'o.k === "ev"' in viewer and "o.w" in viewer and "o.ft" in viewer,
      "3D viewer: figure model in step with AcePilot.pose / AceManeuver.LENGTH; reads the NDJSON trace")
check("else if (dist < cobraReach(closing, vel.length()) && ready(sid, AceManeuver.COBRA, now))" in ace
      and "return .75 * (closing + .4 * speed) * AceManeuver.LENGTH[AceManeuver.COBRA] / 20.0;" in ace
      and "else if (dist < KULBIT_RANGE && ready(sid, AceManeuver.KULBIT, now))" in ace
      and "const cobraReach = (closing, speed) => .75 * (closing + .4 * speed) * LENGTH[0] / 20;" in viewer
      and "KULBIT_RANGE = " + re.search(r"KULBIT_RANGE = (\d+)", ace).group(1) + ";" in viewer,
      "cobra only when the chaser is close enough to overshoot during it (else kulbit inside 450); viewer shows the same pick")
info = (ROOT / "src/main/java/com/yourname/radaraddon/ai/AiInfoName.java").read_text(encoding="utf-8")
bridge = (ROOT / "src/main/java/com/yourname/radaraddon/arena/TaovAiBridge.java").read_text(encoding="utf-8")
rtb = (ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/DsRtbRefresh.java").read_text(encoding="utf-8")
pilot = (ROOT / "src/main/java/com/yourname/radaraddon/ai/FighterAirPilot.java").read_text(encoding="utf-8")
contr = (ROOT / "src/main/java/com/yourname/radaraddon/ai/AiContraptions.java").read_text(encoding="utf-8")
check("network.getAttachedData().get(TaovAISpawningUtils.AI_INFO)" in info and "strip(" not in contr and "e.discard();" not in contr,
      "the FV-80 is recognised by TAOV's live AI_INFO name; no flap stripping on reused hulls (reverted 10-25)")
check("int left = onHull.getOrDefault(type, 0);" in contr and "if (spawned >= BUDGET_SETS * rows.size()) {" in contr
      and "if (spots.isEmpty() || copies.size() <= spots.size()) continue;" in contr and "has(present" not in contr
      and contr.index("dropSurplus(present, rows, o)") < contr.index("for (CompoundTag row : rows) {\n\t\t\tVec3 at"),
      "user 11-08 spark FbogwVWBFr (2442 flaps on one jh17, +36/min): a row counts as present by type count, surplus copies of "
      "a type the blueprint has rows of are discarded, and a hull gets at most BUDGET_SETS sets per session")
check("TaovAiBridge.pooled(myId)) return;" not in pilot and "everArmed" not in pilot and "virtualMag" not in pilot,
      "user 10-25: my pool / armed / magazine guards on the shared fighter AI are reverted (noxes fired before them)")
check("TaovAiBridge.pooled(shipId)" in rtb,
      "user 10-26 (SP-1 \"我也不删你的怪\"): RTB refresh never retires a hull parked in TAOV's pool (10-25 log: 313/314 deleted)")
nose = (ROOT / "src/main/java/com/yourname/radaraddon/ai/AiNoseGun.java").read_text(encoding="utf-8")
check("if (!VS2ReflectionHelper.isShipInDimension(ship, l)) continue;" in ace
      and ace.index("isShipInDimension(ship, l)) continue;") < ace.index("AceManeuver fig = tick(l, sid, ship, rival != null ? rival : nearestFoe(")
      and "DsTaovTuneApply.apply(l, sid, new com.yourname.radaraddon.deadlystrike.DsGraphProgram(nodes));" in ace
      and "TUNE_SPEED = (float) FighterCombatEnvelope.CRUISE" in ace and "if (vel.y < 0 && aglNow + vel.y * FLOOR_LOOK < FLOOR_AGL && now - FLOORED.getOrDefault(sid, -100L) >= FLOOR_EVERY) {" in ace,
      "ace flown once a tick in its own dimension, never against itself; TAOV speed / turn knobs raised; terrain floor between figures")
mode = (ROOT / "src/main/java/com/yourname/radaraddon/ai/AiWeaponMode.java").read_text(encoding="utf-8")
check("return level == null || shipId <= 0L || !CampaignBodies.member(level, shipId);" in mode
      and not (ROOT / "src/main/java/com/yourname/radaraddon/ai/AiGunStock.java").exists()
      and not (ROOT / "src/main/java/com/yourname/radaraddon/ai/AiVirtualAam.java").exists()
      and not (ROOT / "src/main/java/com/yourname/radaraddon/ai/AiGunWhy.java").exists(),
      "user 10-25 baseline 'before 10-18': every non-campaign AI fires virtual weapons; campaign units keep the real mounts")
check("if (virtual) {\n\t\t\tboolean ap = spawnAlong(sl, spawn, nose, myId, true);" in nose and "stationless" not in nose and "AiGunStock" not in nose
      and "boolean virtual = AiWeaponMode.legacyVirtual(sl, myId);" in pilot and "if (!legacyWeapons) refreshPhysicalStock(sl, myId);" in pilot
      and "weaponsVirtual(false); // joint tasks / V2 brains / ACM" in pilot,
      "virtual mode: unlimited spawned nose-gun rounds and the old graph magazine; joint / V2 / ACM layers keep the real mounts")
legacy_launch = pilot[pilot.index("private boolean launchLegacy("):pilot.index("private void spendRound(")]
check("if (legacyWeapons) return launchLegacy(sl, worldPosition, close, fox2, radarPos, targetPos, ship, nose);" in pilot
      and pilot.index("if (legacyWeapons) return launchLegacy(") < pilot.index("if (!DsFireGate.tryAirRackExact(sl, worldPosition, targetShipId, close || fox2)) return false;")
      and '"\\u9501\\u5B9A\\u6A21\\u5F0D"' in legacy_launch and "MissileGuidanceSystem.register(missile, targetShipId);" in legacy_launch
      and "spendRound(close);" in legacy_launch,
      "user 10-25 '虚空挂架': noxes fire from the AI's own magazine (pre-8eb16ce7 launch), decorative racks ignored; campaign keeps physical racks")
check("if (onBoard != null && onBoard.contains(p.position())) continue;" in ace
      and "if (vel.length() < LAUNCH_BELOW && LAUNCHED.add(sid)) {" in ace and "VS2ShipOps.teleportKinematic(l, ship, pos, q, out);" in ace,
      "the ace ignores riders, is launched level, and the floor sets the climb")
# moving parts: every contraption row sits on a compact_flap controller of the TAOV blueprint
sys.path.insert(0, str(ROOT / "tools/ai"))
import jar_ai_blueprint as jb  # noqa: E402
import rotate_ai_blueprint as rb  # noqa: E402
res = ROOT / "src/main/resources/data/radaraddon"
_, bp = jb.read_nbt((res / "ai_schematics/default-FV-80.nbt").read_bytes())
cc = bp["schematicsContent"][1]
flapsat = {rb.unpack(e[1]["pos"][1]) for e in cc["block_data"][1].values() if e[0] == 10
           and cc["offset_palette"][1][str(e[1]["paletteId"][1])][1]["Name"][1] == "vscontrolcraft:compact_flap"}
_, ct = jb.read_nbt((res / "ai_contraptions/default-FV-80.nbt").read_bytes())
rowsx = ct["entities"][1][1]
import struct as _st  # noqa: E402
ok = len(rowsx) == 4
for row in rowsx:
    xyz = [math.floor(_st.unpack(">d", row[k][1])[0]) for k in "xyz"]
    cr = row["entity"][1]["ControllerRelative"][1]
    ok = ok and (xyz[0] + cr["X"][1], xyz[1] + cr["Y"][1], xyz[2] + cr["Z"][1]) in flapsat and row["entity"][1]["id"][1] == "vscontrolcraft:flap_contraption"
check(ok, "the FV-80's four flap contraptions each sit on a compact_flap controller of its TAOV blueprint")
check("AiContraptions.ensure(lvl, id, name);" in (ROOT / "src/main/java/com/yourname/radaraddon/ai/AiFarKeep.java").read_text(encoding="utf-8"),
      "moving parts are put back on hulls of that blueprint (/cai spawn and campaign)")
# ---- figure geometry (model of CampaignAce.pose) ----
def qmul(a, b):
    ax, ay, az, aw = a; bx, by, bz, bw = b
    return (aw*bx+ax*bw+ay*bz-az*by, aw*by-ax*bz+ay*bw+az*bx, aw*bz+ax*by-ay*bx+az*bw, aw*bw-ax*bx-ay*by-az*bz)


def rot(axis, a):
    s, c = math.sin(a / 2), math.cos(a / 2)
    return {'x': (s, 0, 0, c), 'y': (0, s, 0, c), 'z': (0, 0, s, c)}[axis]


def tr(q, v):
    r = qmul(qmul(q, (v[0], v[1], v[2], 0)), (-q[0], -q[1], -q[2], q[3]))
    return r[:3]


def sm(x):
    x = max(0, min(1, x)); return x * x * (3 - 2 * x)


lengths = [int(x) for x in re.search(r"LENGTH = \{([^}]*)\}", man).group(1).split(",")]
COBRA = float(re.search(r"COBRA_PITCH = ([0-9.]+)", ace).group(1))
fwd = (0.6, 0, 0.8)
lvl = rot('y', math.atan2(fwd[0], fwd[2]))


def pose(kind, t, s=50):
    q = lvl
    if kind == 0:
        pk = math.radians(COBRA)
        th = pk * sm(t / .35) if t < .35 else (pk if t < .55 else pk * (1 - sm((t - .55) / .45)))
        q = qmul(q, rot('x', -th)); sp = s * (1 - .6 * sm(t / .55)) if t < .55 else s * (.4 + .35 * sm((t - .55) / .45))
        return q, (fwd[0] * sp, 2 if t < .55 else 0, fwd[2] * sp)
    if kind == 1:
        q = qmul(q, rot('x', -2 * math.pi * sm(t))); f = s * (1 - .65 * math.sin(math.pi * t))
        return q, (fwd[0] * f, 3 * math.sin(math.pi * t), fwd[2] * f)
    if kind == 3:
        phi = math.pi * sm(min(1, t / .25)); th = 0 if t < .25 else math.pi * sm((t - .25) / .75)
        q = qmul(qmul(q, rot('z', phi)), rot('x', -th)); sp = s * (1 + .2 * sm(t))
        return q, (fwd[0] * sp * math.cos(th), -sp * math.sin(th), fwd[2] * sp * math.cos(th))
    th = math.pi * sm(min(1, t / .7)); phi = 0 if t < .7 else math.pi * sm((t - .7) / .3)
    q = qmul(qmul(q, rot('x', -th)), rot('z', phi)); sp = s * (1 - .2 * sm(t))
    return q, (fwd[0] * sp * math.cos(th), sp * math.sin(th), fwd[2] * sp * math.cos(th))


def run(kind):
    pos = [0, 0, 0]; peak = 0
    for k in range(lengths[kind] + 1):
        q, v = pose(kind, k / lengths[kind])
        n = tr(q, (0, 0, 1)); peak = max(peak, math.degrees(math.asin(max(-1, min(1, n[1])))) if n[0] * fwd[0] + n[2] * fwd[2] >= 0 else 180 - math.degrees(math.asin(max(-1, min(1, n[1])))))
        pos = [pos[i] + v[i] / 20 for i in range(3)]
    q, v = pose(kind, 1)
    return pos, tr(q, (0, 0, 1)), tr(q, (0, 1, 0)), v, peak


def near(a, b, e=.02):
    return all(abs(x - y) < e for x, y in zip(a, b))


pos, nose, up, v, peak = run(0)
check(COBRA - 5 < peak < COBRA + 5 and COBRA >= 120 and near(nose, fwd) and near(up, (0, 1, 0)) and v[0] * fwd[0] + v[2] * fwd[2] > 0, "cobra: nose up past 120 deg, flight path kept, ends level on the same heading")
pos, nose, up, v, peak = run(1)
check(near(nose, fwd) and near(up, (0, 1, 0)) and peak > 170, "kulbit: a full back flip, ends level on the same heading")
pos, nose, up, v, _ = run(3)
check(near(nose, (-fwd[0], 0, -fwd[2])) and near(up, (0, 1, 0)) and pos[1] < -50, "split-S: rolls inverted, pulls down, ends upright on the reverse heading and lower")
pos, nose, up, v, _ = run(4)
check(near(nose, (-fwd[0], 0, -fwd[2])) and near(up, (0, 1, 0)) and pos[1] > 40, "immelmann: half loop up, rolls out upright on the reverse heading and higher")

check("Object rival = rival(l, sid, now);" in ace and "long peer = com.yourname.radaraddon.ai.AiFeud.peer(l, sid);" in ace
      and "DsNoxesSpar.rivals" not in ace and "aceNear" not in ace
      and "if (fig == null && !flying(sid) && rival != null) dogfight(l, sid, ship, rival);" in ace and "TaovAirFlightBridge.tickTakeover(l, ship, TaovPilotOwner.ACE, applied.dx, applied.dy, applied.dz," in ace
      and "double d = fp.distanceTo(pos), gap = d - bodyRadius(ship) - bodyRadius(foe);" in ace and "(gap - GUN_GAP) / 8" in ace and 'String fl = AcePilot.foeLabel(l, foe);' in trace and "fl: o.fl ||" in viewer
      and "String live = com.yourname.radaraddon.ai.AiInfoName.of(foe);" in ace,
      "user 10-25: the FV-80 hunts its /radar_ai feud enemy (we steer the pursuit, TAOV leaves one team alone); the trace names the foe by its live blueprint")
# 10-25 12:18 trace (user: "保持的距离太近"; "在机炮使用下80m左右最好"): gaps between hulls, no figures on a parked foe, no pooled hulls
check("GUN_GAP = 80, BREAK_GAP = 40, GUN_MIN_GAP = 25" in ace and "if (gap < BREAK_GAP && now >= BREAK.getOrDefault(sid, 0L)) {" in ace
      and "dist - bodyRadius(ship) - bodyRadius(foe) < GUN_MIN_GAP" in ace and "aim.add(0, 40, 0)" not in ace,
      "dogfight holds 80 m of air behind the rival, breaks away under 40 m, no guns under 25 m")
check("if (fv == null || fv.length() < FIG_FOE_MIN) return null;" in ace and "vel.length() < FIG_SPEED_MIN) return null;" in ace,
      "no figures against a parked / slow foe or below 45 m/s (12:18: kulbit at 25 m/s next to a parked noxes2)")
check(ace.index("TaovAiBridge.pooled(sid)") < ace.index("TacRoster.flies(sid)") < ace.index("AceManeuver fig = tick(l, sid, ship"),
      "hulls parked in TAOV's pool are not flown by the ace layer")
# 10-25 "给王牌发近距离空空导弹 并且在做响尾蛇机动时 可以把机头瞄准目标机炮射击目标" (= cobra; virtual rounds, 8)
weap = (ROOT / "src/main/java/com/yourname/radaraddon/ai/tac/TacWeapons.java").read_text(encoding="utf-8")
check("FOX2_ROUNDS = 8;" in ace and "FOX2_MIN = 85, FOX2_MAX = 800, FOX2_CONE = Math.cos(Math.toRadians(18)), FOX2_AIR_AGL = 20;" in ace
      and "FOX2_GAP = 80, FOX2_REFILL = 600;" in ace
      and "FOX2_ROUNDS = 8, FOX2_MIN = 85, FOX2_MAX = 800, FOX2_CONE_DEG = 18, FOX2_AIR_AGL = 20, FOX2_GAP = 80;" in viewer,
      "ace heat missiles: 8 rounds, 85-800 m, 18 deg of the nose, foe 20 m up, 4 s apart, refilled after 30 s without a foe (viewer same)")
check("TacWeapons.missile(l, ship, sid, fid, pos, nose, fp, true)" in ace and "public static boolean missile(" in weap
      and "RackVsLaunch" not in ace and "Rack" not in re.sub(r"//.*|/\*.*?\*/", "", ace, flags=re.S),
      "ace FOX2 is the virtual IR round (TacWeapons.missile close=true), never a rack")
check("missiles(l, sid, ship, pos, nose, foe, now);" in ace and "if (m.type == AceManeuver.COBRA) missiles(l, sid, ship, m.pos, new Vec3(n.x, n.y, n.z), foe, now);" in ace
      and all("FOX2_" + k + ".remove(sid);" in ace for k in ("LEFT", "LAST", "SEEN")),
      "FOX2 checked beside the chase guns and in the cobra; forgotten with the hull")
fly = ace[ace.index("private static boolean fly("):]
check(fly.index("pose(m, t);") < fly.index("if (m.type == AceManeuver.COBRA) aimCobra(m, t, foe);") < fly.index("VS2ShipOps.teleportKinematic")
      and "if (type === 0 && aim) aimCobra(m, t, fp && !missile ? fp : null, fv);" in viewer,
      "cobra nose aimed after the scripted pose and before the hull is placed (viewer same)")


def caw(t):
    if t < .15 or t >= 1: return 0
    if t < .35: return sm((t - .15) / .2)
    if t < .8: return 1
    return 1 - sm((t - .8) / .2)


check("if (t < .15 || t >= 1) return 0;" in ace and "if (t < .35) return smooth((t - .15) / .2);" in ace and "if (t < .8) return 1;" in ace
      and "return 1 - smooth((t - .8) / .2);" in ace
      and "t < .15 || t >= 1 ? 0 : t < .35 ? smooth((t - .15) / .2) : t < .8 ? 1 : 1 - smooth((t - .8) / .2)" in viewer
      and caw(.1) == 0 and caw(.35) == 1 and caw(.6) == 1 and caw(1) == 0 and 0 < caw(.9) < 1 and 0 < caw(.25) < 1,
      "cobra aim weight: in 0.15-0.35, held to 0.8, out by 1 (so the exit attitude is the script's)")
check("COBRA_AIM_RANGE = 600, COBRA_AIM_MAX = Math.toRadians(150);" in ace and "COBRA_AIM_RANGE = 600, COBRA_AIM_MAX = 150," in viewer
      and "rotationY(Math.atan2(dir.x, dir.z)).rotateX(-Math.asin(" in ace and "qa(AY, Math.atan2(dir.x, dir.z)).multiply(qa(AX, -Math.asin(" in viewer
      and "m.rot = new Quaterniond(m.rot).slerp(onTarget, w);" in ace and "m.rot = m.rot.clone().slerp(onTarget, w);" in viewer
      and "fp.add(fv.scale(fp.distanceTo(pos) / 300.0))" in ace and "fp.distanceTo(pos) / 300))" in viewer
      and "gunLead(pos, fp, foeVel(foe, fp)), GUN_CONE)" in ace,
      "cobra aim: 600 m, within 150 deg of the scripted nose, toward the same lead point the guns fire at (viewer same)")
# the aimed attitude points the nose at the lead point (yaw/pitch convention of pose / start)
d = (.3, .5, -.81); L = math.sqrt(sum(x * x for x in d)); d = tuple(x / L for x in d)
qa_ = qmul(rot('y', math.atan2(d[0], d[2])), rot('x', -math.asin(d[1])))
check(near(tr(qa_, (0, 0, 1)), d, 1e-9) and near(tr(qa_, (1, 0, 0))[1:2], (0,), 1e-9), "on-target attitude: nose on the point, wings level")
check("broadcastSystemMessage" not in ace and "LINES" not in ace and "radio(" not in ace,
      "FV-80 says nothing in chat (user 10-25 \"FV80 不要台词\"): no radio taunts; the campaign's own alert / shot-down notices stay in CampaignAce")
print(f"{'PASS' if FAIL == 0 else 'FAIL'} campaign_ace {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
