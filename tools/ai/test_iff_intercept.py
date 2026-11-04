"""IFF-1 (user 11-04): a teammate's munitions were intercepted by an IFF-bound friendly anti-missile system.

Root cause: IncomingMunitionFilter.ignoreForWarnAndAps did every IFF / ally test inside `if (ownShipId != 0L)`, so a ground
ECS / APS / CIWS judged no IFF at all; rounds of other mods (CBC / TAOV) and on-foot player rounds carried no launcher identity the
filter read (ShipAiFrom was ignored, nothing stamped radaraddon_launch_iff for them).

Part A compiles the production MunitionIffRule + MunitionIffFacts with javac and runs the card cases; each rule mutant must fail
at least one case. Part B pins the wiring by source contract (the world-side code needs Minecraft / VS) with its own mutants.
Run: python tools/ai/test_iff_intercept.py
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
PASS = FAIL = 0


def check(ok, what):
    global PASS, FAIL
    if ok:
        PASS += 1
        print("PASS", what)
    else:
        FAIL += 1
        print("FAIL", what)


def javac():
    home = os.environ.get("JAVA_HOME")
    for cand in ([Path(home) / "bin"] if home else []) + [Path(p).parent for p in filter(None, [shutil.which("javac")])]:
        for exe in ("javac", "javac.exe"):
            if (cand / exe).exists():
                return cand / exe, cand / exe.replace("javac", "java")
    return None, None


HARNESS = r"""
import com.yourname.radaraddon.combat.MunitionIffFacts;
import com.yourname.radaraddon.combat.MunitionIffRule;
public class Harness {
    static int bad = 0;
    static void ok(boolean c, String n) { if (!c) { bad++; System.out.println("CASE-FAIL " + n); } }
    static MunitionIffFacts ground(int stationCode, int areaCode) {
        MunitionIffFacts f = new MunitionIffFacts();
        f.ownShipId = 0L;
        f.ownCode = MunitionIffRule.ownCode(0L, 0, stationCode, areaCode);
        return f;
    }
    static MunitionIffFacts hull(long id, int shipCode) {
        MunitionIffFacts f = new MunitionIffFacts();
        f.ownShipId = id;
        f.ownCode = MunitionIffRule.ownCode(id, shipCode, 0, 0);
        return f;
    }
    public static void main(String[] a) {
        // 1 ground ECS / CIWS (own block code 1234), teammate round stamped 1234: not engaged
        MunitionIffFacts f = ground(1234, 0); f.stampCode = 1234; f.launchShip = 77;
        ok(MunitionIffRule.friendly(f), "1 ground + same-code teammate stamp");
        // 1b ground ECS with no code of its own takes the area code (search radar nearby set 1234)
        f = ground(0, 1234); f.stampCode = 1234;
        ok(f.ownCode == 1234 && MunitionIffRule.friendly(f), "1b ground area code");
        // 2 ground + enemy round (other code) / unstamped from an enemy hull: engaged
        f = ground(1234, 0); f.stampCode = 5678; f.launchShip = 99; f.launchCode = 5678;
        ok(!MunitionIffRule.friendly(f), "2 ground + enemy code engaged");
        f = ground(1234, 0); f.launchShip = 0;
        ok(!MunitionIffRule.friendly(f), "2b ground + unstamped unknown engaged (0 hull is not own)");
        // 3 hull same code / TAOV team
        f = hull(10, 4321); f.launchShip = 20; f.launchCode = 4321;
        ok(MunitionIffRule.friendly(f), "3 hull + same-code hull launch");
        f = hull(10, 0); f.launchShip = 20; f.launcherAlly = true;
        ok(MunitionIffRule.friendly(f), "3b hull + TAOV team-mate launcher");
        f = hull(10, 0); f.playerAlly = true;
        ok(MunitionIffRule.friendly(f), "3c hull + TAOV-friendly player");
        f = ground(0, 0); f.launcherAlly = true; f.playerAlly = true;
        ok(!MunitionIffRule.friendly(f), "3d ally flags mean nothing without a defender hull");
        // 4 code 0 is never a friend
        f = ground(0, 0); f.stampCode = 0; f.launchCode = 0;
        ok(f.ownCode == 0 && !MunitionIffRule.friendly(f), "4 both unset not friends");
        f = hull(10, 0); f.launchShip = 20; f.launchCode = 0; f.stampCode = 0;
        ok(!MunitionIffRule.friendly(f), "4b unset hull vs unset launcher not friends");
        f = hull(10, 1234); f.launchShip = 20;
        ok(!MunitionIffRule.friendly(f), "4c own code set, launcher unset: engaged");
        // 5 unstamped round traced to its launcher: launch hull / host hull / spawn hull (CBC / TAOV ShipAiFrom)
        f = ground(1234, 0); f.launchShip = 20; f.launchCode = 1234;
        ok(MunitionIffRule.friendly(f), "5 unstamped -> launch hull code");
        f = ground(1234, 0); f.hostShip = 21; f.hostCode = 1234;
        ok(MunitionIffRule.friendly(f), "5b unstamped -> host hull code");
        f = hull(10, 1234); f.fromShip = 22; f.fromCode = 1234;
        ok(MunitionIffRule.friendly(f), "5c CBC/TAOV shell -> spawn hull code");
        f = hull(10, 1234); f.fromShip = 22; f.fromCode = 9999;
        ok(!MunitionIffRule.friendly(f), "5d enemy CBC shell engaged");
        // 6 player-fired: aboard vehicle code, on-foot area stamp
        f = ground(1234, 0); f.playerShipCode = 1234;
        ok(MunitionIffRule.friendly(f), "6 player aboard same-code vehicle");
        f = ground(1234, 0); f.areaCode = 1234;
        ok(MunitionIffRule.friendly(f), "6b on-foot player / ground launcher in a same-code IFF area");
        f = ground(1234, 0); f.areaCode = 7777;
        ok(!MunitionIffRule.friendly(f), "6d launched in another code's area: engaged");
        f = ground(0, 0); f.areaCode = 0;
        ok(!MunitionIffRule.friendly(f), "6e unset area vs unset station not friends");
        f = ground(1234, 0); f.playerShipCode = 4444;
        ok(!MunitionIffRule.friendly(f), "6c enemy player's vehicle engaged");
        // 7 own hull (TC-2 guard semantics kept): own launch never a threat, on any code
        f = hull(10, 0); f.launchShip = 10;
        ok(MunitionIffRule.friendly(f) && MunitionIffRule.own(f), "7 own hull launch");
        f = hull(10, 0); f.hostShip = 10;
        ok(MunitionIffRule.own(f), "7b own host hull");
        // 8 priorities
        ok(MunitionIffRule.ownCode(10, 1111, 2222, 3333) == 1111, "8 hull code first");
        ok(MunitionIffRule.ownCode(0, 0, 2222, 3333) == 2222, "8b station code before area");
        ok(MunitionIffRule.ownCode(10, 0, 0, 3333) == 3333, "8c falls back to area");
        ok(MunitionIffRule.launchCode(1, 2, 3) == 1 && MunitionIffRule.launchCode(0, 2, 3) == 2
                && MunitionIffRule.launchCode(0, 0, 3) == 3 && MunitionIffRule.launchCode(0, 0, 0) == 0, "8d launch code order");
        System.out.println(bad == 0 ? "HARNESS-OK" : "HARNESS-BAD " + bad);
        System.exit(bad == 0 ? 0 : 3);
    }
}
"""

RULE = SRC / "combat/MunitionIffRule.java"
FACTS = SRC / "combat/MunitionIffFacts.java"

RULE_MUTANTS = [
    ("code 0 matches", "if (c == 0) return false;", ""),
    ("own hull without own != 0", "return own != 0L && (", "return ("),
    ("stamp ignored", "f.stampCode == c || ", ""),
    ("launch hull code ignored", "f.launchCode == c || ", ""),
    ("host hull code ignored", "f.hostCode == c || ", ""),
    ("spawn hull code ignored", "f.fromCode == c || ", ""),
    ("player vehicle ignored", " || f.playerShipCode == c", ""),
    ("area ignored", "\n\t\t\t\t|| f.areaCode == c", ""),
    ("ally on ground", "return f.ownShipId != 0L && (f.launcherAlly || f.playerAlly);", "return f.launcherAlly || f.playerAlly;"),
    ("ally dropped", "return f.ownShipId != 0L && (f.launcherAlly || f.playerAlly);", "return false;"),
    ("station before hull", "if (ownShipId != 0L && shipCode != 0) return shipCode;\n\t\tif (stationCode != 0) return stationCode;",
     "if (stationCode != 0) return stationCode;\n\t\tif (ownShipId != 0L && shipCode != 0) return shipCode;"),
    ("no area fallback", "\t\treturn areaCode;\n\t}", "\t\treturn 0;\n\t}"),
    ("launch order", "if (hostCode != 0) return hostCode;\n\t\treturn fromCode;",
     "if (fromCode != 0) return fromCode;\n\t\treturn hostCode;"),
]


def run_rule(jc, jv, rule_src):
    tmp = Path(tempfile.mkdtemp(prefix="iff1_"))
    try:
        pkg = tmp / "src/com/yourname/radaraddon/combat"
        pkg.mkdir(parents=True)
        (pkg / "MunitionIffRule.java").write_text(rule_src, encoding="utf-8")
        (pkg / "MunitionIffFacts.java").write_text(FACTS.read_text(encoding="utf-8"), encoding="utf-8")
        (tmp / "src/Harness.java").write_text(HARNESS, encoding="utf-8")
        out = tmp / "out"
        files = [str(p) for p in (tmp / "src").rglob("*.java")]
        r = subprocess.run([str(jc), "-encoding", "UTF-8", "-d", str(out)] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "COMPILE", r.stderr[-800:]
        r = subprocess.run([str(jv), "-cp", str(out), "Harness"], capture_output=True, text=True)
        return ("OK" if r.returncode == 0 else "BAD"), r.stdout
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def part_a():
    jc, jv = javac()
    if jc is None:
        check(False, "javac not found (set JAVA_HOME)")
        return
    rule = RULE.read_text(encoding="utf-8")
    st, out = run_rule(jc, jv, rule)
    if st != "OK":
        print(out)
    check(st == "OK", "A production MunitionIffRule passes all card cases")
    for name, old, new in RULE_MUTANTS:
        if old not in rule:
            check(False, f"A mutant '{name}' anchor missing")
            continue
        st, out = run_rule(jc, jv, rule.replace(old, new, 1))
        check(st == "BAD", f"A mutant killed: {name}")


def body(text, sig):
    i = text.index(sig)
    ends = [j for j in (text.find("\n    }\n", i), text.find("\n\t}\n", i)) if j != -1]
    return text[i:min(ends)]


def read(rel):
    return (SRC / rel).read_text(encoding="utf-8")


def contracts(src):
    """src: rel path -> text. Returns list of (ok, name)."""
    res = []
    flt = src["combat/IncomingMunitionFilter.java"]
    main = body(flt, "public static boolean ignoreForWarnAndAps(ServerLevel level, long ownShipId, @Nullable Vec3 ownPos, Entity e, int stationIff)")
    res.append(("if (ownShipId != 0L) {" not in main, "B filter: IFF tests no longer gated on a hull"))
    res.append(("MunitionIffRule.friendly(facts)" in main and "LaunchIdentity.facts(level, ownShipId, ownCode, e)" in main,
                "B filter: shared rule + shared launcher identity"))
    res.append((main.find("isInterceptor(e)") != -1 and main.find("isInterceptor(e)") < main.find("MunitionIffRule.friendly"),
                "B filter: interceptors never threats (checked before IFF)"))
    res.append(("looksLikeOwnPadLaunch(ownPos, e, launch, ownShipId)" in main
                and "looksLikeUnstampedOwnOutbound(level, ownShipId, ownPos, e, launch)" in main,
                "B filter: TC-2 own-launch heuristics kept"))
    short = body(flt, "public static boolean ignoreForWarnAndAps(ServerLevel level, long ownShipId, @Nullable Vec3 ownPos, Entity e) {")
    res.append(("ignoreForWarnAndAps(level, ownShipId, ownPos, e, 0)" in short, "B filter: 4-arg callers get the ground area code"))
    dc = body(flt, "public static int defenderCode(")
    res.append(("StationIff.area(level, BlockPos.containing(ownPos))" in dc and "ownShipId == 0L" in dc
                and "MunitionIffRule.ownCode(" in dc, "B defender code: hull, station, else ground area"))
    ciws = src["block/entity/CiwsBlockEntity.java"]
    res.append(("IncomingMunitionFilter.ignoreForWarnAndAps(level, shipId, muzzle, e, this.iffCode)" in ciws,
                "B CIWS passes its own code (ground gun)"))
    aps = src["aps/ApsEngagementCoordinator.java"]
    res.append((aps.count("IncomingMunitionFilter.ignoreForWarnAndAps(level, ownShipId, ownPos, threat)") == 2,
                "B APS tryEngage + ECS-2 VLS still filtered"))
    mw = src["block/entity/MissileWarningBlockEntity.java"]
    res.append(("IncomingMunitionFilter.ignoreForWarnAndAps(sl, ownId, ownPos, e)" in mw, "B ECS console scan filtered"))
    li = src["combat/LaunchIdentity.java"]
    stamp = li[li.index("public static void stampAtLaunch"):li.index("/** Ground area code for a round")]
    fx = li[li.index("public static MunitionIffFacts facts"):]
    res.append(("putLong" not in stamp and "setPos" not in li and "setDeltaMovement" not in li and "discard" not in li,
                "B stamp writes only the IFF key (no launch_ship, no coordinates)"))
    res.append(("t.putInt(LaserPointerOps.NBT_LAUNCH_IFF, launchCode);" in stamp
                and "if (t.getInt(LaserPointerOps.NBT_LAUNCH_IFF) != 0 ||" in stamp,
                "B stamp: launch hull code wins, else existing stamp kept"))
    res.append(("if (code != 0) t.putInt" in stamp, "B stamp: 0 writes nothing (unset stays unknown)"))
    res.append(("BreadMissileVsSafety.isRadaraddonEntity(e)) return;" in stamp and "StationIff" not in stamp and "Player" not in stamp,
                "B stamp: hull codes only; this mod's rounds keep the launch-hull meaning (laser pairing)"))
    res.append(("f.launchShip == 0L && f.hostShip == 0L && f.fromShip == 0L && f.playerShipCode == 0" in fx
                and "f.areaCode = areaCode(level, e, player)" in fx, "B facts: area code only with no launcher hull, judged live"))
    ac = li[li.index("static int areaCode("):li.index("/** Gather the facts")]
    res.append(("!t.getBoolean(BreadMissileVsSafety.NBT_CTX_LATE)" in ac and "CampaignPlayerShip.of(player) == 0L" in ac,
                "B area: launch point (not late), else on-foot player"))
    res.append(("isLiveMinecraftLevel(level)" in stamp, "B stamp: FakeLevel guard"))
    res.append(("ShipAttackLog.FROM" in li and "fromShip(e)" in fx and "hostShip(e)" in fx and "resolveLaunchShip(level, e)" in fx,
                "B facts read launch / host / spawn hull"))
    res.append(("isForgeFakePlayer(sp)" in li and "isSpectator()" in li, "B owner player: fake / spectator never counts"))
    join = src["combat/LaunchIffJoin.java"]
    res.append(("ev.loadedFromDisk()" in join and "EventPriority.LOWEST" in join and "isLiveMinecraftLevel(level)" in join
                and "stampAtLaunch(level, e)" in join, "B join hook: fresh rounds only, LOWEST, FakeLevel guard"))
    res.append(("isInterceptor(e)" in join, "B join hook skips interceptors"))
    res.append((all("record " not in src[f] and "static class" not in src[f] for f in
                    ("combat/LaunchIdentity.java", "combat/LaunchIffJoin.java", "combat/StationIff.java")),
                "B top-level classes, no inner record / class"))
    bms = src["BreadMissileVsSafety.java"]
    ctx = bms[bms.index("public static void rememberLaunchContext(Entity entity)"):bms.index("public static void rememberLaunchContextAt")]
    res.append(("IffRegistry.get(sl, sid)" in ctx and "LaunchIdentity" not in ctx,
                "B rememberLaunchContext untouched (TC-1 gameplay guard); fallbacks ride the LOWEST join hook"))
    sti = src["combat/StationIff.java"]
    res.append(("isLiveMinecraftLevel(level)" in body(sti, "public static int area(") and "getChunkNow(cx, cz)" in sti
                and "getChunk(" not in sti, "B area code: FakeLevel guard, loaded chunks only"))
    res.append(("StationIff.clearDimension(dim)" in src["ServerEvents.java"], "B area cache unload hook"))
    vst = src["aps/CiwsVsTargeting.java"]
    snap = vst[vst.index("private static Aim snapshot(ServerLevel level, Vec3 muzzle, long ownShipId, int ownCode,\n"):]
    res.append(("if (ownCode != 0 && IffRegistry.get(level, ship.id()) == ownCode) return null;" in snap
                and snap.index("ownCode != 0 && IffRegistry.get") < snap.index("if (ownShipId != 0L) {"),
                "B IFF-1b: CIWS vs aircraft compares codes before the hull-only checks (ground guns)"))
    res.append(("CiwsVsTargeting.pick(level, muzzle, ownId, assignedShipId, engageHostileVs, this.iffCode)" in ciws,
                "B IFF-1b: CIWS passes its code to the aircraft picker"))
    air = src["ecs2/EcsAirContacts.java"]
    res.append(("defenderCode(sl, ownShipId, ctx.origin, 0)" in air and "if (ownCode != 0 && IffRegistry.get(sl, id) == ownCode) return false;" in air,
                "B IFF-1b: ECS aircraft contacts skip same-code aircraft, ground consoles included"))
    sal = src["ai/ship/ShipAttackLog.java"]
    res.append(("e.loadedFromDisk() ||" in body(sal, "public static void onJoin(EntityJoinLevelEvent e)"),
                "B ShipAiFrom not re-inferred on reload"))
    return res


FILES = ["combat/IncomingMunitionFilter.java", "block/entity/CiwsBlockEntity.java", "aps/ApsEngagementCoordinator.java",
         "block/entity/MissileWarningBlockEntity.java", "combat/LaunchIdentity.java", "combat/LaunchIffJoin.java",
         "BreadMissileVsSafety.java", "combat/StationIff.java", "ServerEvents.java", "ai/ship/ShipAttackLog.java",
         "aps/CiwsVsTargeting.java", "ecs2/EcsAirContacts.java"]

CONTRACT_MUTANTS = [
    ("re-gate on hull", "combat/IncomingMunitionFilter.java",
     "        if (MunitionIffRule.friendly(facts)) return true;", "        if (ownShipId != 0L) {\n        if (MunitionIffRule.friendly(facts)) return true;\n        }"),
    ("4-arg drops area", "combat/IncomingMunitionFilter.java", "ignoreForWarnAndAps(level, ownShipId, ownPos, e, 0)", "ignoreForWarnAndAps0(level, ownShipId, ownPos, e)"),
    ("CIWS drops code", "block/entity/CiwsBlockEntity.java", "muzzle, e, this.iffCode)) return false;", "muzzle, e)) return false;"),
    ("stamp writes launch_ship", "combat/LaunchIdentity.java", "if (code != 0) t.putInt", "t.putLong(\"launch_ship\", from);\n\t\tif (code != 0) t.putInt"),
    ("stamp writes 0", "combat/LaunchIdentity.java", "if (code != 0) t.putInt", "t.putInt"),
    ("area with a hull", "combat/LaunchIdentity.java", "f.launchShip == 0L && f.hostShip == 0L && f.fromShip == 0L && f.playerShipCode == 0", "true"),
    ("radaraddon rounds host-stamped", "combat/LaunchIdentity.java", " || BreadMissileVsSafety.isRadaraddonEntity(e)) return;", ") return;"),
    ("late spawn as launch point", "combat/LaunchIdentity.java", " && !t.getBoolean(BreadMissileVsSafety.NBT_CTX_LATE)", ""),
    ("join on reload", "combat/LaunchIffJoin.java", "ev.loadedFromDisk() || ", ""),
    ("join stamps interceptors", "combat/LaunchIffJoin.java", "IncomingMunitionFilter.isInterceptor(e) || ApsInterceptorGuidance.isInterceptor(e)", "false"),
    ("area loads chunks", "combat/StationIff.java", "getChunkNow(cx, cz)", "getChunk(cx, cz)"),
    ("aircraft code check dropped", "aps/CiwsVsTargeting.java", "if (ownCode != 0 && IffRegistry.get(level, ship.id()) == ownCode) return null;", ""),
    ("ECS aircraft code dropped", "ecs2/EcsAirContacts.java", "if (ownCode != 0 && IffRegistry.get(sl, id) == ownCode) return false;", ""),
    ("interceptor after rule", "combat/IncomingMunitionFilter.java", "        if (isInterceptor(e)) return true;\n        int ownCode", "        int ownCode"),
]


def part_b():
    src = {f: read(f) for f in FILES}
    for ok, name in contracts(src):
        check(ok, name)
    for name, f, old, new in CONTRACT_MUTANTS:
        if old not in src[f]:
            check(False, f"B mutant '{name}' anchor missing")
            continue
        m = dict(src)
        m[f] = src[f].replace(old, new, 1)
        try:
            bad = any(not ok for ok, _ in contracts(m))
        except ValueError:
            bad = True
        check(bad, f"B mutant killed: {name}")


part_a()
part_b()
print(f"{'PASS' if FAIL == 0 else 'FAIL'} iff_intercept {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
