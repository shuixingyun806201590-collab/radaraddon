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


def rd(n):
    return (C / n).read_text(encoding="utf-8")


check("if (in.isEmpty() || s.wave < CampaignSiege.WAVES || s.aceWave == s.wave) return;" in camp and "s.aceWave = s.wave;" in camp,
      "one ace per stronghold, at the final wave")
check("u.hp = CampaignKind.FIGHTER.hp * HP_MULT;" in camp and "HP_MULT = 2, REWARD_MULT = 3" in camp
      and "int bounty=u.ace?CampaignAce.REWARD_MULT:1;" in rd("CampaignRewards.java"), "twice the hit points, three times the bounty")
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
check("return !ace(other) && (two(other) || fox2Two(other) || bvrTwo(other));" in spar and '|| ace(raw);' in spar
      and "return named(raw) && !ace(raw) && !two(raw)" in spar, "noxes2 / noxes-FOX2-2 / noxes-FOX3-2 and the FV-80 are rivals; the other noxes leave it alone")
check("if (scan.brain || !scan.gear && !hunter) {" in ghost
      and "String blueprint = AiInfoName.of(ship);" in ghost and "AcePilot.BLUEPRINT_NAME.equals(blueprint)" in ghost
      and "AcePilot.note(sl, myId, blueprint);" in ghost and "AiContraptions.ensure(sl, myId, blueprint);" in ghost
      and "AcePilot.drop(sl, myId, ship, blueprint);" in ghost and "AiContraptions.strip(sl, myId, blueprint);" in ghost
      and "DsNoxesSpar.ace(com.yourname.radaraddon.deadlystrike.DsNoxesSpar.label(sl, myId))" not in ghost
      and ghost.index("AiContraptions.ensure(sl, myId") < ghost.index("boolean run = shouldRun(sl, pos, myId, gt);"),
      "the every-tick ai_air hook notes the FV-80 for figures and flaps by its live blueprint; gear-less hulls fly TAOV unless hunting the ace")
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
check("network.getAttachedData().get(TaovAISpawningUtils.AI_INFO)" in info
      and "CampaignBodies.member(sl, shipId) ? \"\"" in spar and "AiInfoName.of(VS2ReflectionHelper.getLoadedShipById(sl, shipId))" in spar
      and spar.index("AiInfoName.of(") < spar.index("String host = DsPolicyStore.hostName(shipId);")
      and "if (!rows(\"default-\" + name + \".nbt\").isEmpty()) return;" in contr and "e.discard();" in contr,
      "pooled hulls reuse ids: the ace and noxes labels come from TAOV's live AI_INFO name; flaps come off a hull no longer an FV-80")
check("if (com.yourname.radaraddon.arena.TaovAiBridge.pooled(shipId)) {" in rtb and "TaovAiBridge.pooled(myId)) return;" in pilot
      and "listAvailableAI.invoke(manager)" in bridge[bridge.index("public static boolean pooled"):],
      "hulls parked in TAOV's pool get no fighter AI and are never retired by RTB refresh")
nose = (ROOT / "src/main/java/com/yourname/radaraddon/ai/AiNoseGun.java").read_text(encoding="utf-8")
check("if (!VS2ReflectionHelper.isShipInDimension(ship, l)) continue;" in ace
      and ace.index("isShipInDimension(ship, l)) continue;") < ace.index("AceManeuver fig = tick(l, sid, ship, rival != null ? rival : nearestFoe(")
      and "DsTaovTuneApply.apply(l, sid, new com.yourname.radaraddon.deadlystrike.DsGraphProgram(nodes));" in ace
      and "TUNE_SPEED = 90" in ace and "if (vel.y < 0 && aglNow + vel.y * FLOOR_LOOK < FLOOR_AGL && now - FLOORED.getOrDefault(sid, -100L) >= FLOOR_EVERY) {" in ace,
      "ace flown once a tick in its own dimension, never against itself; TAOV speed / turn knobs raised; terrain floor between figures")
