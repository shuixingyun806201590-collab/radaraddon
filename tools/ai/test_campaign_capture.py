"""Strongholds, wave defence (10-23; replaces the 10-20 two-hour hold and engineer retake).

Coastal node launchers + radar destroyed -> stronghold (one at a time, others queue), 5 waves of slot-rotated aircraft,
bomber formations from wave 2, a ch53 transport mid-wave and at the end of every wave, side missions between waves,
lost when the transport lands its pallet or the node is left empty, captured after wave 5.

1. Runs the real CampaignSite / SiegeSlot / CampaignSiege (save/load, animation, per-wave cooldowns) against small stubs.
2. Source contracts for the server flow and the client UI (the rest needs a running server).
Run: python tools/ai/test_campaign_capture.py
"""
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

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


STUBS = {
    "net/minecraft/nbt/Tag.java": """package net.minecraft.nbt; public interface Tag { int TAG_INT=3,TAG_LONG=4,TAG_COMPOUND=10; }""",
    "net/minecraft/nbt/ListTag.java": """package net.minecraft.nbt; public class ListTag extends java.util.ArrayList<Tag> implements Tag {}""",
    "net/minecraft/nbt/CompoundTag.java": """package net.minecraft.nbt; import java.util.*;
public class CompoundTag implements Tag { final Map<String,Object> m=new HashMap<>();
 public boolean contains(String k){return m.containsKey(k);}
 public boolean contains(String k,int type){Object v=m.get(k);return type==TAG_INT?v instanceof Integer:type==TAG_LONG?v instanceof Long:v!=null;}
 public void putInt(String k,int v){m.put(k,v);} public int getInt(String k){return (Integer)m.getOrDefault(k,0);}
 public void putLong(String k,long v){m.put(k,v);} public long getLong(String k){return (Long)m.getOrDefault(k,0L);}
 public void putDouble(String k,double v){m.put(k,v);} public double getDouble(String k){return (Double)m.getOrDefault(k,0d);}
 public void putBoolean(String k,boolean v){m.put(k,v);} public boolean getBoolean(String k){return (Boolean)m.getOrDefault(k,false);}
 public void putString(String k,String v){m.put(k,v);} public String getString(String k){return (String)m.getOrDefault(k,"");}
 public void putLongArray(String k,long[] v){m.put(k,v.clone());} public long[] getLongArray(String k){return m.get(k) instanceof long[] a?a.clone():new long[0];}
 public void put(String k,Tag v){m.put(k,v);} public ListTag getList(String k,int type){return m.get(k) instanceof ListTag l?l:new ListTag();}
 public void putUUID(String k,UUID v){m.put(k,v);} public boolean hasUUID(String k){return m.get(k) instanceof UUID;} public UUID getUUID(String k){return (UUID)m.get(k);} }""",
    "net/minecraft/core/BlockPos.java": """package net.minecraft.core;
public class BlockPos { final long v; BlockPos(long v){this.v=v;} public static BlockPos of(long v){return new BlockPos(v);} public long asLong(){return v;}
 public boolean equals(Object o){return o instanceof BlockPos b&&b.v==v;} public int hashCode(){return Long.hashCode(v);} }""",
    "net/minecraft/world/phys/Vec3.java": """package net.minecraft.world.phys;
public class Vec3 { public static final Vec3 ZERO=new Vec3(0,0,0); public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public double lengthSqr(){return x*x+y*y+z*z;} }""",
    "com/yourname/radaraddon/campaign/CampaignUnit.java": """package com.yourname.radaraddon.campaign; import net.minecraft.nbt.CompoundTag; import net.minecraft.world.phys.Vec3;
public final class CampaignUnit { public static void vector(CompoundTag t,String p,Vec3 v){t.putDouble(p+"x",v.x);t.putDouble(p+"y",v.y);t.putDouble(p+"z",v.z);}
 public static Vec3 vector(CompoundTag t,String p){return new Vec3(t.getDouble(p+"x"),t.getDouble(p+"y"),t.getDouble(p+"z"));} }""",
    "com/yourname/radaraddon/campaign/CampaignNode.java": """package com.yourname.radaraddon.campaign;
public final class CampaignNode { public static boolean validType(String t){return t.equals("PAC")||t.equals("RADAR")||t.equals("STRIKE")||t.equals("COASTAL")||t.equals("DEPOT");} }""",
    "com/yourname/radaraddon/campaign/CampaignKind.java": """package com.yourname.radaraddon.campaign; public enum CampaignKind { FIGHTER, BOMBER, HELI }""",
    "com/yourname/radaraddon/campaign/SiteProbe.java": """package com.yourname.radaraddon.campaign; import net.minecraft.world.phys.Vec3;
public class SiteProbe { static int n; static void ok(boolean b,String s){n++;if(!b)throw new AssertionError(s);}
 public static void main(String[] a){
  CampaignSite s=new CampaignSite();s.id=3;s.node=5;s.zone=2;s.state=CampaignSite.CONTESTED;s.nodeType="PAC";s.pos=new Vec3(100,64,-200);
  s.changedAt=1000;s.fromRadius=0;s.radius=CampaignSite.CONTESTED_R;s.fast=true;s.wave=3;s.phase=CampaignSite.SIDE;s.waveEnd=9000;s.endSent=true;s.failures=2;s.airExtra=2;s.bomberExtra=1;
  s.transport=java.util.UUID.randomUUID();s.transportEnd=true;s.hover=200;s.side.add(new int[]{100012,1});s.sidePos.add(new Vec3(1,0,2));s.ready[5]=777;s.formation=42;s.emptySince=-1;
  SiegeSlot slot=new SiegeSlot();slot.bomber=true;slot.type=5;slot.unit=java.util.UUID.randomUUID();slot.arrivedAt=50;s.slots.add(slot);s.presence.put(slot.unit,400L);s.pallet.add(net.minecraft.core.BlockPos.of(123456L));
  CampaignSite r=CampaignSite.load(s.save());
  ok(r.id==3&&r.node==5&&r.zone==2&&r.state==0&&r.phase==1&&r.wave==3&&r.waveEnd==9000&&r.endSent&&r.fast&&r.pos.z==-200,"save/load round trip: wave state");
  ok(r.failures==2&&r.airExtra==2&&r.bomberExtra==1&&r.transport.equals(s.transport)&&r.transportEnd&&r.hover==200&&r.formation==42,"save/load: penalties, transport, formation");
  ok(r.side.size()==1&&r.side.get(0)[0]==100012&&r.side.get(0)[1]==1&&r.sidePos.get(0).z==2&&r.ready[5]==777,"save/load: side zones and cooldowns");
  ok(r.slots.size()==1&&r.slots.get(0).bomber&&r.slots.get(0).type==5&&r.slots.get(0).unit.equals(slot.unit)&&r.presence.get(slot.unit)==400L&&r.pallet.size()==1,"save/load: slots, presence, pallet");
  ok(Math.abs(s.radiusAt(1000)-0)<1e-9,"animation starts at the old radius");
  ok(Math.abs(s.radiusAt(1000+CampaignSite.ANIM_TICKS)-CampaignSite.CONTESTED_R)<1e-9,"animation ends at the target radius");
  double mid=s.radiusAt(1000+CampaignSite.ANIM_TICKS/2);ok(mid>0&&mid<CampaignSite.CONTESTED_R,"zone shrinks gradually (hole grows)");
  s.animateTo(CampaignSite.CAPTURED_R,1000+CampaignSite.ANIM_TICKS/2);ok(Math.abs(s.radiusAt(1000+CampaignSite.ANIM_TICKS/2)-mid)<1e-9,"retargeting mid-animation has no jump");
  ok(Math.abs(s.radiusAt(1000+CampaignSite.ANIM_TICKS*2)-CampaignSite.CAPTURED_R)<1e-9,"capture grows the hole to CAPTURED_R");
  s.animateTo(0,999999);ok(s.radiusAt(999999+CampaignSite.ANIM_TICKS)==0,"a lost stronghold closes the hole");
  CampaignSite c=new CampaignSite();c.state=CampaignSite.CLOSING;CampaignSite q=new CampaignSite();q.state=CampaignSite.QUEUED;ok(s.active()&&!c.active()&&q.active(),"queued holds the node, closing does not");
  boolean threw=false;try{var t=s.save();t.putInt("zone",9);CampaignSite.load(t);}catch(IllegalArgumentException e){threw=true;}ok(threw,"bad zone rejected");
  threw=false;try{var t=s.save();t.putInt("wave",6);CampaignSite.load(t);}catch(IllegalArgumentException e){threw=true;}ok(threw,"wave above 5 rejected");
  var old=new net.minecraft.nbt.CompoundTag();old.putInt("id",1);old.putInt("zone",0);old.putString("type","PAC");old.putLong("hold",50);old.putLong("need",144000);old.putLong("wave",54000);
  ok(CampaignSite.load(old).wave==0,"an old hold-mode save loads (wave 0 = restart at wave 1)");
  CampaignSite w=new CampaignSite();w.wave=1;long w1=CampaignSiege.cooldown(w,0);w.wave=3;long w3=CampaignSiege.cooldown(w,0);
  ok(w1==180*20&&w3==180*20,"normal cooldown never exceeds three minutes");
  w.wave=5;ok(CampaignSiege.cooldown(w,2)==120*20,"15 seconds shorter for each completed wave below the cap");
  w.wave=1;ok(CampaignSiege.cooldown(w,2)==180*20&&CampaignSiege.cooldown(w,1)==180*20&&CampaignSiege.cooldown(w,4)==180*20&&CampaignSiege.cooldown(w,7)==180*20,"fighter, helicopter and bomber cooldown ceiling");
  w.airExtra=1;w.bomberExtra=1;ok(CampaignSiege.airCap(w)==3&&CampaignSiege.bomberCap(w)==2,"failed side mission adds slots");
  ok(CampaignSiege.waveTicks(w,750*20L)==15000&&CampaignSiege.hoverTicks(w)==600&&CampaignSiege.sideTicks(w)==9600&&CampaignSiege.repairTicks(w)==6000&&CampaignSiege.invulnTicks(w)==12000,"750 second waves, 30 s hover, 8 min side, 5 min repair, 10 min invulnerable");
  ok(CampaignSiege.waveTicks(w,900*20L)==18000,"configured duration reaches normal waves");
  w.fast=true;ok(CampaignSiege.waveTicks(w,750*20L)==3600&&CampaignSiege.cooldown(w,0)==1200,"fast fixture still has its own timers");
  w.fast=false;w.failures=0;long e0=CampaignSiege.extendTicks(w);w.failures=1;ok(e0==6000&&CampaignSiege.extendTicks(w)==8400,"formation drop extends 5 min (7 after a failed side mission)");
  System.out.println("SITE "+n+" checks");
 } }""",
}


