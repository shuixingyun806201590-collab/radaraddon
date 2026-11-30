#!/usr/bin/env python3
"""RLV-2 rack launch from the seat (task card docs/ai/tasks/2026-11-02-rack-launch-seat.md).

User 11-01: "the fog on the rack vanishes, then the weapon suddenly appears in front and below". Missile racks spawned
the round 2.6 blocks ahead and 1 below the rack block (RackVsLaunch.resolve(..., 2.6, -1.0, ...)); the rack models put
the body under the pylon, centred on the block. RLV-2 spawns at the seat (RackSeat) and hardens the own-ship guards so
a round born inside its own pylon cannot hit / burst on its own aircraft when the VS physics thread runs ahead.

Checks (real production classes where they are pure; MC/VS are not available offline):
  A seat: every missile rack call site's spawn point, from the real RackSeat constants, lies inside the missile body of
    the real rack block models (assets JSON). The old (2.6, -1.0) lies 2+ blocks outside -> fails on old code.
  B clearance: javac LaunchClearance + ShipRigidMotion + RackSeat and run tools/ai/rack_launch_seat/RlvSim.java (rigid
    voxel aircraft, physics lead 0-3 ticks, stale inertia, high-g pitch, afterburner; old vs new noclip-end rule).
  C wiring (source): resolveSeat at the 10 missile call sites only; noclip hold / 5 s own-blast / ground rack block
    are reached from the real entry points (wantsLaunchNoclip, isOwnShipBlast, shouldIgnoreImpact).
  D mutants of the production sources must be caught.
Usage: python tools/ai/test_rack_launch_seat.py [--root <checkout>]   (default: this checkout)
compile (gradle) / in-game: NOT_RUN.
"""
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
if "--root" in sys.argv:
    ROOT = Path(sys.argv[sys.argv.index("--root") + 1]).resolve()
JAVA = ROOT / "src/main/java/com/yourname/radaraddon"
MODELS = ROOT / "src/main/resources/assets/radaraddon/models"
SIM = HERE / "rack_launch_seat/RlvSim.java"
VISUAL = HERE / "rack_launch_seat/RlvVisualCheck.java"
fails = 0


def check(ok, what):
    global fails
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        fails += 1


def read(rel):
    p = JAVA / rel
    return p.read_text(encoding="utf-8") if p.exists() else ""


def javac():
    return shutil.which("javac") or "javac"


# ---------------------------------------------------------------- A: seat inside the model's missile body
SITES = {  # call site -> rack models it fires from
    "bread/procedures/CloseMissile1rackgoProcedure.java": ["close_missile_1rack", "close_missile_2rack"],
    "bread/procedures/Missile2rackgoProcedure.java": ["medium_missile_rack", "medium_ai_mmissile_2rack"],
    "bread/procedures/FarMissile1rackgoProcedure.java": ["far_missile_1rack", "far_missile_2rack"],
    "bread/procedures/AgmMissilerackgoProcedure.java": ["agm_missile_1rack", "agm_missile_2rack", "agm_missile_3rack",
                                                       "agm_missile_4rack"],
    "bread/procedures/ArmMissilerackgoProcedure.java": ["arm_missile_rack"],
    "bread/procedures/TvGuidedMissilerackgoProcedure.java": ["tv_guided_missile_rack"],
    "bread/procedures/MissilerackgoProcedure.java": ["laser_guided_missile_rack"],
    "bread/procedures/MixedracklasermissilefireProcedure.java": ["mixedracklasermissile_1", "mixedracklasermissile_4"],
    "bread/procedures/AgmmissilemixedrackgoProcedure.java": ["ag_mmissilemixed_rack"],
    "LaserPodRackFire.java": ["laser_guided_missile_rack", "mixedracklasermissile_2"],
}


def model_elements(name):
    def load(n):
        p = n.split(":")[-1]
        if not (p.startswith("block/") or p.startswith("custom/")):
            p = "block/" + p
        return json.loads((MODELS / (p + ".json")).read_text(encoding="utf-8"))
    j = load(name)
    while "elements" not in j and "parent" in j:
        j = load(j["parent"])
    return j.get("elements", [])


