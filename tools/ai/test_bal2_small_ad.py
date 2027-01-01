#!/usr/bin/env python3
"""BAL-2 small air-defence warheads hit ships too hard (user 11-04 "单兵防空打船的伤害也很大"). Offline, no Minecraft.

  T  real AirDefenseTier.java + real AiCombatMass.fractionForPower text (javac): per weapon, old -> new
     TAOV bar share and block power, against an aircraft and against a ship. Aircraft must be unchanged.
  W  wiring: CloseMissile / FarMissile strike through AirDefenseHit.blockPower, AiCombatMass.onBurst through
     burstFraction, TaovAllyIff.aiType, top-level / no pin-discard rules.
  M  mutants (each must be caught).

Run: python tools/ai/test_bal2_small_ad.py            (must PASS)
     python tools/ai/test_bal2_small_ad.py --table    (print the old/new table)
     python tools/ai/test_bal2_small_ad.py --rev REV  (pre-BAL-2 tree: must FAIL)
     python tools/ai/test_bal2_small_ad.py --mutants  (all mutants must be caught)
"""
import re
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = "src/main/java/com/yourname/radaraddon/"
FILES = {
    "tier": "munitions/AirDefenseTier.java",
    "hit": "munitions/AirDefenseHit.java",
    "acm": "munitions/AiCombatMass.java",
    "close": "bread/procedures/CloseMissileexplodeProcedure.java",
    "profile": "bread/procedures/CloseBurstProfile.java",
    "far": "bread/procedures/FarMissileexplodeProcedure.java",
    "iff": "compat/taov/TaovAllyIff.java",
    "naval": "fleet/NavalWarhead.java",
    "ciws": "aps/CiwsVsTargeting.java",
}

# (label, kind, key, old power used by its procedure)  kind: cls = entity class name, fleet = FleetRound.id
WEAPONS = [
    ("单兵/舰载防空 Antiairmissile", "cls", "AntiairmissiletansheEntity", 16.0),
    ("反导拦截 Portableantimissile", "cls", "PortableantimissilemissiletansheEntity", 1.85),
    ("近距格斗 Closemissile1", "cls", "Closemissile1tansheEntity", 16.0),
    ("近距格斗 Closemissile2", "cls", "Closemissile2tansheEntity", 16.0),
    ("远距空空 Farmissile1", "cls", "Farmissile1tansheEntity", 18.0),
    ("远距空空 Farmissile2", "cls", "Farmissile2tansheEntity", 18.0),
    ("垂发防空 Groundmissile3", "cls", "Groundmissile3tansheEntity", 8.0),
    ("ESSM", "fleet", "rim162_essm", 6.0),
    ("AIM-260A", "fleet", "aim260a", 6.0),
    ("9M96E2", "fleet", "s400_9m96e2", 5.0),
    ("PAC-3 MSE", "fleet", "patriot_pac3_mse", 5.0),
    ("SM-6", "fleet", "sm6_standard", 9.0),
    ("AIM-54C", "fleet", "aim54c", 8.0),
    ("R-37M", "fleet", "r37m", 10.0),
    ("40N6", "fleet", "s400_40n6", 10.0),
    ("48N6", "fleet", "s400_48n6", 9.0),
    ("PAC-2", "fleet", "patriot_pac2", 8.0),
    # controls: must not change
    ("对照 反辐射 Armmissile", "cls", "ArmmissiletansheEntity", 18.0),
    ("对照 激光导弹 Missiletanshe", "cls", "MissiletansheEntity", 6.0),
    ("对照 AGM-2", "cls", "Agm2tansheEntity", 14.0),
    ("对照 垂发 Groundmissile", "cls", "GroundmissiletansheEntity", 22.0),
    ("对照 重航弹", "cls", "BombtansheEntity", 18.0),
    ("对照 Harpoon", "fleet", "rgm84_harpoon", 20.0),
    ("对照 Oniks", "fleet", "p800_oniks", 24.0),
    ("对照 Kh-58 ARM", "fleet", "kh58", 15.0),
]

