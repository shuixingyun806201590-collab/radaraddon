#!/usr/bin/env python3
"""SOLDIER-4D1 equivalence check (card 4.1-1): the refactor changes no behaviour.

For each touched file: strip comments, imports and whitespace from the working-tree version and from the base version
(git show 52fbe4d6f:<file>), apply the card's reverse substitution table to the new text (new spelling -> old spelling),
split both into statements and diff them. Every statement that still differs must match a whitelisted, reasoned pattern.
The three blocks moved out of SoldierBrainGoal into SiegeGroup (sighted / soldierInLine / nearestPlayer) are compared
against the old blocks the same way. Prints "equivalent" or the differing statements; exit 1 on any unexplained difference.
Usage: python tools/ai/soldier/equiv_4d1.py [base]
Valid for the 4D1 head (bcb6d0b52) only: later cards change behaviour on purpose (SOLDIER-FIX1: referenceDistance, spawn, hearing),
so a later tree reports NOT EQUIVALENT by design."""
import difflib
import pathlib
import re
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parents[3]
BASE = sys.argv[1] if len(sys.argv) > 1 else "52fbe4d6f"
PKG = "src/main/java/com/yourname/radaraddon/campaign/soldier/"


def old(rel):
    return subprocess.run(["git", "show", f"{BASE}:{PKG}{rel}"], cwd=ROOT, capture_output=True, text=True, check=True).stdout


def new(rel):
    return (ROOT / PKG / rel).read_text(encoding="utf-8")


def norm(src):
    src = re.sub(r"/\*.*?\*/", " ", src, flags=re.S)
    src = re.sub(r"//[^\n]*", " ", src)
    src = "\n".join(l for l in src.splitlines() if not re.match(r"\s*(import|package)\s", l))
    src = src.replace("com.yourname.radaraddon.campaign.siege.SiegeSightings", "SiegeSightings")
    src = re.sub(r"\s+", " ", src)
    src = re.sub(r"\s*([(){};,<>=+\-*/%!&|?:.\[\]])\s*", r"\1", src)
    src = src.replace("@Override", "")
    return src


def stmts(src):
    return [p.strip() for p in re.split(r"(?<=[;{}])", src) if p.strip()]


def tight(t):
    t = re.sub(r"\s+", " ", t)
    return re.sub(r"\s*([(){};,<>=+\-*/%!&|?:.\[\]])\s*", r"\1", t)


def rev(text, table):
    for a, b in table:
        text = text.replace(tight(a), tight(b))
    return text


def compare(name, o, n, table, allow_old, allow_new):
    n = rev(n, table)
    a, b = stmts(o), stmts(n)
    bad = []
    for tag, i1, i2, j1, j2 in difflib.SequenceMatcher(None, a, b, autojunk=False).get_opcodes():
        if tag == "equal":
            continue
        for s in a[i1:i2]:
            if not any(re.search(p, s) for p in allow_old): bad.append(f"  - old: {s}")
        for s in b[j1:j2]:
            if not any(re.search(p, s) for p in allow_new): bad.append(f"  + new: {s}")
    print(f"{name}: {'equivalent' if not bad else f'{len(bad)} unexplained differences'}")
    for x in bad[:40]: print(x)
    return not bad