def body_box(name):
    """Missile body = elements below the pylon (the empty rack model 'rack' is the pylon at y 9..16 px)."""
    els = [e for e in model_elements(name) if e["to"][1] <= 9.5]
    mn = [min(e["from"][i] for e in els) for i in range(3)]
    mx = [max(e["to"][i] for e in els) for i in range(3)]
    return mn, mx, els


def spawn_args(src, seat):
    """(along, dropY) of the rack spawn call in a call site."""
    m = re.search(r"RackVsLaunch\.resolveSeat\(", src)
    if m:
        return seat
    m = re.search(r"RackVsLaunch\.resolve\([^,]+,[^,]+,[^,]+,[^,]+,\s*([-0-9.]+),\s*([-0-9.]+),", src)
    if m:
        return float(m.group(1)), float(m.group(2))
    return None


# ---------------------------------------------------------------- B: compile + run the stand-in simulation
def run_sim(java_root, label):
    work = Path(tempfile.mkdtemp(prefix="rlv2-"))
    try:
        srcs = [java_root / "LaunchClearance.java", java_root / "ShipRigidMotion.java", java_root / "ColdEject.java",
                java_root / "OwnShipGuard.java",  # TC-2: LaunchClearance delegates the blast window / separation rule
                java_root / "bread/procedures/RackSeat.java"]
        missing = [str(s.relative_to(java_root)) for s in srcs if not s.exists()]
        if missing:
            return None, f"{label}: production classes missing: {missing}"
        r = subprocess.run([javac(), "-encoding", "UTF-8", "-nowarn", "-d", str(work / "c")] + [str(s) for s in srcs]
                           + [str(SIM)], capture_output=True, text=True)
        if r.returncode != 0:
            return None, f"{label}: javac failed: " + r.stderr.strip().splitlines()[-1:][0] if r.stderr.strip() else "javac failed"
        r = subprocess.run(["java", "-cp", str(work / "c"), "RlvSim"], capture_output=True, text=True, timeout=600)
        return r, ""
    finally:
        shutil.rmtree(work, ignore_errors=True)


def run_visual(java_root):
    """RLV-5: javac the real RackReleaseVisual (+ ColdEject) with RlvVisualCheck and run it."""
    work = Path(tempfile.mkdtemp(prefix="rlv5-"))
    try:
        srcs = [java_root / "ColdEject.java", java_root / "RackReleaseVisual.java"]
        if not all(x.exists() for x in srcs):
            return None
        r = subprocess.run([javac(), "-encoding", "UTF-8", "-nowarn", "-d", str(work / "c")] + [str(x) for x in srcs]
                           + [str(VISUAL)], capture_output=True, text=True)
        if r.returncode != 0:
            return None
        return subprocess.run(["java", "-cp", str(work / "c"), "RlvVisualCheck"], capture_output=True, text=True, timeout=120)
    finally:
        shutil.rmtree(work, ignore_errors=True)


def seat_from_source(java_root):
    s = (java_root / "bread/procedures/RackSeat.java")
    if not s.exists():
        return None
    t = s.read_text(encoding="utf-8")
    a = re.search(r"double ALONG = ([-0-9.]+);", t)
    d = re.search(r"double DROP_Y = ([-0-9.]+);", t)
    return (float(a.group(1)), float(d.group(1))) if a and d else None