# expected (ship share, ship block power) after BAL-2; None = unchanged from old
EXPECT_SHIP = {
    "AntiairmissiletansheEntity": (0.02, 3.0),
    "PortableantimissilemissiletansheEntity": (0.02, 1.85),
    "Closemissile1tansheEntity": (0.04, 5.0),
    "Closemissile2tansheEntity": (0.04, 5.0),
    "Farmissile1tansheEntity": (0.07, 7.0),
    "Farmissile2tansheEntity": (0.07, 7.0),
    "Groundmissile3tansheEntity": (0.12, 8.0),
    "rim162_essm": (0.07, 6.0), "aim260a": (0.07, 6.0), "s400_9m96e2": (0.07, 5.0), "patriot_pac3_mse": (0.07, 5.0),
    "sm6_standard": (0.12, 9.0), "aim54c": (0.12, 8.0), "r37m": (0.12, 10.0), "s400_40n6": (0.12, 10.0),
    "s400_48n6": (0.12, 9.0), "patriot_pac2": (0.12, 8.0),
}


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


def run_java(src):
    """Returns {key: (airFracOld, airFracNew, shipFracOld, shipFracNew, shipPowerNew)} or None if no tier class."""
    tier = src["tier"]
    ffp = method(src["acm"], "public static double fractionForPower(float power)")
    if not tier or not ffp:
        return None
    tier = re.sub(r"^package [^;]+;", "", tier, flags=re.M)
    rows = []
    for _, kind, key, p in WEAPONS:
        of = "ofClassName" if kind == "cls" else "ofFleetId"
        rows.append(f'row("{key}", AirDefenseTier.{of}("{key}"), {p}F);')
    harness = """public class H {
  %s
  static void row(String k, AirDefenseTier t, float p) {
    double base = fractionForPower(p);
    // two aircraft cases (TAOV aircraft type, airborne non-TAOV hull) must give the same numbers
    boolean air = AirDefenseTier.hullLike(Boolean.TRUE, false);
    boolean air2 = AirDefenseTier.hullLike(null, true);
    boolean ship = AirDefenseTier.hullLike(Boolean.FALSE, true);
    if (air != air2) System.out.println("AIRMISMATCH " + k);
    if (t.blockPower(p, air2) != p) System.out.println("AIRPOWER " + k);
    // the ship blast power feeds fractionForPower in AiCombatMass.onBurst before the tier cap (TaovHeBlast.strike)
    float sp = t.blockPower(p, ship);
    System.out.println(k + " " + base + " " + t.fraction(fractionForPower(t.blockPower(p, air)), air) + " " + base
        + " " + t.fraction(fractionForPower(sp), ship) + " " + sp + " " + t);
  }
  public static void main(String[] a) {
    %s
    Boolean[] ta = {Boolean.TRUE, Boolean.FALSE, null};
    for (Boolean x : ta) for (boolean y : new boolean[]{true, false})
      System.out.println("HL <" + x + "> " + y + " " + AirDefenseTier.hullLike(x, y));
  }
}
""" % (ffp, "\n    ".join(rows))
    with tempfile.TemporaryDirectory() as d:
        Path(d, "AirDefenseTier.java").write_text(tier, encoding="utf-8")
        Path(d, "H.java").write_text(harness, encoding="utf-8")
        c = subprocess.run(["javac", "-encoding", "UTF-8", "-d", d, str(Path(d, "AirDefenseTier.java")), str(Path(d, "H.java"))],
                           capture_output=True, text=True)
        if c.returncode != 0:
            return {"__compile__": c.stderr[-800:]}
        r = subprocess.run(["java", "-cp", d, "H"], capture_output=True, text=True)
    out, hl = {}, {}
    for line in r.stdout.splitlines():
        p = line.split()
        if p[0] in ("AIRMISMATCH", "AIRPOWER"):
            out.setdefault("__bad__", []).append(line)
        elif p[0] == "HL":
            t = p[1][1:-1]
            hl[(None if t == "null" else t, p[2])] = p[3] == "true"
        else:
            out[p[0]] = tuple(float(v) for v in p[1:6]) + (p[6],)
    out["__hl__"] = hl
    return out


