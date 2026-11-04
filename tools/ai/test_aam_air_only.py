#!/usr/bin/env python3
"""AIR-GND-1: airborne radar air modes and air-launched AAMs only handle targets in the air (user 11-04
"控制区地面单位（PAC 发射车、豹式坦克）被机载雷达搜到、被空空导弹打掉"). Offline, no Minecraft.

  T  real AirTargetRule.java + real CampaignKind.java + real PlayerAirFeel.aircraft text (javac): ground PAC / tank /
     surface ship are not air, AI aircraft / helicopters are, boundary cases (low heli, ghost tracks, living).
  W  wiring: radar dwell filter, lock gate, tracking drop, ARM mark exemption, AAM register / join gate,
     IR scene filter (flares / sun untouched), MANPADS / wingman / EO pod untouched, FakeLevel guard, top-level.
  M  mutants (each must be caught).

Run: python tools/ai/test_aam_air_only.py            (must PASS)
     python tools/ai/test_aam_air_only.py --table    (print the scenario table)
     python tools/ai/test_aam_air_only.py --rev REV  (pre-AIR-GND-1 tree: must FAIL)
     python tools/ai/test_aam_air_only.py --mutants  (all mutants must be caught)
"""
import re
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = "src/main/java/com/yourname/radaraddon/"
FILES = {
    "rule": "radar/AirTargetRule.java",
    "check": "radar/AirTargetCheck.java",
    "kind": "campaign/CampaignKind.java",
    "feel": "campaign/PlayerAirFeel.java",
    "intel": "campaign/CampaignIntel.java",
    "ciws": "campaign/CampaignCiws.java",
    "ops": "radar/SensorScanOps.java",
    "abe": "block/entity/AirborneRadarBlockEntity.java",
    "mgs": "MissileGuidanceSystem.java",
    "scene": "guidance/ir/IrSceneScan.java",
    "rack": "guidance/ir/IrRackSeeker.java",
    "cue": "guidance/aam/IrLaunchCueService.java",
    "manpads": "bread/cannon/ManpadsLauncherOps.java",
    "wing": "wingman/WingmanSensorTick.java",
}

# (label, campaignKind or None, vsHull, taovType or None, bottom-minus-floor or None, want air)
SCEN = [
    ("战役虚拟 PAC-2 发射车", "PAC2", False, None, None, False),
    ("战役虚拟 PAC-3", "PAC3", False, None, None, False),
    ("战役虚拟 雷达", "RADAR", False, None, None, False),
    ("战役虚拟 道尔 TOR", "TOR", False, None, None, False),
    ("战役虚拟 猎豹 GEPARD", "GEPARD", False, None, None, False),
    ("战役虚拟 T-72", "T72", False, None, None, False),
    ("战役虚拟 火箭炮", "SMERCH", False, None, None, False),
    ("战役虚拟 近防炮", "CIWS", False, None, None, False),
    ("战役虚拟 舰艇", "SHIP", False, None, None, False),
    ("战役实体化 PAC（真船体，高处）", "PAC2", True, None, 12.0, False),
    ("战役虚拟 战斗机", "FIGHTER", False, None, None, True),
    ("战役虚拟 轰炸机", "BOMBER", False, None, None, True),
    ("战役虚拟 直升机", "HELI", False, None, None, True),
    ("战役实体化 直升机贴地 1 格", "HELI", True, "helicopter", 1.0, True),
    ("GV 地面坦克（非 TAOV，船底贴地）", None, True, None, 0.5, False),
    ("玩家坦克 停在 5 格高台边（离地 5）", None, True, None, 5.0, False),
    ("TAOV 坦克（类型 tank，在山包上 10 格）", None, True, "tank", 10.0, False),
    ("TAOV 船（类型 ship，海上）", None, True, "ship", -3.0, False),
    ("玩家水面船（船底在海面下）", None, True, None, -2.0, False),
    ("TAOV AI 战斗机", None, True, "aircraft", 80.0, True),
    ("TAOV AI 直升机低飞 2 格", None, True, "attack_helicopter", 2.0, True),
    ("玩家自建直升机 离地 4 格（边界）", None, True, None, 4.0, False),
    ("玩家自建直升机 离地正好 6 格（边界）", None, True, None, 6.0, False),
    ("玩家自建飞机 离地 7 格", None, True, None, 7.0, True),
    ("舰载机幽灵 / 僚机 / 诱饵（非船体）", None, False, None, None, True),
    ("未加载的船（读不到船体）", None, False, None, None, True),
]
# (label, onGround, inWater, fallFlying, bottom-minus-floor, want)
LIVING = [
    ("步行玩家", True, False, False, 0.0, False),
    ("游泳（瀑布/高处水柱 8 格）", False, True, False, 8.0, False),
    ("跳起 1 格", False, False, False, 1.0, False),
    ("鞘翅低空 3 格", False, False, True, 3.0, True),
    ("高空坠落 30 格", False, False, False, 30.0, True),
]
# (label, named airToAir, air AAM class, manpads, want air-only)
ROUNDS = [
    ("R-37M / AIM-54C / AIM-260A", True, False, False, True),
    ("Closemissile 近距格斗", False, True, False, True),
    ("Farmissile / Missile2", False, True, False, True),
    ("单兵发射的近距弹（manpads）", False, True, True, False),
    ("Antiairmissile / Portableantiair / 垂发 SAM", False, False, False, False),
]