def seat_rows(java_root, seat):
    rows = []
    for rel, models in SITES.items():
        p = java_root / rel
        src = p.read_text(encoding="utf-8") if p.exists() else ""
        args = spawn_args(src, seat) if seat else spawn_args(src, (None, None))
        if args is None or args[0] is None:
            rows.append((False, f"seat {rel}: no rack spawn call found / no RackSeat"))
            continue
        along, drop = args
        # facing=north model (no rotation): facing step (0,0,-1) -> z = 0.5 - along; model px = block * 16
        sx, sy, sz = 0.5 * 16, drop * 16, (0.5 - along) * 16
        for mname in models:
            mn, mx, els = body_box(mname)
            tol = 1.0
            inside = all(mn[i] - tol <= v <= mx[i] + tol for i, v in enumerate((sx, sy, sz)))
            # and within half a block of some body element (side-by-side racks have a gap between the rounds)
            near = min(sum(max(0.0, e["from"][i] - v, v - e["to"][i]) ** 2 for i, v in enumerate((sx, sy, sz))) ** .5
                       for e in els)
            rows.append((inside and near <= 8.0,
                         f"seat {Path(rel).stem} -> {mname}: spawn px ({sx:.1f},{sy:.1f},{sz:.1f}) in body "
                         f"{[round(v, 1) for v in mn]}..{[round(v, 1) for v in mx]}, {near:.1f} px from a body element"))
    return rows