def checks(src):
    res = []
    ok = lambda c, m: res.append((bool(c), m))
    data = run_java(src)
    if data is None:
        return [(False, "T AirDefenseTier present")]
    if "__compile__" in data:
        return [(False, "T compile: " + data["__compile__"])]
    for label, kind, key, p in WEAPONS:
        if key not in data:
            ok(False, f"T row {key}")
            continue
        airO, airN, shipO, shipN, sp, tier = data[key]
        ok(abs(airO - airN) < 1e-9, f"T {label}: aircraft share unchanged {airO}->{airN}")
        exp = EXPECT_SHIP.get(key)
        if exp is None:
            ok(tier == "NONE", f"T {label}: not tiered ({tier})")
            ok(abs(shipN - shipO) < 1e-9 and abs(sp - p) < 1e-6, f"T {label}: ship unchanged {shipO}->{shipN}, power {p}->{sp}")
        else:
            ok(abs(shipN - exp[0]) < 1e-9, f"T {label}: ship share {shipO}->{shipN} (want {exp[0]})")
            ok(abs(sp - exp[1]) < 1e-4, f"T {label}: ship block power {p}->{sp} (want {exp[1]})")
            ok(shipN <= shipO, f"T {label}: ship share never raised")
    hl = data["__hl__"]
    ok(not data.get("__bad__"), f"T aircraft cases identical, block power unchanged {data.get('__bad__')}")
    # (TAOV aircraft?, airborne?) -> hull?   TAOV type wins; otherwise airborne = aircraft
    want = {("true", "true"): False, ("true", "false"): False, ("false", "true"): True, ("false", "false"): True,
            (None, "true"): False, (None, "false"): True}
    for k, v in want.items():
        ok(hl.get(k) == v, f"T hullLike{k} == {v} (got {hl.get(k)})")
    # tier ordering: small < big, all below an AGM's 0.22
    fr = {t: data[k][3] for t, k in (("MANPADS", "AntiairmissiletansheEntity"), ("SRAAM", "Closemissile1tansheEntity"),
                                    ("MRAAM", "Farmissile1tansheEntity"), ("HEAVY", "sm6_standard"))}
    ok(fr["MANPADS"] < fr["SRAAM"] < fr["MRAAM"] < fr["HEAVY"] < 0.22, f"T tier order {fr}")
    # aircraft still dies: MANPADS / SRAAM on an AI aircraft keeps 3 hits (0.34)
    ok(data["AntiairmissiletansheEntity"][1] >= 0.34 and data["Closemissile1tansheEntity"][1] >= 0.34, "T aircraft keeps 0.34")

    # W wiring
    close, far, acm, hit, iff, tier = src["close"], src["far"], src["acm"], src["hit"], src["iff"], src["tier"]
    ok("AirDefenseHit.blockPower(world, immediatesourceentity, x, y, z, com.yourname.radaraddon.bread.cannon.AirRoundMount.blockPower(immediatesourceentity, burst.power)), true)" in close, "W CloseMissile main strike tiered")
    ok("TaovHeBlast.strike(world, immediatesourceentity, x, y, z, 16.0F, true)" not in close, "W CloseMissile no raw 16 strike")
    ok("AirDefenseHit.blockPower(world, immediatesourceentity, x, y, z, 18.0F), true)" in far, "W FarMissile strike tiered")
    onb = method(acm, "public static void onBurst(LevelAccessor world, double x, double y, double z, float power,\n\t\t\t\t\t\t\t   @Nullable Entity source, long preferredShipId)")
    ok("burstFraction(sl, ship, shipId, p, source)" in onb and "fractionForPower(p), sl" not in onb, "W onBurst uses burstFraction")
    bf = method(acm, "static double burstFraction(")
    ok("AirDefenseHit.tierOf(source)" in bf and "tier.fraction(base, AirDefenseHit.hullLike(sl, ship, shipId))" in bf, "W burstFraction body")
    ok("public static String aiType(ServerLevel level, long shipId)" in iff, "W TaovAllyIff.aiType")
    # reuse the existing aircraft judgements, no copy
    ok("TaovAllyIff.isAircraftType(type)" in hit and "CiwsVsTargeting.airborne(level, centre)" in hit, "W reuses TaovAllyIff / CIWS air rule")
    ok("contains(\"heli\")" not in tier and "HULL_LENGTH" not in tier, "W no own aircraft rule in AirDefenseTier")
    ciws = src["ciws"]
    air_fn = method(ciws, "public static boolean airborne(ServerLevel level, Vec3 centre)")
    ok("centre.y - level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, gx, gz) >= AIR_CLEARANCE" in air_fn
       and "level.hasChunk(gx >> 4, gz >> 4)" in air_fn, "W CIWS airborne rule body unchanged")
    ok("boolean air = airborne(level, ship.pos());" in ciws and "static final double AIR_CLEARANCE = 6.0;" in ciws, "W CIWS unknownSnapshot uses the same rule")
    bp = method(hit, "public static float blockPower(")
    ok("if (!hullLike(level, hit, id)) return airPower;" in bp and
       "if (!hullLike(level, s, id)) return airPower;" in bp, "W direct or nearby aircraft keep the old blast")
    ok("if (tier == AirDefenseTier.NONE || !(world instanceof ServerLevel level)) return airPower;" in bp,
       "W unrelated sources retain original power")
    ok("if (!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isVS2Present()) return groundPower(tier, airPower);" in bp and
       "if (hullId == 0L) return groundPower(tier, airPower);" in bp and
       bp.find("if (hullId == 0L) return") > bp.find("if (!hullLike(level, s, id))") and
       "tier.blockPower(airPower, true)" in bp, "W only ground hits get the new limits")
    gp = method(hit, "static float groundPower(")
    ok("case SRAAM -> Math.min(airPower, 6.0F);" in gp and "case MRAAM -> Math.min(airPower, 8.0F);" in gp and
       "default -> airPower;" in gp, "W ground caps never increase low-power rounds")
    # Only the standard close and far profiles gain the new living damage curve.
    for k, lits in (("profile", ("STANDARD(16f, 12, 45, 60)", "PORTABLE(2.5f, 7.5, 32, 18)", "getBoolean(ManpadsLauncherOps.NBT_MANPADS) ? PORTABLE : STANDARD", "LegacyBlastFalloff.factor(distance, radius)")),
                    ("close", ("CloseBurstProfile.of(immediatesourceentity.getPersistentData())", "burst.damageAt(", "scale(damage, s)", "inflate(burst.radius)", "beginTerminal(immediatesourceentity, new Vec3(x,y,z), 4)")),
                    ("far", ("radius = 14;", "inflate(radius)", "55 * LegacyBlastFalloff.factor(", "scale(damage, s)", "beginTerminal(immediatesourceentity, new Vec3(x,y,z), 8)"))):
        for lit in lits:
            ok(lit in src[k], f"W {k} keeps {lit}")
    ok("FleetRound.of(source)" in hit and "AirDefenseTier.ofFleetId(round.id)" in hit, "W fleet rounds tiered by id")
    ok("import net.minecraft" not in tier, "W AirDefenseTier is pure")
    for name, s in (("tier", tier), ("hit", hit)):
        code = re.sub(r"/\*.*?\*/|//[^\n]*", "", s, flags=re.S)
        ok(len(re.findall(r"\b(class|record|interface|enum)\s+\w+", code)) == 1, f"W {name} top-level only")
        ok(not re.search(r"\.discard\(|setPos\(|\.pin\(", s), f"W {name} no discard/pin/setPos")
    nav = method(src["naval"], "public static void explode(Entity source, Vec3 hit, float power)")
    if "explodeMeasured(source,hit,power)" in nav:
        nav = method(src["naval"], "private static void explodeMeasured(Entity source, Vec3 hit, float power)")
    ok("AiCombatMass.onPercent(level, at.x, at.y, at.z, source, aiId, AIR_KILL)" in nav, "W NavalWarhead air kill untouched")
    return res


