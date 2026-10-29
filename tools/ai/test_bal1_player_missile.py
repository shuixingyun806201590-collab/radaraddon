"""BAL1 (玩家 10-29: 自己的导弹打战役 AI 飞机命中率偏低, 只调 "玩家发射的弹 -> 战役 AI 飞机").

Benchmark + regression gate. Compiles the real FlightKernelWork, MissileFlightScale, IrSeekerLogic/IrSignature/IrSeekerSpec,
StackedSeduceChance and the BAL1 classes (PlayerAirFeel, CampaignAirFuze, IrFlareDiscount) against a Vec3 stub and runs
tools/ai/bal1/Bal1Bench.java (replicas of the Forge glue are marked REPLICA there), then checks the gates below and the source
contracts that keep AI->player, PvP and ground/ship weapons on the old path.

Run:  python tools/ai/test_bal1_player_missile.py [--n 24] [--old] [--mutate all|<k>] [--table]
  --old       the same check on origin/integrate-20261014 (must fail: no BAL1 classes, contracts absent)
  --mutate    apply mutation k (or every one) to a copy of the sources; each mutant must make the check fail
  --table     print the before/after table
Exit code 0 = pass.
"""
from pathlib import Path
import argparse
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = "src/main/java/com/yourname/radaraddon/"
BASE = "origin/integrate-20261014"
JAVA = [
    "flight/FlightSample.java", "flight/FlightWrite.java", "flight/FlightKernelWork.java", "flight/FlightAeroCoeff.java",
    "flight/FlightStepGuard.java", "flight/MunitionProfile.java", "flight/MunitionState.java", "flight/FlightCommand.java",
    "flight/FlightGuidance.java", "flight/ControlSurfaceProfile.java", "flight/FlightMassCenters.java", "flight/FlightAssemblyInput.java",
    "flight/FlightAssemblyModule.java", "flight/FlightAssemblyEngine.java", "flight/EnvironmentSnapshot.java", "flight/FlightStepResult.java",
    "flight/FlightScratch.java", "flight/MissileFlightScale.java",
    "campaign/PlayerAirFeel.java", "campaign/CampaignAirFuze.java", "campaign/CampaignKind.java",
    "guidance/ir/IrSeekerLogic.java", "guidance/ir/IrSeekerSpec.java", "guidance/ir/IrSeekerState.java", "guidance/ir/IrSeekerStep.java",
    "guidance/ir/IrHeatSource.java", "guidance/ir/IrSignature.java", "guidance/ir/IrFlareDiscount.java",
    "guidance/aam/StackedSeduceChance.java",
]
CONTRACT = ["campaign/CampaignCombat.java", "campaign/CampaignRuntime.java", "campaign/CampaignConfig.java", "campaign/PlayerAirFuze.java",
            "guidance/aam/AamSeekerLogic.java", "MissileGuidanceSystem.java", "guidance/ir/IrSeekerFlight.java", "guidance/ir/IrSceneScan.java"]

# (file, old, new): each must turn the check red.
MUTATIONS = [
    ("campaign/CampaignAirFuze.java", "b = to.subtract(targetAt.add(targetStep));", "b = to.subtract(targetAt);"),          # unit's own motion ignored
    ("campaign/CampaignAirFuze.java", "        return hi;\n    }", "        return best;\n    }"),                                # burst past the entry point
    ("campaign/PlayerAirFeel.java", "return playerRound && aircraft(target);", "return aircraft(target);"),                    # AI rounds get the feel
    ("campaign/PlayerAirFeel.java", "return unit(missile, decoy) < chance * chaffScale();", "return unit(missile, decoy) < chance;"),  # pm_chaff ignored
    ("guidance/ir/IrFlareDiscount.java", " || !campaignAircraft.test(h.launchShip)", ""),                                    # any ship's flares discounted
    ("campaign/CampaignCombat.java", "s.source==0&&target!=null&&PlayerAirFeel.aircraft(target.kind)", "target!=null"),          # campaign rounds / ships get it
    ("campaign/PlayerAirFuze.java", "!com.yourname.radaraddon.guidance.SeekerGLimit.isAi(m)\n", "true\n"),                  # AI rounds count as player
]


