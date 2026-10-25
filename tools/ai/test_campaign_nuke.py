"""Nukes vs the campaign (10-20): nodes at ground zero die, strongholds are destroyed, the fallout zone is never rebuilt/repaired/captured.

Source contracts only (the strike itself needs a running server with TAOV's nuke procedure).
Run: python tools/ai/test_campaign_nuke.py
"""
from pathlib import Path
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


def rd(name):
    return (C / name).read_text(encoding="utf-8")


nuke = rd("CampaignNuke.java")
front = rd("CampaignFront.java")
rt = rd("CampaignRuntime.java")
node = rd("CampaignNode.java")
data = rd("CampaignSavedData.java")
taov = (ROOT / "src/main/java/com/yourname/radaraddon/munitions/TaovNukeStrike.java").read_text(encoding="utf-8")

# 1. hook: the TAOV nuke settlement calls the campaign, with the bomber as owner, never breaking TAOV's own handling
check("CampaignNuke.strike(sl, event, at, owner, TaovHeBlast.aiNukeScale(bomb))" in taov, "onNuclearBomb hands the blast to the campaign")
hook = taov.split("CampaignNuke.strike(sl, event, at, owner,")[0][-600:]  # the player path (the GA-7 AI nuke branch above it strikes with no owner)
check("actor != null ? actor.getUUID() : com.yourname.radaraddon.campaign.CampaignCombat.owner(bomb)" in hook, "kill credit goes to the bomber")
check("catch (Throwable t)" in taov.split("CampaignNuke.strike")[1][:200], "a campaign failure cannot break TAOV's nuke settlement")

# 2. nodes at ground zero: every fixed component dies with credit, node marked nuked
check("NODE_RADIUS=300" in nuke and "KILL_RADIUS=200" in nuke and "DAMAGE_RADIUS=400" in nuke and "SITE_RADIUS=400" in nuke and "RUIN_RADIUS=600" in nuke, "radii")
check("n.nuked=true;" in nuke and "!u.kind.mobile()&&u.alive()){CampaignCollision.commit(l,receipt(event,u),u,u.hp,owner)" in nuke, "whole node destroyed through the reward path")
check("double s=Math.max(.25,Math.min(2,scale))" in nuke, "AI nuke scale is clamped")
check("UUID.nameUUIDFromBytes((event+\":nuke:\"+u.id)" in nuke, "one receipt per unit and blast (no double settlement)")
# 3. other units: kill radius + linear fall-off, live hulls near ground zero left to TAOV's sink
check("dist<=kill?u.hp:u.kind.hp*(1-(dist-kill)/Math.max(1,reach-kill))" in nuke, "fall-off damage")
check("if(u.live()&&dist<=sink)continue;" in nuke and "TAOV_SINK_RADIUS=100" in nuke, "no double kill on hulls TAOV sinks itself")
# 4. strongholds in the blast are destroyed for good
check("CampaignFront.destroyByNuke(l,d,site)" in nuke and "static void destroyByNuke" in front, "strongholds destroyed")
dbn = front.split("static void destroyByNuke")[1].split("\n")[0]
check("recall(l,d,s)" in dbn and "clearSide(l,d,s)" in dbn and "close(d,s)" in dbn, "enemy aircraft recalled, side mission removed, hole closes")
# 5. fallout: no stronghold, no in-place rebuild/repair, no siting
check("n.nuked||holdsNode(d,n.id)" in front and "CampaignNuke.ruined(d,n.pos.x,n.pos.z))return;" in front, "a nuked node never becomes a stronghold")
check("!n.nuked&&!CampaignNuke.ruined(d,s.pos.x,s.pos.z)){CampaignRuntime.reset" in front, "a lost stronghold never rebuilds a nuked node in place")
check("if(n.nuked||CampaignNuke.ruined(d,u.pos.x,u.pos.z))continue;" in rt, "components in fallout are not repaired")
check("||CampaignNuke.ruined(d,x,z))continue;" in rt and "||CampaignNuke.ruined(d,x,z)||CampaignTerrain.protectedArea" in rt, "rebuild / relocation never picks a fallout site")
check("n.nuked=false;" in rt.split("static void reset")[1], "a node rebuilt elsewhere is clean again")
# 6. persistence
check('t.putBoolean("nuked",nuked)' in node and 'n.nuked=t.getBoolean("nuked")' in node, "nuked survives save/load")
check('t.put("ruins",fallout)' in data and "r.y>0&&d.ruins.size()<CampaignNuke.MAX_RUINS" in data, "fallout zones survive save/load (bounded)")
check("if(d.ruins.size()>=MAX_RUINS)d.ruins.remove(0);" in nuke, "fallout list is bounded")
# 7. map
check('data.put("ruins",fallout)' in rd("CampaignIntel.java"), "snapshot carries fallout zones")
cli = rd("client/CampaignClient.java")
check('state.getList("ruins",10)' in cli and '"核污染"' in cli and 'n.getList("ruins",10).size()>32' in cli, "map draws fallout, oversized lists rejected")
# 8. HE credit for placed components (the block-loss kill had no shooter)
col = rd("CampaignCollision.java")
check("if(placed){if(owner!=null){u.damage.merge(owner," in col, "HE blast credits the shooter on placed components")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} campaign_nuke {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