def wiring_rows(java_root):
    def rd(rel):
        p = java_root / rel
        return p.read_text(encoding="utf-8") if p.exists() else ""
    bmv = rd("BreadMissileVsSafety.java")
    rvl = rd("bread/procedures/RackVsLaunch.java")
    ads = rd("AamDropSafe.java")
    mgs = rd("MissileGuidanceSystem.java")

    def body(src, sig, end="\n\t}\n"):
        i = src.find(sig)
        return "" if i < 0 else src[i:src.find(end, i)]
    wants = body(bmv, "public static boolean wantsLaunchNoclip(Entity entity)")
    hold = body(bmv, "static boolean holdForHullClearance(Entity entity)")
    blast = body(bmv, "public static boolean isOwnShipBlast(Entity entity, Vec3 pos)")
    window = body(bmv, "static boolean ownShipBlastWindow(Entity entity, Vec3 pos, long launch)")
    ignore = body(bmv, "public static boolean shouldIgnoreImpact(Entity projectile, HitResult hit)")
    rack = body(bmv, "public static boolean hitsOwnRackBlock(Entity projectile, HitResult hit)")
    ctx = body(bmv, "public static void rememberLaunchContextAt(Entity entity, BlockPos rackOrMuzzle)")
    clear = body(bmv, "private static boolean hullClear(ServerLevel sl, Entity entity, long launch)")
    eject = body(bmv, "public static boolean applyColdEjectNow(Entity entity, @Nullable Vec3 axis, @Nullable Vec3 downWorld,")
    mark = body(ads, "private static void markFromRack(Entity missile, Level level, BlockPos rackPos, @Nullable Vec3 worldShootDir,", "\n    }\n")
    mark_pub = body(ads, "public static void markFromRack(Entity missile, Level level, BlockPos rackPos, @Nullable Vec3 worldShootDir)", "\n    }\n")
    mark_seat = body(ads, "public static void markFromRackSeat(", "\n    }\n")
    infree = body(ads, "public static boolean inFreefall(Entity e)", "\n    }\n")
    lit = body(ads, "public static boolean clientLit(Entity e)", "\n    }\n")
    cnoclip = body(bmv, "public static void tickClientNoclip(Level level)")
    chold = body(bmv, "static boolean clientHullHold(Entity entity)")
    nudge = body(bmv, "private static void nudgeOffLaunchHull(Entity entity)")
    blocked = body(rvl, "public static boolean ejectPathBlocked(", "\n    }\n")
    rend = rd("bread/client/renderer/AamMissileRender.java")
    ext = rd("network/ExtNetwork.java")
    pkt = rd("network/RackReleasePacket.java")
    rvc = rd("client/RackReleaseVisualClient.java")
    guard = rd("client/ClientDisconnectGuard.java")
    flush = body(ads, "public static void flushLaunchDirSync(Entity missile)", "\n    }\n")
    stamp = body(ads, "private static boolean stampReleaseVisual(", "\n    }\n")
    enc = re.findall(r"buf\.write(\w+)\(", pkt)
    dec = re.findall(r"buf\.read(\w+)\(", pkt)
    near_client = body(rd("vs2/ShipVoxelNear.java"), "public static boolean anyShipNearClient(")
    sam_mount = rd("bread/cannon/AntiairLauncherMountFire.java")
    contraption = rd("bread/cannon/RackMunitionLaunch.java")
    seat_procs = [rd("bread/procedures/" + p + ".java") for p in
                  ("CloseMissile1rackgoProcedure", "FarMissile1rackgoProcedure", "Missile2rackgoProcedure")]
    stab = body(ads, "private static void stabilizeFreefall(Entity missile)", "\n    }\n")
    sup = body(ads, "public static boolean tickSuppressFlight(Entity missile)", "\n    }\n")
    ign = body(ads, "private static void igniteColdEject(Entity missile)", "\n    }\n")
    others = {
        "bread/cannon/RocketpodOps.java": "2.6, -1.0",
        "bread/cannon/FarRocketOps.java": "ALONG, 0.5",
        "torpedo/TorpedoOps.java": "RackVsLaunch.resolve(",
        "bread/cannon/CountermeasureLauncherOps.java": "1.0, 0.5, 0.0",
        "bread/cannon/ContraptionRackAccess.java": "double along = bomb ? RackVsLaunch.BOMB_ALONG : 2.6;",
    }
    return [
        ("return resolve(world, x, y, z, RackSeat.ALONG, RackSeat.DROP_Y, pitchBias);" in rvl,
         "wiring: RackVsLaunch.resolveSeat = resolve(RackSeat.ALONG, RackSeat.DROP_Y), same aim/pitch"),
        (sum(1 for rel in SITES if "RackVsLaunch.resolveSeat(" in rd(rel)) == len(SITES),
         f"wiring: all {len(SITES)} missile rack call sites spawn at the seat"),
        (all(v in rd(k) for k, v in others.items()),
         "scope: rockets / far rockets / torpedoes / countermeasures / contraption racks keep their spawn"),
        ("if (holdForHullClearance(entity)) return true;" in wants
         and wants.find("EJECT_NOCLIP_TICKS") < wants.find("holdForHullClearance"),
         "2a: wantsLaunchNoclip -> hull clearance hold after the 8-tick window"),
        ("NBT_RACK_BLOCK" in hold and "launch == 0L" in hold and "LaunchClearance.holdNoclip(" in hold
         and "NBT_CLEAR_T" in hold, "2a: hold only for rack rounds with a launch ship; cached per game tick"),
        ("if (BombDropSafe.isDropTagged(entity)) return false;" in hold
         and hold.find("isDropTagged") < hold.find("LaunchClearance.holdNoclip("),
         "2a: dropped bombs never take the hold (NB-1 bombsight models the fixed 8-tick window; integrate a50503b1)"),
        ("ShipVoxelNear.motion(sl, launch)" in clear and "ShipVoxelNear.any(sl, launch, seg, LaunchClearance.RADIUS)" in clear,
         "2a: probe = this tick's hull pose + VS rigid motion (velocity, omega)"),
        ("return ownShipBlastWindow(entity, pos, launch);" in blast, "2b: isOwnShipBlast -> 5 s own-ship blast window"),
        ("LaunchClearance.ownBlastWindow(entity.tickCount)" in window and "NBT_CTX_LATE" in window
         and "launch == 0L" in window, "2b: only with a launch ship stamped at launch, not a late context (11-01)"),
        ("BreadMissileVsSafety.isOwnShipBlast(src, pos)" in mgs, "2b: ExplosionEvent.Start still routed through isOwnShipBlast"),
        # TC-2 (user 11-03, G1) replaced "inside the launch AABB+8" by: own target never fuzes + 2-block/60-tick backstop.
        ("BreadMissileVsSafety.fuzeTargetOk(missile, n.getLong(\"target_ship\"))" in mgs
         and "BreadMissileVsSafety.isOwnShipBlast(missile, pos) || !fuzeTargetsOk(missile)" in mgs
         and "boolean canDetonate = armed && !ownHull;" in mgs,
         "2b (TC-2): MGS proximity cannot fire on the launch ship / group, nor within 2 blocks of it in the first 60 ticks"),
        ("if (hitsOwnRackBlock(projectile, hit)) {" in ignore, "2c: shouldIgnoreImpact -> own rack block"),
        ("launchShipId(projectile) != 0L" in rack and "NBT_RACK_BLOCK" in rack, "2c: ground racks only (no launch ship)"),
        ("if (!entity.getPersistentData().contains(NBT_RACK_BLOCK)) {" in ctx, "2c: rack block stamped once at launch"),
        ('"radaraddon_rack_block"' in bmv and '"launch_ship"' in bmv, "NBT: new key only; old keys unchanged"),
        ("if (seatEject && (isAamMissile(missile) || missile.getPersistentData().getBoolean(NBT_COMBINED_RELEASE))) {" in mark
         and "BreadMissileVsSafety.applyColdEjectNow(missile, launchDir(missile), down, blocked)" in mark
         and "BreadMissileVsSafety.applyLaunchInertiaNow(missile);" in mark,
         "RLV-3/4: markFromRack cold-ejects only seat-spawned AAMs or tagged combined rounds; everything else keeps the rail inertia"),
        ("markFromRack(missile, level, rackPos, worldShootDir, false, false);" in mark_pub
         and "markFromRack(missile, level, rackPos, worldShootDir, true, false);" in mark_seat
         and "worldShootDir, true, true);" in ads and "markFromCombinedRail(arrow, level, pos, axis)" in contraption
         and all("AamDropSafe.markFromRackSeat(_entityToSpawn," in p for p in seat_procs)
         and "markFromRackSeat" not in sam_mount and "markFromRackSeat" not in contraption,
         "RLV-4: single and combined rail seats eject; SAM mounts and legacy contraption launch points keep their inertia (review #5)"),
        ("ColdEject.allowed(-down.y, pathBlocked)" in eject and "ColdEject.slideBpt(add.dot(ax))" in eject,
         "RLV-4/6: eject needs hull-down within 60 deg of world down and a free drop path (any speed; slow platforms slide)"),
        (all("AamDropSafe.motorBoost(" in rd("bread/procedures/" + p + ".java") for p in
             ("CloseMissile1trailProcedure", "FarMissile1trailProcedure", "Missile2trailProcedure"))
         and "ColdEject.motorStep(" in rd("AamDropSafe.java") and "return v.scale(f);" in rd("AamDropSafe.java"),
         "RLV-6: AAM motor boost ramps up and pushes along the rack axis for ejected rounds; rail rounds unchanged"),
        ("com.yourname.radaraddon.ColdEject.SLIDE_MAX_BPT" in blocked, "RLV-6: drop path also checked along the slow-platform slide"),
        ("segmentBlocked(level, own, " in blocked and "WorldShipRayClip.clipShip(level, own, from, to)" in rvl
         and "WorldShipRayClip.clip(level, from, to, own)" in rvl and "ColdEject.PATH_BLOCKS" in blocked,
         "RLV-4: drop path checked against own hull, world and other ships (deck rack, carrier deck)"),
        ("NBT_COLD_EJECT" in nudge, "RLV-4: no extra hull push for ejected rounds (review #8)"),
        ("clientHullHold(ent)" in cnoclip and "snapOldTransform(ent)" not in cnoclip and "anyShipNearClient(" in chold
         and "LaunchClearance.segments(" in near_client and "level.isLoaded(mp)" in near_client,
         "RLV-4: client holds noclip near any ship like the server, and no one-tick freeze at noclip end (review #1/#2)"),
        ("return !clientLit(e);" in infree and "e.isNoGravity()" in lit and "AamRackSettings.IGNITE_MAX" in lit
         and "client ? !clientLit(missile) : missile.tickCount <= ff" in sup,
         "RLV-4: client ignition follows the server's synced no-gravity flag, not a fixed 10 ticks (review #4)"),
        ("clientLitTick(entity)" in rend and "IGNITE_BLEND_TICKS" in rend and "sink(" in rend,
         "RLV-4: model eases from rack attitude to flight path at ignition, nose sinks slightly in freefall (review #3)"),
        (ext_protocol(ext) >= 10 and "RackReleasePacket::encode, RackReleasePacket::decode, RackReleasePacket::handle" in ext
         and "NetworkDirection.PLAY_TO_CLIENT" in ext[ext.find("RackReleasePacket::encode"):],
         "RLV-5/6: ext channel protocol 8 -> 10, RackReleasePacket registered last, server -> client"),
        ([e.replace("VarInt", "V").replace("Byte", "B") for e in enc]
         == [d.replace("VarInt", "V").replace("UnsignedByte", "B") for d in dec] and len(enc) == 10,
         "RLV-5/6: packet encode/decode field order matches (10 fields, slide last)"),
        ("ejected = stampReleaseVisual(missile, level, rackPos, cfg, combinedRail);" in mark and "pointToLocal(ship, missile.position(), false)" in stamp and "if (!ejected)" in mark
         and "if (id == 0L) return false;" in stamp and "RackSeat.DROP_Y" in stamp,
         "RLV-5: only ship-borne cold-ejected rounds are drawn glued; their server puff moves to the client"),
        ("sendReleaseVisual(missile);" in flush, "RLV-5: sent with the launch-dir sync after the round is tracked"),
        ("RackReleaseVisualClient.apply(poseStack, entity, partialTicks, yRot, xRot)" in rend
         and "shipyardPosToWorld(ship, gx0, gy0, gz0)" in rvc and "RackReleaseVisual.slide(t, s.slide())" in rvc
         and "RackReleaseVisual.realWeight(" in rvc and "catch (RuntimeException e)" in rvc
         and '"com.yourname.radaraddon.client.RackReleaseVisualClient", "clear"' in guard,
         "RLV-5: AAM renderer draws the round at the DRAWN pylon (VS render transform), hands over by ignition, cleared on logout"),
        ("applyLaunchInertiaWith(entity, nbt, shipVelMps, true);" in eject
         and "ColdEject.releaseVelocity(" in eject and "NBT_COLD_EJECT" in eject and "setPos(" not in eject,
         "RLV-3: slow / ground platforms keep the rail launch; ejected rounds get no 0.55-block jump"),
        ("ColdEject.freefallDragFix()" in stab and "NBT_COLD_EJECT" in stab,
         "RLV-3: freefall drag fix only for ejected rounds (rail rounds keep the forward nudge)"),
        ("igniteColdEject(missile);" in sup and "ColdEject.igniteVelocity(" in ign, "RLV-3: ignition turns the path toward the rack axis"),
        ('"radaraddon_cold_eject"' in bmv, "RLV-3: NBT radaraddon_cold_eject (new key)"),
    ]