# ---- reverse substitution tables (new -> old), most specific first ----
GOAL = [
    ("body.group().aside(body)", "SiegeInfantry.aside(s)"),
    ("body.group().squad(body)", "SiegeInfantry.squad(s)"),
    ("body.group().searchSpot(body,now)", "SiegeInfantry.searchSpot(s,now)"),
    ("body.group().visited(body)", "SiegeInfantry.visited(s)"),
    ("body.group().searchOf(body)", "SiegeInfantry.searchOf(s.town())"),
    ("body.group().relocate(l,body)", "SiegeInfantry.relocate(l,s)"),
    ("body.group().friendInLine(body,", "soldierInLine("),
    ("body.group().referenceDistance(body,l)", "nearestPlayer(l)"),
    ("body.group().mates(body)", "SiegeInfantry.of(s.town())"),
    ("SoldierBody mate=", "SiegeSoldier mate="),
    ("private SoldierBody nearestMate(", "private SiegeSoldier nearestMate("),
    ("SoldierBody best=null", "SiegeSoldier best=null"),
    ("for(SoldierBody o:", "for(SiegeSoldier o:"),
    ("o==body", "o==s"),
    ("o.mob().", "o."),
    ("o.squad()!=body.squad()", "o.squad!=s.squad"),
    ("o.member()", "o.member"),
    ("body.kind()", "s.kind()"), ("body.member()", "s.member"), ("body.goalX()", "s.goalX"), ("body.goalZ()", "s.goalZ"),
    ("body.hasGoal()", "s.hasGoal"), ("body.recentlyHurt()", "s.recentlyHurt()"), ("body.hitDirectlySince(", "s.hitDirectlySince("),
    ("body.shout(", "s.shout("), ("body.setSoldierPose(", "s.setSoldierPose("),
    ("SoldierFire.seek(l,body,", "SoldierFire.seek(l,s,"), ("SoldierFire.launch(l,body,", "SoldierFire.launch(l,s,"),
    ("SoldierFire.rocket(l,body,", "SoldierFire.rocket(l,s,"), ("SoldierFire.shoot(l,body,", "SoldierFire.shoot(l,s,"),
]
# whitelisted, with the reason
GOAL_OLD = [
    r"^private final SiegeSoldier s;$",                     # field: now SoldierBody body + PathfinderMob s
    r"^public SoldierBrainGoal\(SiegeSoldier s\)\{$", r"^this\.s=s;$",   # constructor
    r"^return s\.isAlive\(\)&&!s\.level\(\)\.isClientSide;$",   # canUse: + group().mayThink (default true)
]
GOAL_NEW = [
    r"^private final SoldierBody body;$", r"^private final net\.minecraft\.world\.entity\.PathfinderMob s;$",
    r"^public SoldierBrainGoal\(SoldierBody body\)\{$", r"^this\.body=body;$", r"^this\.s=body\.mob\(\);$",
    r"^return s\.isAlive\(\)&&!s\.level\(\)\.isClientSide&&body\.group\(\)\.mayThink\(body\);$",
]
FIRE = [
    ("SoldierBody soldier", "SiegeSoldier s"), ("muzzle(soldier,", "muzzle(s,"), ("shoot(l,soldier,", "shoot(l,s,"),
    ("SoldierMusket.fire(l,soldier,", "SoldierMusket.fire(l,s,"), ("SoldierDamage.source(l,soldier)", "SoldierDamage.source(l,s)"),
    ("soldier.kind()", "s.kind()"), ("var s=soldier.mob();", ""),
    ('if(soldier.stamp()!=0)arrow.getPersistentData().putLong("CampaignSource",soldier.stamp());', 'arrow.getPersistentData().putLong("CampaignSource",SOURCE-Math.max(0,s.town()));'),
    ('if(soldier.stamp()!=0)r.getPersistentData().putLong("CampaignSource",soldier.stamp());', 'r.getPersistentData().putLong("CampaignSource",SOURCE-Math.max(0,s.town()));'),
]
FIRE_OLD = [r"^static final long SOURCE=-870000L;$"]            # moved to SoldierSide.SOURCE (same value, test 4d1); unused here now
FIRE_NEW = []
MUSKET = [("SoldierBody soldier", "SiegeSoldier s"), ("var s=soldier.mob();", ""),
          ('if(soldier.stamp()!=0)b.getPersistentData().putLong("CampaignSource",soldier.stamp());', 'b.getPersistentData().putLong("CampaignSource",SoldierFire.SOURCE-Math.max(0,s.town()));')]
