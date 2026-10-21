"""Node CIWS (10-20): one ai_ciws per node; it shoots only VS ships/vehicles and players within 300 blocks.
Server-only (existing block + vanilla block-entity sync). Source contracts. Run: python tools/ai/test_campaign_ciws.py
"""
from pathlib import Path
import sys

J = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


rd = lambda rel: (J / rel).read_text(encoding="utf-8")
ciws = rd("campaign/CampaignCiws.java")
be = rd("block/entity/AiCiwsBlockEntity.java")
rt = rd("campaign/CampaignRuntime.java")
kind = rd("campaign/CampaignKind.java")
bases = rd("campaign/CampaignBases.java")

# one per node, old saves backfilled, destroyed ones repaired by the existing path
check("CIWS(200,3,4,3,0)" in kind and kind.rstrip().endswith("}") and kind.index("HELI(") < kind.index("CIWS("), "CIWS appended (saved by name)")
check("addCiws(l,d,n);\n        CampaignVehicles.add(l,d,n);\n    }" in rt and "if(n.strike())return;" in rt.split("static void addCiws")[1][:120], "every node with components gets one (strike nodes have none)")
check("u.kind==CampaignKind.CIWS&&!u.retired)return;" in rt and "{repairComponents(l,d,n);if(!n.strike())ensureCiws(l,d,n);" in rt, "exactly one: backfill only when the node never had one")
check("case CIWS->com.yourname.radaraddon.RadarAddonMod.AI_CIWS_BLOCK.get()" in bases, "placed as the existing ai_ciws block")
# targets: VS ships and players only
check("RANGE=300" in ciws, "300 blocks")
check("CampaignRuntime.unit(l,id)!=null||com.yourname.radaraddon.munitions.AiCombatMass.isTaovAi(id)" in ciws and "isAiOrSystemShip(raw)" in ciws, "never its own campaign hulls, TAOV AI or system ships")
check("CampaignIntel.exempt(d,p))return null;" in ciws and "CampaignIntel.exempt(d,p)||CampaignIntel.playerShip(p)!=0)continue;" in ciws, "exempt players and their vehicles skipped; persons = players not in a VS vehicle")
camp = be.split("if (campaign) {")[1].split("} else {")[0]
check("CampaignCiws.pickShip" in camp and "CampaignCiws.pickPerson" in camp and "resolveThreat" not in camp and "resolveShipAim" not in camp,
      "campaign mode never takes the missile/aircraft target paths")
check("campaign = com.yourname.radaraddon.campaign.CampaignCiws.owns(level, pos);" in be and "campaignCheck = 20;" in be, "mode re-checked every second (left-over block after /campaign disable is a normal AI CIWS)")
check("if (threat instanceof net.minecraft.server.level.ServerPlayer person)" in be and be.index("ServerPlayer person)") < be.index("threat.discard();"), "a player is damaged, never discarded")
check("p.hurt(l.damageSources().generic(),PERSON_DPS/2f)" in ciws and "getGameTime()%10==0" in ciws, "player damage ~5/s, settled twice a second")
check("FIRE_BUDGET = 400" in be and "COOL_TICKS = 4000" in be, "existing 20 s fire / 200 s cooldown kept")
# no network change
check("ClientboundBlockEntityDataPacket.create(this)" in be, "turret state still rides the vanilla block-entity packet")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} campaign_ciws {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
