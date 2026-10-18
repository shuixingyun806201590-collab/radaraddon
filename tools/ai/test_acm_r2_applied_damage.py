"""Actual synchronous hurt receipt bridge: committed health delta, nested sources, epoch and fault exits.
Mixin transformation and real Minecraft damage remain game-runtime checks.
"""
import subprocess
import test_acm_r2_fire_gate as t
from test_acm_r2_shot_receipts import E as BASE
E=dict(BASE)
for rel in ['deadlystrike/DsHurtFrame.java','deadlystrike/DsHurtReceipts.java','deadlystrike/DsExplicitHurt.java']:
 E[t.B+rel]=(t.SRC/rel).read_text(encoding='utf-8')
E['net/minecraft/world/entity/Entity.java']=t.STUBS['net/minecraft/world/entity/Entity.java'].replace('public void setPos(', 'public boolean hurt(net.minecraft.world.damagesource.DamageSource s,float amount){return false;}public void setPos(',1)
E['net/minecraft/world/entity/LivingEntity.java']='package net.minecraft.world.entity;public class LivingEntity extends Entity {public float health=20;public LivingEntity(net.minecraft.server.level.ServerLevel l){super(l);}public float getHealth(){return health;}public boolean isAlive(){return health>0;}public boolean hurt(net.minecraft.world.damagesource.DamageSource source,float amount){var frame=com.yourname.radaraddon.deadlystrike.DsHurtReceipts.begin(this,source);health=Math.max(0,health-amount);com.yourname.radaraddon.deadlystrike.DsHurtReceipts.end(frame,true);return true;}}'
E['net/minecraft/world/damagesource/DamageSource.java']='package net.minecraft.world.damagesource;public class DamageSource {private final net.minecraft.world.entity.Entity body;public DamageSource(net.minecraft.world.entity.Entity e){body=e;}public net.minecraft.world.entity.Entity getDirectEntity(){return body;}}'
E['net/minecraftforge/event/entity/living/LivingDamageEvent.java']='package net.minecraftforge.event.entity.living;public record LivingDamageEvent(net.minecraft.world.entity.LivingEntity getEntity,net.minecraft.world.damagesource.DamageSource getSource,float getAmount) {}'
H=r"""
import com.yourname.radaraddon.deadlystrike.*;import com.yourname.radaraddon.deadlystrike.learn.*;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.*;import net.minecraft.world.entity.projectile.Projectile;import net.minecraft.world.damagesource.DamageSource;
public class R2FireGateProbe {
 static int n;static void ck(boolean b,String m){n++;if(!b)throw new AssertionError(m);}
 static Projectile shot(ServerLevel level,long host){var lease=DsLearnPilot.lease(level,host);if(lease==null)lease=DsLearnPilot.attach(level,host,level.tick);
  var body=new Projectile(level);long shot=DsLearnTrace.reserve(lease,level.tick,"NONE",2,"cbc-gun",host,100);DsLearnTrace.confirm(shot,body.getUUID());DsLearnHits.stamp(body,shot);return body;}
 static long id(Entity e){return DsLearnTrace.shot(e.getUUID());}
 public static void main(String[]a){
  var world=new ServerLevel();DsLearnPilot.open(world);var body=shot(world,1);var victim=new LivingEntity(world);var source=new DamageSource(body);
  var token=DsHurtReceipts.begin(victim,source);
  // LEGACY_DAMAGE_CALLBACK
  DsHurtReceipts.end(token,true);DsLearnTrace.flush(world,world.tick);
  ck(DsLearnTrace.outcome(id(body))==DsLearnKind.UNKNOWN,"damage event without committed health loss must stay UNKNOWN");
  token=DsHurtReceipts.begin(victim,source);victim.health-=3;DsHurtReceipts.end(token,true);DsHurtReceipts.end(token,true);DsLearnTrace.flush(world,world.tick);
  var ep=DsLearnTrace.of(DsLearnPilot.lease(world,1));ck(ep.effect(id(body)).applied()==3&&ep.effect(id(body)).unit().equals("HEALTH"),"actual health delta recorded once, not requested amount");
  var immune=shot(world,2);token=DsHurtReceipts.begin(new LivingEntity(world),new DamageSource(immune));DsHurtReceipts.end(token,false);DsLearnTrace.flush(world,world.tick);
  ck(DsLearnTrace.outcome(id(immune))==DsLearnKind.UNKNOWN,"rejected or immune hurt produces no hit");
  var parent=shot(world,3);var nestedVictim=new LivingEntity(world);var p=DsHurtReceipts.begin(nestedVictim,new DamageSource(parent));nestedVictim.health-=4;
  var child=DsHurtReceipts.begin(nestedVictim,new DamageSource(new Projectile(world)));nestedVictim.health-=6;DsHurtReceipts.end(child,true);nestedVictim.health-=3;DsHurtReceipts.end(p,true);DsLearnTrace.flush(world,world.tick);
  ck(DsLearnTrace.of(DsLearnPilot.lease(world,3)).effect(id(parent)).applied()==7,"parent cannot borrow nested untracked source damage");
  var outerBody=shot(world,4);var childBody=shot(world,5);var dying=new LivingEntity(world);p=DsHurtReceipts.begin(dying,new DamageSource(outerBody));dying.health-=2;
  child=DsHurtReceipts.begin(dying,new DamageSource(childBody));dying.health=0;DsHurtReceipts.end(child,true);DsHurtReceipts.end(p,true);DsLearnTrace.flush(world,world.tick);
  ck(DsLearnTrace.outcome(id(childBody))==DsLearnKind.KILL&&DsLearnTrace.outcome(id(outerBody))==DsLearnKind.HIT,"nested killing source owns kill, parent keeps only its own hit");
  ck(DsLearnTrace.of(DsLearnPilot.lease(world,5)).effect(id(childBody)).applied()==18,"overkill cannot invent health damage beyond actual remaining health");
  var fault=shot(world,6);var broken=new LivingEntity(world);var abandoned=DsHurtReceipts.begin(broken,new DamageSource(fault));broken.health-=1;
  world.tick++;var recovered=shot(world,7);var healthy=new LivingEntity(world);token=DsHurtReceipts.begin(healthy,new DamageSource(recovered));healthy.health-=2;DsHurtReceipts.end(token,true);DsHurtReceipts.end(abandoned,true);DsLearnTrace.flush(world,world.tick);
  ck(DsLearnTrace.outcome(id(fault))==DsLearnKind.UNKNOWN&&DsLearnTrace.outcome(id(recovered))==DsLearnKind.HIT,"exception scope expires without poisoning next invocation");
  var deep=shot(world,8);var target=new LivingEntity(world);Object[] stack=new Object[65];for(int i=0;i<65;i++)stack[i]=DsHurtReceipts.begin(target,new DamageSource(deep));target.health-=1;for(int i=64;i>=0;i--)DsHurtReceipts.end(stack[i],true);DsLearnTrace.flush(world,world.tick);
  ck(DsLearnTrace.outcome(id(deep))==DsLearnKind.UNKNOWN,"scope budget ambiguity never becomes tactical damage");
  var explicit=shot(world,10);var explicitVictim=new LivingEntity(world);
  DsHurtReceipts.hurtWithSource(explicit,explicitVictim,new DamageSource(null),3);DsLearnTrace.flush(world,world.tick);
  ck(DsLearnTrace.outcome(id(explicit))==DsLearnKind.HIT,"legacy blast with exact executor source uses committed hurt receipt");
  var stopped=shot(world,9);var last=new LivingEntity(world);token=DsHurtReceipts.begin(last,new DamageSource(stopped));last.health=0;DsLearnPilot.close(world);DsLearnPilot.open(world);DsHurtReceipts.end(token,true);DsLearnTrace.flush(world,world.tick);
  ck(DsLearnTrace.outcome(id(stopped))==null,"late hurt return cannot cross world session reset");
  DsHurtReceipts.clearCurrentThread();DsLearnPilot.closeAll();System.out.println("PASS "+n+" actual applied damage assertions");
 }
}"""
if __name__=='__main__':
 code,msg=t.run(extra=E,harness=H);print(msg,end='')
 if code:raise SystemExit(code)
 # Exact previous Forge callback, transplanted unchanged into a fixture class, proves the old early-credit bug.
 old=subprocess.check_output(['git','show','e7dd2a0e:src/main/java/'+t.B+'deadlystrike/DsLearnHits.java'],cwd=t.ROOT).decode('utf-8')
 legacy='package com.yourname.radaraddon.deadlystrike;import net.minecraftforge.event.entity.living.LivingDamageEvent;public class LegacyDamageObserver {static void blast(net.minecraft.world.entity.Entity a,net.minecraft.world.entity.Entity b,double applied,boolean killed){DsLearnHits.blast(a,b,applied,killed);}'+t.method(old,'public static void onDamage(')+'}'
 files=dict(E);files[t.B+'deadlystrike/LegacyDamageObserver.java']=legacy
 old_h=H.replace('// LEGACY_DAMAGE_CALLBACK','LegacyDamageObserver.onDamage(new net.minecraftforge.event.entity.living.LivingDamageEvent(victim,source,150));')
 code,msg=t.run(extra=files,harness=old_h)
 if not code or 'damage event without committed health loss must stay UNKNOWN' not in msg:raise AssertionError(msg)
 print('EXPECTED OLD-CODE FAILURE: '+msg.splitlines()[0])
 key=t.B+'deadlystrike/DsHurtReceipts.java';files=dict(E);files[key]=E[key].replace('parent.nested += raw;', 'parent.nested += 0;')
 code,msg=t.run(extra=files,harness=H)
 if not code or 'parent cannot borrow nested untracked source damage' not in msg:raise AssertionError(msg)
 print('EXPECTED MUTATION FAILURE: '+msg.splitlines()[0])