def read_tree(old):
    files = {}
    for rel in set(JAVA + CONTRACT):
        if old:
            r = subprocess.run(["git", "show", BASE + ":" + SRC + rel], cwd=ROOT, capture_output=True, text=True, encoding="utf-8")
            files[rel] = r.stdout if r.returncode == 0 else None
        else:
            p = ROOT / SRC / rel
            files[rel] = p.read_text(encoding="utf-8") if p.exists() else None
    return files


class Check:
    def __init__(self, quiet):
        self.passed = self.failed = 0
        self.quiet = quiet

    def __call__(self, cond, msg):
        if cond:
            self.passed += 1
        else:
            self.failed += 1
            if not self.quiet:
                print("FAIL", msg)


def contracts(f, check):
    g = lambda rel: f.get(rel) or ""
    cc = g("campaign/CampaignCombat.java")
    check("PlayerAirFeel feel=s.source==0&&target!=null&&PlayerAirFeel.aircraft(target.kind)?d.config.playerAirFeel():PlayerAirFeel.LEGACY;" in cc,
          "CampaignCombat: only a player's round at a virtual campaign aircraft gets the feel; campaign rounds stay LEGACY")
    check("if(feel.decoyBreaks(s.id.getLeastSignificantBits(),d.clock)){s.decoyUntil=" in cc, "CampaignCombat: decoy break rolled through the feel")
    check(":feel.on&&s.intercept==null&&s.targetPlayer==null?CampaignAirFuze.bodyPass(s.pos,next,actual,target.vel.scale(.05),target.kind.dx,target.kind.dy,target.kind.dz,feel.fuze)" in cc
          and ":segmentT(s.pos.subtract(actual),next.subtract(actual.add(fuzeVelocity.scale(.05))),radius);" in cc,
          "CampaignCombat: body fuze only with the feel on; old centre fuze kept for everything else")
    check("double tHit=hull!=null?segmentToBox(s.pos,next,hull,FleetRound.of(e)==FleetRound.ONIKS?ASM_FUSE:SHIP_FUSE)" in cc
          and "hullAt=com.yourname.radaraddon.vs2.ShipHullRange.contactToward(l,s.target,q,SHIP_FUSE);" in cc,
          "CampaignCombat: MF-1 campaign-round fuze on player hulls untouched")
    rt = g("campaign/CampaignRuntime.java")
    check("if(u.lastThreat+80>d.clock&&PlayerAirFeel.aircraft(u.kind))limit*=d.config.playerAirFeel().evadeScale();" in rt,
          "CampaignRuntime: evasion scale only for aircraft breaking from a player round")
    cfg = g("campaign/CampaignConfig.java")
    for key, const in (("pm_feel", "1d"), ("pm_fuze", "PlayerAirFeel.FUZE"), ("pm_decoy", "PlayerAirFeel.DECOY"), ("pm_flare", "PlayerAirFeel.FLARE"),
                       ("pm_evade", "PlayerAirFeel.EVADE"), ("pm_chaff", "PlayerAirFeel.CHAFF")):
        check('Map.entry("%s",%s)' % (key, const) in cfg, "CampaignConfig default " + key)
    check('PlayerAirFeel.of(get("pm_feel"),get("pm_fuze"),get("pm_decoy"),get("pm_flare"),get("pm_evade"),get("pm_chaff"))' in cfg, "CampaignConfig.playerAirFeel")
    # RD-1 (10-29) appends "|roads" to the same weight regex; either form keeps pm_feel a 0/1 weight.
    check(('|engage_creative|shell")||key.equals("pm_feel");' in cfg or '|engage_creative|shell|roads")||key.equals("pm_feel");' in cfg) and 'if(key.equals("pm_feel")&&value>1)return false;' in cfg and 'if(key.equals("pm_decoy")||key.equals("pm_flare")||key.equals("pm_chaff"))return value<=1;' in cfg,
          "CampaignConfig: pm_feel 0/1, fractions 0..1")
    pf = g("campaign/PlayerAirFuze.java")
    check("!com.yourname.radaraddon.guidance.SeekerGLimit.isAi(m)\n" in pf and 'm.getPersistentData().getLong("CampaignSource") == 0 && CampaignCombat.owner(m) != null' in pf,
          "PlayerAirFuze.playerRound: not AI, not a campaign round, has a player owner")
    check("return u != null && u.alive() && u.live() && u.shipId == shipId && PlayerAirFeel.aircraft(u.kind);" in pf,
          "PlayerAirFuze.liveAircraft: a live campaign aircraft hull only (PvP / player ships / campaign ships excluded)")
    check("return l.random.nextDouble() < chance;" in pf and "if (decoy != null && playerRound(missile) && liveAircraft(l, shipId))" in pf,
          "PlayerAirFuze.chaffSeduces: everything else keeps the old per-tick level.random roll")
    check("if (!playerRound(missile) || !liveAircraft(l, shipId)) return false;" in pf, "PlayerAirFuze.hullPass gated")
    aam = g("guidance/aam/AamSeekerLogic.java")
    check("&& com.yourname.radaraddon.campaign.PlayerAirFuze.chaffSeduces(level, missile, shipId, chaffPick.id(), pChaff)) {" in aam
          and "level.random.nextDouble() < pChaff" not in aam, "AamSeekerLogic: chaff roll goes through PlayerAirFuze.chaffSeduces")
    mgs = g("MissileGuidanceSystem.java")
    check('return aam ? "aam_anchor_proximity" : "he_anchor_proximity";' in mgs and "&& com.yourname.radaraddon.campaign.PlayerAirFuze.hullPass(sl, missile, sid)) {" in mgs
          and 'if (miss <= 24.0 || (closing < 0.0 && distAim <= 48.0)) {' in mgs, "MGS: hull pass added after the anchor fuze; AI FOX2 rule untouched")
    irf = g("guidance/ir/IrSeekerFlight.java")
    check("com.yourname.radaraddon.campaign.PlayerAirFuze.discountFlares(l,m,seen);" in irf and "private static boolean fuzeShip(ServerLevel l,Entity m,IrSeekerState s,long shipId,Vec3 pos,IrSeekerSpec spec){" in irf,
          "IrSeekerFlight: flare discount after the scan; IR-1 hull fuze untouched")
    check("h.launchShip=f.launchShip;" in g("guidance/ir/IrSceneScan.java"), "IrSceneScan tags flares with the launching ship")


