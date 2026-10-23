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

check("!exempt(d,p)&&playerShip(p)==0&&!airborne(l,p)" in intel, "person = not in a VS vehicle (foot / plain boat), near ground or water, not exempt")
check('Map.entry("intruder_range",600d),Map.entry("intruder_cooldown",180d)' in cfg and '"intruder_cooldown"' in cfg.split("SECONDS=")[1].split(";")[0], "intruder config")
check("CampaignIntruders.tick(l,d);" in rt and "CampaignIntruders.clear();" in rt, "intruder tick wired; cleared on unload")
check("if(!CampaignIntel.person(l,d,p))continue;" in intr and "if(n.disabled||n.strike())continue;" in intr, "only persons near a live node")
check("hunted||d.clock<NEXT.getOrDefault(node.id,0L)||CampaignRuntime.room(d,CampaignKind.HELI)<=0" in intr, "one hunter per player, per-node cooldown, slot cap")
check('u.task="ENGAGE";u.hostile=p.getUUID();' in intr, "helicopter launched at the player")
check("displayClientMessage" not in intr, "no action-bar text (user 10-20)")
check('p.getUUID().equals(u.hostile) && (u.task.equals("ENGAGE")' in (C / "CampaignThreats.java").read_text(encoding="utf-8"), "the HUD HEL warning announces the hunter instead")
# engagement rules
check("if(person&&(u.kind!=CampaignKind.HELI||!CampaignIntel.person(l,d,p)))return;" in rt, "only helicopters engage persons")
check("if(u.kind==CampaignKind.HELI&&CampaignIntel.airborne(l,p))return;" in rt, "helicopters still ignore aircraft")
check("if(n!=null&&!person)CampaignReinforcements.engage(" in rt, "a person hunt opens no node battle")
check("u.kind==CampaignKind.HELI&&CampaignIntel.person(l,d,current)" in rt and "!(u.kind==CampaignKind.HELI&&CampaignIntel.person(l,d,player))" in rt, "helicopters keep/acquire person tracks")
# live firing
check("if(personFocus(l,u)!=null)return target<=0&&u.task.equals(\"ENGAGE\")&&d.clock-u.trackSeen<=80;" in bodies, "live helicopter fires at a person only with a fresh track, never at a ship meanwhile")
check("if(prey!=null)return permits(l,id,0)?java.util.List.of(prey):java.util.List.of();" in bodies, "TAOV gets the hunted player as its only player target")
check("attacking(l,u)&&d.clock-u.trackSeen<=80" in bodies, "TAOV flies the attack run on a person")
# patrol helicopters (user 10-23 "始终没有看到直升机"): own roll, not shared with bombers
check("u.alive()&&u.kind==CampaignKind.HELI))patrolAircraft(d,n,CampaignKind.HELI,r);" in rt and "r.nextInt(2)==0&&d.units.values().stream().noneMatch(u->zoneOf(d,u.node)==n.zone&&u.alive()&&u.kind==CampaignKind.HELI)" in rt,
      "a zone without a live helicopter launches one on half of its patrol cycles")
check("u.alive()&&u.kind==CampaignKind.BOMBER))patrolAircraft(d,n,CampaignKind.BOMBER,r);" in rt and "r.nextBoolean()?CampaignKind.BOMBER:CampaignKind.HELI" not in rt,
      "bombers keep their own 1/3 roll and no longer block helicopters")
check('"直升机 "+helis+" 架"' in (C / "CampaignDebug.java").read_text(encoding="utf-8"), "campaign status shows helicopters and why one is not coming")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} campaign_intruders {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