def ext_protocol(source):
    declaration = re.search(r'PROTOCOL = "([0-9]+)"', source)
    return int(declaration.group(1)) if declaration else 0


def main():
    global fails
    seat = seat_from_source(JAVA)
    print(f"root={ROOT} seat={seat}")
    for ok, what in seat_rows(JAVA, seat):
        check(ok, what)
    r, err = run_sim(JAVA, "current")
    if r is None:
        check(False, "sim: " + err)
    else:
        out = r.stdout
        for line in out.splitlines():
            if line.startswith(("FAIL", "SWEEP", "FASTER", "PULL", "OLD_ONLY", "IGNITE_REL", "EJECT_SWEEP", "EJ_FAIL", "HOVER")):
                print("  " + line[:400])
        check(r.returncode == 0 and "SIM PASS" in out,
              f"sim: RlvSim {sum(1 for l in out.splitlines() if l.startswith('PASS'))} checks pass")
    rv = run_visual(JAVA)
    if rv is None:
        check(False, "visual: RackReleaseVisual missing or does not compile")
    else:
        for line in rv.stdout.splitlines():
            if line.startswith(("FAIL", "PASS lag", "PASS baseline")):
                print("  " + line[:200])
        check(rv.returncode == 0 and "VISUAL PASS" in rv.stdout,
              f"visual: RlvVisualCheck {sum(1 for l in rv.stdout.splitlines() if l.startswith('PASS'))} checks pass")
    for ok, what in wiring_rows(JAVA):
        check(ok, what)

    # ---- mutants (production sources copied to a temp tree, one change each) ----
    def mutant(name, rel, a, b, probe):
        tmp = Path(tempfile.mkdtemp(prefix="rlv2-mut-"))
        try:
            for f in ["LaunchClearance.java", "ShipRigidMotion.java", "ColdEject.java", "AamDropSafe.java", "OwnShipGuard.java",
                      "vs2/ShipVoxelNear.java", "bread/client/renderer/AamMissileRender.java",
                      "RackReleaseVisual.java", "network/ExtNetwork.java", "network/RackReleasePacket.java",
                      "bread/procedures/CloseMissile1trailProcedure.java", "bread/procedures/FarMissile1trailProcedure.java",
                      "bread/procedures/Missile2trailProcedure.java",
                      "client/RackReleaseVisualClient.java", "client/ClientDisconnectGuard.java",
                      "bread/cannon/AntiairLauncherMountFire.java", "bread/cannon/RackMunitionLaunch.java",
                      "BreadMissileVsSafety.java",
                      "MissileGuidanceSystem.java", "LaserPodRackFire.java"]:
                (tmp / f).parent.mkdir(parents=True, exist_ok=True)
                if (JAVA / f).exists():
                    shutil.copy(JAVA / f, tmp / f)
            for f in list(SITES) + ["bread/procedures/RackSeat.java", "bread/procedures/RackVsLaunch.java",
                                    "bread/cannon/RocketpodOps.java", "bread/cannon/FarRocketOps.java",
                                    "torpedo/TorpedoOps.java", "bread/cannon/CountermeasureLauncherOps.java",
                                    "bread/cannon/ContraptionRackAccess.java"]:
                (tmp / f).parent.mkdir(parents=True, exist_ok=True)
                if (JAVA / f).exists():
                    shutil.copy(JAVA / f, tmp / f)
            t = (tmp / rel).read_text(encoding="utf-8") if (tmp / rel).exists() else ""
            if a not in t:
                check(False, f"mutant {name}: anchor missing")
                return
            (tmp / rel).write_text(t.replace(a, b, 1), encoding="utf-8")
            check(probe(tmp), f"mutant caught: {name}")
        finally:
            shutil.rmtree(tmp, ignore_errors=True)

    def seat_bad(tmp):
        return not all(ok for ok, _ in seat_rows(tmp, seat_from_source(tmp)))

    def sim_bad(tmp):
        rr, e = run_sim(tmp, "mutant")
        return rr is None or rr.returncode != 0

    def wiring_bad(tmp):
        return not all(ok for ok, _ in wiring_rows(tmp))

    mutant("seat back at 2.6 ahead", "bread/procedures/RackSeat.java", "double ALONG = 0.0;", "double ALONG = 2.6;", seat_bad)
    mutant("seat back at 1 below", "bread/procedures/RackSeat.java", "double DROP_Y = 0.25;", "double DROP_Y = -1.0;", seat_bad)
    mutant("one call site left on the old point", "bread/procedures/CloseMissile1rackgoProcedure.java",
           "RackVsLaunch.resolveSeat(world, x, y, z,", "RackVsLaunch.resolve(world, x, y, z, 2.6, -1.0,", seat_bad)
    mutant("hold ignores clearance", "LaunchClearance.java", "return hasLaunchShip && tickCount < MAX_HOLD_TICKS && !clear;",
           "return false;", sim_bad)
    mutant("no physics lead", "LaunchClearance.java", "public static final int LEAD_TICKS = 4;",
           "public static final int LEAD_TICKS = 0;", sim_bad)
    mutant("radius 0", "LaunchClearance.java", "public static final double RADIUS = 2.0;",
           "public static final double RADIUS = 0.0;", sim_bad)
    mutant("rotation ignored", "ShipRigidMotion.java", "if (th < 1.0e-12) return new double[] { x, y, z };",
           "if (th == th) return new double[] { x, y, z };", sim_bad)
    mutant("hold not wired", "BreadMissileVsSafety.java", "if (holdForHullClearance(entity)) return true;", "", wiring_bad)
    mutant("blast window not wired", "BreadMissileVsSafety.java", "return ownShipBlastWindow(entity, pos, launch);",
           "return false;", wiring_bad)
    mutant("rack block not wired", "BreadMissileVsSafety.java", "if (hitsOwnRackBlock(projectile, hit)) {",
           "if (false) {", wiring_bad)
    mutant("rail launch kept for AAMs", "AamDropSafe.java",
           "BreadMissileVsSafety.applyColdEjectNow(missile, launchDir(missile), down, blocked)",
           "false", wiring_bad)
    mutant("SAM mount / contraption eject too", "AamDropSafe.java", "if (seatEject && (isAamMissile(missile) || missile.getPersistentData().getBoolean(NBT_COMBINED_RELEASE))) {",
           "if (isColdLaunchMissile(missile)) {", wiring_bad)
    mutant("eject ignores the drop path", "BreadMissileVsSafety.java", "ColdEject.allowed(-down.y, pathBlocked)",
           "ColdEject.allowed(-down.y, false)", wiring_bad)
    mutant("motor: no ramp", "ColdEject.java", "return Math.pow(base, BOOST_TICKS * k / sum);", "return base;", sim_bad)
    mutant("motor: along the velocity again", "ColdEject.java", "return new double[] { vx + ax / al * dv, vy + ay / al * dv, vz + az / al * dv };",
           "return new double[] { vx * f, vy * f, vz * f };", sim_bad)
    mutant("client freeze back", "BreadMissileVsSafety.java", "// No snapOldTransform here (RLV-4): on the client it froze the round for one tick (xo = x).",
           "snapOldTransform(ent);", wiring_bad)
    mutant("client noclip ends at 8 ticks again", "BreadMissileVsSafety.java", "boolean keep = wantsLaunchNoclip(ent) || clientHullHold(ent);",
           "boolean keep = wantsLaunchNoclip(ent);", wiring_bad)
    mutant("client ignition fixed at 10 ticks", "AamDropSafe.java", "if (e.level() != null && e.level().isClientSide()) return !clientLit(e);",
           "", wiring_bad)
    mutant("inverted aircraft ejects upward", "ColdEject.java", "&& downDotWorldDown >= MIN_DOWN_DOT", "", sim_bad)
    mutant("ignition turns halfway", "ColdEject.java", "IGNITE_ALIGN = 0.2;", "IGNITE_ALIGN = 0.5;", sim_bad)
    mutant("eject pushes along the rack", "ColdEject.java", "return new double[] { px + dx / l * EJECT_BPT, py + dy / l * EJECT_BPT, pz + dz / l * EJECT_BPT };",
           "return new double[] { px, py, pz + 2.32 };", sim_bad)
    def visual_bad(tmp):
        rr = run_visual(tmp)
        return rr is None or rr.returncode != 0

    mutant("visual: never glued", "RackReleaseVisual.java", "if (t <= start) return end <= 0.0 ? 1.0 : 0.0;",
           "if (t <= start) return 1.0;", visual_bad)
    mutant("visual: hand-over after ignition", "RackReleaseVisual.java", "if (t >= end) return 1.0;",
           "if (t >= end + BLEND_TICKS) return 1.0;", visual_bad)
    mutant("visual: renderer not hooked", "bread/client/renderer/AamMissileRender.java",
           "RackReleaseVisualClient.apply(poseStack, entity, partialTicks, yRot, xRot)", "null", wiring_bad)
    ext = "network/ExtNetwork.java"
    version = re.search(r'PROTOCOL = "\d+"', (JAVA / ext).read_text(encoding="utf-8")).group()
    mutant("visual: ext protocol not bumped", ext, version, 'PROTOCOL = "9"', wiring_bad)
    mutant("bombs take the hold", "BreadMissileVsSafety.java", "if (BombDropSafe.isDropTagged(entity)) return false;",
           "", wiring_bad)

    print(f"test_rack_launch_seat: {'PASS' if not fails else 'FAIL'} ({fails} failed); gradle compile / in-game NOT_RUN")
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