DAMAGE = [("SoldierBody soldier", "SiegeSoldier s"), ("var s=soldier.mob();", "")]
# attack filter: SiegeSoldier <=> SoldierBody with side ENEMY (its only implementer); whole statements, anchored (review 1b)
DAMAGE_OLD = ["^" + re.escape("if(isShot(d)||!(d.getEntity()instanceof SiegeSoldier s)||FarCoordEntityGuard.isForgeFakePlayer(p))return;") + "$"]
DAMAGE_NEW = ["^" + re.escape("if(isShot(d)||!(d.getEntity()instanceof SoldierBody s)||s.side()!=SoldierSide.ENEMY||FarCoordEntityGuard.isForgeFakePlayer(p))return;") + "$"]
THREAT = [("Collection<? extends SoldierBody>members", "Collection<SiegeSoldier>members"), ("SoldierBody lead=null", "SiegeSoldier lead=null"),
          ("for(SoldierBody s:members)", "for(SiegeSoldier s:members)"), ("s.mob().isAlive()", "s.isAlive()"), ("s.member()", "s.member"),
          ("lead.member()", "lead.member"), ("lead.mob().", "lead.")]
# own(): SoldierSide.own(ENEMY, ...) = baseline (truth table); whole statements, anchored (review 1b)
THREAT_OLD = ["^" + re.escape('return e!=null&&SoldierThreats.ownSource(e instanceof SiegeSoldier,e.getPersistentData().contains("CampaignSource"));') + "$"]
THREAT_NEW = ["^" + re.escape('return e!=null&&SoldierSide.own(SoldierSide.ENEMY,e instanceof SoldierBody b?b.side():SoldierSide.NONE,e.getPersistentData().contains("CampaignSource"));') + "$"]
INF = [("java.util.Collection<? extends SoldierBody>members,SoldierBody who", "java.util.Collection<SiegeSoldier>members,SiegeSoldier who"),
       ("for(SoldierBody s:members)if(s.mob().isAlive()&&(who==null||s.member()<who.member()))", "for(SiegeSoldier s:members)if(s.isAlive()&&(who==null||s.member<who.member))")]
SOLDIER = [("extends PathfinderMob implements SoldierBody{", "extends PathfinderMob{")]
SOLDIER_OLD = [r"^void setSoldierPose\(int pose\)\{$", r"^void shout\(int line,long now\)\{$", r"^boolean hitDirectlySince\(int ticks\)\{$",
               r"^boolean recentlyHurt\(\)\{$",                     # made public (interface)
               r"^if\(source\.getEntity\(\)instanceof SiegeSoldier\)return true;$",
               r"^return direct!=null&&\(direct instanceof SiegeSoldier\|\|direct\.getPersistentData\(\)\.contains\(\"CampaignSource\"\)\);$"]
SOLDIER_NEW = [r"^public void setSoldierPose\(int pose\)\{$", r"^public void shout\(int line,long now\)\{$", r"^public boolean hitDirectlySince\(int ticks\)\{$",
               r"^public boolean recentlyHurt\(\)\{$",
               # friendly(): SoldierSide.immune(ENEMY, ...) = baseline (truth table, 4d1)
               r"^int from=source\.getEntity\(\)instanceof SoldierBody b\?b\.side\(\):direct instanceof SoldierBody d\?d\.side\(\):SoldierSide\.NONE;$",
               r"^boolean stamped=direct!=null&&direct\.getPersistentData\(\)\.contains\(\"CampaignSource\"\);$",
               r"^return SoldierSide\.immune\(SoldierSide\.ENEMY,from,stamped\);$"]