def probe():
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        print("SKIP probe: no JDK")
        return
    with tempfile.TemporaryDirectory() as t:
        t = Path(t)
        for rel, text in STUBS.items():
            p = t / "src" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
        for name in ("CampaignSite.java", "SiegeSlot.java", "CampaignSiege.java", "NukeMission.java"):
            shutil.copy(C / name, t / "src/com/yourname/radaraddon/campaign" / name)
        files = [str(p) for p in (t / "src").rglob("*.java")]
        r = subprocess.run([javac, "-J-Duser.language=en", "-encoding", "UTF-8", "-d", str(t / "out")] + files, capture_output=True, text=True)
        check(r.returncode == 0, "CampaignSite compiles: " + r.stderr[-600:])
        if r.returncode:
            return
        r = subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.campaign.SiteProbe"], capture_output=True, text=True)
        check(r.returncode == 0 and "SITE 22 checks" in r.stdout, "CampaignSite behaviour: " + (r.stdout + r.stderr)[-600:])


probe()

front = rd("CampaignFront.java")
rt = rd("CampaignRuntime.java")
bodies = rd("CampaignBodies.java")
siege = rd("CampaignSiege.java")
raids = rd("CampaignRaids.java")
# 1. Coastal nodes enter a contest. Air-defence nodes retain their independent repair cycle.
check("if(!CampaignPacCycle.manages(n)&&any&&eye!=null&&!eye.alive()&&!weapons){scuttle(l,d,n);" in rt
      and "if(!any&&!CampaignPacCycle.manages(n))" in rt and "CampaignFront.contest(l,d,n);return;}" in rt,
      "coastal launchers and radar destroyed: open a stronghold")
