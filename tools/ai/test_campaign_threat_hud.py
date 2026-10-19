"""Node threat HUD: run the real vector canvas + style-A icons against render stubs, plus wiring guards."""
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/campaign"
FAILS = []


def check(ok, why):
    print(("PASS " if ok else "FAIL ") + why)
    if not ok:
        FAILS.append(why)


STUBS = {
    "com/mojang/blaze3d/systems/RenderSystem.java": "package com.mojang.blaze3d.systems; public class RenderSystem { public static void enableBlend(){} public static void defaultBlendFunc(){} public static void disableCull(){} public static void enableCull(){} public static void setShader(java.util.function.Supplier<Object> s){} }",
    "net/minecraft/client/renderer/GameRenderer.java": "package net.minecraft.client.renderer; public class GameRenderer { public static Object getPositionColorShader(){return null;} }",
    "org/joml/Matrix4f.java": "package org.joml; public class Matrix4f {}",
    "com/mojang/blaze3d/vertex/VertexFormat.java": "package com.mojang.blaze3d.vertex; public class VertexFormat { public enum Mode { TRIANGLES } }",
    "com/mojang/blaze3d/vertex/DefaultVertexFormat.java": "package com.mojang.blaze3d.vertex; public class DefaultVertexFormat { public static final VertexFormat POSITION_COLOR=new VertexFormat(); }",
    "com/mojang/blaze3d/vertex/BufferBuilder.java": """package com.mojang.blaze3d.vertex;
public class BufferBuilder { public static int count, flame; float x,y; boolean open;
  public void begin(VertexFormat.Mode m, VertexFormat f){ if(open) throw new IllegalStateException("begin twice"); open=true; }
  public BufferBuilder vertex(org.joml.Matrix4f m,float x,float y,float z){ if(!open) throw new IllegalStateException("vertex outside begin"); if(!Float.isFinite(x)||!Float.isFinite(y)) throw new IllegalStateException("NaN vertex"); return this; }
  public BufferBuilder color(int r,int g,int b,int a){ count++; if(r==255&&g==241&&b==196&&a>0) flame++; return this; }
  public void endVertex(){}
  public RenderedBuffer end(){ if(!open) throw new IllegalStateException("end without begin"); open=false; return new RenderedBuffer(); }
  public static class RenderedBuffer{} }""",
    "com/mojang/blaze3d/vertex/Tesselator.java": "package com.mojang.blaze3d.vertex; public class Tesselator { static final Tesselator I=new Tesselator(); final BufferBuilder b=new BufferBuilder(); public static Tesselator getInstance(){return I;} public BufferBuilder getBuilder(){return b;} }",
    "com/mojang/blaze3d/vertex/BufferUploader.java": "package com.mojang.blaze3d.vertex; public class BufferUploader { public static void drawWithShader(BufferBuilder.RenderedBuffer r){} }",
    "Harness.java": """import com.yourname.radaraddon.campaign.client.*; import com.mojang.blaze3d.vertex.BufferBuilder;
public class Harness { static int draw(int code,double t){ BufferBuilder.count=0; BufferBuilder.flame=0; ThreatCanvas c=new ThreatCanvas(new org.joml.Matrix4f(),.5f);
    c.begin(); c.push(); c.scale(.54); ThreatIcons.frame(c,t); ThreatIcons.draw(c,code,t); c.pop(); c.end(); return BufferBuilder.count; }
  public static void main(String[] a){ String[] n={"DET","PAC","RDR","FTR","BMR","NAV","ASM"};
    for(int code=0;code<7;code++){ int min=Integer.MAX_VALUE; for(int k=0;k<=60;k++) min=Math.min(min,draw(code,k*.05)); System.out.println(n[code]+" minVerts "+min); }
    draw(1,1.0); int idle=BufferBuilder.flame; draw(1,2.3); int fire=BufferBuilder.flame; System.out.println("PAC flame idle "+idle+" firing "+fire);
    ThreatPath p=ThreatPath.of("M0 0 L10 0 L10 10 Z M20 0 Q25 5 20 10"); System.out.println("path parts "+p.parts.size()+" closed "+p.closed.get(0)+" "+p.closed.get(1)+" qpoints "+p.parts.get(1).length/2);
  } }""",
}


