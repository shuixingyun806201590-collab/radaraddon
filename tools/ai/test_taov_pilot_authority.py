"""S0 single stick per TAOV hull (TK-006 fixes #1-#9, user 10-25 "直接全部做完 ... 为新的移动攻击逻辑做铺垫").

- Runs the production TaovAirFlightBridge + TaovPilotAuthority against fake TAOV classes (same class / method names as the decompiled
  0.7.21): a write that reaches ai_flight mutes ai_air and opens a lease with the pre-takeover snapshot; a hull without ai_flight is
  left to TAOV (not muted, refusal logged); a hand-off keeps the snapshot; only the holder may release; release puts back ideal
  speed / speed / manual / whether ai_air ran, and points ai_flight and ai_air's latched direction at the nose; expiring owners
  lose the hull after LEASE_TICKS, LEGACY never does.
- TaovFlightEnvelope matches tools/ai/taov_flight_model.py caps(); knob mapping (pitch 0 = off, fix #1).
- HeliAirHover per ship (fix #4), TaovStepWatch counts, AiPlayerTargeting default off (fix #8).
- Wiring: owners at the call sites, FighterAirPilot.onRemoved, mixin hooks, ace tune (fixes #5 #6), DS hint (#9).
"""
import json
import math
import os
import random
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
sys.path.insert(0, str(ROOT / "tools/ai"))
import taov_flight_model as model  # noqa: E402

PASS = FAIL = 0


def check(ok, what):
    global PASS, FAIL
    if ok:
        PASS += 1
        print("PASS", what)
    else:
        FAIL += 1
        print("FAIL", what)


def javac():
    home = os.environ.get("JAVA_HOME")
    for cand in ([Path(home) / "bin"] if home else []) + [Path(p).parent for p in filter(None, [shutil.which("javac")])]:
        for exe in ("javac", "javac.exe"):
            if (cand / exe).exists():
                return cand / exe, cand / exe.replace("javac", "java")
    return None, None


PURE = ["compat/taov/TaovPilotOwner.java", "compat/taov/TaovFlightSnapshot.java", "compat/taov/TaovPilotLease.java",
        "compat/taov/TaovPilotEvent.java", "compat/taov/TaovPilotAuthority.java", "compat/taov/TaovFlightEnvelope.java",
        "ship/TaovStepWatch.java", "ship/HeliAirHover.java", "ai/AiPlayerTargeting.java"]

