"""CBC (and add-on) shells vs campaign nodes (10-20).

Before: HE only hurt a component whose block landed in toBlow (flat 60); AP/solid shot and autocannon
erased the component's block (whole component dead, nobody credited); CBC rounds carry no owner; the
strike-zone radius reader read CBC's ShellExplosion as radius 0 (size lives on the parent class).
Source contracts only (the hits need CBC in a running server).
Run: python tools/ai/test_campaign_cbc_damage.py
"""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def rd(rel):
    return (J / rel).read_text(encoding="utf-8")


prot = rd("campaign/CampaignProtection.java")
hits = rd("campaign/CampaignCbcHits.java")
big = rd("mixin/cbc/MixinAbstractBigCannonProjectile.java")
auto = rd("mixin/cbc/MixinAbstractAutocannonProjectile.java")
hooks = rd("strike/CbcExplosionHooks.java")
szo = rd("strike/StrikeZoneOps.java")
combat = rd("campaign/CampaignCombat.java")
events = rd("campaign/CampaignEvents.java")

# 1. explosions: distance-based, not only toBlow; blocks stay protected
check("explosion(l,e.getExplosion(),e.getAffectedBlocks())" in prot, "Detonate routes through the shared explosion handler")
check("blocks.removeIf(p->{if(CampaignFront.palletAt(l,p))return true;CampaignUnit u=CampaignBases.at(l,p)" in prot, "component blocks (and the stronghold pallet) are still removed from toBlow")
check("double dist=direct.contains(u)?0:CampaignCollision.distance(u,at);if(dist>reach)continue;" in prot, "components near the blast are hit even if their block is blast-proof / CBC grief is off")
check("double base=Math.max(20,Math.min(150,15*r)),reach=2*r;" in prot and "dist<=r?base:base*(2-dist/r)" in prot, "damage scales with radius (TNT r4 = old 60) and falls off to 2r")
check("if(r<.5f)r=4;" in prot, "unreadable radius counts as TNT, never zero")
check("if(owner==null)owner=CampaignCombat.owner(ex.getIndirectSourceEntity());" in prot, "indirect source credited")
check("static double distance(CampaignUnit u,Vec3 at)" in rd("campaign/CampaignCollision.java"), "distance to component bounds")
# 2. CBC without Detonate: fallback
fb = hooks.split("public static void afterExplodeCalculated")[1].split("public static void afterHandled")[0]
check("if (!fallback) return;" in fb and fb.index("if (!fallback) return;") < fb.index("CampaignProtection.explosion(sl, explosion, explosion.getToBlow())"),
      "fallback only when CBC skipped Detonate (no double damage)")
# 3. radius reader walks the class chain
er = szo.split("public static float explosionRadius(Explosion explosion)")[1].split("\n\t}\n")[0]
check("c = c.getSuperclass()" in er and '"size", "radius", "f_46017_"' in er and "c.getDeclaredField(name)" in er, "radius found on CustomExplosion.Impl.size and vanilla f_46017_")
check("private static float explosionRadius" not in szo, "old exact-class reader removed")
# 4. kinetic hits
check("radar$campaignKinetic(self, blockHitResult.getBlockPos(), true)" in big and "KinematicOutcome.STOP, true" in big, "big cannon: campaign block stops the round")
check(big.index("radar$campaignKinetic(self") < big.index("if (!state.is(RadarAddonMod.AMMO_MAGAZINE.get())) return;"), "big cannon: campaign check runs before the magazine early-return")
check("if (isExplosiveShell(self)) tryDetonateAt(self, blockHitResult.getLocation());" in big.split("radar$campaignKinetic(self")[1][:600], "big cannon HE still detonates on the component")
check("endBigShellContact()" in big.split("radar$campaignKinetic(self")[1][:700], "big shell contact gate is closed when cancelling")
check("radar$campaignKinetic(self, blockHitResult.getBlockPos(), false)" in auto and "leaveOurFx(self)" in auto.split("radar$campaignKinetic(self")[1][:400], "autocannon: stops, fx gate balanced")
for name, src in (("big", big), ("auto", auto)):
    check('Class.forName("com.yourname.radaraddon.campaign.CampaignCbcHits", true, cl)' in src and "import com.yourname.radaraddon.campaign" not in src,
          f"{name}: reflective call, no hard reference into the campaign")
check("CampaignBases.at(l,pos);if(u==null)return false;" in hits, "non-campaign blocks: CBC behaves as before")
check("BIG_MIN=40,BIG_MAX=160" in hits and "AUTO_MIN=3,AUTO_MAX=15" in hits, "kinetic damage bounds")
check('(projectile.getUUID()+":cbc:"+u.id)' in hits, "one kinetic settlement per round and component")
# 5. attribution
check('"rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile"' in hits and "k=k.getSuperclass()" in hits, "any CBC / add-on round recognised by class chain")
check("CampaignIntel.playerShip(p)==id" in hits and "CREW_RANGE=48" in hits, "shooter = player on the firing ship, else nearest crew")
check("e.loadedFromDisk()" in events and "CampaignCbcHits.stamp(l,e.getEntity())" in events, "stamped once at firing")
check("hasUUID(CampaignCbcHits.SHOOTER)" in combat, "CampaignCombat.owner reads the stamp")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} campaign_cbc_damage {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