def run(files, n, check, table):
    contracts(files, check)
    missing = [rel for rel in JAVA if files.get(rel) is None]
    check(not missing, "BAL1 sources present: " + ", ".join(missing))
    if missing:
        return {}
    javac, java = shutil.which("javac"), shutil.which("java")
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        srcs = []
        for rel in JAVA:
            p = tmp / "src" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(files[rel], encoding="utf-8")
            srcs.append(str(p))
        stubs = [str(p) for p in (ROOT / "tools/ai/bal1/stubs").rglob("*.java")]
        out = tmp / "out"
        c = subprocess.run([javac, "-nowarn", "-encoding", "UTF-8", "-d", str(out), *srcs, *stubs, str(ROOT / "tools/ai/bal1/Bal1Bench.java")],
                           capture_output=True, text=True)
        check(c.returncode == 0, "compile: " + c.stderr[-800:])
        if c.returncode != 0:
            return {}
        r = subprocess.run([java, "-cp", str(out), "Bal1Bench", str(n)], capture_output=True, text=True, timeout=900)
        check(r.returncode == 0, "bench ran: " + r.stderr[-800:])
    rows = {}
    for line in r.stdout.splitlines():
        if line.startswith("ROW "):
            _, k, v = line.split()
            rows[k] = float(v)
    R = lambda k: rows.get(k, float("nan"))
    # gates
    for k in [k for k in rows if k.startswith("unit.")]:
        check(rows[k] == 1, k)
    check(R("new.flare.on.hit") >= R("old.flare.on.hit") + .20, "IR vs flaring campaign aircraft: +20 pts or more")
    check(R("new.live_radar.on.hit") >= R("old.live_radar.on.hit") + .30, "radar AAM vs chaffing campaign aircraft: +30 pts or more")
    check(R("new.flare.on.hit") <= .75 and R("new.live_radar.on.hit") <= .75 and R("new.flare.on.decoy") >= .2 and R("new.live_radar.on.decoy") >= .2,
          "countermeasures still beat a share of the shots (not a sure hit)")
    for k in ("flare.off.hit", "live_radar.off.hit", "ir.all.hit"):
        check(R("new." + k) == R("old." + k), "unchanged without countermeasures / on the IR virtual path: " + k)
    check(R("new.radar.all.fuze_gap") == 0 and R("old.radar.all.fuze_gap") > 0 and R("new.radar.all.hit") >= R("old.radar.all.hit"),
          "virtual-unit fuze gap closed, hit rate not lower")
    check(R("new.hull.should_burst") >= R("old.hull.should_burst") + .15 and R("new.hull.far_burst") == 0, "live hull pass: more near passes burst, none from afar")
    for sc in ("ai_round", "pvp", "ship_target"):
        for k in ("flare.on.hit", "live_radar.on.hit"):
            check(R("scope.%s.%s" % (sc, k)) == R("old." + k), "scope %s keeps the old number: %s" % (sc, k))
    check(R("scope.player_aircraft.flare.on.hit") == R("new.flare.on.hit") and R("scope.player_aircraft.live_radar.on.hit") == R("new.live_radar.on.hit"),
          "player round at a campaign aircraft gets the new numbers through the gate")
    if table:
        print_table(rows)
    return rows