STUBS = {
    "net/minecraft/core/BlockPos.java": "package net.minecraft.core; public class BlockPos {public BlockPos immutable(){return this;}}",
    "com/yourname/radaraddon/RadarAddonMod.java": "package com.yourname.radaraddon; public class RadarAddonMod {public static final RadarAddonMod LOGGER=new RadarAddonMod(); public void debug(String s,Throwable e){}}",
    "net/minecraft/resources/ResourceLocation.java": "package net.minecraft.resources; public class ResourceLocation {final String s; public ResourceLocation(String s){this.s=s;} public String toString(){return s;}}",
    "net/minecraft/resources/ResourceKey.java": "package net.minecraft.resources; public class ResourceKey<T> {final ResourceLocation l; public ResourceKey(String s){l=new ResourceLocation(s);} public ResourceLocation location(){return l;}}",
    "net/minecraft/world/level/Level.java": "package net.minecraft.world.level; public class Level {}",
    "net/minecraft/server/level/ServerLevel.java": """package net.minecraft.server.level;
public class ServerLevel extends net.minecraft.world.level.Level {public long time; final net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim;
 public ServerLevel(String d){dim=new net.minecraft.resources.ResourceKey<>(d);} public long getGameTime(){return time;}
 public net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension(){return dim;}}""",
    "net/minecraft/world/phys/Vec3.java": """package net.minecraft.world.phys; public class Vec3 {public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public double lengthSqr(){return x*x+y*y+z*z;} public Vec3 normalize(){double l=Math.sqrt(lengthSqr());return l<1e-4?new Vec3(0,0,0):new Vec3(x/l,y/l,z/l);}
 public double dot(Vec3 o){return x*o.x+y*o.y+z*o.z;}}""",
    "net/minecraft/core/Direction.java": "package net.minecraft.core; public enum Direction {SOUTH; public int getStepX(){return 0;} public int getStepY(){return 0;} public int getStepZ(){return 1;}}",
    "net/minecraft/world/level/block/state/properties/Property.java": "package net.minecraft.world.level.block.state.properties; public abstract class Property<T extends Comparable<T>> {public String getName(){return \"x\";}}",
    "net/minecraft/world/level/block/state/properties/DirectionProperty.java": "package net.minecraft.world.level.block.state.properties; public class DirectionProperty extends Property<net.minecraft.core.Direction> {}",
    "net/minecraft/world/level/block/state/BlockState.java": """package net.minecraft.world.level.block.state; import net.minecraft.world.level.block.state.properties.Property;
public class BlockState {public java.util.Collection<Property<?>> getProperties(){return java.util.List.of();} public <T extends Comparable<T>> T getValue(Property<T> p){return null;}}""",
    "net/minecraft/world/level/block/entity/BlockEntity.java": "package net.minecraft.world.level.block.entity; public class BlockEntity {public net.minecraft.core.BlockPos getBlockPos(){return new net.minecraft.core.BlockPos();} public net.minecraft.world.level.block.state.BlockState getBlockState(){return new net.minecraft.world.level.block.state.BlockState();}}",
    "net/minecraftforge/fml/ModList.java": "package net.minecraftforge.fml; public class ModList {static final ModList I=new ModList(); public static ModList get(){return I;} public boolean isLoaded(String id){return true;}}",
    "org/valkyrienskies/core/api/ships/ServerShip.java": "package org.valkyrienskies.core.api.ships; public interface ServerShip {long getId();}",
    "org/joml/Vector3dc.java": "package org.joml; public interface Vector3dc {double x(); double y(); double z();}",
    "org/joml/Vector3d.java": "package org.joml; public class Vector3d implements Vector3dc {public double x,y,z; public Vector3d(double x,double y,double z){this.x=x;this.y=y;this.z=z;} public double x(){return x;} public double y(){return y;} public double z(){return z;}}",
    "com/verr1/taov/unstable/valkyrienskies/attachments/AIBlockNetwork.java": """package com.verr1.taov.unstable.valkyrienskies.attachments;
public class AIBlockNetwork {public static final java.util.Map<Long,AIBlockNetwork> NETS=new java.util.HashMap<>(); public final java.util.List<Object> objs=new java.util.ArrayList<>();
 public static AIBlockNetwork get(org.valkyrienskies.core.api.ships.ServerShip s){return NETS.get(s.getId());}
 public <T> void forEachObject(Class<T> c, java.util.function.Consumer<T> op){for(Object o:objs)if(c.isInstance(o))op.accept(c.cast(o));}}""",
    "com/verr1/taov/blocks/ai_air/AIAirBlockEntity.java": """package com.verr1.taov.blocks.ai_air;
public class AIAirBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {public boolean tick; public org.joml.Vector3dc dir=new org.joml.Vector3d(0,0,-1);
 public AIAirBlockEntity(boolean t){tick=t;} public boolean shouldAITick(){return tick;} public void setShouldAITick(boolean b){tick=b;}
 public void overrideTargetDirection(org.joml.Vector3dc d){dir=d;}}""",
    "com/verr1/taov/blocks/ai_flight/AIFlightBlockEntity.java": """package com.verr1.taov.blocks.ai_flight;
public class AIFlightBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {public double ideal, speed, yaw; public boolean manual; public org.joml.Vector3dc dir=new org.joml.Vector3d(0,0,-1);
 public double maxPitch=1, maxYaw=1, maxTwist=8;
 public AIFlightBlockEntity(double ideal,double speed){this.ideal=ideal;this.speed=speed;}
 public void setManual(boolean m){manual=m;} public boolean isManual(){return manual;} public void setIdealSpeed(double s){ideal=s;} public void setSpeed(double s){speed=Math.min(ideal,s);}
 public double idealSpeed(){return ideal;} public double speed(){return speed;} public void overrideTargetDirection(org.joml.Vector3dc d){dir=d;}
 public void yawManual(double w){yaw=w;} public void pitchManual(double w){} public void rollManual(double w){}
 public double maxPitchOmega(){return maxPitch;} public double maxYawOmega(){return maxYaw;} public double maxTwistOmega(){return maxTwist;}
 public double maxDeltaVelocity(){return 1.4;} public double gainVelocity(){return 15;}}""",
    "com/yourname/radaraddon/vs2/VS2ReflectionHelper.java": """package com.yourname.radaraddon.vs2; import net.minecraft.world.phys.Vec3;
public class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(Object l){return true;} public static Object asLoadedServerShip(Object s){return s;}
 public static long getShipId(Object s){return s instanceof org.valkyrienskies.core.api.ships.ServerShip v?v.getId():0L;}
 public static Vec3 transformDirectionToWorld(Object s, Vec3 d){return d;} public static Vec3 getShipVelocity(Object s){return new Vec3(0,0,40);}}""",
}

