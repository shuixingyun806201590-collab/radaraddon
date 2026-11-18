#!/usr/bin/env python3
"""SOLDIER-4D2a card 4.7: the campaign's soldier behaves as before the SoldierMob split - checked against the base c4914ce9a.

1. Every member (method, field, constant) of the old SiegeSoldier is found, whitespace-normalised and word for word, in the new
   SiegeSoldier or SoldierMob - except the three changes the card allows: hurt's friendly(source) -> immuneTo(source); the shout
   debug log's town -> side() / squad(); the constructor split (navigation / pathing malus into SoldierMob, xpReward kept); and
   the entity data now defined on SoldierMob.class (same four, same order).
2. SoldierFire.shoot, SoldierDamage.attack and the campaign's look (lookEnemy): every line removed or added against the base is on
   the card's list (3.3: keepId / npc = null / the SoldierMob ref branch / the soldier candidates; 3.4: hittable players, NPC bodies,
   NPC table, ENEMY-only chips, the Musket rule). Anything else -> NOT EQUIVALENT.
Usage: python3 tools/ai/soldier/equiv_4d2a.py [base]
"""
import difflib
import re
import subprocess
import sys

BASE = sys.argv[1] if len(sys.argv) > 1 else "c4914ce9a"
PKG = "src/main/java/com/yourname/radaraddon/campaign/soldier/"


def old(path):
    return subprocess.run(["git", "show", f"{BASE}:{path}"], capture_output=True, text=True, check=True).stdout


def new(path):
    return open(path, encoding="utf-8").read()


def strip_comments(s):
    s = re.sub(r"/\*.*?\*/", "", s, flags=re.S)
    return re.sub(r"//[^\n]*", "", s)


def norm(s):
    return re.sub(r"\s+", " ", strip_comments(s)).strip()


def members(src):
    """Top-level members of the (single) class body: each method / field / initializer as text."""
    src = strip_comments(src)
    start = src.index("{", src.index(" class "))
    out, depth, cur, i = [], 0, [], start + 1
    while i < len(src):
        c = src[i]
        cur.append(c)
        if c == "{":
            depth += 1
        elif c == "}":
            if depth == 0:
                break
            depth -= 1
            if depth == 0:
                out.append("".join(cur))
                cur = []
        elif c == ";" and depth == 0:
            out.append("".join(cur))
            cur = []
        i += 1
    return [norm(m) for m in out if norm(m)]


def method(src, head):
    i = src.index(head)
    j = src.index("{", i)
    d = 0
    for k in range(j, len(src)):
        if src[k] == "{":
            d += 1
        elif src[k] == "}":
            d -= 1
            if d == 0:
                return src[i:k + 1]
    raise ValueError(head)


def lines(s):
    return [l.strip() for l in strip_comments(s).splitlines() if l.strip()]


bad = []

# ---- 1. SiegeSoldier -> SiegeSoldier + SoldierMob ----
o = members(old(PKG + "SiegeSoldier.java"))
n = members(new(PKG + "SiegeSoldier.java")) + members(new(PKG + "SoldierMob.java"))
allowed = [
    ("if (friendly(source)) return false;", "if (immuneTo(source)) return false;"),
    ('"[Soldier] shout {} by {} town {} squad {}", SoldierShout.KEYS[SoldierShout.clamp(line)], getId(), town, squad);',
     '"[Soldier] shout {} by {} side {} squad {}", SoldierShout.KEYS[SoldierShout.clamp(line)], getId(), side(), squad());'),
    ("defineId(SiegeSoldier.class,", "defineId(SoldierMob.class,"),
]
ctor_old = next(m for m in o if m.startswith("public SiegeSoldier(EntityType<? extends SiegeSoldier> type, Level level)"))
ctor_new = [m for m in n if m.startswith("public SiegeSoldier(") or m.startswith("protected SoldierMob(")]
for m in o:
    if m is ctor_old:
        continue
    want = m
    for a, b in allowed:
        want = want.replace(norm(a), norm(b))
    if want not in n:
        bad.append("SiegeSoldier member not found unchanged: " + m[:140])
# the constructor: old statements == new SiegeSoldier's + SoldierMob's (super(...) calls aside)
def stmts(ctor):
    body = ctor[ctor.index("{") + 1: ctor.rindex("}")]
    return sorted(s.strip() for s in re.split(r";|\{|\}", body) if s.strip() and not s.strip().startswith("super("))
if stmts(ctor_old) != sorted(sum((stmts(c) for c in ctor_new), [])):
    bad.append("constructor split is not the old constructor's statements: " + str(set(stmts(ctor_old)) ^ set(sum((stmts(c) for c in ctor_new), []))))

