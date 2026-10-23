"""TAOV pool hook vs campaign teardown and weapon kills (log 10-22): guards on the real sources."""
import pathlib
import sys

J = pathlib.Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
FAILS = []


def check(ok, why):
    print(("PASS " if ok else "FAIL ") + why)
    if not ok:
        FAILS.append(why)


bodies = (J / "campaign/CampaignBodies.java").read_text(encoding="utf-8")
combat = (J / "campaign/CampaignCombat.java").read_text(encoding="utf-8")
virt = bodies.split("private static boolean virtualize(")[1].split("private static void lease(")[0]
check("TEARDOWN.add(old);try{AiCombatMass.discardAi(l,old);VS2ShipOps.deleteShipById(l,old);}finally{TEARDOWN.remove(old);}" in virt,
      "virtualize marks its own discard as teardown (no fake 'TAOV pooled', no LIVE with ship 0)")
hook = bodies.split("public static boolean blocksPoolDiscard(long id){")[1].split("public static boolean member(")[0]
flush = hook.find("ShipDamageEvents.flush(l)")
check(flush > 0 and flush < hook.find("POOLED.add(id)") and flush < hook.find("u.alive()"),
      "pool hook settles pending weapon damage before judging the unit")
check("DISCARDING.add(id);try{" in hook and "finally{DISCARDING.remove(id);}" in hook, "hull marked as being discarded while the ledger flushes")
check("if(u.hp<=0){CampaignRewards.destroyed(l,d,u);CampaignCookoff.start(l,u);if(u.shipId>0&&!CampaignBodies.discarding(u.shipId)&&!CampaignWreck.start(l,d,u)){" in combat,
      "a kill settled inside TAOV's discard does not discard/delete the same hull again")
check("if(u.destroyed&&VsPhysics.shipById(l,u.shipId)!=null){AiCombatMass.discardAi(l,u.shipId);VS2ShipOps.deleteShipById(l,u.shipId);}" in bodies,
      "the next schedule tick removes a dead unit's leftover hull")
# every campaign discard path is wrapped
check(bodies.count("TEARDOWN.add(") >= 2 and "CampaignBodies.TEARDOWN.add(id);" in (J / "campaign/CampaignShell.java").read_text(encoding="utf-8"),
      "reconcile, virtualize and shell teardown all use TEARDOWN")
print(("FAILED: " + "; ".join(FAILS)) if FAILS else "ALL PASS")
sys.exit(1 if FAILS else 0)