HARNESS = r"""
import com.yourname.radaraddon.compat.taov.*; import com.yourname.radaraddon.ship.*; import com.yourname.radaraddon.ai.AiPlayerTargeting;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork; import com.verr1.taov.blocks.ai_air.AIAirBlockEntity;
import com.verr1.taov.blocks.ai_flight.AIFlightBlockEntity; import net.minecraft.server.level.ServerLevel;
public class PilotHarness {
 static int n; static void check(boolean v,String m){n++;if(!v)throw new AssertionError(m);}
 static org.valkyrienskies.core.api.ships.ServerShip ship(long id,Object... bes){AIBlockNetwork net=new AIBlockNetwork();for(Object o:bes)net.objs.add(o);AIBlockNetwork.NETS.put(id,net);return ()->id;}
 static boolean nose(org.joml.Vector3dc d){return Math.abs(d.x())<1e-9&&Math.abs(d.y())<1e-9&&Math.abs(d.z()-1)<1e-9;}
 static int count(String kind){int c=0;for(TaovPilotEvent e:TaovPilotAuthority.recent(0,999))if(e.kind.equals(kind))c++;return c;}
 public static void main(String[] a){
  ServerLevel ow=new ServerLevel("minecraft:overworld"); String W="minecraft:overworld";
  // 1 takeover: write first, then mute; lease with the pre-takeover snapshot
  AIAirBlockEntity air1=new AIAirBlockEntity(true); AIFlightBlockEntity fl1=new AIFlightBlockEntity(48,48); var s1=ship(1,air1,fl1);
  check(TaovAirFlightBridge.tickTakeover(ow,s1,TaovPilotOwner.ACE,1,0,0,90),"takeover with ai_flight succeeds");
  check(!air1.tick&&fl1.ideal==90&&fl1.speed==90&&fl1.dir.x()==1,"ai_air muted only after ai_flight took direction and speed");
  TaovPilotLease l1=TaovPilotAuthority.holder(W,1);
  check(l1!=null&&l1.owner==TaovPilotOwner.ACE&&l1.snapshot.idealSpeed==48&&l1.snapshot.speed==48&&Boolean.FALSE.equals(l1.snapshot.manual)&&Boolean.TRUE.equals(l1.snapshot.airTicking),"lease opened with TAOV's own state before the takeover");
  ow.time=5; TaovAirFlightBridge.tickTakeover(ow,s1,TaovPilotOwner.ACE,1,0,0,80);
  check(TaovPilotAuthority.holder(W,1).snapshot.idealSpeed==48&&TaovPilotAuthority.holder(W,1).writes==2,"refresh keeps the first snapshot (not our own 90)");
  // 2 hand-off and refused release
  ow.time=6; TaovAirFlightBridge.tickTakeover(ow,s1,TaovPilotOwner.CAMPAIGN,0,1,0,70);
  TaovPilotLease h=TaovPilotAuthority.holder(W,1);
  check(h.owner==TaovPilotOwner.CAMPAIGN&&h.handoffs==1&&h.snapshot.idealSpeed==48&&count("换手")==1,"hand-off: campaign holds it, snapshot kept, logged");
  for(int i=0;i<10;i++){ow.time=7+2*i;TaovAirFlightBridge.tickTakeover(ow,s1,i%2==0?TaovPilotOwner.ACE:TaovPilotOwner.CAMPAIGN,0,1,0,70);}
  check(TaovPilotAuthority.holder(W,1).handoffs==11&&count("换手")==1,"two owners fighting over one hull: counted every tick, logged once per window");
  TaovAirFlightBridge.tickTakeover(ow,s1,TaovPilotOwner.CAMPAIGN,0,1,0,70);
  check(!TaovAirFlightBridge.release(ow,s1,TaovPilotOwner.ACE)&&!air1.tick&&TaovPilotAuthority.holder(W,1)!=null&&count("拒绝交还")==1,"a release by a former holder is refused: the campaign keeps flying");
  check(TaovAirFlightBridge.release(ow,s1,TaovPilotOwner.CAMPAIGN),"the holder releases");
  check(air1.tick&&fl1.ideal==48&&fl1.speed==48&&!fl1.manual&&nose(fl1.dir)&&nose(air1.dir)&&TaovPilotAuthority.holder(W,1)==null,
    "release: ai_air back on, ideal/speed/manual as before, ai_flight and ai_air's latched direction at the nose");
  // 3 no ai_flight: TAOV keeps flying
  AIAirBlockEntity air2=new AIAirBlockEntity(true); var s2=ship(2,air2);
  check(!TaovAirFlightBridge.tickTakeover(ow,s2,TaovPilotOwner.CAMPAIGN,1,0,0,50)&&air2.tick&&TaovPilotAuthority.holder(W,2)==null,"no ai_flight: refused, ai_air NOT muted, no lease");
  check("CAMPAIGN:船上没有可写的 ai_flight".equals(TaovPilotAuthority.lastRefusal(W,2)),"refusal reason kept for /radar_ai pilot");
  int before=count("接管失败"); for(int i=0;i<5;i++)TaovAirFlightBridge.tickTakeover(ow,s2,TaovPilotOwner.CAMPAIGN,1,0,0,50);
  check(count("接管失败")==before,"the same refusal is not logged every tick");
  check(!TaovAirFlightBridge.tickTakeover(ow,ship(9),TaovPilotOwner.PROGRAM,1,0,0,50)&&"PROGRAM:船上没有可写的 ai_flight".equals(TaovPilotAuthority.lastRefusal(W,9)),"empty network refused too");
  check(!TaovAirFlightBridge.tickTakeover(ow,(org.valkyrienskies.core.api.ships.ServerShip)()->77L,TaovPilotOwner.PROGRAM,1,0,0,50)&&"PROGRAM:船上没有 TAOV AI 网络".equals(TaovPilotAuthority.lastRefusal(W,77)),"no AI network: refused, reason named");
  // 4 a hull whose ai_air never ran stays off after release
  AIAirBlockEntity air3=new AIAirBlockEntity(false); AIFlightBlockEntity fl3=new AIFlightBlockEntity(30,0); var s3=ship(3,air3,fl3);
  check(TaovAirFlightBridge.tickTakeover(ow,s3,1,0,0,40)&&TaovPilotAuthority.holder(W,3).owner==TaovPilotOwner.LEGACY,"old signature = LEGACY owner");
  check(TaovAirFlightBridge.release(ow,s3)&&!air3.tick&&fl3.ideal==30&&fl3.speed==0,"release puts back 'ai_air not running' (the old release switched it on)");
  AIAirBlockEntity air7=new AIAirBlockEntity(false); var s7=ship(7,air7,new AIFlightBlockEntity(48,48));
  check(!TaovAirFlightBridge.release(ow,s7,TaovPilotOwner.LEGACY)&&!air7.tick,"a brain removed from a hull it never flew switches nothing on");
  // 5 hover: manual put back
  AIAirBlockEntity air4=new AIAirBlockEntity(true); AIFlightBlockEntity fl4=new AIFlightBlockEntity(48,48); var s4=ship(4,air4,fl4);
  check(TaovAirFlightBridge.tickHoverYaw(ow,s4,TaovPilotOwner.CAMPAIGN,.5)&&fl4.manual&&fl4.yaw==.5&&!air4.tick&&"hover".equals(TaovPilotAuthority.holder(W,4).mode),"hover yaw takes the stick (manual)");
  TaovAirFlightBridge.release(ow,s4,TaovPilotOwner.CAMPAIGN);
  check(!fl4.manual&&fl4.ideal==48&&air4.tick,"after hover the hull is back in TAOV's automatic flight");
  // 6 lease expiry: expiring owners only
  AIAirBlockEntity air5=new AIAirBlockEntity(true); AIFlightBlockEntity fl5=new AIFlightBlockEntity(48,48); var s5=ship(5,air5,fl5);
  AIAirBlockEntity air6=new AIAirBlockEntity(true); AIFlightBlockEntity fl6=new AIFlightBlockEntity(48,48); var s6=ship(6,air6,fl6);
  ow.time=1000; TaovAirFlightBridge.tickTakeover(ow,s5,TaovPilotOwner.PROGRAM,1,0,0,60); TaovAirFlightBridge.tickTakeover(ow,s6,1,0,0,60);
  check(TaovPilotAuthority.expired(W,1000+TaovPilotAuthority.LEASE_TICKS).isEmpty(),"steered within the lease: kept");
  var gone=TaovPilotAuthority.expired(W,1001+TaovPilotAuthority.LEASE_TICKS);
  check(gone.size()==1&&gone.get(0).shipId==5&&TaovPilotAuthority.holder(W,6)!=null&&count("超时交还")==1,"PROGRAM lease expires after LEASE_TICKS; LEGACY never does");
  check(TaovPilotAuthority.expired("minecraft:the_nether",99999).isEmpty()&&TaovPilotAuthority.holder(W,6)!=null,"another dimension's sweep leaves this one alone");
  check(gone.get(0).snapshot.idealSpeed==48&&TaovAirFlightBridge.restoreExpired(ow,s5,gone.get(0))&&air5.tick&&fl5.ideal==48&&nose(fl5.dir),"expired hull handed back like a release");
  TaovPilotAuthority.forget(W,6,2000,"gone");
  check(TaovPilotAuthority.holder(W,6)==null&&count("注销")==1,"forget drops a lease of a hull that no longer exists");
  // 7 flight params for planning
  double[] p=TaovAirFlightBridge.flightParams(ow,s1);
  check(p!=null&&p[0]==1&&p[1]==1&&p[2]==8&&p[3]==48&&p[5]==1.4&&p[6]==15,"flight knobs read back for TaovFlightEnvelope");
  check(TaovPilotAuthority.recent(1,999).stream().allMatch(e->e.shipId==1)&&TaovPilotAuthority.recent(0,3).size()==3,"log filtered by ship, newest kept");
  for(int i=0;i<400;i++){ow.time=5000+i;TaovPilotAuthority.refused(W,100+i,TaovPilotOwner.PROGRAM,ow.time,"x");}
  check(TaovPilotAuthority.recent(0,9999).size()==160,"log capped");
  // 8 per-ship helicopter envelope, step watch, players switch
  HeliAirHover.pulse(11);
  check(HeliAirHover.allowsId(11)&&!HeliAirHover.allowsId(12)&&!HeliAirHover.allowsId(0),"helicopter pulse widens only its own ship");
  TaovStepWatch.skipped(7);TaovStepWatch.skipped(7);
  check(TaovStepWatch.count(7)==2&&TaovStepWatch.count(8)==0,"TAOV dropped steps counted per ship");
  check(!AiPlayerTargeting.enabled(),"players off by default");
  AiPlayerTargeting.set(true); check(AiPlayerTargeting.enabled(),"switch on"); AiPlayerTargeting.set(false);
  // 9 knob mapping and envelope numbers (printed for the Python side)
  check(Float.isNaN(TaovFlightEnvelope.pitchOmegaOfKnob(0f))&&TaovFlightEnvelope.pitchOmegaOfKnob(6f)==1.2f&&TaovFlightEnvelope.yawOmegaOfKnob(0f)==0.1f&&TaovFlightEnvelope.yawOmegaOfKnob(12f)==2.4f,"knobs: pitch 0 = off, 6 -> 1.2; yaw floor 0.1, 12 -> 2.4");
  StringBuilder out=new StringBuilder("[");
  java.util.Random r=new java.util.Random(7);
  for(int i=0;i<200;i++){double mp=0.05+r.nextDouble()*3, my=0.1+r.nextDouble()*3, mt=r.nextDouble()*10, id=r.nextDouble()*100, vz=-20+r.nextDouble()*140;
   double[] c=TaovFlightEnvelope.caps(mp,my,mt,id,vz); out.append(i==0?"":",").append("[").append(mp).append(",").append(my).append(",").append(mt).append(",").append(id).append(",").append(vz)
    .append(",").append(c[0]).append(",").append(c[1]).append(",").append(c[2]).append("]");}
  double[] old=TaovFlightEnvelope.caps(2.0,3.6,8,90,90), now=TaovFlightEnvelope.caps(2.8,2.8,8,72,72);
  out.append("]"); System.out.println("CAPS "+out); System.out.println("ACE "+old[1]+" "+old[0]+" "+now[1]+" "+now[2]+" "+now[0]);
  System.out.println("OK "+n);
 }
}
"""