def read(rev, rel):
    if rev is None:
        f = ROOT / J / rel
        return f.read_text(encoding="utf-8") if f.exists() else ""
    r = subprocess.run(["git", "show", f"{rev}:{J}{rel}"], cwd=ROOT, capture_output=True, text=True, encoding="utf-8")
    return r.stdout if r.returncode == 0 else ""


def method(src, sig):
    i = src.find(sig)
    if i < 0:
        return ""
    j = src.index("{", i)
    d = 0
    for k in range(j, len(src)):
        d += src[k] == "{"
        d -= src[k] == "}"
        if d == 0:
            return src[i:k + 1]
    return ""


def jb(v):
    return "null" if v is None else ("Boolean.TRUE" if v else "Boolean.FALSE")


def run_java(src):
    rule, kind = src["rule"], src["kind"]
    aircraft = method(src["feel"], "public static boolean aircraft(CampaignKind k)")
    if not rule or not kind or not aircraft:
        return None
    rule = re.sub(r"^package [^;]+;", "", rule, flags=re.M)
    kind = re.sub(r"^package [^;]+;", "", kind, flags=re.M)
    # isAircraftType from TaovAllyIff (real text)
    taov_src = (ROOT / J / "compat/taov/TaovAllyIff.java").read_text(encoding="utf-8")
    ac_type = method(taov_src, "public static boolean isAircraftType(String type)")
    rows = []
    for i, (_, ck, hull, tt, h, _) in enumerate(SCEN):
        camp = f"aircraft(CampaignKind.{ck})" if ck else "null"
        taov = f"isAircraftType(\"{tt}\")" if tt else "null"
        hh = "false" if h is None else f"AirTargetRule.clear({h}, 0.0)"
        rows.append(f'System.out.println("S{i} " + AirTargetRule.air({camp}, {str(hull).lower()}, {taov}, {hh}));')
    for i, (_, og, iw, ff, h, _) in enumerate(LIVING):
        rows.append(f'System.out.println("L{i} " + AirTargetRule.livingAir({str(og).lower()}, {str(iw).lower()}, '
                    f'{str(ff).lower()}, {h}, 0.0));')
    for i, (_, n, c, m, _) in enumerate(ROUNDS):
        rows.append(f'System.out.println("R{i} " + AirTargetRule.airOnlyRound({str(n).lower()}, {str(c).lower()}, '
                    f'{str(m).lower()}));')
    rows.append('System.out.println("C " + AirTargetRule.AIR_CLEARANCE);')
    harness = """public class H {
  %s
  %s
  public static void main(String[] a) {
    %s
  }
}
""" % (aircraft.replace("Boolean aircraft", "Boolean aircraft"),
       ac_type.replace("public static boolean isAircraftType(String type)", "static Boolean isAircraftType(String type)")
       if ac_type else "static Boolean isAircraftType(String t){return null;}",
       "\n    ".join(rows))
    harness = harness.replace("public static boolean aircraft(CampaignKind k)", "static Boolean aircraft(CampaignKind k)")
    with tempfile.TemporaryDirectory() as d:
        Path(d, "AirTargetRule.java").write_text(rule, encoding="utf-8")
        Path(d, "CampaignKind.java").write_text(kind, encoding="utf-8")
        Path(d, "H.java").write_text(harness, encoding="utf-8")
        c = subprocess.run(["javac", "-encoding", "UTF-8", "-d", d] + [str(Path(d, n)) for n in
                           ("AirTargetRule.java", "CampaignKind.java", "H.java")], capture_output=True, text=True)
        if c.returncode != 0:
            return {"__compile__": c.stderr[-900:]}
        r = subprocess.run(["java", "-cp", d, "H"], capture_output=True, text=True)
    out = {}
    for line in r.stdout.splitlines():
        p = line.split()
        if len(p) == 2:
            out[p[0]] = p[1]
    return out


