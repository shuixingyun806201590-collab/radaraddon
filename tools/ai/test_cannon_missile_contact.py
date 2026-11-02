#!/usr/bin/env python3
"""User 11-02 (second player): "炮射导弹没有伤害". The client log has no server lines; the server log is still wanted.

Verified offline (CBC 5.8.2 jar, CFR): FuzedBigCannonProjectile.onImpact only detonates through
canDetonate(), which needs fuze.getItem() instanceof FuzeItem. CannonMissileProjectile never overrode it, its own
proximity fuse needs a radar lock (target_ship), and the guidance system's hull fuse waits the generic 25-tick arming.
So a cannon missile without a fuze item, or without a lock, or hitting a hull inside ~150 blocks, was an inert slug.
AbstractBigCannonProjectile.calculateBlockPenetration calls onImpact on every block contact (and onHitEntity on every
entity); a true return makes CBC remove the round.

Fix: built-in contact fuze (CannonMissileFuze, armed from missile_tick 2), a fired fuze item still wins.
Checks: wiring, the arming rule, a model of the old/new contact outcome, mutants. Compile/live NOT_RUN.
"""
import re, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
D = ROOT / "src/main/java/com/yourname/radaraddon/munitions/big_cannon"
fails = 0


def check(ok, what):
    global fails
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        fails += 1


def body(src, sig):
    i = src.find(sig)
    if i < 0:
        return ""
    j = src.find("\n    }\n", i)
    return src[i:j]


def rows(proj, fuze):
    imp = body(proj, "protected boolean onImpact(HitResult hitResult, AbstractCannonProjectile.ImpactResult impactResult,")
    return [
        ("@Override\n    protected boolean onImpact(HitResult hitResult, AbstractCannonProjectile.ImpactResult impactResult,\n"
         "                               ProjectileContext projectileContext) {" in proj,
         "projectile: overrides CBC onImpact(HitResult, ImpactResult, ProjectileContext)"),
        ("if (super.onImpact(hitResult, impactResult, projectileContext)) return true;" in imp,
         "projectile: a fuze item that fires still wins (CBC path first)"),
        ("if (level().isClientSide() || isRemoved() || hitResult == null) return false;" in imp,
         "projectile: server only, never twice"),
        ("if (!CannonMissileFuze.contactArmed(tick)) {" in imp and imp.index("contactArmed") < imp.index("detonate(at);"),
         "projectile: muzzle-exit tick does not detonate"),
        ("detonate(at);\n        return true;" in imp, "projectile: armed contact detonates and CBC removes the round"),
        ('getInt("missile_tick")' in imp, "projectile: arming reads the missile's own tick counter"),
        ("static final int CONTACT_ARM_TICKS = 2;" in fuze and "return missileTick >= CONTACT_ARM_TICKS;" in fuze,
         "fuze: armed from missile_tick 2 (tick 1 = muzzle exit)"),
        (re.search(r"^final class CannonMissileFuze \{", fuze, re.M) is not None, "fuze: top-level class"),
        ("import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;" in proj
         and "import rbasamoyai.createbigcannons.munitions.ProjectileContext;" in proj
         and "import net.minecraft.world.phys.HitResult;" in proj, "projectile: imports"),
    ]


def model(new, fuze_item_fires, missile_tick):
    """Outcome of one CBC contact: True = blast."""
    if fuze_item_fires:
        return True
    if not new:
        return False
    return missile_tick >= 2


proj = (D / "CannonMissileProjectile.java").read_text(encoding="utf-8")
fuze = (D / "CannonMissileFuze.java").read_text(encoding="utf-8")
for ok, what in rows(proj, fuze):
    check(ok, what)

detonate = body(proj, "protected void detonate(Position position)")
check("WeaponDestruction.beginTerminal(this" in detonate,
      "blast still goes through beginTerminal (ExplosionEvent.Start own-ship guard unchanged)")

check(model(False, False, 40) is False, "model: old rule, no fuze item -> inert slug (reproduces the report class)")
check(model(True, False, 40) is True, "model: new rule, no fuze item -> blast on contact")
check(model(True, True, 1) is True, "model: a fuze item that fires is unchanged")
check(model(True, False, 1) is False, "model: contact on the muzzle-exit tick does not blast")

mutants = {
    "no super first": ("if (super.onImpact(hitResult, impactResult, projectileContext)) return true;", "super.onImpact(hitResult, impactResult, projectileContext);"),
    "client too": ("if (level().isClientSide() || isRemoved() || hitResult == null) return false;", "if (hitResult == null) return false;"),
    "no arming": ("if (!CannonMissileFuze.contactArmed(tick)) {", "if (false) {"),
    "no removal": ("detonate(at);\n        return true;", "detonate(at);\n        return false;"),
}
for name, (a, b) in mutants.items():
    m = proj.replace(a, b, 1)
    check(m != proj and not all(ok for ok, _ in rows(m, fuze)), f"mutant caught: {name}")
m = fuze.replace("missileTick >= CONTACT_ARM_TICKS", "missileTick >= 0", 1)
check(m != fuze and not all(ok for ok, _ in rows(proj, m)), "mutant caught: armed at tick 0")

print(f"test_cannon_missile_contact: {'PASS' if not fails else 'FAIL'} ({fails} failed); compile/live NOT_RUN")
sys.exit(1 if fails else 0)
