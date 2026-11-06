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
  public static void main(String[] a){ String[] n={"DET","PAC","RDR","FTR","BMR","NAV","ASM","LCK","HEL"};
    for(int code=0;code<9;code++){ int min=Integer.MAX_VALUE; for(int k=0;k<=60;k++) min=Math.min(min,draw(code,k*.05)); System.out.println(n[code]+" minVerts "+min); }
    draw(1,1.0); int idle=BufferBuilder.flame; draw(1,2.3); int fire=BufferBuilder.flame; System.out.println("PAC flame idle "+idle+" firing "+fire);
    draw(8,1.0); int hidle=BufferBuilder.flame; draw(8,2.3); int hfire=BufferBuilder.flame; System.out.println("HEL flame idle "+hidle+" firing "+hfire+" rotor "+(ThreatIcons.rotorDeg(2)-ThreatIcons.rotorDeg(1.9)));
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
        for name in ("ThreatPath.java", "ThreatCanvas.java", "ThreatRecording.java", "ThreatIcons.java"):
            shutil.copy2(SRC / "client" / name, dst / name)
        r = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out), *map(str, src.rglob("*.java"))], capture_output=True, text=True)
        check(r.returncode == 0, "real ThreatPath/ThreatCanvas/ThreatIcons compile against render stubs" + ("" if r.returncode == 0 else ": " + r.stderr[-600:]))
        if r.returncode != 0:
            return 1
        r = subprocess.run([java, "-cp", str(out), "Harness"], capture_output=True, text=True)
        check(r.returncode == 0, "every icon frame 0-3 s draws without NaN or begin/end misuse" + ("" if r.returncode == 0 else ": " + r.stderr[-600:]))
        txt = r.stdout
        for code in ("DET", "PAC", "RDR", "FTR", "BMR", "NAV", "ASM", "LCK", "HEL"):
            m = re.search(code + r" minVerts (\d+)", txt)
            check(m is not None and int(m.group(1)) > 30, code + " draws geometry in every frame")
        m = re.search(r"PAC flame idle (\d+) firing (\d+)", txt)
        check(m is not None and int(m.group(2)) > int(m.group(1)), "PAC launch adds flash/flame geometry at 2.3 s")
        m = re.search(r"HEL flame idle (\d+) firing (\d+) rotor ([\d.]+)", txt)
        check(m is not None and int(m.group(2)) > int(m.group(1)) and float(m.group(3)) > 50, "HEL: rotor turns every frame, AGM launch adds flame at 2.3 s")
        check("path parts 2 closed true false qpoints 9" in txt, "SVG subset parser: Z closes, Q flattens")

    net = (SRC / "CampaignNetwork.java").read_text(encoding="utf-8")
    check('VERSION="11"' in net and "registerMessage(1,CampaignThreatPacket.class" in net, "campaign channel v10 (v7 strongholds + v8 kill notice + v9 wave defence + v10 CZ-1 nuke mission) registers threat packet as message 1")
    check("& ((1 << CampaignThreats.CODES) - 1)" in (SRC / "CampaignThreatPacket.java").read_text(encoding="utf-8"), "threat packet decode keeps every code incl. ASM (bit 6 was masked off by 0x3F)")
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
    check("if(n.strike()){StrikeZoneOps.beginCampaignZone(l,n.id,n.pos.x,n.pos.z);CampaignVehicles.add(l,d,n);return;}" in rt, "strike node = campaign-bound strike zone; its only units are the T-72 group (10-21)")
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
    check("CampaignIntel.airborne(l,enemy)?CampaignKind.FIGHTER:(n.dispatched%2==0?CampaignKind.BOMBER:CampaignKind.HELI)" in rt2 and "RETASK_RANGE" in rt2, "reinforcement type follows the player's vehicle; idle patrols retask first")
    check("CampaignPatrol.point(d,u)" in rt2 and "u.leg++" in rt2, "patrols fly border or node-to-node routes")
    check('u.kind==CampaignKind.BOMBER&&CampaignIntel.airborne(l,p))u.task="RETURN"' in rt2, "bombers attack ships, turn home from aircraft")
    check("CampaignRaids.tick(l,d);" in rt2 and "CampaignRaids.overTarget(l,d,u);" in rt2, "base raid scheduler and bomb run wired")
    bod = (SRC / "CampaignBodies.java").read_text(encoding="utf-8")
    check("slotPriority" in bod and "CampaignRaids.overTarget(l,d,u);" in bod, "attacking bombers get live slots first; live raid bombers drop bombs")
    raids = (SRC / "CampaignRaids.java").read_text(encoding="utf-8")
    check("INTERVAL_MS=48L*3600_000" in raids and "if(!CampaignChunks.loaded(l,column))return;" in raids and "s.approved=true;s.attackMs=now+LEAD_MS" in raids, "raids: 48 h, admin approval, announced time, no bombs on unloaded chunks")
    vs = (SRC.parent / "vs2/PhysicsDiagCommands.java").read_text(encoding="utf-8")
    check('literal("baseraid")' in vs and "TOGGLE_BASE_RAID" in (SRC.parent / "network/PhysDiagActionPacket.java").read_text(encoding="utf-8"), "/vsphys baseraid + diagnostics button")
    import re as _re
    _pv = _re.search(r'PROTOCOL_VERSION = "(\d+)"', (SRC.parent / "network/RadarAddonNetwork.java").read_text(encoding="utf-8"))
    check(_pv is not None and int(_pv.group(1)) >= 360, "main protocol bumped for the new action/OpsDiag field (>=360)")
    check("if(!deepWater(l,p.x,p.z,SHIP_DEPTH)" in (SRC / "CampaignTerrain.java").read_text(encoding="utf-8") and "genHeight(l,ix,iz,Heightmap.Types.OCEAN_FLOOR_WG)" in (SRC / "CampaignTerrain.java").read_text(encoding="utf-8"), "ship spawn no longer needs loaded chunks; requires deep open water")
    th2 = (SRC / "CampaignThreats.java").read_text(encoding="utf-8")
    check("ASM = 6, LCK = 7, HEL = 8, CODES = 9" in th2 and "if (surface && n.coastal() && radar.radiating)" in th2, "ASM warning: coastal battery, radar on, player on the surface only")
    bases = (SRC / "CampaignBases.java").read_text(encoding="utf-8")
    check("private static void coastal(" in bases and 'else if(n.coastal()&&CampaignIntel.airborne(l,p))reason=' in bases and "FleetRound.ONIKS" in bases, "coastal launchers fire P-800 only at surface player vehicles")
    comb2 = (SRC / "CampaignCombat.java").read_text(encoding="utf-8")
    check("antiShipAim(l,d,s,e,d.clock%10==0?CampaignBases.track(l,d,node,s.target):null,ship,hullPoint(l,ship,actual))" in comb2 and "FleetRound.of(e)!=FleetRound.ONIKS&&" in comb2, "anti-ship rounds: INS to last known + own seeker, sea skim, not cut off when the radar goes dark")
    check('"COASTAL"' in (SRC / "CampaignRuntime.java").read_text(encoding="utf-8") and "nearSea(" in (SRC / "CampaignTerrain.java").read_text(encoding="utf-8"), "coastal nodes only on the coast; fall back to PAC")
    intel3 = (SRC / "CampaignIntel.java").read_text(encoding="utf-8")
    check("range*range||!armed(l,p))" not in intel3 and "public static boolean exempt(" in intel3, "detection no longer depends on the player's loadout scan; creative exempt unless engage_creative")
    b3 = (SRC / "CampaignBases.java").read_text(encoding="utf-8")
    check("nearFlat(l,n.pos)<=Math.max(PLACE_DISTANCE" in b3 and "static boolean clearable(" in b3 and "STONE_BRICKS" in b3, "bases place within 1000 blocks horizontally, clearing vegetation and laying a foundation")
    check("CampaignDebug.report" in (SRC / "CampaignCommands.java").read_text(encoding="utf-8"), "/campaign debug explains engagement/placement")
    ps = (SRC / "CampaignPlayerShip.java").read_text(encoding="utf-8")
    check("getShipMountedTo" in ps and "!box.inflate(slack(ship,box)).contains(pos)||CampaignBodies.member(" in ps and "return CampaignPlayerShip.of(p);" in (SRC / "CampaignIntel.java").read_text(encoding="utf-8"),
          "player's vehicle found when seated (mounted ship / world bounds), not only by the block under the player")
    i4 = (SRC / "CampaignIntel.java").read_text(encoding="utf-8")
    check("PERSON_AIR_RANGE=2500,PERSON_GROUND_RANGE=900" in i4 and "if(ship==0){ // a person" in i4, "players outside VS vehicles are detected by line of sight (air 2500 / ground 900)")
    bod4 = (SRC / "CampaignBodies.java").read_text(encoding="utf-8")
    check("focusPlayer" not in bod4 and "if(players){if(target<=0||!permits(l,id,target))return java.util.List.of();" in bod4 and "if(focus<=0||target>0&&target!=focus)return false;" in bod4, "campaign fighters never target a person on foot; untagged rounds (IR AAM) ride the VS-vehicle engagement")
    check("CampaignShot.NBT_TARGET_PLAYER" not in (SRC / "CampaignBases.java").read_text(encoding="utf-8") and "if(ship==0&&incoming==null)continue;" in (SRC / "CampaignBases.java").read_text(encoding="utf-8"), "PAC missiles lock VS vehicles only, never a person")
    check("int inside = zones(d, p," in (SRC / "CampaignThreats.java").read_text(encoding="utf-8"), "HUD warnings for players without a vehicle too")
    b5 = (SRC / "CampaignBodies.java").read_text(encoding="utf-8")
    # 10-22: the range comes from CampaignShell.spawnRange, which is `materialize` unless the shell prototype is on (test_campaign_shell)
    shell_src = (SRC / "CampaignShell.java").read_text(encoding="utf-8")
    check('if(d.clock>=u.spawnRetryAt&&gap<=CampaignShell.spawnRange(d,u.kind)&&(u.kind==CampaignKind.SHIP||gap>=CampaignRuntime.SPAWN_MIN_AIR||repooled(d,u))&&(!CampaignRuntime.capped(u.kind)||CampaignRuntime.committed(u)||u.task.equals("SUPPLY")))candidates.add(u);' in b5 and "u.hostile==null||CampaignRuntime.near" not in b5
          and 'return on(d) && kind(k) ? Math.max(materialize, d.config.get("shell_far")) : materialize;' in shell_src, "virtual ships within materialize range become real TAOV vehicles; fighters/bombers once committed (caps) or a stronghold transport")
    check("static Vec3 liveGoal(" in b5 and "CampaignRuntime.acquire(l,d,u);" in b5, "live aircraft acquire players themselves and patrol instead of orbiting a stale point")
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
    check("LOCK_LEAD=60" in b9 and "d.clock-n.lastSalvo>=SALVO_GAP&&fireReady(d,n,n.lockShip,PAC_LEAD))ship=n.lockShip;" in b9 and "if(!n.coastal()||!fireReady(d,n,n.lockShip,COASTAL_LEAD))return;" in b9, "PAC and coastal launches wait for a 3 s fire-control lock (user 10-19)")
    check("IlluminateKind.TRACK" in b9 and "radar.contact,RadiatingEmitterKind.SEARCH,radar.radiating" in b9 and "CampaignThreats.locked(crew" in b9, "the lock shows on the target's RWR (targeted TRACK pulse; emitter stays SEARCH so bystanders are not 'locked') and as HUD LCK")
    check("&&!inEnvelope(l,d,n,p,pp))continue;" in b9 and "n.coastal()&&CampaignRuntime.zoneOf(d,u.node)==n.zone" in b9, "nodes engage inside their weapon envelope; coastal battery takes zone datalink tracks")
    sii = (SRC.parent / "radar/SensorIlluminateIndex.java").read_text(encoding="utf-8")
    check("a.rank() > b.rank() && b.tick - a.tick <= TTL ? a : b" in sii, "same-rank illumination refreshes instead of expiring at TTL")
    i9 = (SRC / "CampaignIntel.java").read_text(encoding="utf-8")
    check("boolean tracking=p.getUUID().equals(sensor.hostile)" in i9 and "SHOT_VIEW=2048" in i9, "radar stays on a held track; logical missiles drawn within 2048 blocks")
    c9 = (SRC / "CampaignCombat.java").read_text(encoding="utf-8")
    check("CampaignTerrain.floorAhead(l,s.pos,to)" in c9 and "CampaignTerrain.loadedAhead(l,s.pos,to)" in c9 and "floor>seaLevel+1?floor+ASM_TERRAIN_CLEAR" in c9, "anti-ship cruise clears coastal terrain, skims only over water")
    r9 = (SRC / "CampaignRuntime.java").read_text(encoding="utf-8")
    check("static String needed(" in r9 and "if(d.clock%200==0)rebalance(l,d);" in r9 and "new Random(mix(l.getSeed()^id*0x9E3779B97F4A7C15L" in r9, "every zone gets a PAC and a coastal battery; old saves rebalanced; node seeds decorrelated")
    check("火控" in (SRC / "CampaignDebug.java").read_text(encoding="utf-8"), "/campaign debug explains PAC/coastal fire control")
    b10 = (SRC / "CampaignBases.java").read_text(encoding="utf-8")
    check("static String siteProblem(" in b10 and "for(int ring=0;ring<=SEAT_RINGS&&root==null;ring++)" in b10 and "n.seatRetryAt=d.clock+SEAT_RETRY" in b10, "a component on water/obstructed re-seats on nearby dry ground instead of blocking the node")
    # ---- 10-19 full audit (five review lines) ----
    def rd(name): return (SRC / name).read_text(encoding="utf-8")
    cb, bo, rt, ba, it, te = rd("CampaignCombat.java"), rd("CampaignBodies.java"), rd("CampaignRuntime.java"), rd("CampaignBases.java"), rd("CampaignIntel.java"), rd("CampaignTerrain.java")
    check("if(!e.isAddedToWorld())BreadMissileVsSafety.rememberLaunchContext(e);" in cb, "logical shots carry their launch point (warhead safety no longer duds every ONIKS / unplaced-node PAC)")
    check("if(e.isRemoved()){s.ended=true;return;}" in cb and "s.shell.isRemoved())return null;" in cb, "CIWS/APS kills of campaign missiles count")
    check("if(++s.lostIncoming>INTERCEPT_GRACE){selfDestruct(l,s);return;}" in cb and "BLIND_LIMIT=60" in cb, "interceptors and blind SAMs self-destruct in the air instead of flying 10 km")
    check("if(exact.hasHit()){s.pos=exact.hit().location();impact(l,d,s,null);return;}" in cb and "tHit>=0&&tHit<=tTerrain" in cb, "terrain before a unit stops the round; fuze vs terrain: the earlier wins")
    check("victim.alive()&&!victim.live()" in cb and "isOurs(e)" in cb, "only rounds at virtual units are adopted; only our munitions")
    check("u.spawnRetryAt=d.clock+Math.min(2400,100L<<Math.min(5,u.spawnFails))" in bo, "per-unit spawn backoff: one unspawnable unit no longer blocks every spawn")
    check("airProgram(u.kind==CampaignKind.BOMBER,u.kind==CampaignKind.SHIP||u.kind==CampaignKind.BOMBER&&agm,false,u.kind==CampaignKind.FIGHTER)" in bo and "static String slug(" in bo, "bombers get the bombing program; slug keeps the blueprint name")
    check("TaovAirFlightBridge.release(l,ship,com.yourname.radaraddon.compat.taov.TaovPilotOwner.CAMPAIGN)" in bo and "BvrAirGhost.isPiloted(u.shipId)" in bo, "hulls without a ghost pilot are steered and released to TAOV's own attack AI")
    check("static void acquire(" in rt and "u.pos.distanceToSqr(pp)<near*near" in rt and "CampaignIntel.playerShip(player)==0&&!(u.kind==CampaignKind.HELI&&CampaignIntel.person(l,d,player)))continue;" in rt, "units engage player VS vehicles in zone or within materialize; a person on foot only by helicopters (10-20)")
    check("if(CampaignIntel.exempt(d,p))return;" in rt and "if(person&&(u.kind!=CampaignKind.HELI||!CampaignIntel.person(l,d,p)))return;" in rt and "d.clock-u.trackSeen<=CampaignIntel.TRACK_HOLD)return;" in rt, "engage: exempt ignored, pedestrians only by helicopters (10-20), focus kept while its track is fresh")
    check("static void lostContact(" in rt and '"PATROL":"RETURN"' in rt, "lost contact resumes patrol instead of using up the group")
    check("SURFACE_AIR=6000,SURFACE_SHIP=3000" in it and "if(!airborne(l,p)){" in it and "q.ownId=sensor.shipId" in it, "surface vessels are found by line of sight (slow ships no longer lost in MTI clutter)")
    check("static boolean deepWater(" in te and "if(!deepWater(l,p.x,p.z,SHIP_DEPTH)" in te and "public static boolean dry(" in te, "ships spawn/sail only in deep water; node sites must be dry")
    check("depth>=FOUNDATION_DEPTH" in ba and "CampaignRuntime.relocate(l,d,n," in ba and "static void relocate(" in rt, "shallow water is filled; a node that cannot be seated moves instead of hanging forever")
    check("SITE_MISSES[z]<SITE_GIVE_UP" in rt and "needed(d,f,-1,true)" in rt, "a zone without sites cannot starve the others; rebalance never replaces a destroyed node")
    check("authorized(l,p)){u.pending=new CompoundTag();" in ba and "n.lockShip==pd.getLong(\"target_ship\")" in ba, "a pending launch re-checks the lock/incoming at release")
    rw = rd("CampaignRewards.java")
    check("fullNotified" in rw and "TaovFactionBridge.available()" in rw, "rewards: money and research points settle independently, full inventory told once")
    cfg = rd("CampaignConfig.java")
    check("SECONDS.contains(key)&&value<(key.equals(\"lost_contact\")?5:1)" in cfg and 't.getInt("cfg_ver")<1' in cfg, "config: intervals at least 1 s, one-time migration")
    check("static boolean active(ServerLevel l)" in rd("CampaignProtection.java"), "node blocks protected only while the campaign runs on a live level")
    check("CampaignSnapshotPacket.cleared()" in rd("CampaignCommands.java") and "CampaignBodies.reconcile(l,d,u)" in rd("CampaignCommands.java"), "disable: live hulls recalled, client map cleared")
    check("hasCoast(l,d,f)" in rt and "Arrays.fill(COAST,null)" in rt, "coast detection per world (cleared on unload), no PAC pile-up on a missed coastal pick")
    rwr = (SRC.parent / "ew/EwRwrSampler.java").read_text(encoding="utf-8")
    check("e.kind() == RadiatingEmitterKind.TRACKING && e.shipId() == lockSource" in rwr, "RWR 'locked' only when a lock illumination targets this ship, not for every ship near a tracking radar")
    pool = (SRC.parent / "mixin/taov/MixinAIPoolArenaKeep.java").read_text(encoding="utf-8")
    check('getMethod("blocksPoolDiscard", long.class)' in pool and "POOLED.add(id);" in rd("CampaignBodies.java") and "revert(l,d,u);u.diagnostic=\"taov_pooled\"" in rd("CampaignBodies.java") and "CampaignBodies.member(csl, id)" in (SRC.parent / "ai/AiFarKeep.java").read_text(encoding="utf-8"), "TAOV may not pool/expire live campaign hulls (spawned fighters went straight back underground)")
    check("d.clock-n.lastSalvo>=SALVO_GAP" in rd("CampaignBases.java") and 'exploder.getPersistentData().getLong("CampaignSource") != 0 && e.getPersistentData().getLong("CampaignSource") != 0' in (SRC.parent / "combat/MunitionAirburst.java").read_text(encoding="utf-8"), "PAC/ASM launchers alternate; a campaign burst never sets off the campaign's own rounds")
    arm = (SRC.parent / "guidance/ArmSeeker.java").read_text(encoding="utf-8")
    check(arm.count("if (!EmitterWatch.isRadiating(sl, e.pos())) continue;") == 2, "ARM seeker never (re)acquires a destroyed/silent emitter left in the index")
    check("PRESENCE_GIVE_UP" in rd("CampaignBodies.java") and "spawnWhy" in rd("CampaignDebug.java"), "stuck hulls release their slot; debug shows why spawning waits")
    check("LOCK_MEMORY=100" in rd("CampaignBases.java") and "d.clock-n.lockSeen<=LOCK_MEMORY" in rd("CampaignBases.java") and "已锁定，未发射：" in rd("CampaignBases.java"), "a brief track gap keeps the lock timer; debug says why a ready coastal lock is not firing")
    check("static Vec3 hullPoint(" in rd("CampaignCombat.java") and "ASM_FUSE=1.5" in rd("CampaignCombat.java") and "never aim into the water" in rd("CampaignCombat.java"), "anti-ship terminal aims at the hull above the waterline, contact fuze (no bursts 40 m short in the sea)")
    check("SALVO_GAP=20" in rd("CampaignBases.java"), "the node's launchers fire 1 s apart")
    check("if(mobile&&cu!=null&&cu.live())return;" in rd("CampaignIntel.java") and "||u.live())continue;   // fixed" in rd("CampaignIntel.java"), "map markers of a unit disappear once it is a real VS vehicle")
    check("n.coastal()&&n.battleStart>=0&&d.clock>n.battleStart&&d.clock%(reload*2)==0" in rd("CampaignRuntime.java"), "coastal launchers reload during battle too")
    check("u.airFloor=top;" in rd("CampaignTerrain.java") and "probeBudget(now)" in rd("CampaignTerrain.java"), "virtual aircraft over unloaded chunks no longer wait forever for the height cache")
    check('Map.entry("fighter_cap",2d)' in rd("CampaignConfig.java") and 'Map.entry("bomber_cap",1d)' in rd("CampaignConfig.java") and "if(capped(u.kind)&&!committed(u)&&room(d,u.kind)<=0&&!takeSlot(d,u,p))return;" in rd("CampaignRuntime.java")
          and "if(slot(lead)==CampaignKind.FIGHTER?fighters<=0:bombers<=0)return;" in rd("CampaignRuntime.java") and "if(real>=cap){candidates.removeIf(u->CampaignRuntime.slot(u.kind)==k&&!CampaignFront.capExempt(d,u));" in rd("CampaignBodies.java")
          and "Math.min(BOMBERS,CampaignRuntime.room(d,CampaignKind.BOMBER))" in rd("CampaignRaids.java") and "Math.min(ESCORTS,CampaignRuntime.room(d,CampaignKind.FIGHTER))" in rd("CampaignRaids.java"),
          "at most fighter_cap (2) fighters and bomber_cap (1) bombers committed/real at once (stronghold aircraft use their own slots); reinforcements and raids only fill free slots")
    check('if("spawn_chunk_not_ready".equals(u.diagnostic)){if(u.spawnHoldUntil<0)u.spawnHoldUntil=d.clock+SPAWN_HOLD;' in rd("CampaignBodies.java") and "if(d.clock<u.spawnHoldUntil)return;" in rd("CampaignRuntime.java"),
          "a far spawn waits in place for its chunk (lease renewed each retry) instead of backing off while flying into unloaded chunks")
    check("public boolean armed(){return ammo>0||kind==CampaignKind.FIGHTER||kind==CampaignKind.SHIP||kind==CampaignKind.HELI;}" in rd("CampaignUnit.java") and 'if(u.task.equals("ENGAGE")&&u.armed()&&d.clock-u.trackSeen<=80)return true;' in rd("CampaignBodies.java")
          and "distanceToSqr(u.pos)<=BOMBER_GUN_RANGE*BOMBER_GUN_RANGE" in rd("CampaignBodies.java")
          and "u.fuel>900&&u.armed()?\"PATROL\":\"RETURN\"" in rd("CampaignRuntime.java"), "fighters/ships keep engaging with guns after their missiles are gone; bombers' guns defend within 600 blocks in any task")
    check("if(s.source!=0&&FleetRound.of(e)==FleetRound.ONIKS){f.maxTurnDegPerTick=ASM_TURN_DEG;" in rd("CampaignCombat.java") and "desired=asmSteer(s,desired);" in rd("CampaignCombat.java")
          and "s.pitchTrim=Math.max(0,Math.min(" in rd("CampaignCombat.java") and "ASM_OVERSHOOT_DEG=60" in rd("CampaignCombat.java"),
          "campaign P-800: turn drag / lower g, no 180° reversal after overshoot, pitch trim against the powered-flight sag")
    check('u.diagnostic="pose_default";' in rd("CampaignBodies.java") and 'u.diagnostic="pose_restore_failed";return false;' not in rd("CampaignBodies.java"),
          "a failed pose restore no longer aborts the bind (fire program, loadout, damage state still applied)")
    check("&&!takeSlot(d,u,p))return;" in rd("CampaignRuntime.java") and "if((u.live()||dist>mine+200)&&dist>worst)" in rd("CampaignRuntime.java"),
          "a live (or much nearer) aircraft takes a committed slot from a far virtual one")
    check('if(box!=null&&box.inflate(slack(prev,box)+2).contains(pos)){last[1]=now;HOW.put(p.getUUID(),"包围盒（保持）");' in rd("CampaignPlayerShip.java") and "LAG_TICKS=4" in rd("CampaignPlayerShip.java"),
          "fast flight keeps the player's ship (bounding-box detection no longer flickers to 'not in a vehicle')")
    check("if(hd<standoff+300){" in rd("CampaignRuntime.java") and "gap>=CampaignRuntime.SPAWN_MIN_AIR" in rd("CampaignBodies.java"), "virtual aircraft wait on the standoff ring and never materialize in a player's face")
    check('putInt("CampaignLane",rank%2==0?1:-1)' in rd("CampaignBases.java") and 'e.getPersistentData().getInt("CampaignLane")' in rd("CampaignCombat.java"), "a coastal salvo's two rounds fly separate lanes instead of nose-to-tail on one line")
    check("HELI(120,10,5,14,35)" in rd("CampaignKind.java") and "static CampaignKind slot(CampaignKind k){return k==CampaignKind.HELI?CampaignKind.FIGHTER:k;}" in rd("CampaignRuntime.java")
          and "if(u.kind==CampaignKind.HELI&&CampaignIntel.airborne(l,p))return;" in rd("CampaignRuntime.java") and "if(foe==null||CampaignIntel.airborne(l,foe))return false;" in rd("CampaignBodies.java")
          and "airProgram(false,false,false,false,true,agm)" in rd("CampaignBodies.java"), "helicopters: ships only, share the fighter slots, helicopter fire program")
    check('BOMBER_LOADOUTS={"default:il-28bomb","default:il-28torpedo","default:il-28mine","default:il-28AGM"}' in rd("CampaignRuntime.java") and "if(bomber)u.blueprint=CampaignRuntime.BOMBER_RAID;" in rd("CampaignRaids.java")
          and all((ROOT / "src/main/resources/data/radaraddon/ai_schematics" / f).exists() for f in ("default-il-28torpedo.nbt","default-il-28mine.nbt","default-il-28AGM.nbt","default-rseji-AGM.nbt","default-rseji.nbt")),
          "bombers draw bomb/torpedo/mine/AGM loadouts (raids keep bombs); every blueprint is bundled")
    check("if(n.reserve>0&&r.nextInt(2)==0&&d.units.values().stream().noneMatch(u->zoneOf(d,u.node)==n.zone&&u.alive()&&u.kind==CampaignKind.SHIP)&&CampaignTerrain.spawnShip(l,d,n))n.reserve--;" in rd("CampaignRuntime.java"),
          "ships roll on their own each patrol period (no longer 1/9 and blocked by any bomber/helicopter in the zone)")
    check("Vec3 w=VsPhysics.pointToWorld(ship,raw,false);if(inWorld(w))return w;" in rd("CampaignIntel.java") and "SHIPYARD_EDGE=27_000_000" in rd("CampaignIntel.java")
          and "p.getEyePosition()" not in rd("CampaignIntel.java") and "p.position().distanceToSqr" not in rd("CampaignRuntime.java"),
          "a seated player's shipyard position is always converted to world space (node 31 M blocks away bug)")
    check("bits |= 1 << (u.kind == CampaignKind.HELI ? HEL : FTR)" in rd("CampaignThreats.java") and "public record CampaignThreatPacket(short mask)" in rd("CampaignThreatPacket.java"), "HEL warning when a helicopter engages you")
    check("Math.floorMod(d.clock+p.getId(),VISUAL_TICKS)==0" in rd("CampaignIntel.java") and "AIR_PROBE_TICKS=100" in rd("CampaignTerrain.java"), "spark 10-19: visual sighting raycasts and virtual-aircraft noise probes throttled")
    br = (SRC.parent / "arena/TaovAiBridge.java").read_text(encoding="utf-8")
    check("public static boolean ensurePoolSlot(ServerLevel level)" in br and "if (pickAvailableInDimension(manager, dim) >= 0) return true;" in br and "TaovAiBridge.ensurePoolSlot(l)" in rd("CampaignBodies.java"), "campaign spawn takes a TAOV pool slot first (join taov-blank only when none is free)")
    aw = (SRC.parent / "client/hmd/AamWarmupClient.java").read_text(encoding="utf-8")
    check("private static Vec3 lockPin(" in aw and "Vec3 pin = lockPin(mc, shipId, feed);" in aw and "AirborneHmdHud.visorCenter(mc, shipId, null)" not in aw, "radar AAM warm-up reaches LOCK on targets the client has no ship for (campaign virtual units, far ships)")
    check("static int genHeight(" in rd("CampaignTerrain.java") and rd("CampaignTerrain.java").count("getGenerator().getBaseHeight")==1 and "SITE_MISSES[zone]++;continue;" in rd("CampaignRuntime.java"), "generator height probes memoised; rebalance stops re-searching failing zones")
    check("最近实体敌机" in rd("CampaignDebug.java") and "public static boolean holdsPilotNow(" in rd("CampaignBodies.java"), "/campaign debug explains the nearest live enemy aircraft (engaging, sees you, may fire, who flies it)")
    print(("FAIL %d" % len(FAILS)) if FAILS else "PASS campaign threat hud")
    return 1 if FAILS else 0


if __name__ == "__main__":
    sys.exit(main())