stock = (ROOT / "src/main/java/com/yourname/radaraddon/ai/AiGunStock.java").read_text(encoding="utf-8")
check("int rounds = AiGunStock.rounds(level, ship);" in nose and "ammoCached = rounds > 0 || stationless && legacyAmmo();" in nose and "if (blueprint.isEmpty() || DsMountedGuns.stock(level, ship, MIN) <= 0) return rounds;" in stock
      and "if (rounds != 0 || level == null) return rounds;" in stock,
      "TAOV AI fighters' empty nose-gun magazines are stocked (players' ships are not)")
check("stationless = com.yourname.radaraddon.deadlystrike.DsMountedGuns.guns(level, ship) == 0 && !AiInfoName.of(ship).isEmpty();" in nose
      and "if (stationless) {" in nose and "boolean ap = spawnAlong(sl, spawn, nose, myId, true);" in nose
      and "if (!everArmed) {\n            roundsLeft = BvrRadarGate.ROUNDS;\n            return;" in pilot
      and "if (far + close + agm + pgm + arm + torpedo + mine > 0) everArmed = true;" in pilot,
      "user 10-25: noxes (CBC cannon, racks the scan never sees loaded) fire the projectile nose gun and keep full rounds instead of RTB-deleted")
vaam = (ROOT / "src/main/java/com/yourname/radaraddon/ai/AiVirtualAam.java").read_text(encoding="utf-8")
check("virtualMag = AiVirtualAam.flies(sl, VS2ReflectionHelper.getShipManagingPos(sl, worldPosition));" in pilot
      and "if (virtualMag) return; // the AI's own magazine" in pilot and "spendRound(close);" in pilot
      and pilot.index("if (virtualMag) {\n            if (!AiVirtualAam.launch(") < pilot.index("if (!DsFireGate.tryAirRackExact(sl, worldPosition, targetShipId, close || fox2)) return false;")
      and 'name.toLowerCase(java.util.Locale.ROOT).contains("noxes")' in vaam and "CampaignBodies.member(sl" in vaam
      and '"\\u9501\\u5B9A\\u6A21\\u5F0D"' in vaam and "MissileGuidanceSystem.register(missile, targetShipId);" in vaam,
      "user 10-25 '虚空挂架': noxes fire from the AI's own magazine (pre-8eb16ce7 launch), decorative racks ignored; campaign keeps physical racks")
gunwhy = (ROOT / "src/main/java/com/yourname/radaraddon/ai/AiGunWhy.java").read_text(encoding="utf-8")
check('AiGunWhy.note(sl, myId, ship, blueprint, run ? "the fighter AI (ai_air hook)" : "TAOV or its own brain block");' in ghost and "int rounds = AiGunStock.rounds(level, ship);" in gunwhy
      and "if (onBoard != null && onBoard.contains(p.position())) continue;" in ace
      and "if (vel.length() < LAUNCH_BELOW && LAUNCHED.add(sid)) {" in ace and "VS2ShipOps.teleportKinematic(l, ship, pos, q, out);" in ace,
      "every TAOV AI aircraft's empty gun boxes are filled whoever flies it, with a gun line; the ace ignores riders, is launched level, and the floor sets the climb")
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

check("Object rival = rival(l, sid, ship, now);" in ace and "if (id <= 0 || id == sid || !DsNoxesSpar.rivals(l, sid, id)) continue;" in ace
      and "if (fig == null && rival != null) dogfight(l, sid, ship, rival);" in ace and "TaovAirFlightBridge.tickTakeover(l, ship, dir.x, dir.y, dir.z, speed);" in ace
      and "if (d < SEPARATION) aim = aim.add(0, 40, 0);" in ace and "boolean hunter = !scan.brain && !scan.gear && aceRival(sl, myId)" in ghost
      and "AcePilot.aceNear(sl," in ghost and 'String fl = AcePilot.foeLabel(l, foe);' in trace and "fl: o.fl ||" in viewer,
      "user 10-25: the FV-80 hunts the noxes '-2' side (we steer the pursuit, TAOV leaves one team alone) and they hunt it; the trace names the foe")
print(f"{'PASS' if FAIL == 0 else 'FAIL'} campaign_ace {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
