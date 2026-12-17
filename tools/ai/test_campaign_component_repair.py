"""Campaign node components (10-20): single-component replacement and radar loss = node out of action.

Source contracts (the behaviour needs a server): python tools/ai/test_campaign_component_repair.py
"""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
C = ROOT / "src/main/java/com/yourname/radaraddon/campaign"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


rt = (C / "CampaignRuntime.java").read_text(encoding="utf-8")
bases = (C / "CampaignBases.java").read_text(encoding="utf-8")
cfg = (C / "CampaignConfig.java").read_text(encoding="utf-8")

# Config
check('Map.entry("component_recovery",900d)' in cfg, "component_recovery default 900 s")
check('"component_recovery"' in cfg.split("SECONDS=")[1].split(";")[0], "component_recovery is a seconds key (>= 1 s)")

# Replacement
rep = rt.split("static void repairComponents")[1].split("\n    }\n")[0]
check("CampaignBases.nearFlat(l,n.pos)<=REPAIR_CLEAR" in rep, "no replacement while a player is near")
check("REPAIR_CLEAR=CampaignBases.PLACE_DISTANCE+200" in rt, "replacement range is beyond placement range")
check("u.kind==CampaignKind.RADAR" in rep, "radar is never replaced on its own")
check("d.clock-u.lastHit<wait" in rep and "n.blocks.containsValue(u.id)" in rep, "waits component_recovery and for the wreck blocks")
check("u.retired=true" in rep and "newUnit(d,n,u.kind,u.pos)" in rep, "old unit retired, new unit of the same kind on the same spot")
check(re.search(r"n\.battleStart<0\|\|CampaignPacCycle\.manages\(n\)\)&&d\.clock%20==0\)\{?repairComponents", rt) is not None, "only managed PAC nodes enter repair during battle")

check("CampaignSiegeTanks.siege(u)||CampaignFront.sideVehicle(u))continue" in rep,
      "siege defenders use their own model slots instead of generic component replacement")

# Radar loss
check(re.search(r"if\(!CampaignPacCycle\.manages\(n\)&&any&&eye!=null&&!eye\.alive\(\)&&!weapons\)\{scuttle\(l,d,n\);any=false;", rt) is not None,
      "dead radar disables the node once its launchers are gone too (user 10-23; rebuild clock / stronghold)")
sc = rt.split("static void scuttle")[1].split("\n    }\n")[0]
check("u.hp=0" in sc and "CampaignRewards" not in sc and "CampaignCombat.damage" not in sc, "scuttled parts pay no reward")
check("CampaignBases.destroy(l,d,u)" in sc, "scuttled parts' blocks are removed")
check("n.strike()?null:component(d,n,CampaignKind.RADAR)" in rt, "strike zones have no radar rule")

# Partial placement
check("place(l,d,n,pads)" in bases and "!n.blocks.containsValue(u.id)&&!CampaignFront.sideVehicle(u)&&!CampaignGroundTanks.owns(d,u))missing.add(u)" in bases,
      "only unplaced live components are laid next to a standing node")
pl = bases.split("private static void place(")[1].split("private static void rollback")[0]
check("if(!partial&&CampaignTerrain.protectedArea" in pl, "a replacement never relocates the node for a player site")
check("overlaps(r,u.kind,taken)" in pl and "taken.put(u,BlockPos.containing(u.pos))" in pl, "new pad avoids the standing pads")
check("!n.blocks.containsKey(p)&&!l.getBlockState(p).isAir()" in pl, "clearing never removes another component's blocks")
check("if(!partial&&++n.seatFails>=SEAT_GIVE_UP)" in pl, "a replacement without a pad waits instead of moving the node")
rb = bases.split("private static void rollback(")[1].split("\n")[0:3]
rb = "\n".join(rb)
check("if(added==null)n.blocks.clear();else n.blocks.keySet().removeAll(added);" in rb, "partial rollback keeps the standing node's blocks")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} campaign_component_repair {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