check('if(CampaignPacCycle.manages(n))return;' in front.split("public static void contest(")[1].split("private static void open(")[0]
      and 'if(!(n.type.equals("PAC")||n.coastal())||n.nuked||holdsNode(d,n.id)' in front,
      "managed air-defence sites repair separately; coastal sites can contest once, never in fallout")
check("if(free(l,d))open(l,d,s);" in front and "return current(d)==null&&" in front and "s.state=CampaignSite.QUEUED" in front, "one contest at a time (and none during a town siege, PL-016 S3); others queue")
check("if(s.active()&&s.radius>0&&" in front, "a queued site digs no hole")
check("if(n.depot()||CampaignFront.holdsNode(d,n.id))return;" in rt, "a queued/contested/captured node is not rebuilt elsewhere and does not repair itself")
# 2. waves and slot rotation
check("WAVES=5" in siege and "COOLDOWN={240,360,180,360,180,360,360,360,240,300,240,300,300,360}" in siege and "FROM_WAVE={1,2,1,3,2,3,4,5,1,3,2,2,2,3}" in siege, "5 waves; per-type cooldowns; types open by wave")
check('"default:il-28ARM","default:il-28jdam"' in siege and 'TRANSPORT="default:ch53-2",TRANSPORT_OLD="default:ch53"' in siege, "bomber slot types and the ch53 transport")
check("s.ready[slot.type]=d.clock+CampaignSiege.cooldown(s,slot.type);" in front and "CampaignSiege.cooldown(s,slot.type)/2" in front, "death: full cooldown; turned back: half")
check("d.clock-slot.lastTarget>=CampaignSiege.noTargetTicks(s)" in front, "3 minutes without a target after arriving: goes home")
check("if((!flying||doubles)&&(best<0||fit>bestFit||fit==bestFit&&s.ready[t]<s.ready[best]))best=t;" in front, "a type with a target now first (CZ-1), then whichever type is ready first goes next")
check("boolean doubles=used>=open;" in front, "slots beyond the types open (a failed side mission's extra) may fly a second of a type")
check("for(int i=0;i<CampaignSiege.airCap(s);i++)spawnSlot(l,d,s,0,in);" in front, "wave 1 opens with the transport and fighters for air control")
check("if(spawnSlot(l,d,s,t,in))left--;" in front and "else skipped|=1<<t;" in front
      and "if((skipped&(1<<t))!=0" in front and "CampaignRuntime.room(d,k)<=0" in front,
      "a blocked class leaves its seat free for a different eligible type")
# 3. bomber formation
check("int count=Math.min(CampaignRuntime.room(d,CampaignKind.BOMBER)," in front
      and "s.failures>0?CampaignSiege.FORMATION_PUNISHED:CampaignSiege.FORMATION);" in front
      and "FORMATION=2,FORMATION_PUNISHED=3" in siege and "if(s.wave<2)return;" in front,
      "from wave 2, normal and penalty formations respect remaining bomber seats")