def harness():
    jc, jv = javac()
    if jc is None:
        check(False, "javac available")
        return
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        srcs = []
        for rel, body in STUBS.items():
            f = tmp / "src" / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(body, encoding="utf-8")
            srcs.append(f)
        for rel in PURE + ["compat/taov/TaovAirFlightBridge.java"]:
            f = tmp / "src/com/yourname/radaraddon" / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy(SRC / rel, f)
            srcs.append(f)
        h = tmp / "src/PilotHarness.java"
        h.write_text(HARNESS, encoding="utf-8")
        srcs.append(h)
        out = tmp / "out"
        r = subprocess.run([str(jc), "-encoding", "UTF-8", "-proc:none", "-d", str(out)] + [str(s) for s in srcs], capture_output=True, text=True)
        check(r.returncode == 0, "production TaovAirFlightBridge + authority compile against the TAOV-shaped stubs" + ("" if r.returncode == 0 else ": " + r.stderr[-1500:]))
        if r.returncode != 0:
            return
        env = dict(os.environ)
        env.pop("JAVA_TOOL_OPTIONS", None)
        r = subprocess.run([str(jv), "-Dfile.encoding=UTF-8", "-cp", str(out), "PilotHarness"], capture_output=True, text=True, env=env, encoding="utf-8")
        ok = r.returncode == 0 and "OK " in r.stdout
        check(ok, "bridge / authority runtime checks (" + (r.stdout.strip().split("\n")[-1] if ok else (r.stdout + r.stderr)[-1500:]) + ")")
        if not ok:
            return
        caps = json.loads(next(l for l in r.stdout.splitlines() if l.startswith("CAPS "))[5:])
        worst = 0.0
        for mp, my, mt, ideal, vz, roll, yaw, pitch in caps:
            p = dict(model.flight_params({}), max_pitch_omega=mp, max_yaw_omega=my, max_twist_omega=mt, ideal_speed=ideal)
            py = model.caps(model.new_state(vel=(0.0, 0.0, vz)), p)
            worst = max(worst, max(abs(a - b) for a, b in zip(py, (roll, yaw, pitch))))
        check(worst < 1e-9, f"TaovFlightEnvelope.caps = taov_flight_model.caps over 200 random tunes / speeds (max diff {worst:.1e})")
        ace = [float(x) for x in next(l for l in r.stdout.splitlines() if l.startswith("ACE ")).split()[1:]]
        check(ace[0] > 7.0 and ace[1] > 16.0 and abs(ace[2] - ace[3]) < 1e-9 and ace[2] < 4.0 and ace[4] < 11.5,
              f"ace tune: old 18/10 gave a {ace[0]:.1f} rad/s yaw cap and {ace[1]:.1f} roll; 14/14 gives {ace[2]:.2f} on yaw and pitch, {ace[4]:.1f} roll")


