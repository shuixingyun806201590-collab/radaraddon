"""Nukes vs the campaign (10-20): nodes at ground zero die, strongholds are destroyed.
User 10-26 ("核弹炸了后3个小时内节点重型武器比如PAC恢复不了 但道尔和猎豹这种还是可以修复"): the nuked node stays where it is and repairs its
light parts (radar, command, supply, CIWS, Tor, Gepard, T-72); PAC-2/PAC-3 and coastal launchers stay down for 3 hours; the fallout zone
lasts 3 hours instead of forever.

Source contracts. Run campaign-tests/NukeCampaignChecks.java on the mapped classpath for NBT and timing.
Run: python tools/ai/test_campaign_nuke.py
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
check("n.heavyLockUntil=Math.max(n.heavyLockUntil,d.clock+LOCK_TICKS);nodes++;" in nuke and "!u.kind.mobile()&&u.alive()){CampaignCollision.commit(l,receipt(event,u),u,u.hp,owner)" in nuke, "whole node destroyed through the reward path, then held under the 3 h heavy lock")
check("public static final long LOCK_TICKS=NukeRules.DURATION;" in nuke
      and "DURATION=3L*60*60*20;" in re.sub(r"\s+", "", rd("NukeRules.java")), "lock and fallout last 3 hours (campaign clock)")
check("public static boolean heavy(CampaignKind k){return k==CampaignKind.PAC2||k==CampaignKind.PAC3||k==CampaignKind.ASM;}" in nuke,
      "heavy = PAC-2, PAC-3 and coastal launchers (Tor/Gepard/CIWS/radar/command/supply are light)")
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
check("boolean nuclear=CampaignNuke.heavy(u.kind)&&(CampaignNuke.holds(d,n)||CampaignNuke.ruined(d,u.pos.x,u.pos.z));" in rt
      and "n.blocks.containsValue(u.id),nuclear))continue;" in rt and "else if(nuclear||d.clock-u.lastHit<wait" in rt
      and "if(n.nuked||CampaignNuke.ruined(d,u.pos.x,u.pos.z))continue;" not in rt, "only heavy launchers wait out the lock / fallout; light parts are repaired")
check("&&!CampaignNuke.holds(d,n))continue; // a blind PAC/coastal node" in rt, "a nuked node of any type gets its radar back")
check("boolean nukeHold=CampaignNuke.holds(d,n);if(nukeHold){weapons=true;any=true;}" in rt
      and 0 <= rt.find("nukeHold=CampaignNuke.holds") < rt.find("any&&eye!=null&&!eye.alive()&&!weapons){scuttle") < rt.find("if(!any&&!CampaignPacCycle.manages(n)){CampaignVehicles.abandon"),
      "during the lock the node is neither scuttled nor written off (no relocation, no stronghold)")
check("if(d.clock%20==0&&CampaignNuke.prune(d))d.setDirty();" in rt and "d.ruinUntil.get(i)<=d.clock" in nuke, "fallout zones expire")
check('if(heavyLockUntil>0)t.putLong("heavyLock",heavyLockUntil);' in node and 'n.heavyLockUntil=t.getLong("heavyLock");' in node, "heavy lock survives save/load (optional key)")
check('x.putLong("until",ruinUntil.get(i))' in data and 'contains("until")?row.getLong("until"):d.clock+CampaignNuke.LOCK_TICKS' in data,
      "fallout expiry survives save/load; old permanent zones get 3 h from load")
check("if(d.ruins.size()>=MAX_RUINS){d.ruins.remove(0);d.ruinUntil.remove(0);}" in nuke and "d.ruinUntil.add(d.clock+LOCK_TICKS);" in nuke, "ruins and expiries stay aligned")
check("||CampaignNuke.ruined(d,x,z))continue;" in rt and "||CampaignNuke.ruined(d,x,z)||CampaignTerrain.protectedArea" in rt, "rebuild / relocation never picks a fallout site")
check("n.nuked=false;" in rt.split("static void reset")[1], "a node rebuilt elsewhere is clean again")
# 6. persistence
check('t.putBoolean("nuked",nuked)' in node and 'n.nuked=t.getBoolean("nuked")' in node, "nuked survives save/load")
check('t.put("ruins",fallout)' in data and "r.y>0&&d.ruins.size()<CampaignNuke.MAX_RUINS" in data, "fallout zones survive save/load (bounded)")
check("if(d.ruins.size()>=MAX_RUINS){" in nuke, "fallout list is bounded")
# 7. map
check('data.put("ruins",fallout)' in rd("CampaignIntel.java"), "snapshot carries fallout zones")
cli = re.sub(r"//[^\n]*", "", rd("client/CampaignClient.java"))
layer = rd("client/XaeroFallout.java")
disc = rd("client/XaeroFalloutDisc.java")
check('state.getList("ruins",10)' in cli and 'n.getList("ruins",10).size()>256' in re.sub(r"\s+", "", cli),
      "map retains the previous ruins on delta and rejects oversized lists")
check('fallout.update(' in cli and 'fallout.draw(' in cli and 'fallout.labels(' in cli
      and 'getBoolean("active")' in layer and '战术灰区' in layer and '核辐射' in disc
      and 'FalloutTint.remaining(' in layer and 'hatch(' in layer and 'ring(' in layer,
      "map distinguishes expired zones and renders server-timed radiation with hatching and dashes")
# 8. HE credit for placed components (the block-loss kill had no shooter)
col = rd("CampaignCollision.java")
check("CampaignCombat.damage(l,u,damage,owner)" in col and "u.damage.merge(" in rd("CampaignCombat.java"),
      "blast receipts retain owner credit through the shared damage path")

# 9. Permanent field exclusions, transient environmental and city effects.
field=rd("CampaignTerritory.java")
check('t.put("grayZones",gray)' in data and 'for(var r:d.ruins)CampaignNuke.remember(d,r)' in data
      and "recordZone(d,zone);" in nuke and "d.grayZones" in rd("CampaignIntel.java"), "strike, upgrade and map use persistent zones")
check(0 <= field.find("CampaignNuke.gray(d,p.x(),p.z())") < field.find("CampaignNuke.gray(d,px+.5,pz+.5)")
      < field.find("remote.field(l,px,pz,x,z)"), "neither a march nor an ambush spawn point in a gray zone starts a field battle")
check("if(d.clock%40==0)CampaignNuke.irradiate(l,d);" in rt and "CampaignIntel.playerPos(p)" in nuke
      and "amount>0&&!GasMaskItem.protect(p)" in nuke, "world-space damage pulses respect masks")
check(rd("CampaignBases.java").count("CampaignNuke.locked(")==3, "PAC selection, launch authorization and ASM lock")
siege=rd("CampaignCitySiege.java")
local=rd("soldier/SiegeInfantry.java")
remote=rd("soldier/RemoteSquads.java")
check("CampaignCitySiege.fallout(l,d,i)" in nuke and "SiegeInfantry.suppress(l,slot)" in siege
      and "remote.suppress(town)" in local and '!r.hasUUID("owner")&&r.getInt("town")==town' in remote,
      "hostile live and parked garrisons are withdrawn without erasing friendly posts")
# 2df5207f permits exactly one template to retain its dedicated respirator kit.
check("case ASH_FOG_WALKER -> index==5?SMOKE:ASH;" in rd("soldier/SquadTemplate.java")
      and "phase==2 && template!=SquadTemplate.ASH_FOG_WALKER" in local
      and "phase==2 && type!=SquadTemplate.ASH_FOG_WALKER" in remote,
      "ash walkers retain the issued mask/smoke loadout and their squad identity in both paths")
check("if(phase==1)return false;" in local and "if(phase==2)kind=SoldierKind.friendly(kind)" in local
      and "if(phase==0 || template==SquadTemplate.ASH_FOG_WALKER)s.equip(template,i)" in local, "local spawning applies both stages including equipment")
check("if(phase==1)return;" in remote and "if(phase==2)roster[n]=SoldierKind.friendly(roster[n])" in remote
      and "if(phase==0 || type==SquadTemplate.ASH_FOG_WALKER)soldier.equip(type,n)" in remote, "remote waves apply both stages including equipment")
check("return ally?ticks:enemyInterval(CampaignNuke.phase(l,town),ticks);" in rd("CampaignSiegeData.java")
      and "frontInterval(l,slot,false," in siege and "frontInterval(l,town,false," in rd("soldier/SiegePosts.java")
      and "left%(phase==2?180:90)" in siege, "enemy-only interval on paired, standard and counter-raid waves")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} campaign_nuke {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