check("ExplosionInteraction.NONE" in raids and "CampaignFront.egress(u)" in raids, "formation bombs keep the terrain; empty bombers fly on")
check("new LittlebombEntity(" in raids and "MiluStrikeOps.NBT_NOGRIEF" in raids and "BombBallistics.impact(" in raids and "isPositionEntityTicking" in raids, "raid bombers drop real little bombs ahead of the target (formation ones break no blocks); no ticking chunk -> ground blast")
bodies_src = (ROOT / "src/main/java/com/yourname/radaraddon/campaign/CampaignBodies.java").read_text(encoding="utf-8")
bundled_src = (ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/DsBundledAiSchematics.java").read_text(encoding="utf-8")
bridge_src = (ROOT / "src/main/java/com/yourname/radaraddon/arena/TaovAiBridge.java").read_text(encoding="utf-8")
check("public static boolean schematicMissing(" in bridge_src and "TaovAiBridge.schematicMissing(" in bodies_src
      and "AIVehicleUnit template=spawnable(u.blueprint);" in bodies_src and "template=find(" not in bodies_src[bodies_src.index("private static boolean materialize("):bodies_src.index("static int countHull(")],
      "campaign never spawns a pool row whose schematic TAOV has not loaded (falls back instead)")
check("dropOrphan(l,result.id)" in bodies_src, "a failed spawn that still returns a hull id gets that hull removed")
runtime_src = (ROOT / "src/main/java/com/yourname/radaraddon/campaign/CampaignRuntime.java").read_text(encoding="utf-8")
check("Vec3[] fs=holding?null:CampaignSteer.slot(d,u);" in runtime_src, "a virtual formation wingman holds on the no-spawn ring instead of following its real lead over the site")
check("if(!formationMate(d,u))return;formation=u.group;continue;" in bodies_src and "if(formation!=0&&u.group!=formation)continue;" in bodies_src, "a stronghold formation spawns together in one tick")
check("if(!u.live()||!dropBomb(" in raids, "only a real bomber drops a visible bomb; a virtual one keeps the ground blast")
front_src = (ROOT / "src/main/java/com/yourname/radaraddon/campaign/CampaignFront.java").read_text(encoding="utf-8")
check("if(end){all(l,\"§a[战役] 据点 #\"+s.id+\" 的敌方运输直升机迟迟未到" in front_src and "waveCleared(l,d,s);return false;}" in front_src, "an end transport that never arrives ends the wave as held (no endless 00:00)")
check("static boolean attacking(ServerLevel l,CampaignUnit u){return focus(l,u.shipId)>0;}" in bodies_src and "CampaignHeliSteer.strafe(l,ship,u,CampaignIntel.playerPos(prey),prey.getDeltaMovement());" in bodies_src, "a gunship on a person on foot is flown by the campaign (gun run), never handed to TAOV's idle AI")
heli2 = (ROOT / "src/main/java/com/yourname/radaraddon/campaign/CampaignHeliSteer.java").read_text(encoding="utf-8")
guns = (ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/DsTaovGuns.java").read_text(encoding="utf-8")
check("DsMountedGuns.fire(l,ship,sid,aim,FIRE_CONE)" in heli2 and "if (minDot < 0.99) velocity = desired.normalize().scale(velocity.length());" in guns, "the gun run fires the TAOV guns inside a 20 degree cone, the round slewed onto the lead point")
check("LAST_FLOWN" in heli2 and "TURN_SINCE.remove(sid);FLY_UNTIL.remove(sid);PASSING.remove(sid);" in heli2, "a reused hull id does not inherit an old turn timer")
coll = (ROOT / "src/main/java/com/yourname/radaraddon/campaign/CampaignCollision.java").read_text(encoding="utf-8")
check("if(u.live()){doublebefore=u.hp;untracked(l,d,event,u,at,power,owner);if(u.hp<before)DispatchCombat.hit(l,shot);continue;}" in "".join(coll.split()) and "AiCombatMass.isTaovAi(u.shipId))return;" in coll, "a live campaign hull TAOV does not count as AI still takes blast damage")
wfcs = (ROOT / "src/main/java/com/yourname/radaraddon/WeaponFlightChunkSupport.java").read_text(encoding="utf-8")
fcg = (ROOT / "src/main/java/com/yourname/radaraddon/vs2/FarCoordEntityGuard.java").read_text(encoding="utf-8")
check("tryRplQueue" not in wfcs and "queueForceLoad\"" not in wfcs and "addRegionTicket(TICKET, new ChunkPos(ncx, ncz), 1, new ChunkPos(ncx, ncz), true)" in wfcs, "weapon flight no longer queues RPL synchronous chunk loads (CBC world tick); look-ahead is an async ticket")
check("if (fake && aiPilotOverUnloaded(sl, entity)) return true;" in fcg and "\"AiBoundFakePlayer\"" in fcg, "a TAOV AI pilot over unloaded chunks skips its tick instead of generating them on the server thread")
heli_src = (ROOT / "src/main/java/com/yourname/radaraddon/campaign/CampaignHeliSteer.java").read_text(encoding="utf-8")
check("if(now-since<TURN_LIMIT)" in heli_src and "FLY_UNTIL.put(sid,now+FLY_ON)" in heli_src and "hover turn stalled" in heli_src, "a helicopter stuck turning on the spot flies on (TAOV turns it) instead of hovering in place for good")
check("boolean none=owner(d,s)==null;" in front_src and "敌方已无可出动的节点" in front_src, "no intact node left anywhere: transports skipped and the wave is held at its end (no 00:00 forever)")
check("static Vec3 entry(ServerLevel l,CampaignSite s)" in front_src and "ENTRY_R=1500" in front_src and front_src.count("entry(l,s)")>=3, "stronghold aircraft appear on a random bearing 2.6 km out (transport, slots, formation)")
intel_src = (ROOT / "src/main/java/com/yourname/radaraddon/campaign/CampaignIntel.java").read_text(encoding="utf-8")
check("if(ship==null&&(p.onGround()||p.isInWater()))return false;" in intel_src, "a player standing on a tree canopy is not 'in the air'")
check("fileKey(keyClz, file)" in bundled_src and "loaded.put(named, alias)" in bundled_src, "bundled schematics also registered under their file-name key (default:rseji-AGM)")
check("u.pos.add(h.normalize().scale(800))" in front and "vanish(l,d,u)" in front, "egress 800 blocks then vanish")
check("s.waveEnd+=CampaignSiege.extendTicks(s)" in front and "s.formationDropped&&!killed?d.clock" in front, "each successful drop extends the wave; untouched formation: next one at once")
check("CampaignFront.formationHit(l,siege)" in raids and "if(s.formationDropped)return;s.formationDropped=true;if(s.endSent)return;" in front, "the extension comes with the first bomb, not after the formation has left")
check(all('!u.armed()&&!u.task.equals("EGRESS")))u.task="RETURN"' in "".join(src.split())
          for src in (bodies,rd("CampaignShipState.java"),rd("CampaignShell.java"))), "empty formation bombers keep their egress in every representation")
# 4. transport: mid and end of every wave, hover 30 s within 100 m, pallet
check('Map.entry("capture_hold",750d)' in rd("CampaignConfig.java")
      and 's.waveEnd=d.clock+CampaignSiege.waveTicks(s,d.config.ticks("capture_hold"))' in front
      and 's.waveStart+CampaignSiege.waveTicks(s,d.config.ticks("capture_hold"))/2' in front
      and "d.clock>=s.waveEnd" in front, "both the halfway transport and wave end follow the configured hold duration")
check("return flat(t.pos,s.pos)<=DROP_R&&(t.pos.y<=dropHeight(l,s.pos)+8||waited>=STATION_WAIT)||waited>=STATION_GIVE_UP;" in front and "if(onStation(l,d,s,t)){" in front and "landPallet(l,s);fail(" in front, "hover only counts for a real transport held over the centre at the drop height; landing the pallet loses the site")
check("s.hover==0&&d.clock-t.born>CampaignSiege.transportTimeout(s)" in front and "if(!spawnTransport(l,d,s,end)){if(end)s.endSent=false;" in front, "a transport that never starts its drop is replaced, not left to fly until its fuel runs out (free wave)")
check("||waited>=STATION_GIVE_UP;" in front and "STATION_GIVE_UP=45*20" in front, "45 s anywhere over the site starts the drop (a transport drifting off the centre or not sinking never dropped)")
check("int blocks=countHull(l,ship);if(blocks>100)u.hullBlocks=blocks;" in bodies and "CampaignBodies.countHull(e.level,ship)+(int)Math.round(e.amount)" in rd("CampaignEvents.java"), "block damage scaled by the real hull size (it stayed at 100: 100 blocks off any hull killed it)")
check("new Vec3(g.x+off.x/r*HELI_STANDOFF,g.y,g.z+off.z/r*HELI_STANDOFF)" in bodies, "a held helicopter that may not attack stands off instead of hovering on the player")
check("Vec3[] fs=holding?null:CampaignSteer.slot(d,u);" in rt and "static Vec3[] slot(CampaignSavedData d,CampaignUnit u)" in rd("CampaignSteer.java"), "the formation flies its slots while still virtual (forms up soon after take-off)")
check("SHOW_NEW=6,SHOW_AGAIN=5,SHOW_EVERY=120" in rd("client/CampaignFrontHud.java") and "if(now<showUntil)ContestHud.incoming(" in rd("client/CampaignFrontHud.java"), "inbound markers: 6 s for a new group, then 5 s every 2 min")
check("u.hp=CampaignKind.HELI.hp*CampaignSiege.TRANSPORT_HP;" in front and "TRANSPORT_HP=2" in siege, "the transport takes two missiles (one left it at half on TAOV's own bar but dead in the campaign)")
check("STATION_AT.remove(s.id);return false;" in front and "CampaignFront.clearTransient();" in rt, "drop wait resets off the centre; per-site transient maps cleared on level unload")
check("AiAltitude.floorAhead(l,u.pos.x,u.pos.z,nose.x,nose.z,nose.x,nose.z)+CRUISE_AGL" in rd("CampaignHeliSteer.java"), "campaign helicopters climb for the ground ahead")
check("transformDirectionToWorld(ship,new Vec3(0,0,1))" in rd("CampaignHeliSteer.java") and "flightFacing" not in rd("CampaignHeliSteer.java") and "Vec3 nose=nose(l,ship,sid);" in rd("CampaignHeliSteer.java"), "helicopter nose = TAOV's flight axis, local +Z (the ai_flight facing made steering and TAOV pull 90 degrees apart on the ch53)")
check("double done=at==null?s.hover:s.hover-20+Math.min(20,d.clock-at);" in front, "the pallet goes down smoothly from the last counted second (no saw-tooth)")
check("if(end){waveCleared(l,d,s);return false;}" in front, "shooting down the end transport clears the wave")
check('u.task.equals("SUPPLY")||u.task.equals("EGRESS"))return;' in rt and "CampaignHeliSteer.fly(l,ship,u,new Vec3(u.lastKnown.x,CampaignFront.dropHeight(l,u.lastKnown),u.lastKnown.z),true)" in bodies, "transport never diverts; holds over the site's centre and settles to the drop height")
heli = rd("CampaignHeliSteer.java")
check("HeliAirHover.pulse(sid)" in heli and "if(dot<ALIGN&&now>=FLY_UNTIL.getOrDefault(sid,0L)){" in heli and "tickHoverYaw(l,ship,com.yourname.radaraddon.compat.taov.TaovPilotOwner.CAMPAIGN,Math.copySign(Math.min(1,Math.abs(diff)/18),diff))" in heli and "if(u.kind==CampaignKind.HELI){" in bodies, "campaign helicopters fly as helicopters: yaw allowed, nose round before moving (no crabbing, no fixed-wing loops)")
check('u.task.equals("SUPPLY")||u.kind==CampaignKind.BOMBER' in bodies, "the transport gets a live slot first")
check("CampaignFront.palletAt(l,p)" in rd("CampaignProtection.java"), "the pallet cannot be broken or blown up")
# 10-23 in game: the ch53 was torn down as the "idle" fighter-cap unit and then flew virtually onto the player, never spawning.
shell = "".join(rd("CampaignShell.java").split())
check("CampaignKind[]{CampaignKind.FIGHTER,CampaignKind.HELI,CampaignKind.BOMBER}" in bodies
      and "int cap=CampaignRuntime.cap(d,k),real=CampaignShell.mobile(d,k);" in bodies
      and "!AirRoute.runwayMotion(x)&&!mustBeReal(d,x)" in bodies
      and '(!CampaignRuntime.committed(x)||needsLift&&x.hostile==null&&!x.task.equals("RAID"))' in bodies
      and "if(real>=cap){candidates.removeIf(u->u.kind==k);" in "".join(bodies.split()),
      "all aircraft count toward their own seats; never evict the transport or runway traffic as idle")
check('!x.task.equals("SUPPLY")' in bodies and "transportWaits" in bodies, "a waiting transport may take any quiet live slot; the transport is never evicted")
check('transportWaits?!x.task.equals("RAID")&&!x.task.equals("EGRESS")&&CampaignRuntime.near(l,x.pos)>CampaignRuntime.SPAWN_MIN_AIR' in bodies, "a waiting transport evicts no formation bomber and nothing in front of a player")
check('||u.task.equals("SUPPLY")||u.task.equals("RAID")&&CampaignFront.formationSite(d,u)!=null)){' in rt
      and "double ring=SPAWN_MIN_AIR+300;" in rt and "holding=true;" in rt,
      "the transport and formation hold outside the no-spawn ring however often their spawns failed")
check("if(CampaignWreck.falling(u))return true;" in bodies, "a shot-down hull is flown by CampaignWreck alone")
side_view = rd("CampaignSiegeView.java")
check(side_view.index('a.putInt("pay",pay)') < side_view.index("if(s.state!=CampaignSite.CONTESTED)return a;"), "a captured site still sends the wave count and the viewer's pay")
check("public static boolean sideVehicle(CampaignUnit u){return !u.kind.mobile()&&siegeUnit(u);}" in front and "if(sideVehicle(u)&&u.group==group(s)&&u.alive())" in front, "side vehicles known by their group (engage() rewrites task)")
check("!CampaignFront.sideVehicle(u)){CampaignNode home" in rd("CampaignCombat.java") and "u.alive()&&!CampaignFront.sideVehicle(u));" in rt, "side vehicles share neither their host's invulnerability nor keep it alive")
check('s.wave=t.contains("wave",Tag.TAG_INT)?t.getInt("wave"):0;' in rd("CampaignSite.java"), "an old save's long \"wave\" (next bomber time) is not read as the wave number")
check('if(u.task.equals("RETURN")&&!u.shell&&distance>d.config.get("materialize")' in bodies, "a live aircraft flying home past materialize gives its physics slot back (10-23: 6/6 held 3300 blocks out)")
check("for(CampaignUnit x:far)if(virtualize(l,d,x))break;" in bodies, "slot eviction tries the next unit when the farthest cannot be torn down")
check('returnphysics(d)<d.config.get("live_limit")&&(!CampaignRuntime.capped(k)||mobile(d,k)<CampaignRuntime.cap(d,k));' in shell
      and "boolean slot = hasSlot(d,u.kind);" in rd("CampaignShell.java")
      and "if(!CampaignShell.hasSlot(d,u.kind))continue;" in bodies.split("for(CampaignUnit u:candidates){")[1].split("boolean made=materialize(")[0]
      and "transportOver" not in bodies and "OVER_LIMIT" not in bodies,
      "no over-limit exception for a transport, formation sibling or shell returning to physics")
check("boolean forced=distance>2*CampaignShell.dropRange(d,u.kind)&&d.clock-u.farSince>=FAR_FORCE;" in bodies,
      "distant real hulls eventually yield their seats")
check('u.diagnostic="far_wait"' in bodies and 'u.diagnostic="far_recently_hit"' in bodies and 'u.diagnostic="far_round_nearby"' in bodies, "a far live hull says why it stays real")
check("u.lastKnown=approach(s,u);" in front and "u.kind==CampaignKind.HELI?70:180" in front, "stronghold aircraft aim well above the site (10-23: terrain_wait at ground+45, a fighter spawned low over the sea)")
check("!member(l,VsPhysics.shipId(other))" in bodies, "campaign hulls parked together do not block each other's teardown")
check("is real: ship {}" in bodies, "every materialization is logged with kind, blueprint and task")
# 10-23 third round: ch53 never "is real" (SUPPLY is not committed -> never a spawn candidate); dives over the zone; no formation; kills vanish.
check('CampaignRuntime.committed(u)||u.task.equals("SUPPLY")))candidates.add(u);' in bodies, "the transport is a spawn candidate although not committed")
steer = rd("CampaignSteer.java")
check("st=CampaignSteer.steer(d,u,liveGoal(d,u));" in bodies and "tangent.add(radial.scale" in steer and "Math.min(CLIMB,dy/150)" in steer, "live autopilot: level orbit near the goal, limited climb/dive")
check("boolean passing=hd<RAID_PASS" in steer and "SLOT_SIDE*row" in steer, "bombing passes through the target; wingmen hold slots on the lead")
check("!CampaignWreck.start(l,d,u)" in rd("CampaignCombat.java") and "if(CampaignWreck.falling(u))continue;" in bodies and "CampaignWreck.tick(l,d);" in rt, "a shot-down aircraft spirals down and is removed on impact")
check("double ring=SPAWN_MIN_AIR+300;" in rt and 'near(l,u.pos)>d.config.get("materialize")){u.vel=u.vel.scale(.85);return;}' in rt, "a virtual transport/formation holds outside the no-spawn ring until it becomes real")
# 5. presence, side missions, failure, capture, rewards
check("d.clock-s.emptySince>=CampaignSiege.graceTicks(s)" in front and 'fail(l,d,s,"节点内无人坚守")' in front, "the node must stay manned (60 s grace)")
check("int want=2+r.nextInt(2);" in front and "boolean tor=k==0;" in front and "StrikeZoneOps.beginCampaignZone(l,id,p.x,p.z)" in front, "2-3 side strike zones, one with a Tor")
check("if(s.failures==1){s.airExtra" in front and "l.random.nextBoolean()" in front, "first failure: both slots +1; later: a random one")
check("n.invulnUntil=d.clock+CampaignSiege.invulnTicks(s)" in front and "d.clock<home.invulnUntil)return;" in rd("CampaignCombat.java"), "lost: node repaired in place, 10 min invulnerable")
check("if(detach(l,d,s)){s.radius=0;s.fromRadius=0;s.changedAt=d.clock;}else s.animateTo(CampaignSite.CAPTURED_R,d.clock);" in front and "if(len<2)return false;" in front and "nx[(i+j)%n]=axs+(bxs-axs)*f;" in front and "inside(nx,nz,o.pos.x,o.pos.z)" in front and "if(!CampaignRuntime.idle(o)||o.strike())return false;" in front and "CampaignRuntime.relocate(l,d,o,\"zone_detached\")" in front and "double floor=lo+(hi-lo)*.35,cut=Math.max(al-CampaignSite.CAPTURED_R,floor);" in front and "RETAKE" not in front.split("private static void waveCleared")[1].split("private static void pay")[0], "wave 5 captures for good (no retake)")
check("WAVE_POOL=5000,FINAL_POOL=15000" in siege and "pool*(double)e.getValue()/total" in front, "5000 a wave, 15000 for wave 5, split by time in the node")
check('literal("expand")' in rd("CampaignCommands.java") and "s.node=-1;" in front, "/campaign capture expand pushes the zone elsewhere and frees the node")
check("CampaignFront.sideVehicle(u)" in rt and "CampaignFront.sideVehicle(u)" in rd("CampaignBases.java"), "side-mission air defence is laid where it stands and never rebuilt")
# 6. blueprint, UI, channel
res = ROOT / "src/main/resources/data/radaraddon"
check("default-ch53.nbt" in (res / "ai_schematics/index.txt").read_text(encoding="utf-8") and (res / "ai_schematics/default-ch53.nbt").is_file()
      and '"name":"ch53"' in (res / "ai_vehicles/bundled.json").read_text(encoding="utf-8"), "ch53 bundled")
check("default-ch53-2.nbt" in (res / "ai_schematics/index.txt").read_text(encoding="utf-8") and '"name":"ch53-2"' in (res / "ai_vehicles/bundled.json").read_text(encoding="utf-8")
      and "if(template==null&&u.blueprint.equals(CampaignSiege.TRANSPORT)){template=spawnable(CampaignSiege.TRANSPORT_OLD);" in bodies_src, "the transport flies the turned ch53-2 from the jar (an older jar: the old ch53)")
cli = rd("client/CampaignClient.java")
land = rd("client/XaeroLand.java")
check("for (var hole:region.exclusions)" in land and "if (dx*dx+dz*dz<hole.y*hole.y) terrain[j*w+i]=OUT;" in land,
      "the terrain overlay retains transparent exclusion circles")
check("siteRadius(site,now)" in cli and "view.pixels(rad)" in cli and 'CampaignSite.QUEUED) title+=" · 排队 #"' in rd("client/XaeroLabels.java") and 'getList("side",10)' in cli, "map: hole animation, queued sites, side zones")
check('"campaign_front"' in rd("client/CampaignThreatHudEvents.java"), "front HUD overlay registered")
hud = rd("client/CampaignFrontHud.java")
for key, what in (("waveBar", "H2 wave bar"), ("slotPanel", "H3 slots"), ("ContestHud.incoming(k,n[k],x,z,vx,vz,", "H4 inbound markers (ContestHud edge markers, shown a few seconds)"), ("物资投放中", "H6 hover ring"), ("节点内无人", "H7 empty warning"),
                  ("sideCard", "H8 side card"), ("支线失败", "H9 penalty"), ("你分得", "H10 pay"), ("据点占领", "H11 captured"), ("据点失守", "H11 lost")):
    check(key in hud, "HUD " + what)
guns_src = (ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/DsTaovGuns.java").read_text(encoding="utf-8")
heli3 = rd("CampaignHeliSteer.java")
check("int put=com.yourname.radaraddon.deadlystrike.DsMountedGuns.stock(l,ship,STOCK_MIN);" in heli3 and "public static int stockMagazine(GunAmmoBlockEntity store, int min)" in guns_src
      and "GunAmmoInventory.isAmmo(item)" in guns_src, "gunship gun magazines are stocked by the campaign (bundled blueprints carry empty gun_ammo boxes)")
check('why(l,ship,u,sid,fired>0?"firing":"in range, guns not firing: "+com.yourname.radaraddon.deadlystrike.DsMountedGuns.lastMiss' in heli3 and '"holding off: "+noRun(l,d,u)' in rd("CampaignBodies.java"),
      "gun-run state is logged on change: closing, firing, not firing (guns/rounds), holding off and why")
bodies4 = rd("CampaignBodies.java")
check("if(mustBeReal(d,u)){" in bodies4 and "if(n<=REPOOL_FAST){u.spawnRetryAt=d.clock+REPOOL_DELAY;" in bodies4 and "||repooled(d,u))&&" in bodies4,
      "a formation bomber / transport pooled by TAOV in flight is rebuilt at once (inside the no-spawn ring too), at most twice per unit")
check("TAOV_DESTROY.remove(id)" in bodies4 and "taovCaller()" in bodies4 and '"taov.MixinAIManagerDestroyNote"' in (ROOT / "src/main/resources/mixins.radaraddon.json").read_text(encoding="utf-8"),
      "the pool log line names TAOV's destruction type and the TAOV frames that pooled the hull")
camp_dir = ROOT / "src/main/java/com/yourname/radaraddon/campaign"
leaks = [f.name for f in camp_dir.glob("*.java") if f.name != "CampaignChunks.java" and ".hasChunkAt(" in f.read_text(encoding="utf-8")]
check(not leaks and "getChunkNow(p.getX()>>4,p.getZ()>>4)!=null" in rd("CampaignChunks.java"),
      "campaign guard-then-read checks use loaded-now chunks, not ticket-level hasChunkAt (hitch 10-25 sync loads) " + str(leaks))
budget = rd("CampaignBudget.java"); rt = rd("CampaignRuntime.java")
check("try{run(l,d);}finally{CampaignBudget.end(d.clock);}" in rt and "CampaignBodies.schedule(l,d);t=CampaignBudget.mark(CampaignBudget.SCHEDULE,t);" in rt
      and "if (heavyDone && !room())" in budget and "heavyDone = true;" in budget,
      "campaign tick budget: heavy work past 6 ms waits a round, one heavy op per tick always runs; slow ticks log per-part time")
check("if(d.clock<n.seatRetryAt||!CampaignBudget.take())return;" in rd("CampaignBases.java") and "if(formation==0&&!CampaignBudget.take())break;" in bodies4,
      "node placement and materialization ask the budget (formation mates still spawn together)")
warm = rd("CampaignPoolWarm.java")
check("SPARE = 3" in warm and "TaovAiBridge.joinBlank(level)" in warm and "free >= goal" in warm
      and "optional && (!safeIdle(level) || !quiet(data))" in warm and "if (!CampaignBudget.take()) return;" in warm
      and "d.hullSupply.tick(l,d);" in rt and "d.hullSupply.forecast(l,d);" in rt,
      "optional pool prewarms up to three hulls on quiet, budgeted ticks")
sight = rd("CampaignSight.java")
check("CampaignSight.clear(l,p,u,playerPos(p).add(0,p.getEyeHeight(),0),u.pos,d.clock)" in rd("CampaignIntel.java") and "Heightmap.Types.OCEAN_FLOOR" in sight
      and "if (++under >= 2) return true;" in sight and "for (double s = END_SKIP; s <= len - END_SKIP; s += STEP)" in sight and "now - hit[0] < HOLD" in sight,
      "visual sighting: terrain screen on loaded heightmaps (two samples under, ends skipped), full clip otherwise, answer held 1 s")
check("boolean clear = pathLoaded(l, eye, to) && !terrainBlocks(l, eye, to) && FlightSightRead.clear(l," in rd("CampaignSight.java"),
      "sighting never ray-casts through an unloaded chunk (hitch 10-25: VS clip loaded chunks on the server thread, 2.3 s tick)")
check("u.kind==CampaignKind.HELI&&slot.arrivedAt>=0&&!in.isEmpty()&&d.clock-u.trackSeen>CampaignIntel.TRACK_HOLD" in rd("CampaignFront.java")
      and "u.lastKnown=CampaignIntel.playerPos(target);u.lastSeen=d.clock;" in rd("CampaignFront.java"),
      "stronghold gunships are vectored onto players inside the stronghold (they still must see them to fire)")
check('state.replaceAll("[0-9]+","#")' in rd("CampaignHeliSteer.java"), "gun-run log: a reason with a changing count is one state (no line per tick)")
check('return miss(String.format(java.util.Locale.ROOT, "target %.0f deg off the gun line' in guns_src and 'return miss("magazine empty");' in guns_src
      and "line blocked by %s" in guns_src and "DsMountedGuns.lastMiss = why;" in guns_src and "FIRE_CONE=.87," in heli3,
      "a gun that does not fire says why (reach, cone, own hull, magazine); strafe cone 30 degrees (user 10-25: runs flown, no gun fire)")
check('VERSION="31"' in rd("CampaignNetwork.java") and "CampaignSiegeView.site(" in rd("CampaignIntel.java"), "snapshot carries wave-defence sites (channel 31)")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} campaign_capture {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