def cut_old_goal(o):
    """Old SoldierBrainGoal: the sighted block becomes a marker; soldierInLine / nearestPlayer are taken out (moved)."""
    i = o.index("if(person!=null&&aim!=null)SiegeInfantry.sighted(s,aim.x,aim.z,l.getGameTime());")
    j = o.index("SiegeInfantry.visited(s);", i)
    sighted = o[i:j]
    o = o[:i] + "__SIGHTED__;" + o[j:]
    blocks = {}
    for name in ("private boolean soldierInLine(", "private double nearestPlayer("):
        a = o.index(name)
        depth, k = 0, o.index("{", a)
        while True:
            depth += {"{": 1, "}": -1}.get(o[k], 0)
            k += 1
            if depth == 0: break
        blocks[name] = o[a:k]
        o = o[:a] + o[k:]
    return o, sighted, blocks


def method(src, sig):
    a = src.index(sig)
    depth, k = 0, src.index("{", a)
    b0 = k
    while True:
        depth += {"{": 1, "}": -1}.get(src[k], 0)
        k += 1
        if depth == 0: break
    return src[b0 + 1:k - 1]


# SiegeSoldier's SoldierBody getters: each method whole, name paired with its body (review 1a); removed before the diff
GETTERS = ["public PathfinderMob mob(){return this;}", "public int side(){return SoldierSide.ENEMY;}", "public int squad(){return squad;}",
           "public int member(){return member;}", "public boolean hasGoal(){return hasGoal;}", "public double goalX(){return goalX;}",
           "public double goalZ(){return goalZ;}", "public long stamp(){return SoldierSide.stamp(SoldierSide.ENEMY,town);}",
           "public SoldierGroup group(){return SiegeGroup.INSTANCE;}"]
# moved blocks: exact signatures, old and new (review 1c) - parameter names and order are part of the equivalence
SIGS_OLD = ["private boolean soldierInLine(Vec3 eye,Vec3 aim){", "private double nearestPlayer(ServerLevel l){"]
SIGS_NEW = ["public void sighted(SoldierBody b,Vec3 aim,UUID person,long ship,ServerLevel l,long now){",
            "public boolean friendInLine(SoldierBody b,Vec3 eye,Vec3 aim){", "public double referenceDistance(SoldierBody b,ServerLevel l){"]
CALLS_NEW = ["body.group().referenceDistance(body,l)", "body.group().friendInLine(body,eye,aim)",
             "body.group().friendInLine(body,s.getEyePosition(),lastSeen)", "if(aim!=null)body.group().sighted(body,aim,person,ship,l,l.getGameTime());"]
# SiegeGroup forwarders, each the whole method (review: G3 caught here as well as by the contract test)
FORWARDS = ["public SoldierSquad squad(SoldierBody b){return SiegeInfantry.squad(of(b));}",
            "public Collection<?extends SoldierBody>mates(SoldierBody b){return SiegeInfantry.of(of(b).town());}",
            "public double[]aside(SoldierBody b){return SiegeInfantry.aside(of(b));}",
            "public Vec3 searchSpot(SoldierBody b,long now){return SiegeInfantry.searchSpot(of(b),now);}",
            "public void visited(SoldierBody b){SiegeInfantry.visited(of(b));}",
            "public SoldierSearch searchOf(SoldierBody b){return SiegeInfantry.searchOf(of(b).town());}",
            "public boolean relocate(ServerLevel l,SoldierBody b){return SiegeInfantry.relocate(l,of(b));}",
            "private static SiegeSoldier of(SoldierBody b){return(SiegeSoldier)b;}"]
CALLS_OLD = ["nearestPlayer(l)", "soldierInLine(eye,aim)", "soldierInLine(s.getEyePosition(),lastSeen)"]


def fixed(name, ok, why):
    print(f"{name}: {'ok' if ok else 'FAILED - ' + why}")
    return ok