harness()

# --- wiring (static)
bridge = (SRC / "compat/taov/TaovAirFlightBridge.java").read_text(encoding="utf-8")
take = bridge[bridge.index("public static boolean tickTakeover(ServerLevel level, Object ship, TaovPilotOwner owner"):]
take = take[:take.index("\n\t}\n")]
check(take.index("writeFlight(") < take.index("muteAir(net)") and "return false;" in take[take.index("writeFlight("):take.index("muteAir(net)")],
      "fix #2: write ai_flight first, mute ai_air only when the write landed")
pilot = (SRC / "ai/FighterAirPilot.java").read_text(encoding="utf-8")
rem = pilot[pilot.index("public void onRemoved(ServerLevel sl, BlockPos worldPosition) {"):]
rem = rem[:rem.index("\n\t}\n")]
check("taovShipId = myId;" in pilot and "TaovAirFlightBridge.release(sl, hull, com.yourname.radaraddon.compat.taov.TaovPilotOwner.LEGACY)" in rem,
      "fix #3: a removed fighter brain gives its hull back to TAOV (its own LEGACY lease only)")
calls = {"campaign/CampaignWreck.java": 1, "campaign/CampaignHeliSteer.java": 3, "campaign/CampaignBodies.java": 2}
ok = all((SRC / f).read_text(encoding="utf-8").count("TaovPilotOwner.CAMPAIGN") == n for f, n in calls.items())
ace = (SRC / "campaign/AcePilot.java").read_text(encoding="utf-8")
bomb = (SRC / "strike/BomberRaidOps.java").read_text(encoding="utf-8")
check(ok and ace.count("TaovPilotOwner.ACE") == 3 and "TaovPilotOwner.BOMBER_RAID" in bomb,
      "campaign / ace / bomber raid steer and release under their own owner")
