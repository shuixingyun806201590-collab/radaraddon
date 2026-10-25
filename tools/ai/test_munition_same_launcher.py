"""MX-1 (user 10-25: "玩家火箭巢的互炸也一起修了吧 而且不止这一个弹 几乎所有的弹都这样 都修了").

A munition never sets off another from its own launcher (same launch ship, else same owner), on every path one munition can set off
another: a blast's airburst (WeaponDestructionService.secondary, Forge explosions, CBC explosions), the shell-segment sweep, and direct
collisions (any Projectile, our arrow munition hook, CBC shells). Munitions from other launchers are struck exactly as before.
Static wiring checks (the paths need a live Minecraft level; runtime is for Grok).
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
PASS = FAIL = 0


def check(ok, what):
    global PASS, FAIL
    PASS, FAIL = PASS + bool(ok), FAIL + (not ok)
    print(("PASS " if ok else "FAIL ") + what)


air = (SRC / "combat/MunitionAirburst.java").read_text(encoding="utf-8")
body = lambda name: air[air.index(name):air.index("\n    }\n", air.index(name))]
same = body("public static boolean sameLauncher(@Nullable Entity e, long launchShip, @Nullable UUID owner)")
check("launchShip > 0 && ShipDamageEvents.launchShipOf(e) == launchShip" in same and "owner != null && owner.equals(ownerOf(e))" in same
      and "launchShip <= 0 && owner == null) return false" in same,
      "same launcher = same launch ship (host ship / launch_ship), else same owner; unknown never matches")
check("sameLauncher(b, ShipDamageEvents.launchShipOf(a), ownerOf(a))" in air and "a != b" in air, "pairwise form for collisions and sweeps")
blast = body("private static void applyBlast(")
check(blast.index("if (sameLauncher(e, launchShip, owner)) return;") < blast.index("applyHits(e, hits, true);"),
      "a blast skips its own launcher's munitions before any damage")
check("onBlast(sl, epicenter, radius, exploder, ShipDamageEvents.launchShipOf(exploder), shooterOf(exploder));" in air,
      "Forge / CBC explosions (4-argument onBlast) read the launcher off the exploder")
check("NBT_GA_ROCKET" not in air and "sameSalvo" not in air, "no ground-attack-only tag left: one rule for every munition")
wds = (SRC / "destruction/WeaponDestructionService.java").read_text(encoding="utf-8")
check("Long launch=LAUNCH.get(job.request.id());" in wds and "source,launch==null?0L:launch,job.request.owner());" in wds,
      "destruction-service blasts pass the round's launch ship and owner, recorded while the round still existed")
check("if (!canBeStruck(m) || m == shell || sameLauncher(shell, m)) return false;" in air, "shell-segment sweep skips own-launcher munitions")
mx = (SRC / "mixin/MixinProjectileSameLauncher.java").read_text(encoding="utf-8")
check("@Mixin(Projectile.class)" in mx and '"canHitEntity", "m_5603_"' in mx and "cir.setReturnValue(false)" in mx
      and "MunitionAirburst.isVulnerableMunition(target)" in mx and "isClientSide()" in mx,
      "any projectile: canHitEntity refuses a munition from its own launcher (server side)")
cfg = (ROOT / "src/main/resources/mixins.radaraddon.json").read_text(encoding="utf-8")
check('"MixinProjectileSameLauncher"' in cfg, "the mixin is registered")
arrow = (SRC / "mixin/MixinAbstractArrowMunitionLife.java").read_text(encoding="utf-8")
hit = arrow[arrow.index("private void radar$hitOtherMunition("):]
check(hit.index("if (MunitionAirburst.sameLauncher(self, target)) return;") < hit.index("MunitionAirburst.detonate(target);"),
      "our arrow munition hook does not detonate its own salvo")
cbc = (SRC / "mixin/cbc/MixinAbstractCannonProjectileMunition.java").read_text(encoding="utf-8")
check('burst.getMethod("sameLauncher", Entity.class, Entity.class)' in cbc and "cir.setReturnValue(!own);" in cbc
      and cbc.count("radar$sameLauncher.invoke(null,") == 2 and "import com.yourname" not in cbc,
      "CBC shells: no own-launcher hits (reflection only, no hard reference into the woven CBC class)")
for f in ("bread/entity/EarthpenetratorbombtansheEntity.java", "bread/entity/FarrocketwpsubtansheEntity.java",
          "munitions/big_cannon/NavalLandingPodProjectile.java"):
    t = (SRC / f).read_text(encoding="utf-8")
    m = t[t.index("canHitEntity("):]
    check("return super.canHitEntity(" in m[:800], f"{Path(f).name} overrides canHitEntity but still reaches Projectile's (mixin applies)")
rk = (SRC / "bread/entity/RocketstanshewuEntity.java").read_text(encoding="utf-8")
check("canHitEntity" not in rk, "pod rockets use the general rule (no rocket-only override)")
print(f"{'PASS' if FAIL == 0 else 'FAIL'} munition_same_launcher {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