def checks(src, table=False):
    res = []
    ok = lambda c, m: res.append((bool(c), m))
    data = run_java(src)
    if data is None:
        return [(False, "T AirTargetRule / CampaignKind / PlayerAirFeel.aircraft present")]
    if "__compile__" in data:
        return [(False, "T compile: " + data["__compile__"])]
    for i, (label, *_, want) in enumerate(SCEN):
        got = data.get(f"S{i}") == "true"
        if table:
            print(f"  {'空中' if got else '地面/水面':6} {label}")
        ok(got == want, f"T {label}: air={got} (want {want})")
    for i, (label, *_, want) in enumerate(LIVING):
        got = data.get(f"L{i}") == "true"
        ok(got == want, f"T 生物 {label}: air={got} (want {want})")
    for i, (label, *_, want) in enumerate(ROUNDS):
        got = data.get(f"R{i}") == "true"
        ok(got == want, f"T 弹 {label}: air-only={got} (want {want})")
    intel = src["intel"]
    ok(data.get("C") == "6.0" and re.search(r"AIR_CLEARANCE\s*=\s*6\b", intel), "T AIR_CLEARANCE = CampaignIntel.AIR_CLEARANCE = 6")
    ok("return bottom-floor>AIR_CLEARANCE;" in intel and "bottom - floor > AIR_CLEARANCE" in src["rule"],
       "T same strict '>' as CampaignIntel.airborne(bottom,floor)")

    # W wiring
    chk, ops, abe, mgs, scene = src["check"], src["ops"], src["abe"], src["mgs"], src["scene"]
    isair = method(chk, "public static boolean isAir(ServerLevel l, long id)")
    ok(re.search(r"isLiveMinecraftLevel\(l\)\)\s*return true;", isair), "W isAir: FakeLevel guard first, unknown = air")
    ok("CampaignRuntime.unit(l, id)" in isair and "PlayerAirFeel.aircraft(u.kind)" in isair, "W isAir: campaign kind rule")
    ok("TaovAllyIff.isAircraftType(type)" in isair and "CampaignCiws.airborne(l, id)" in isair, "W isAir: TAOV type, then hull height")
    ok("public static boolean airborne(ServerLevel l,long id)" in src["ciws"], "W CampaignCiws.airborne reused (public)")
    for bad in ("discard(", "setPos(", ".pin(", "class ") :
        n = chk.count(bad)
        ok(n == (1 if bad == "class " else 0), f"W AirTargetCheck: '{bad}' count {n}")
    ok(src["rule"].count("class ") == 1 and "import net.minecraft" not in src["rule"], "W AirTargetRule pure, top-level")
    dwell = method(ops, "public static RadarFrame[] fillAirborneDwell(AirborneRadarBlockEntity be, ServerLevel sl, ScanContext ctx,\n")
    i_obs, i_flt, i_merge = dwell.find("CampaignIntel.observe"), dwell.find("if (airOnly) raw = AirTargetCheck.airOnly(sl, raw);"), dwell.find("sensorField().merge(raw")
    ok(0 <= i_obs < i_flt < i_merge, "W radar dwell: campaign intel observes, then air filter, then display merge")
    ok("fillAirborneDwell(be, sl, ctx, false)" in method(ops, "public static RadarFrame fillAirborne("), "W wingman picture unchanged")
    ok("fillAirborneDwell(be, sl, ctx, true)" in ops, "W cockpit dwell is air-only")
    ok("SensorScanOps.fillAirborne(radar, sl, ctx)" in src["wing"], "W WingmanSensorTick still uses fillAirborne")
    gate = method(abe, "private void applyLock(long shipId, ServerLevel level, Player actor, boolean radarGate) {")
    g = gate.find("AirTargetCheck.isAir(level, shipId)")
    ok(re.search(r"if \(!radarSourceEmitters\.containsKey\(shipId\) && !com\.yourname\.radaraddon\.radar\.AirTargetCheck\.isAir\(level, shipId\)\)", gate)
       and 0 <= g < gate.find("lockedShipIds.add"), "W applyLock: air gate before the lock (ARM emitter exempt)")
    mrk = method(abe, "public void markRadarSource(ServerLevel level)")
    ok(0 <= mrk.find("bindRadarSourceEmitter(targetId, threatRadarPos);") < mrk.find("applyLock(targetId, level, null, true);")
       and "lockRange()" in mrk, "W ARM mark: emitter bound first, surface emitter locks directly, range-gated")
    ok("AirTargetCheck" not in method(abe, "public int lockEo(long shipId, ServerLevel level, ServerPlayer player)"), "W EO pod lock untouched")
    trk = method(abe, "private void updateTracking(ServerLevel level, BlockPos pos)")
    sblk = re.search(r"if \(!radarSourceEmitters\.containsKey\(shipId\)\s*&& !com\.yourname\.radaraddon\.radar\.AirTargetCheck\.isAir\(level, shipId\)\) \{(.*?)continue;", trk, re.S)
    ok(sblk and "removeLockInternal(shipId);" in sblk.group(1) and "it.remove();" in sblk.group(1),
       "W tracking drops landed / surface locks (ARM source kept)")
    ps = method(abe, "private void performScan(ServerLevel level, BlockPos pos)")
    ok("AirTargetCheck.isAir(level, id)) continue;" in ps, "W legacy (no-core) scan filtered")
    ok("AirTargetCheck.isAir(sl, id)) continue;" in method(abe, "private void refreshIffFriends("), "W IFF friend overlay air-only")
    ok("AirTargetCheck.isAir(cueLevel, shipId)) return;" in method(abe, "public void offerWsoCue(long shipId)"), "W WSO surface cue not an air cue")
    reg = method(mgs, "public static void register(Entity entity, long shipId)")
    i_g, i_ir, i_drop, i_trk = reg.find("AirTargetCheck.rejects(gateLevel, entity, shipId)"), reg.find("if (surfaceTarget) shipId = 0L;"), reg.find('dropSurfaceTarget(entity, shipId, "register")'), reg.find("TRACKED_MISSILES.add")
    ok(0 <= i_g < i_ir < i_drop < i_trk, "W register: gate before IR cue and before radar track")
    join = method(mgs, "public static void onEntityJoin(EntityJoinLevelEvent event)")
    ok('dropSurfaceTarget(entity, shipId, "join")' in join, "W join: AAM branch gated")
    drop = method(mgs, "private static void dropSurfaceTarget(")
    ok('remove("target_ship")' in drop and "discard" not in drop and "setPos" not in drop, "W drop only removes target keys")
    sc = method(scene, "public static List<IrHeatSource> scan(ServerLevel l,Vec3 pos,Vec3 axis,double halfDeg,IrSeekerSpec spec,long ownShip,UUID ownEntity,boolean airOnly)")
    ok("airOnly&&!com.yourname.radaraddon.radar.AirTargetCheck.isAir(l,ship.id())" in sc, "W IR: ships filtered")
    ok("airOnly&&!com.yourname.radaraddon.radar.AirTargetCheck.isAirLiving(l,e)" in sc, "W IR: living filtered")
    ok("airOnly&&!com.yourname.radaraddon.campaign.PlayerAirFeel.aircraft(u.kind)" in sc, "W IR: campaign units filtered")
    flare = sc[sc.find("// Flares"):sc.find("// Campaign virtual")]
    sun = sc[sc.find("// Sun in the field"):]
    ok(flare and "airOnly" not in flare and sun and "airOnly" not in sun, "W IR: flares and sun untouched")
    ok("AirTargetCheck.airOnly(missile)" in method(scene, "public static List<IrHeatSource> scan(ServerLevel l,Entity missile,"), "W IR in flight: per round")
    ok("scan(l,pos,axis,halfDeg,spec,ownShip,ownEntity,false)" in scene, "W IR old overload = not air-only")
    ok("IrSceneScan.scan(l,origin,axis,half,spec,ownShip,ownEntity,airOnly)" in src["rack"], "W rack seeker passes flag")
    ok("own, null, true);" in src["cue"], "W aircraft IR racks air-only")
    mp = src["manpads"]
    m = re.search(r"IrRackSeeker\.observe\(sl,(.*?)\);", mp, re.S)
    ok(m and m.group(1).rstrip().endswith("own, player.getUUID()"), "W MANPADS rack observe unchanged (not air-only)")
    return res