def print_table(rows):
    R = lambda k: rows.get(k, float("nan")) * 100
    print("\n| 情形 | 旧命中 | 新命中 | 旧主要未命中 | 新主要未命中 |")
    print("|---|---|---|---|---|")
    for label, key in (("虚拟单位·雷达/接管弹(全部)", "radar.all"), ("虚拟单位·红外弹(全部)", "ir.all"), ("实体机·红外·无热焰", "flare.off"),
                       ("实体机·红外·TacPilot热焰", "flare.on"), ("实体机·雷达·无箔条", "live_radar.off"), ("实体机·雷达·TacPilot箔条+置尾", "live_radar.on")):
        def top(prefix):
            parts = sorted(((rows.get(prefix + "." + r, 0), r) for r in ("fuze_gap", "decoy", "evade", "energy", "lock")), reverse=True)
            return " ".join("%s %.0f%%" % (r, v * 100) for v, r in parts if v > 0) or "—"
        print("| %s | %.0f%% | %.0f%% | %s | %s |" % (label, R("old." + key + ".hit"), R("new." + key + ".hit"), top("old." + key), top("new." + key)))
    for m in ("passive", "evade", "evade_decoy"):
        print("| 虚拟单位·雷达·%s | %.0f%% | %.0f%% | | |" % (m, R("old.radar.mode.%s.hit" % m), R("new.radar.mode.%s.hit" % m)))
    print("| 实体机·雷达弹 5 格内擦过即起爆(几何) | %.0f%% | %.0f%% | 远处误爆 %.0f%% | 远处误爆 %.0f%% |" % (
        R("old.hull.should_burst"), R("new.hull.should_burst"), R("old.hull.far_burst"), R("new.hull.far_burst")))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--n", type=int, default=24)
    ap.add_argument("--old", action="store_true")
    ap.add_argument("--mutate")
    ap.add_argument("--table", action="store_true")
    a = ap.parse_args()
    if a.mutate:
        ks = range(len(MUTATIONS)) if a.mutate == "all" else [int(a.mutate)]
        survivors = 0
        for k in ks:
            rel, old, new = MUTATIONS[k]
            files = read_tree(False)
            if files.get(rel) is None or old not in files[rel]:
                print("MUTANT %d: pattern not found in %s" % (k, rel)); survivors += 1; continue
            files[rel] = files[rel].replace(old, new, 1)
            check = Check(quiet=True)
            run(files, 8, check, False)
            print("MUTANT %d (%s): %s, %d failing checks" % (k, rel, "killed" if check.failed else "SURVIVED", check.failed))
            survivors += 0 if check.failed else 1
        print("mutants survived:", survivors)
        sys.exit(1 if survivors else 0)
    check = Check(quiet=False)
    run(read_tree(a.old), a.n, check, a.table)
    print("PASS %d FAIL %d" % (check.passed, check.failed))
    sys.exit(1 if check.failed else 0)


if __name__ == "__main__":
    main()