MUTANTS = [
    ("manpads share 0.34", "tier", "MANPADS(3.0F, 0.02)", "MANPADS(3.0F, 0.34)"),
    ("sraam power 16", "tier", "SRAAM(5.0F, 0.04)", "SRAAM(16.0F, 0.04)"),
    ("taov aircraft counts as hull", "tier", "if (taovAircraft != null) return !taovAircraft;", "if (taovAircraft != null) return true;"),
    ("airborne counts as hull", "tier", "return !airborne;", "return true;"),
    ("aircraft near burst ignored", "hit", "if (!hullLike(level, s, id)) return airPower;", "if (!hullLike(level, s, id)) continue;"),
    ("own air rule", "hit", "CiwsVsTargeting.airborne(level, centre)", "centre.y > 80"),
    ("ciws clearance changed", "ciws", "static final double AIR_CLEARANCE = 6.0;", "static final double AIR_CLEARANCE = 4.0;"),
    ("direct aircraft hit capped", "hit", "if (!hullLike(level, hit, id)) return airPower;", "if (!hullLike(level, hit, id)) return groundPower(tier, airPower);"),
    ("ground cap bypassed", "hit", "if (hullId == 0L) return groundPower(tier, airPower);", "if (hullId == 0L) return airPower;"),
    ("far ground cap changed", "hit", "Math.min(airPower, 8.0F)", "Math.min(airPower, 18.0F)"),
    ("close living damage changed", "profile", "STANDARD(16f, 12, 45, 60)", "STANDARD(16f, 18, 90, 60)"),
    ("far living damage changed", "far", "55 * LegacyBlastFalloff.factor(", "100 * LegacyBlastFalloff.factor("),
    ("marked damage changed", "profile", "PORTABLE(2.5f, 7.5, 32, 18)", "PORTABLE(2.5f, 7.5, 90, 18)"),
    ("fraction ignores hull flag", "tier", "if (this == NONE || !hull) return base;", "if (this == NONE) return base;"),
    ("blockPower ignores hull flag", "tier", "if (this == NONE || !hull || Float.isNaN(hullPower)) return airPower;",
     "if (this == NONE || Float.isNaN(hullPower)) return airPower;"),
    ("ARM tiered", "tier", 'if (n.startsWith("farmissile")) return MRAAM;', 'if (n.contains("rmmissile")) return MRAAM;'),
    ("harpoon tiered", "tier", 'case "rim162_essm",', 'case "rgm84_harpoon", "rim162_essm",'),
    ("onBurst old fraction", "acm", "burstFraction(sl, ship, shipId, p, source)", "fractionForPower(p)"),
    ("close raw 16", "close", "com.yourname.radaraddon.munitions.AirDefenseHit.blockPower(world, immediatesourceentity, x, y, z, com.yourname.radaraddon.bread.cannon.AirRoundMount.blockPower(immediatesourceentity, burst.power))", "16.0F"),
    ("far raw 18", "far", "com.yourname.radaraddon.munitions.AirDefenseHit.blockPower(world, immediatesourceentity, x, y, z, 18.0F)", "18.0F"),
    ("tierOf skips fleet", "hit", "AirDefenseTier.ofFleetId(round.id)", "AirDefenseTier.NONE"),
]


