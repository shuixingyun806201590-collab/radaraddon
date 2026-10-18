"""Real fire gate -> admitted entity -> learning shot -> typed result -> same episode JSON.
Boundary fixtures replace Minecraft/Forge and sensors only; this does not certify game runtime.
"""
from pathlib import Path
import subprocess
import test_acm_r2_fire_gate as t
from test_acm_r2_decision_audit import EXTRA as AUDIT
from test_ds_learning_b2_link import STUBS as B2
E=dict(AUDIT)
for rel in ['ai/AiHeliAgm.java','deadlystrike/DsLearnHits.java','deadlystrike/DsQueuedWeapon.java']:
 E[t.B+rel]=(t.SRC/rel).read_text(encoding='utf-8')
for name,body in B2.items():
 if name.startswith(('net/minecraftforge/event/', 'net/minecraftforge/eventbus/', 'net/minecraftforge/fml/')) or name.startswith('net/minecraft/world/damagesource/') or name.startswith('javax/annotation/'):
  E[name]=body
E[t.B+'RadarAddonMod.java']='package com.yourname.radaraddon;public class RadarAddonMod {public static final String MOD_ID="radaraddon";public static final Logger LOGGER=new Logger();public static class Logger {public void warn(String s,Object...o){}}}'
E[t.B+'IffRegistry.java']='package com.yourname.radaraddon;public class IffRegistry {public static boolean isFriend(net.minecraft.server.level.ServerLevel l,long a,long b){return false;}}'
E[t.B+'compat/taov/TaovAllyIff.java']='package com.yourname.radaraddon.compat.taov;public class TaovAllyIff {public static boolean isSameTeamOrAlly(net.minecraft.server.level.ServerLevel l,long a,long b){return false;}public static boolean isFriendlyPlayer(net.minecraft.server.level.ServerLevel l,long a,net.minecraft.server.level.ServerPlayer p){return false;}}'
E['net/minecraft/server/level/ServerPlayer.java']='package net.minecraft.server.level;public class ServerPlayer extends net.minecraft.world.entity.Entity {public ServerPlayer(ServerLevel l){super(l);}}'
E['net/minecraft/world/entity/LivingEntity.java']='package net.minecraft.world.entity;public class LivingEntity extends Entity {public LivingEntity(net.minecraft.server.level.ServerLevel l){super(l);}public float getHealth(){return 0;}}'
E['net/minecraft/nbt/CompoundTag.java']=t.STUBS['net/minecraft/nbt/CompoundTag.java'].replace('public void putLong(', 'public void putInt(String k,int v){m.put(k,v);}public void putDouble(String k,double v){m.put(k,v);}public void putLong(')
H=r"""
import com.yourname.radaraddon.deadlystrike.*;import com.yourname.radaraddon.deadlystrike.learn.*;
import com.yourname.radaraddon.ai.AiHeliAgm;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;
import java.util.*;import java.nio.file.*;
public class R2FireGateProbe {
 static int n;static void ck(boolean b,String m){n++;if(!b)throw new AssertionError(m);}
 static ServerLevel world(int kind,int rounds){var w=new ServerLevel();w.ammo=rounds;w.load=new DsLoadout(1,100,false,List.of(new DsWeaponSlot(DsWeaponChannel.RACK,BlockPos.ZERO,kind,rounds>0,rounds)));DsLearnPilot.open(w);return w;}
 public static void main(String[]a)throws Exception {
  var none=world(10,0);ck(!DsFireGate.trySurfaceMissile(none,BlockPos.ZERO,2)&&none.attempts==0,"ship has no virtual VLS");
  var ship=world(10,1);ck(DsFireGate.trySurfaceMissile(ship,BlockPos.ZERO,2)&&ship.ammo==0,"VLS gate consumes actual cell");
  var body=ship.entities.values().iterator().next();long shot=DsLearnTrace.shot(body.getUUID());var lease=DsLearnPilot.lease(ship,1);var ep=DsLearnTrace.of(lease);
  ck(shot>0&&ep.rows()==1&&ep.contract(shot).target==2,"real ship launch bound to target and episode");
  ck(DsShotReceipts.admitted(ship,1,2,body.getUUID(),"mounted-rack")==shot&&ep.rows()==1,"duplicate admission retains one shot");
  DsLearnTrace.abandon(shot);ck(ep.outcome(shot)==DsLearnKind.UNKNOWN,"late cancellation cannot erase admitted shot");
  var other=world(10,1);DsLearnHits.ship(other,body.getUUID(),2,1,true);DsLearnTrace.flush(other,100);
  ck(ep.outcome(shot)==DsLearnKind.UNKNOWN,"another world cannot apply old body's result");
  var c=ep.contract(shot);ck(!DsLearnTrace.recall(other,shot,body.getUUID(),c.source,c.target,c.provider,c.team,c.generation,c.range,100),"recall cannot transfer shot across worlds");
  ck(!DsLearnTrace.recall(ship,shot,UUID.randomUUID(),c.source,c.target,c.provider,c.team,c.generation,c.range,100),"numeric saved-id collision cannot steal a live body");
  DsLearnHits.ship(ship,body.getUUID(),2,0,false);DsLearnHits.ship(ship,body.getUUID(),2,Double.NaN,false);DsLearnTrace.flush(ship,100);
  ck(ep.outcome(shot)==DsLearnKind.UNKNOWN,"zero and unknown applied damage are not hits");
  DsLearnHits.shipBlocks(ship,body.getUUID(),2,3);DsLearnHits.shipBlocks(ship,body.getUUID(),2,3);DsLearnTrace.flush(ship,100);
  ck(ep.outcome(shot)==DsLearnKind.HIT&&ep.effect(shot).unit().equals("BLOCKS")&&ep.effect(shot).applied()==3,"exact applied block result stored once with units");
  ship.tick=101;DsLearnHits.ship(ship,body.getUUID(),2,.1,true);DsLearnTrace.flush(ship,101);
  ck(ep.outcome(shot)==DsLearnKind.KILL&&ep.kills==1,"later confirmed death upgrades hit without duplicate damage reward");
  var second=DsLearnTrace.reserve(lease,101,"NONE",2,"mounted-rack",1,100);DsLearnTrace.confirm(second,UUID.randomUUID());
  DsLearnTrace.noteEffect(second,"ship:2","MASS_FRACTION",.1,true,false,101);DsLearnTrace.flush(ship,101);
  ck(ep.outcome(second)==DsLearnKind.ASSIST&&ep.kills==1,"same victim is not killed twice");
  var third=DsLearnTrace.reserve(lease,101,"NONE",3,"mounted-rack",1,100);DsLearnTrace.confirm(third,UUID.randomUUID());
  DsLearnTrace.note(third,"victim-a",4,true,false,101);DsLearnTrace.note(third,"victim-b",10,false,false,101);DsLearnTrace.flush(ship,101);
  ck(ep.effect(third).victim().equals("victim-a")&&ep.effect(third).killed(),"victim B cannot borrow victim A death flag");
  int rows=ep.rows();long rejected=DsLearnTrace.reserve(lease,101,"NONE",2,"mounted-rack",1,100);DsLearnTrace.abandon(rejected);
  ck(ep.rows()==rows&&ep.outcome(rejected)==DsLearnKind.REJECT,"failed admission has no ammo or time transition");
  Path dir=Files.createTempDirectory("r2-shots-");Path file=dir.resolve("episode.json");
  DsLearnPilot.retire(lease,101);DsLearnTrace.advance(ship,200);
  ck(DsLearnLog.save(ep,file),"same episode log saves real result and canceled intention");var loaded=DsLearnLog.load(file);
  ck(loaded!=null&&!loaded.truncated&&loaded.effect(shot).unit().equals("MASS_FRACTION")&&loaded.effect(shot).killed(),"typed effects and rejected intentions reload without orphan shots");
  Files.delete(file);Files.delete(dir);
  var heli=new AiHeliAgm();var empty=world(7,0);heli.reset();ck(heli.ammo(empty,1)==0&&!heli.tick(empty,empty,BlockPos.ZERO,1,2,1,2,3),"heli reset does not refill virtual sixteen");
  var h=world(7,2);ck(heli.ammo(h,1)==2,"heli reads real mounted stock");com.yourname.radaraddon.eo.OpticalAiLaunches.lock=false;
  ck(!heli.tick(h,h,BlockPos.ZERO,1,2,1,2,3)&&h.ammo==2,"lost optical capture preserves stock");com.yourname.radaraddon.eo.OpticalAiLaunches.lock=true;
  ck(heli.tick(h,h,BlockPos.ZERO,1,2,1,2,3)&&h.ammo==1,"heli uses real optical-mounted launch");
  var ir=world(13,1);com.yourname.radaraddon.guidance.aam.IrLaunchCueService.captured=false;
  ck(!DsFireGate.tryAirRackExact(ir,BlockPos.ZERO,2,true)&&ir.ammo==1,"radar target is not an IR capture");com.yourname.radaraddon.guidance.aam.IrLaunchCueService.captured=true;
  com.yourname.radaraddon.guidance.aam.IrLaunchCueService.target=3;ck(!DsFireGate.tryAirRackExact(ir,BlockPos.ZERO,2,true),"IR captured different target cannot steal the proposal");com.yourname.radaraddon.guidance.aam.IrLaunchCueService.target=2;
  var laser=world(3,1);ck(!DsFireGate.tryAiJdam(laser,BlockPos.ZERO,2,new net.minecraft.world.phys.Vec3(1,2,3))&&laser.ammo==1,"laser-only bomb cannot gain GPS capability");
  var qworld=world(51,1);var queue=new DsQueuedWeapon(qworld,1,"queue-1");ck(queue.current(qworld),"queued physical actuator has live fence");qworld.tick+=601;ck(!queue.current(qworld),"queue has bounded timeout");queue.cancel("timeout");
  ck(DsLearnTrace.of(DsLearnPilot.lease(qworld,1)).rows()==0,"canceled async intention does not train ammo or time penalty");
  var q2world=world(51,1);var queue2=new DsQueuedWeapon(q2world,1,"queue-2");DsLearnPilot.close(q2world);DsLearnPilot.open(q2world);ck(!queue2.current(q2world),"world reload cannot replay queued fire");
  DsLearnPilot.closeAll();System.out.println("PASS "+n+" real shot, effect and queue assertions");
 }
}"""
if __name__=='__main__':
 code,msg=t.run(extra=E,harness=H);print(msg,end='')
 if code:raise SystemExit(code)

 baseline=subprocess.check_output(['git','show','e7dd2a0e:src/main/java/'+t.B+'deadlystrike/learn/DsLearnTrace.java'],cwd=t.ROOT).decode('utf-8')
 key=t.B+'deadlystrike/learn/DsLearnTrace.java'
 for signature,expected in [('public static boolean recall(', 'recall cannot transfer shot across worlds'),('public static void abandon(', 'late cancellation cannot erase admitted shot')]:
  old=dict(E);old[key]=E[key].replace(t.method(E[key],signature),t.method(baseline,signature))
  code,msg=t.run(extra=old,harness=H)
  if not code or expected not in msg:raise AssertionError('baseline regression not reproduced: '+msg)
  print('EXPECTED OLD-CODE FAILURE: '+msg.splitlines()[0])
