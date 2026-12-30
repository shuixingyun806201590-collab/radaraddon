"""Intruders (10-20): a player not in a VS vehicle near a node gets a helicopter; helicopters may attack such a player.

Source contracts (behaviour needs a server with TAOV): python tools/ai/test_campaign_intruders.py
"""
from pathlib import Path
import sys

C = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon/campaign"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


rd = lambda n: (C / n).read_text(encoding="utf-8")
intel, rt, bodies, intr, cfg = rd("CampaignIntel.java"), rd("CampaignRuntime.java"), rd("CampaignBodies.java"), rd("CampaignIntruders.java"), rd("CampaignConfig.java")

check("!exempt(d,p)" in intel.split("boolean person(")[1].split("}")[0] and "playerShip(p)==0?!airborne(l,p):deckPlayer(l,p)" in intel,
      "an eligible person can be near terrain, in water or standing on a neutral deck")
check("!p.onGround()||p.isPassenger()||p.isFallFlying()||p.getAbilities().flying" in intel
      and "VsPhysics.entityShip(p)" in intel and "airTargetShip(l,p)!=0" in intel,
      "a vehicle, a seated player and a flying player cannot become a deck pedestrian")
check('Map.entry("intruder_range",600d),Map.entry("intruder_cooldown",180d)' in cfg and '"intruder_cooldown"' in cfg.split("SECONDS=")[1].split(";")[0], "intruder config")
check("CampaignIntruders.tick(l,d);" in rt and "CampaignIntruders.clear();" in rt, "intruder tick wired; cleared on unload")
check("if(!CampaignIntel.person(l,d,p))continue;" in intr and "if(n.disabled||n.strike())continue;" in intr, "only persons near a live node")
check("hunted||d.clock<NEXT.getOrDefault(node.id,0L)||CampaignRuntime.room(d,CampaignKind.HELI)<=0" in intr, "one hunter per player, per-node cooldown, slot cap")
check('u.task="ENGAGE";u.hostile=p.getUUID();' in intr, "helicopter launched at the player")
check("displayClientMessage" not in intr, "no action-bar text (user 10-20)")
check('p.getUUID().equals(u.hostile) && (u.task.equals("ENGAGE")' in (C / "CampaignThreats.java").read_text(encoding="utf-8"), "the HUD HEL warning announces the hunter instead")
# engagement rules
check("if(!person&&targetShip(l,u,p)==0)return;" in rt and "u.kind==CampaignKind.HELI||u.kind==CampaignKind.BOMBER&&CampaignIntel.playerShip(player)>0" in rt
      and "&&CampaignIntel.person(l,d,player)" in rt, "ordinary pedestrians stay helicopter-only, bombers can track deck pedestrians")
check("if(u.kind==CampaignKind.HELI&&!FrontHelicopters.canEngage(l,d,p))return;" in rt, "helicopters check low-altitude engagement")
check("if(n!=null&&!person)CampaignReinforcements.engage(" in rt, "a person hunt opens no node battle")
check("targetShip(l,u,current)!=0||personTarget(l,d,u,current)" in rt and "targetShip(l,u,player)==0&&!personTarget(l,d,u,player)" in rt,
      "acquisition and refresh share the person and vehicle rules")
# live firing
check("if(personFocus(l,u)!=null)return target<=0&&u.task.equals(\"ENGAGE\")&&d.clock-u.trackSeen<=80;" in bodies, "live helicopter fires at a person only with a fresh track, never at a ship meanwhile")
check("if(prey!=null)return CampaignIntel.inWorld(prey.position())&&permits(l,id,0)?java.util.List.of(prey):java.util.List.of();" in bodies,
      "native aiming only receives the hunted player when their entity is in world coordinates")
ga, contacts, sense = [rd("../ai/tac/" + name + ".java") for name in ("GaSense", "HeliContacts", "HeliSense")]
check("Vec3 pp = CampaignIntel.playerPos(pl)" in ga and "!deck && !pl.isInWater()" in ga and "Vec3 at = CampaignIntel.playerPos(pl)" in ga,
      "acquisition and refresh use world coordinates and the ground height test exempts decks")
check("!campaign && p.support==null" in contacts and "GaSense.players(l,ship,brain,p.shipId" in contacts
      and "CampaignIntel.airTargetShip(l,p)" in sense, "ordinary and campaign helicopters both classify deck players")
check("attacking(l,u)&&d.clock-u.trackSeen<=80" in bodies, "TAOV flies the attack run on a person")
# The ambient random patrol was replaced with a line-specific dispatch.
heli = (C / "FrontHelicopters.java").read_text(encoding="utf-8")
check("FrontHelicopters.tick(l,d)" in rt and "d.encounters.heli(id)" in heli and "CampaignRuntime.room(d,CampaignKind.HELI)<=0" in heli,
      "line helicopters require an eligible player and a free helicopter seat")
check('case HELI -> (int)d.config.get("heli_cap")' in rt and 'case BOMBER -> (int)d.config.get("bomber_cap")' in rt,
      "bombers and helicopters have separate quotas")
check('"直升机 "+helis+" 架"' in (C / "CampaignDebug.java").read_text(encoding="utf-8"), "campaign status shows helicopters and why one is not coming")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} campaign_intruders {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