MUTANTS = [
    ("rule", "if (!vsHull) return true;", "if (!vsHull) return false;", "ghost / unloaded hull defaults to ground"),
    ("rule", "        if (campaignAircraft != null) return campaignAircraft;\n", "", "campaign kind ignored"),
    ("rule", "if (taovAircraft != null) return taovAircraft;", "", "TAOV type ignored"),
    ("rule", "bottom - floor > AIR_CLEARANCE", "bottom - floor >= AIR_CLEARANCE", "6-block boundary loosened"),
    ("rule", "if (onGround || inWater) return false;", "if (onGround) return false;", "swimming counts as air"),
    ("rule", "return airAamClass && !manpads;", "return airAamClass;", "MANPADS treated as AAM"),
    ("ops", "if (airOnly) raw = AirTargetCheck.airOnly(sl, raw);", "", "radar dwell not filtered"),
    ("ops", "fillAirborneDwell(be, sl, ctx, false)", "fillAirborneDwell(be, sl, ctx, true)", "wingman filtered"),
    ("abe", "        // AIR-GND-1: bind first, so the emitter is an ARM source (lock gate / tracking keep it).\n        bindRadarSourceEmitter(targetId, threatRadarPos);\n", "", "ARM emitter not bound before lock"),
    ("abe", "if (!radarSourceEmitters.containsKey(shipId) && !com.yourname.radaraddon.radar.AirTargetCheck.isAir(level, shipId)) {", "if (false) {", "lock gate off"),
    ("abe", "                // AIR-GND-1: the target landed / is a ground or surface unit (ARM emitter sources are kept).\n                removeLockInternal(shipId);\n                it.remove();\n", "", "landed lock kept"),
    ("mgs", 'dropSurfaceTarget(entity, shipId, "register");', "", "register gate removed"),
    ("mgs", "            if (surfaceTarget) shipId = 0L; // AIR-GND-1: no ground / surface cue; the seeker searches the air\n", "", "IR cue on ground"),
    ("scene", "if(airOnly&&!com.yourname.radaraddon.radar.AirTargetCheck.isAir(l,ship.id()))continue;", "", "IR ship filter removed"),
    ("scene", "double heat=IrSignature.flare(f.age);", "if(airOnly)continue;double heat=IrSignature.flare(f.age);", "flares filtered"),
    ("cue", "own, null, true);", "own, null, false);", "aircraft rack not air-only"),
    ("check", "isLiveMinecraftLevel(l)) return true;", "isLiveMinecraftLevel(l)) return false;", "FakeLevel = ground"),
]


def load(rev):
    return {k: read(rev, v) for k, v in FILES.items()}


def report(res):
    bad = [m for c, m in res if not c]
    for c, m in res:
        print(("ok   " if c else "FAIL ") + m)
    print(f"\n{len(res) - len(bad)}/{len(res)} passed")
    return not bad


def main():
    a = sys.argv[1:]
    if "--mutants" in a:
        base = load(None)
        caught = 0
        for key, old, new, label in MUTANTS:
            src = dict(base)
            if base[key].count(old) != 1:
                print(f"SKIP? anchor missing for mutant '{label}'")
                continue
            src[key] = base[key].replace(old, new)
            dead = not all(c for c, _ in checks(src))
            caught += dead
            print(("caught " if dead else "MISSED ") + label)
        print(f"\n{caught}/{len(MUTANTS)} mutants caught")
        sys.exit(0 if caught == len(MUTANTS) else 1)
    rev = a[a.index("--rev") + 1] if "--rev" in a else None
    res = checks(load(rev), table="--table" in a)
    sys.exit(0 if report(res) else 1)


if __name__ == "__main__":
    main()