def main():
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        check(False, "javac/java available")
        return 1
    with tempfile.TemporaryDirectory() as tmp:
        src = pathlib.Path(tmp) / "src"
        out = pathlib.Path(tmp) / "out"
        for rel, text in STUBS.items():
            f = src / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(text, encoding="utf-8")
        dst = src / "com/yourname/radaraddon/campaign/client"
        dst.mkdir(parents=True, exist_ok=True)
        for name in ("ThreatPath.java", "ThreatCanvas.java", "ThreatIcons.java"):
            shutil.copy2(SRC / "client" / name, dst / name)
        r = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out), *map(str, src.rglob("*.java"))], capture_output=True, text=True)
        check(r.returncode == 0, "real ThreatPath/ThreatCanvas/ThreatIcons compile against render stubs" + ("" if r.returncode == 0 else ": " + r.stderr[-600:]))
        if r.returncode != 0:
            return 1
        r = subprocess.run([java, "-cp", str(out), "Harness"], capture_output=True, text=True)
        check(r.returncode == 0, "every icon frame 0-3 s draws without NaN or begin/end misuse" + ("" if r.returncode == 0 else ": " + r.stderr[-600:]))
        txt = r.stdout
        for code in ("DET", "PAC", "RDR", "FTR", "BMR", "NAV", "ASM"):
            m = re.search(code + r" minVerts (\d+)", txt)
            check(m is not None and int(m.group(1)) > 30, code + " draws geometry in every frame")
        m = re.search(r"PAC flame idle (\d+) firing (\d+)", txt)
        check(m is not None and int(m.group(2)) > int(m.group(1)), "PAC launch adds flash/flame geometry at 2.3 s")
        check("path parts 2 closed true false qpoints 9" in txt, "SVG subset parser: Z closes, Q flattens")

    net = (SRC / "CampaignNetwork.java").read_text(encoding="utf-8")
    check('VERSION="4"' in net and "registerMessage(1,CampaignThreatPacket.class" in net, "campaign channel v4 (ASM bit) registers threat packet as message 1")
    intel = (SRC / "CampaignIntel.java").read_text(encoding="utf-8")
    check("CampaignThreats.detected(p,l.getGameTime());return true;" in intel, "DET comes from a real enemySees detection")
    th = (SRC / "CampaignThreats.java").read_text(encoding="utf-8")
    check("known.get(u.contact)" in th and "INTEL_FRESH" in th, "BMR/NAV need the player's own fresh intel (no ground-truth leak)")
    check('p.getUUID().equals(u.hostile)' in th, "FTR only when a fighter is engaging this player")
    check("now - m.lastInside[code] > REARM_TICKS" in th, "zone warnings fire on entry and re-arm after leaving")
    check("CampaignThreats.tick(l,d)" in (SRC / "CampaignRuntime.java").read_text(encoding="utf-8"), "threat tick runs inside the campaign tick")
    hud = (SRC / "client/CampaignThreatHud.java").read_text(encoding="utf-8")
    check("IDENTIFY_MS = 3000, ARMED_MS = 5000" in hud, "3 s identify + 5 s triangle timing")
    check('registerAboveAll("campaign_threat"' in (SRC / "client/CampaignThreatHudEvents.java").read_text(encoding="utf-8"), "overlay registered")
    check("CampaignThreatHud.clear()" in (SRC / "client/CampaignThreatHudLogout.java").read_text(encoding="utf-8"), "logout clears warnings")
    intel_src = (SRC / "CampaignIntel.java").read_text(encoding="utf-8")
    check("boolean admin=p.hasPermissions(2);" in intel_src and 'c.remove("kind");' in intel_src and 'c.putByte("size"' in intel_src,
          "map fog: non-op contacts carry only a size class, never the unit type")
    check('if(admin){ListTag all=new ListTag();' in intel_src, "map: full enemy unit list only for operators")
    client_src = (SRC / "client/CampaignClient.java").read_text(encoding="utf-8")
    check("zones.get(zone).contains(me.getX(),me.getZ())" in client_src and "pacRange+PAC_RING_NEAR" in client_src,
          "map: PAC ring only inside that control zone and near the ring")
    check('"战区 "' not in client_src and "中立" not in client_src, "map: no zone/neutral labels, nodes are plain icons")
    rt = (SRC / "CampaignRuntime.java").read_text(encoding="utf-8")
    check("n.zone" in rt and "/3==" not in rt and "u.node/3" not in rt, "zones come from CampaignNode.zone, not id/3")
    check("if(n.strike()){StrikeZoneOps.beginCampaignZone(l,n.id,n.pos.x,n.pos.z);return;}" in rt, "strike node = campaign-bound strike zone, no unit components")
    check("private static void rebuild(" in rt and "pickSite(l,d,f,r,n.id,type.equals(\"COASTAL\"))" in rt and "type=need!=null?need:d.config.nodeType(r)" in rt, "destroyed node rebuilds at a new site; type fills the zone's missing PAC/coastal first, else random")
    check("restockPeriod(l,d,n)" in rt and "d.clock%12000==0" not in rt, "reserve restock speeds up with live strike nodes")
    check("n.strike()||componentAlive(d,n,CampaignKind.COMMAND)" in rt, "campaign reinforces an attacked strike node")
    zo = (SRC.parent / "strike/StrikeZoneOps.java").read_text(encoding="utf-8")
    check("CampaignStrikeLink.damaged(sl, zone.campaignNode, who)" in zo and "CampaignStrikeLink.destroyed(sl, zone.campaignNode)" in zo, "strike zone damage/destroy reaches the campaign")
    check("(!data.enabled || campaign)" in zo and "endStandalone(level, data)" in zo, "campaign on: standalone strike zones stand down")
    check('endRaid(sl, data, false, "campaign")' in (SRC.parent / "strike/BomberRaidOps.java").read_text(encoding="utf-8"), "campaign on: standalone bomber raid stands down")
    check("!z.campaign()" in (SRC.parent / "strike/StrikeZoneSavedData.java").read_text(encoding="utf-8"), "campaign strike zones hidden from standalone strike sync/cap")
    check('n.getString("type")' in client_src and 'a.putString("type",n.type)' in intel_src, "map draws per-type node icons")
    bases = (SRC / "CampaignBases.java").read_text(encoding="utf-8")
    check("CampaignEmcon.tick(l,d,n,radar);" in bases and "radar.skill>.5&&radar.restartAfter" not in bases, "radar EMCON goes through CampaignEmcon (no single-ARM shutdown)")
    check("kind==CampaignKind.PAC3&&!intercepting" in bases, "PAC-3 engages one incoming missile at a time")
    comb = (SRC / "CampaignCombat.java").read_text(encoding="utf-8")
    check("killIncoming(l,s.intercept);proximityKill(l,s,actual);s.ended=true;" in comb and "CampaignEmcon.armHit(d,target)" in comb, "intercept may kill a close second missile; ARM hits teach EMCON")
    rt2 = (SRC / "CampaignRuntime.java").read_text(encoding="utf-8")
    check("CampaignIntel.airborne(l,enemy)?CampaignKind.FIGHTER:CampaignKind.BOMBER" in rt2 and "RETASK_RANGE" in rt2, "reinforcement type follows the player's vehicle; idle patrols retask first")
    check("CampaignPatrol.point(d,u)" in rt2 and "u.leg++" in rt2, "patrols fly border or node-to-node routes")
    check('u.kind==CampaignKind.BOMBER&&CampaignIntel.airborne(l,p))u.task="RETURN"' in rt2, "bombers attack ships, turn home from aircraft")
    check("CampaignRaids.tick(l,d);" in rt2 and "CampaignRaids.overTarget(l,d,u);" in rt2, "base raid scheduler and bomb run wired")
    bod = (SRC / "CampaignBodies.java").read_text(encoding="utf-8")
    check("slotPriority" in bod and "CampaignRaids.overTarget(l,d,u);" in bod, "attacking bombers get live slots first; live raid bombers drop bombs")
    raids = (SRC / "CampaignRaids.java").read_text(encoding="utf-8")
    check("INTERVAL_MS=48L*3600_000" in raids and "if(!l.hasChunkAt(column))return;" in raids and "s.approved=true;s.attackMs=now+LEAD_MS" in raids, "raids: 48 h, admin approval, announced time, no bombs on unloaded chunks")
    vs = (SRC.parent / "vs2/PhysicsDiagCommands.java").read_text(encoding="utf-8")
    check('literal("baseraid")' in vs and "TOGGLE_BASE_RAID" in (SRC.parent / "network/PhysDiagActionPacket.java").read_text(encoding="utf-8"), "/vsphys baseraid + diagnostics button")
    import re as _re
    _pv = _re.search(r'PROTOCOL_VERSION = "(\d+)"', (SRC.parent / "network/RadarAddonNetwork.java").read_text(encoding="utf-8"))
    check(_pv is not None and int(_pv.group(1)) >= 360, "main protocol bumped for the new action/OpsDiag field (>=360)")
    check("StrikeZoneOps.isLand(l,p.x,p.z)" in (SRC / "CampaignTerrain.java").read_text(encoding="utf-8"), "ship spawn no longer needs loaded chunks")
    th2 = (SRC / "CampaignThreats.java").read_text(encoding="utf-8")
    check("ASM = 6, CODES = 7" in th2 and "if (surface && n.coastal() && radar.radiating)" in th2, "ASM warning: coastal battery, radar on, player on the surface only")
    bases = (SRC / "CampaignBases.java").read_text(encoding="utf-8")
    check("private static void coastal(" in bases and 'else if(n.coastal()&&CampaignIntel.airborne(l,p))reason=' in bases and "FleetRound.ONIKS" in bases, "coastal launchers fire P-800 only at surface player vehicles")
    comb2 = (SRC / "CampaignCombat.java").read_text(encoding="utf-8")
    check("antiShipAim(l,d,s,e,d.clock%10==0?CampaignBases.track(l,d,node,s.target):null,ship,actual)" in comb2 and "FleetRound.of(e)!=FleetRound.ONIKS){" in comb2, "anti-ship rounds: INS to last known + own seeker, sea skim, not cut off when the radar goes dark")
    check('"COASTAL"' in (SRC / "CampaignRuntime.java").read_text(encoding="utf-8") and "nearSea(" in (SRC / "CampaignTerrain.java").read_text(encoding="utf-8"), "coastal nodes only on the coast; fall back to PAC")
    intel3 = (SRC / "CampaignIntel.java").read_text(encoding="utf-8")
    check("range*range||!armed(l,p))" not in intel3 and "public static boolean exempt(" in intel3, "detection no longer depends on the player's loadout scan; creative exempt unless engage_creative")
    b3 = (SRC / "CampaignBases.java").read_text(encoding="utf-8")
    check("nearFlat(l,n.pos)<=Math.max(PLACE_DISTANCE" in b3 and "static boolean clearable(" in b3 and "STONE_BRICKS" in b3, "bases place within 1000 blocks horizontally, clearing vegetation and laying a foundation")
    check("CampaignDebug.report" in (SRC / "CampaignCommands.java").read_text(encoding="utf-8"), "/campaign debug explains engagement/placement")
    ps = (SRC / "CampaignPlayerShip.java").read_text(encoding="utf-8")
    check("getShipMountedTo" in ps and "inflate(3).contains(pos)" in ps and "return CampaignPlayerShip.of(p);" in (SRC / "CampaignIntel.java").read_text(encoding="utf-8"),
          "player's vehicle found when seated (mounted ship / world bounds), not only by the block under the player")
    i4 = (SRC / "CampaignIntel.java").read_text(encoding="utf-8")
    check("PERSON_AIR_RANGE=2500,PERSON_GROUND_RANGE=900" in i4 and "if(playerShip(p)==0){" in i4, "players outside VS vehicles are detected by line of sight (air 2500 / ground 900)")
    bod4 = (SRC / "CampaignBodies.java").read_text(encoding="utf-8")
    check("focusPlayer" not in bod4 and "if(players)return java.util.List.of();" in bod4 and "return focus>0&&(target<=0||target==focus);" in bod4, "campaign fighters never target a person on foot; untagged rounds (IR AAM) ride the VS-vehicle engagement")
    check("CampaignShot.NBT_TARGET_PLAYER" not in (SRC / "CampaignBases.java").read_text(encoding="utf-8") and "if(ship==0&&incoming==null)continue;" in (SRC / "CampaignBases.java").read_text(encoding="utf-8"), "PAC missiles lock VS vehicles only, never a person")
    check("int inside = zones(d, p," in (SRC / "CampaignThreats.java").read_text(encoding="utf-8"), "HUD warnings for players without a vehicle too")
    b5 = (SRC / "CampaignBodies.java").read_text(encoding="utf-8")
    check('if(CampaignRuntime.near(l,u.pos)>d.config.get("materialize")' in b5 and "u.hostile==null||CampaignRuntime.near" not in b5, "any virtual aircraft within materialize range becomes a real TAOV vehicle")
    check("static Vec3 liveGoal(" in b5 and "u.hostile==null&&!u.task.equals(\"RETURN\"))for(ServerPlayer player" in b5, "live aircraft acquire players themselves and patrol instead of orbiting a stale point")
    check('getList("visible",10)' not in (SRC / "client/CampaignVisuals.java").read_text(encoding="utf-8"), "no block-silhouette stand-ins for virtual units")
    cfg5 = (SRC / "CampaignConfig.java").read_text(encoding="utf-8")
    check('Map.entry("materialize",1800d)' in cfg5 and 'get("materialize")==3000d&&get("virtualize")==3600d' in cfg5, "materialize 1800 / virtualize 2400, old defaults migrated")
    b6 = (SRC / "CampaignBases.java").read_text(encoding="utf-8")
    check("openFacing(l,root)" in b6 and "Direction facing=launcherFacing(l,root);" in b6, "launchers face the open side, launch geometry follows the real facing")
    check("p.getVehicle();v!=null;v=v.getVehicle()" in ps and "static String how(" in ps, "seat entity on a VS ship counts as the player's vehicle; detection method reported")
    c7 = (SRC / "CampaignCombat.java").read_text(encoding="utf-8")
    check("static double segmentToBox(" in c7 and "SHIP_FUSE=6" in c7 and "VsPhysics.worldBounds(ts)" in c7, "proximity fuse measures to the ship hull box, bursts at closest approach")
    check("launcher.ammo+(k==CampaignKind.PAC3?4:2)" in (SRC / "CampaignRuntime.java").read_text(encoding="utf-8"), "PAC resupply +4 PAC-3 / +2 PAC-2 per cycle")
    check("CampaignPlayerShip.how(p)" in (SRC / "CampaignDebug.java").read_text(encoding="utf-8"), "/campaign debug shows vehicle detection and nearest unit")
    rt8 = (SRC / "CampaignRuntime.java").read_text(encoding="utf-8")
    check('else if(observed&&!(u.kind.mobile()' in rt8 and 'observed&&!u.task.equals("REINFORCE")' not in rt8, "a reinforcement that sees the player engages instead of chasing a stale point")
    check('d.config.get("battle_reload")' in rt8 and "n.battleStart>=0&&d.clock>n.battleStart" in rt8 and 'Map.entry("battle_reload",45d)' in (SRC / "CampaignConfig.java").read_text(encoding="utf-8"), "PAC reloads slowly during battle")
    b9 = (SRC / "CampaignBases.java").read_text(encoding="utf-8")
    check("ASM_STRUCTURE_TOP=10" in b9 and "arrow.setPos(launchPoint(l,u))" in b9 and "u.kind.dy+1.5" not in b9, "P-800 spawns above its 10-block canister structure, not inside it")
    check("LOCK_LEAD=100" in b9 and "if(incoming==null&&fireReady(d,n,n.lockShip))ship=n.lockShip;" in b9 and "if(!n.coastal()||!fireReady(d,n,n.lockShip))return;" in b9, "PAC and coastal launches wait for a 5 s fire-control lock")
    check("IlluminateKind.TRACK" in b9 and "n.lockShip!=0||guiding?RadiatingEmitterKind.TRACKING" in b9, "the lock shows on the target's RWR (TRACK pulse + tracking emitter) before launch")
    check("&&!inEnvelope(l,d,n,p,pp))continue;" in b9 and "n.coastal()&&CampaignRuntime.zoneOf(d,u.node)==n.zone" in b9, "nodes engage inside their weapon envelope; coastal battery takes zone datalink tracks")
    sii = (SRC.parent / "radar/SensorIlluminateIndex.java").read_text(encoding="utf-8")
    check("a.rank() > b.rank() && b.tick - a.tick <= TTL ? a : b" in sii, "same-rank illumination refreshes instead of expiring at TTL")
    i9 = (SRC / "CampaignIntel.java").read_text(encoding="utf-8")
    check("boolean tracking=p.getUUID().equals(sensor.hostile)" in i9 and "SHOT_VIEW=2048" in i9, "radar stays on a held track; logical missiles drawn within 2048 blocks")
    c9 = (SRC / "CampaignCombat.java").read_text(encoding="utf-8")
    check("CampaignTerrain.floorAhead(l,s.pos,aim.subtract(s.pos))" in c9 and "floor>seaLevel+1?floor+ASM_TERRAIN_CLEAR" in c9, "anti-ship cruise clears coastal terrain, skims only over water")
    r9 = (SRC / "CampaignRuntime.java").read_text(encoding="utf-8")
    check("static String needed(" in r9 and "if(d.clock%200==0)rebalance(l,d);" in r9 and "new Random(mix(l.getSeed()^id*0x9E3779B97F4A7C15L" in r9, "every zone gets a PAC and a coastal battery; old saves rebalanced; node seeds decorrelated")
    check("火控" in (SRC / "CampaignDebug.java").read_text(encoding="utf-8"), "/campaign debug explains PAC/coastal fire control")
    b10 = (SRC / "CampaignBases.java").read_text(encoding="utf-8")
    check("static String siteProblem(" in b10 and "for(int ring=0;ring<=SEAT_RINGS&&root==null;ring++)" in b10 and "n.seatRetryAt=d.clock+SEAT_RETRY" in b10, "a component on water/obstructed re-seats on nearby dry ground instead of blocking the node")
    print(("FAIL %d" % len(FAILS)) if FAILS else "PASS campaign threat hud")
    return 1 if FAILS else 0


if __name__ == "__main__":
    sys.exit(main())