legacy_calls = pilot.count("TaovAirFlightBridge.tickTakeover(sl, ship, ") + pilot.count("TaovAirFlightBridge.tickHoverYaw(sl, ship, graphYawOmega)")
check(legacy_calls == 6 and not any("TaovPilotOwner" in line for line in pilot.splitlines() if "TaovAirFlightBridge.tick" in line),
      "the old fighter AI's steering calls are untouched (old signature = LEGACY)")
tick = (SRC / "compat/taov/TaovPilotTick.java").read_text(encoding="utf-8")
check("TaovPilotAuthority.expired(world, now)" in tick and "restoreExpired" in tick and "ServerStoppingEvent" in tick and "@Mod.EventBusSubscriber" in tick,
      "expired leases swept once a second, cleared on server stop")
hover = (SRC / "mixin/taov/MixinAIAirHoverYaw.java").read_text(encoding="utf-8")
check('getMethod("allowsId", long.class)' in hover and "anyLive" not in hover and "slot[0] = radar$idOf(obj);" in hover
      and 'target = "Lorg/slf4j/Logger;warn(Ljava/lang/String;)V"' in hover and "TaovStepWatch" in hover and "import com.yourname.radaraddon" not in hover,
      "fix #4 / #5: wm widened per ship (id from the control step's HEAD); TAOV's dropped steps counted; no hard reference into radaraddon")
