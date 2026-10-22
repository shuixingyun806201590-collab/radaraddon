"""Strongholds (10-20): node destroyed -> contested site, hold to capture under bomber waves, enemy engineer depot retakes.

1. Runs the real CampaignSite (save/load round trip, shrink/grow animation) against small NBT/Vec3 stubs.
2. Source contracts for the server flow and the client UI (the rest needs a running server).
Run: python tools/ai/test_campaign_capture.py
"""
from pathlib import Path
import re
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
    "net/minecraft/nbt/CompoundTag.java": """package net.minecraft.nbt; import java.util.*;
public class CompoundTag { final Map<String,Object> m=new HashMap<>();
 public void putInt(String k,int v){m.put(k,v);} public int getInt(String k){return (Integer)m.getOrDefault(k,0);}
 public void putLong(String k,long v){m.put(k,v);} public long getLong(String k){return (Long)m.getOrDefault(k,0L);}
 public void putDouble(String k,double v){m.put(k,v);} public double getDouble(String k){return (Double)m.getOrDefault(k,0d);}
 public void putBoolean(String k,boolean v){m.put(k,v);} public boolean getBoolean(String k){return (Boolean)m.getOrDefault(k,false);}
 public void putString(String k,String v){m.put(k,v);} public String getString(String k){return (String)m.getOrDefault(k,"");}
 public void putUUID(String k,UUID v){m.put(k,v);} public boolean hasUUID(String k){return m.get(k) instanceof UUID;} public UUID getUUID(String k){return (UUID)m.get(k);} }""",
    "net/minecraft/world/phys/Vec3.java": """package net.minecraft.world.phys;
public class Vec3 { public static final Vec3 ZERO=new Vec3(0,0,0); public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public double lengthSqr(){return x*x+y*y+z*z;} }""",
    "com/yourname/radaraddon/campaign/CampaignUnit.java": """package com.yourname.radaraddon.campaign; import net.minecraft.nbt.CompoundTag; import net.minecraft.world.phys.Vec3;
public final class CampaignUnit { public static void vector(CompoundTag t,String p,Vec3 v){t.putDouble(p+"x",v.x);t.putDouble(p+"y",v.y);t.putDouble(p+"z",v.z);}
 public static Vec3 vector(CompoundTag t,String p){return new Vec3(t.getDouble(p+"x"),t.getDouble(p+"y"),t.getDouble(p+"z"));} }""",
    "com/yourname/radaraddon/campaign/CampaignNode.java": """package com.yourname.radaraddon.campaign;
public final class CampaignNode { public static boolean validType(String t){return t.equals("PAC")||t.equals("RADAR")||t.equals("STRIKE")||t.equals("COASTAL")||t.equals("DEPOT");} }""",
    "SiteProbe.java": """import com.yourname.radaraddon.campaign.CampaignSite; import net.minecraft.world.phys.Vec3;
public class SiteProbe { static int n; static void ok(boolean b,String s){n++;if(!b)throw new AssertionError(s);}
 public static void main(String[] a){
  CampaignSite s=new CampaignSite();s.id=3;s.node=5;s.zone=2;s.state=CampaignSite.CONTESTED;s.nodeType="PAC";s.pos=new Vec3(100,64,-200);
  s.need=7200*20;s.hold=1234;s.changedAt=1000;s.fromRadius=0;s.radius=CampaignSite.CONTESTED_R;s.nextWave=5000;s.waveGroup=77;s.fast=true;s.holder=java.util.UUID.randomUUID();
  CampaignSite r=CampaignSite.load(s.save());
  ok(r.id==3&&r.node==5&&r.zone==2&&r.state==0&&r.hold==1234&&r.need==144000&&r.waveGroup==77&&r.fast&&r.holder.equals(s.holder)&&r.pos.z==-200,"save/load round trip");
  ok(Math.abs(s.radiusAt(1000)-0)<1e-9,"animation starts at the old radius");
  ok(Math.abs(s.radiusAt(1000+CampaignSite.ANIM_TICKS)-CampaignSite.CONTESTED_R)<1e-9,"animation ends at the target radius");
  double mid=s.radiusAt(1000+CampaignSite.ANIM_TICKS/2);ok(mid>0&&mid<CampaignSite.CONTESTED_R,"zone shrinks gradually (hole grows)");
  s.animateTo(CampaignSite.CAPTURED_R,1000+CampaignSite.ANIM_TICKS/2);ok(Math.abs(s.radiusAt(1000+CampaignSite.ANIM_TICKS/2)-mid)<1e-9,"retargeting mid-animation has no jump");
  ok(Math.abs(s.radiusAt(1000+CampaignSite.ANIM_TICKS*2)-CampaignSite.CAPTURED_R)<1e-9,"capture grows the hole to CAPTURED_R");
  s.animateTo(0,999999);ok(s.radiusAt(999999+CampaignSite.ANIM_TICKS)==0,"retake closes the hole");
  CampaignSite c=new CampaignSite();c.state=CampaignSite.CLOSING;ok(s.active()&&!c.active(),"closing site is not active");
  boolean threw=false;try{var t=s.save();t.putInt("zone",9);CampaignSite.load(t);}catch(IllegalArgumentException e){threw=true;}ok(threw,"bad zone rejected");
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
        dst = t / "src/com/yourname/radaraddon/campaign/CampaignSite.java"
        shutil.copy(C / "CampaignSite.java", dst)
        files = [str(p) for p in (t / "src").rglob("*.java")]
        r = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(t / "out")] + files, capture_output=True, text=True)
        check(r.returncode == 0, "CampaignSite compiles: " + r.stderr[-400:])
        if r.returncode:
            return
        r = subprocess.run([java, "-cp", str(t / "out"), "SiteProbe"], capture_output=True, text=True)
        check(r.returncode == 0 and "SITE 9 checks" in r.stdout, "CampaignSite behaviour: " + (r.stdout + r.stderr)[-400:])


probe()

front = rd("CampaignFront.java")
rt = rd("CampaignRuntime.java")
cfg = rd("CampaignConfig.java")
# 1. destroyed node -> contested site, zone shrinks
check("CampaignFront.contest(l,d,n);return;}" in rt, "node destruction opens a stronghold")
check("if(n.strike()||n.depot()||n.nuked||holdsNode(d,n.id)" in front, "no stronghold for strike zones / depots / twice")
check("for(var hole:holes)if(Math.hypot(px-hole.x,pz-hole.z)<hole.y)return false;" in rd("CampaignRegion.java"), "server zone excludes stronghold holes (no enemy siting there)")
check("if(n.depot()||CampaignFront.holdsNode(d,n.id))return;" in rt, "a contested/captured node is not rebuilt elsewhere")
# 2. hold 2 h, quick test
check('Map.entry("capture_hold",7200d)' in cfg, "capture takes 2 hours by default")
check("FAST_HOLD=120*20" in front and 'literal("start")' in rd("CampaignCommands.java") and 'literal("fast")' in rd("CampaignCommands.java"),
      "quick test: /campaign capture start|fast (2 min hold)")
check("if(!holders.isEmpty()){s.hold+=20;" in front, "hold only grows while someone is inside")
check("p.isCreative()&&!s.fast&&d.config.get(\"engage_creative\")<=0" in front, "creative counts only in quick test / engage_creative")
# 3. bomber waves; bombs set the hold back
check('u.task="RAID";u.hostile=s.holder;u.lastKnown=at;' in front, "waves are campaign RAID bombers aimed at the stronghold")
check("CampaignFront.bombed(l,d,u," in rd("CampaignRaids.java") and 's.hold=Math.max(0,s.hold-loss)' in front, "each bomb on the stronghold costs capture_penalty")
check("CampaignRuntime.room(d,CampaignKind.BOMBER)" in front, "waves respect the bomber cap")
# 4. retake needs a supply point; enemy builds one first
check("CampaignRuntime.componentAlive(d,depot,CampaignKind.SUPPLY)" in front, "retake needs a depot with a live supply post")
check("spawnDepot(l,d,s)" in front and 'n.type="DEPOT"' in front, "missing depot is built before a retake")
check('e.task="RETAKE"' in front and "if(!holders.isEmpty()){" in front.split("private static void captured")[1], "engineers cannot land while the site is held")
check("CampaignRuntime.reset(l,d,n,s.zone,s.pos,s.nodeType)" in front, "a retake rebuilds the node on its old spot")
check('if(u.task.equals("RETAKE"))return;' in rt and 'u.task.equals("RETAKE")||u.kind==CampaignKind.BOMBER' in rt, "engineer helicopter never diverts to fight")
check('else if(u.task.equals("RETAKE"))target=u.lastKnown.add(0,40,0);' in rt and 'if(u.task.equals("RETAKE"))return u.lastKnown.add(0,40,0);' in rd("CampaignBodies.java"),
      "virtual and live engineer flight both head for the site")
# depot node
node = rd("CampaignNode.java")
check('t.equals("DEPOT")' in node and "n.id>=16" in node and "u.node>=16" in rd("CampaignUnit.java"), "depot nodes 12..15 load")
check("ENGINEER(150,5,4,5,0)" in rd("CampaignKind.java") and "case ENGINEER->Blocks.SMITHING_TABLE" in rd("CampaignBases.java"), "engineer component has a block")
check("if(!n.depot()&&supply&&componentAlive(d,n,CampaignKind.COMMAND)" in rt, "depots launch no patrols")
check("filter(n->!n.depot()).count()<12" in rt, "depots do not use regular node slots")
# 5. UI
cli = rd("client/CampaignClient.java")
check("siteRadius(s,now)" in cli and "r.exclusions.add" in cli, "map: zone shrink/grow animation from site radius")
check('type.equals("DEPOT")' in cli, "map: depot icon")
check('"campaign_front"' in rd("client/CampaignThreatHudEvents.java"), "front HUD overlay registered")
hud = rd("client/CampaignFrontHud.java")
check("控制区收缩" in hud and "已占领" in hud and "被敌方工兵夺回" in hud, "HUD toasts for shrink / capture / retake")
check("下一波轰炸机" in hud and "敌方工兵正在着陆" in hud, "HUD hold panel: waves and engineer landing")
check('VERSION="8"' in rd("CampaignNetwork.java") and 'data.put("sites",front)' in rd("CampaignIntel.java"), "snapshot carries sites (channel 7+)")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} campaign_capture {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