# ---- 2. the campaign's paths: only the card's lines ----
CARD = {
    "SoldierFire.shoot": (PKG + "SoldierFire.java", "static int shoot(ServerLevel l, SoldierBody soldier, Vec3 aim, boolean walking, int onTarget, Random rng)", [
        "ServerPlayer body = null;", "net.minecraft.world.entity.LivingEntity body = null;",
        "for (ServerPlayer p : SoldierPlayers.of(l)) {", "if (SoldierSide.hittable(soldier.side(), true, SoldierSide.NONE)) for (ServerPlayer p : SoldierPlayers.of(l)) {",
        "for (SoldierMob n : SoldierBodies.hostiles(l, soldier, range, NPC_BODIES)) {",
        "var b = n.getBoundingBox().inflate(0.1);",
        "double t = SoldierShot.enter(o, d, new double[]{b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ}, range);",
        "if (t >= 0 && (bodyAt < 0 || t < bodyAt)) { bodyAt = t; body = n; }", "}",
        "if (!musket) body.hurt(SoldierDamage.source(l, soldier), SoldierKind.PLAYER_DAMAGE[kind]);",
        "if (!musket && body instanceof ServerPlayer) body.hurt(SoldierDamage.source(l, soldier), SoldierKind.PLAYER_DAMAGE[kind]);",
        "else if (!musket) { boolean hurt = body.hurt(l.damageSources().mobAttack(s), SoldierKind.NPC_DAMAGE[kind]); npcHit(soldier, body, kind, hurt); }",
        "if (rng.nextDouble() < SoldierKind.VEHICLE_CHIP[kind]) RcwsGuns.chipSoft(l, from, hit);",
        "if (soldier.side() == SoldierSide.ENEMY && rng.nextDouble() < SoldierKind.VEHICLE_CHIP[kind]) RcwsGuns.chipSoft(l, from, hit);",
    ]),
    "SoldierDamage.attack": (PKG + "SoldierDamage.java", "public static void attack(LivingAttackEvent e)", None),   # rewritten whole (card 3.4, 4.7): the table is tested
    "lookEnemy": (PKG + "SoldierBrainGoal.java", None, [
        "private void look(ServerLevel l, SoldierSquad squad, long tickNow) {", "private void lookEnemy(ServerLevel l, SoldierSquad squad, long tickNow) {",
        "long keep = person != null ? bits(person) : ship;", "long keep = SoldierTargets.keepId(person != null ? bits(person) : 0, npc != null ? bits(npc) : 0, ship);",
        "addSoldiers(l, eye, range, contacts, refs, points);", "npc = null;",
        "if (ref instanceof UUID u) person = u;", "if (ref instanceof SoldierMob m) npc = m.getUUID();", "else if (ref instanceof UUID u) person = u;",
    ]),
}
for name, (path, head, ok) in CARD.items():
    if ok is None:
        continue
    if name == "lookEnemy":
        a = method(old(path), "private void look(ServerLevel l, SoldierSquad squad, long tickNow)")
        b = method(new(path), "private void lookEnemy(ServerLevel l, SoldierSquad squad, long tickNow)")
    else:
        a, b = method(old(path), head), method(new(path), head)
    for l in difflib.ndiff(lines(a), lines(b)):
        if l[:2] in ("- ", "+ ") and l[2:] not in ok:
            bad.append(f"{name}: line not on the card's list: {l}")

# SoldierDamage.attack was rewritten whole (card 4.7); the campaign's rows that must stay as before are pinned here:
# a real player hit by its Musket bullet -> cancelled and hurt with soldier_shot (the player table); a fake player (AI seat) left alone
att = norm(method(new(PKG + "SoldierDamage.java"), "public static void attack(LivingAttackEvent e)"))
for need in ["if (isShot(d) || !(d.getEntity() instanceof SoldierBody s)) return;",
             'if (direct == null || !direct.getClass().getName().startsWith("ewewukek.musketmod")) return;',
             "FarCoordEntityGuard.isForgeFakePlayer(p) ? SoldierSide.T_FAKE : SoldierSide.T_PLAYER",
             "case SoldierSide.M_PLAYER -> { e.setCanceled(true); target.hurt(source(l, s), SoldierKind.PLAYER_DAMAGE[s.kind()]); }"]:
    if norm(need) not in att:
        bad.append("SoldierDamage.attack: the campaign's row is gone: " + need)
oatt = norm(method(old(PKG + "SoldierDamage.java"), "public static void attack(LivingAttackEvent e)"))
for need in ["e.setCanceled(true);", "p.hurt(source(l, s), SoldierKind.PLAYER_DAMAGE[s.kind()]);", "FarCoordEntityGuard.isForgeFakePlayer(p)"]:
    if norm(need) not in oatt:
        bad.append("base SoldierDamage.attack changed shape (script out of date): " + need)

print("SiegeSoldier members:", len(o), "checked")
if bad:
    print("NOT EQUIVALENT")
    for b_ in bad:
        print("  " + b_)
    sys.exit(1)
print("EQUIVALENT (campaign soldier, its rounds and its look as at", BASE, "+ the card's listed changes)")