def main():
    ok = True
    sold = norm(new("SiegeSoldier.java"))
    for g in GETTERS:
        ok &= fixed("getter " + g.split("(")[0].split()[-1], sold.count(g) == 1, "expected exactly: " + g)
        sold = sold.replace(g, "")
    grp_raw, iface = norm(new("SiegeGroup.java")), norm(new("SoldierGroup.java"))
    ok &= fixed("mayThink default true, overridden nowhere (review 1d)",
                "default boolean mayThink(SoldierBody b){return true;}" in iface and "mayThink" not in grp_raw and "mayThink" not in norm(new("SiegeSoldier.java")), "SoldierGroup.mayThink must be return true; and not overridden")
    for sig in SIGS_NEW: ok &= fixed("signature " + sig[:40], sig in grp_raw, "expected " + sig)
    for f in FORWARDS: ok &= fixed("forward " + f[:45], f in grp_raw, "expected exactly " + f)
    o_goal_raw, n_goal_raw = norm(old("SoldierBrainGoal.java")), norm(new("SoldierBrainGoal.java"))
    for sig in SIGS_OLD: ok &= fixed("old signature " + sig[:40], sig in o_goal_raw, "base changed?")
    for c in CALLS_NEW: ok &= fixed("call " + c[:50], c in n_goal_raw, "argument order / call missing")
    for c in CALLS_OLD: ok &= fixed("old call " + c[:40], c in o_goal_raw, "base changed?")
    o_goal, o_sighted, o_blocks = cut_old_goal(norm(old("SoldierBrainGoal.java")))
    n_goal = norm(new("SoldierBrainGoal.java")).replace("if(aim!=null)body.group().sighted(body,aim,person,ship,l,l.getGameTime());", "__SIGHTED__;")
    # the sighted marker is not whitelisted: exactly one on each side, so the diff pins its place (review r2 R2-1)
    ok &= fixed("sighted call once, in the old block's place", o_goal.count("__SIGHTED__;") == 1 and n_goal.count("__SIGHTED__;") == 1
                and n_goal_raw.count("group().sighted(") == 1, "sighted must be called exactly once where the old block was")
    ok &= compare("SoldierBrainGoal", o_goal, n_goal, GOAL, GOAL_OLD, GOAL_NEW)
    # moved blocks vs SiegeGroup
    grp = norm(new("SiegeGroup.java"))
    g_sighted = method(grp, "public void sighted(").replace("SiegeSoldier s=of(b);", "").replace(",now)", ",l.getGameTime())").replace(",now,", ",l.getGameTime(),")   # the caller passes now = l.getGameTime()
    ok &= compare("moved: sighted", o_sighted, g_sighted, [], [], [])
    g_line = method(grp, "public boolean friendInLine(").replace("SiegeSoldier s=of(b);", "")
    ok &= compare("moved: soldierInLine", method(o_blocks["private boolean soldierInLine("], "soldierInLine("), g_line, [], [], [])
    g_ref = method(grp, "public double referenceDistance(").replace("SiegeSoldier s=of(b);", "")
    ok &= compare("moved: nearestPlayer", method(o_blocks["private double nearestPlayer("], "nearestPlayer("), g_ref, [], [], [])
    ok &= compare("SoldierFire", norm(old("SoldierFire.java")), norm(new("SoldierFire.java")), FIRE, FIRE_OLD, FIRE_NEW)
    ok &= compare("SoldierMusket", norm(old("SoldierMusket.java")), norm(new("SoldierMusket.java")), MUSKET, [], [])
    ok &= compare("SoldierDamage", norm(old("SoldierDamage.java")), norm(new("SoldierDamage.java")), DAMAGE, DAMAGE_OLD, DAMAGE_NEW)
    ok &= compare("SoldierThreatEvents", norm(old("SoldierThreatEvents.java")), norm(new("SoldierThreatEvents.java")), THREAT, THREAT_OLD, THREAT_NEW)
    ok &= compare("SiegeInfantry", norm(old("SiegeInfantry.java")), norm(new("SiegeInfantry.java")), INF, [], [])
    ok &= compare("SiegeSoldier", norm(old("SiegeSoldier.java")), sold, SOLDIER, SOLDIER_OLD, SOLDIER_NEW)
    print("EQUIVALENT" if ok else "NOT EQUIVALENT")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