def load(rev):
    return {k: read(rev, v) for k, v in FILES.items()}


def report(res):
    bad = [m for c, m in res if not c]
    for m in bad:
        print("FAIL", m)
    return bad


def main():
    args = sys.argv[1:]
    rev = args[args.index("--rev") + 1] if "--rev" in args else None
    src = load(rev)
    if "--table" in args:
        d = run_java(src)
        print("| 弹种 | 档 | 原当量 | 对机血条 | 对船血条 旧→新 | 对船拆块当量 旧→新 | 拆块半径 旧→新 |")
        print("|---|---|---|---|---|---|---|")
        for label, kind, key, p in WEAPONS:
            airO, airN, shipO, shipN, sp, tier = d[key]
            print(f"| {label} | {tier} | {p:g} | {airN:.2f} | {shipO:.2f}→{shipN:.2f} | {p:g}→{sp:g} | {min(48, p*1.6):.1f}→{min(48, sp*1.6):.1f} |")
        return 0
    if "--mutants" in args:
        caught = 0
        for name, key, old, new in MUTANTS:
            m = dict(src)
            if old not in m[key]:
                print("MUTANT-SETUP-MISSING", name)
                continue
            m[key] = m[key].replace(old, new, 1)
            killed = any(not c for c, _ in checks(m))
            caught += killed
            print(("caught " if killed else "SURVIVED ") + name)
        print(f"{caught}/{len(MUTANTS)} mutants caught")
        return 0 if caught == len(MUTANTS) else 1
    res = checks(src)
    bad = report(res)
    print(f"{len(res) - len(bad)}/{len(res)} checks pass" + (f" (rev {rev})" if rev else ""))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