targ = (SRC / "mixin/taov/MixinTaovAirTargeter.java").read_text(encoding="utf-8")
arena = targ[targ.index("private void radar$arenaPlayers"):]
arena = arena[:arena.index("\n    }\n")]
check(arena.index("radar$campaign(true)") < arena.index("radar$playersAllowed()") < arena.index("Collections.emptyList()")
      and '"com.yourname.radaraddon.ai.AiPlayerTargeting"' in targ, "fix #8: players only when switched on; campaign hulls keep the campaign's list")
tune = (SRC / "deadlystrike/DsTaovTuneApply.java").read_text(encoding="utf-8")
check("TaovFlightEnvelope.pitchOmegaOfKnob(pitch)" in tune and "0.05f" not in tune, "fix #1: pitch knob 0 writes nothing (no more 0.05)")
check("TUNE_SPEED = 72, TUNE_YAW = 14, TUNE_PITCH = 14" in ace and "(gap - GUN_GAP) / 8" in ace and "EXIT_SPEED_MAX" in ace
      and ace.index("watchExit(l, sid, now);") < ace.index("AceManeuver m = ACTIVE.get(sid);\n\t\tif (m != null) {"),
      "fixes #5 #6: ace 72 m/s, yaw = pitch, closer pursuit speed, exit speed cap, dropped steps traced after each figure")
screen = (SRC / "client/screen/DsConsoleScreen.java").read_text(encoding="utf-8")
node = (SRC / "deadlystrike/DsGraphNode.java").read_text(encoding="utf-8")
check("÷5 = rad/s" in screen and node.count('+ "°/拍"') == 2, "fix #9: the DS editor says how the turn knobs reach TAOV")
cmds = (SRC / "ai/AiPilotCommands.java").read_text(encoding="utf-8")
check('Commands.literal("pilot")' in cmds and 'Commands.literal("target_players")' in cmds and "hasPermission(2)" in cmds, "/radar_ai pilot and target_players (OP)")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} taov_pilot_authority {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
