"""Actual dynamic-profile codec and pending-contact runtime; test-only catalog extension and world doubles."""
import test_munition_farflight_runtime as base
ROOT=base.ROOT
S=base.S
def augment(name,text):
    i=S[name].rfind('}');S[name]=S[name][:i]+text+S[name][i:]
S['net/minecraft/world/level/block/state/BlockState.java']='package net.minecraft.world.level.block.state; public class BlockState {public boolean air;}'
augment('net/minecraft/server/level/ServerLevel.java',' public final net.minecraft.world.level.block.state.BlockState block=new net.minecraft.world.level.block.state.BlockState(); public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p){return block;}')
S['com/yourname/radaraddon/munitions/WeaponSolids.java']='package com.yourname.radaraddon.munitions; public class WeaponSolids {public static boolean passesThrough(net.minecraft.world.level.block.state.BlockState b){return b.air;}}'
S['com/yourname/radaraddon/munitions/EarthPenetratorOps.java']='package com.yourname.radaraddon.munitions; public class EarthPenetratorOps {public static final float IRON_LAYERS=7;public static int punches;public static double cost=1;public static double logicalResistance(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState b){return cost;}public static void logicalPunch(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){punches++;l.block.air=true;}}' 
S['com/yourname/radaraddon/bread/entity/TestAssemblyEntity.java']='package com.yourname.radaraddon.bread.entity; public class TestAssemblyEntity extends RocketstanshewuEntity {public TestAssemblyEntity(net.minecraft.world.level.Level l){super(null,l);}}'
S['com/yourname/radaraddon/munition/runtime/TestContact.java']=r'''package com.yourname.radaraddon.munition.runtime;
import com.yourname.radaraddon.flight.*;import net.minecraft.nbt.CompoundTag;
public class TestContact {
 public static int calls;public static MunitionContactDecision decision=MunitionContactDecision.WAIT;
 public static MunitionProfile profile(CompoundTag n){return FlightKernelWork.assemble(MunitionProfile.prototypeRocket(),new FlightAssemblyInput(java.util.List.of(new FlightAssemblyModule(0,1,.5,n.getDouble("dry"),2)),null));}
 public static MunitionContactDecision commit(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e,MunitionContact c,MunitionContactState s){calls++;MunitionRuntime.interceptImpact(e,c.hit().location());return decision;}
}'''
fixture='''new MunitionDefinition(300,"radaraddon:test_assembly",com.yourname.radaraddon.bread.entity.TestAssemblyEntity.class,MunitionProfile.prototypeRocket(),level->new com.yourname.radaraddon.bread.entity.TestAssemblyEntity(level),entity->false,0,(l,e,p,t)->{},MunitionVisualStyle.NONE,MunitionGuidanceAdapter.NONE,TestContact::profile,TestContact::commit),'''
S['com/yourname/radaraddon/munition/runtime/MunitionTypes.java']=(ROOT/'munition/runtime/MunitionTypes.java').read_text().replace('new MunitionCatalog(List.of(','new MunitionCatalog(List.of('+fixture,1)
S['FarRuntimeHarness.java']=r'''
import com.yourname.radaraddon.munition.runtime.*;import com.yourname.radaraddon.munition.terrain.*;import com.yourname.radaraddon.vs2.*;
import net.minecraft.server.level.*;import net.minecraft.world.level.*;import net.minecraft.world.level.chunk.*;import net.minecraft.world.phys.*;import net.minecraft.nbt.*;import java.util.*;
public class FarRuntimeHarness {
 static int checks;static void check(boolean b,String m){if(!b)throw new AssertionError(m);checks++;}
 static void tick(ServerLevel l){l.time++;MunitionRuntime.get(l).tick();AmmoChunkLeases.tick(l);}
 static void load(ServerLevel l,int x,int z){LevelChunk c=new LevelChunk();c.pos=new ChunkPos(x,z);l.source.chunks.put(c.pos.toLong(),c);}
 public static void main(String[] args){
  ServerLevel l=new ServerLevel();for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)load(l,x,z);
  CompoundTag seed=new CompoundTag();seed.putDouble("dry",6);var r=new MunitionRecord(UUID.randomUUID(),300,seed);seed.putDouble("dry",999);
  check(r.profile.dryMassKg==6,"seed copied at spawn");r.state.positionX=2;r.state.positionY=160;r.state.positionZ=1;r.state.velocityX=20;
  r.state.fuelMassKg=1;r.state.massKg=7;r.virtual=true;r.representation=RepresentationAdapter.prepare(l,r);
  r.representation.getPersistentData().putDouble("dry",999);r.dudTicks=0;r.contactState.armed=true;r.contactState.remainingLayers=5;r.contactState.sequence=1;
  r.contact=new MunitionContact(new Vec3(1,160,1),new Vec3(3,160,1),null);r.impact=r.position();r.pendingImpact=true;
  var saved=MunitionCodec.save(r);r=MunitionCodec.load(saved);check(r!=null && r.profile.dryMassKg==6 && r.state.fuelMassKg==1,"snapshot rebuild does not refill or use mutated shell");
  check(r.contact!=null && r.contactState.remainingLayers==5 && r.contactState.sequence==1,"pending contact and budget persisted");
  var bad=saved.copy();bad.remove("profileSeed");check(MunitionCodec.load(bad)==null,"missing dynamic seed quarantined");
  bad=saved.copy();bad.putDouble("contactLayers",Double.NaN);check(MunitionCodec.load(bad)==null,"invalid budget quarantined");
  bad=saved.copy();bad.putDouble("cx1",Double.NaN);check(MunitionCodec.load(bad)==null,"invalid sweep quarantined");
  MunitionSavedData.get(l).records.put(r.id,r);WorldShipRayClip.forced=new Vec3(2,160,1);
  WorldShipRayClip.shipReady=false;tick(l);check(r.pendingImpact && TestContact.calls==0,"unknown ship data cannot commit contact");
  WorldShipRayClip.shipReady=true;tick(l);check(r.pendingImpact && !r.terminated && TestContact.calls==1,"WAIT keeps pending flight without explosion");
  TestContact.decision=MunitionContactDecision.PENETRATE;tick(l);check(!r.pendingImpact && !r.terminated && TestContact.calls==2,"penetration continues logical identity");
  check(Math.abs(r.state.velocityX-18.4)<1e-12 && r.state.elapsedSeconds==0,"one damping and no extra flight step during commit");
  check(r.contactState.appliedSequence==1 && r.contact==null,"completed sequence acknowledged");
  WorldShipRayClip.forced=null;tick(l);check(r.state.elapsedSeconds==.05 && r.state.positionX>2,"flight resumes next tick");
  r.pendingImpact=true;r.impact=r.position();r.contactState.sequence++;r.contact=new MunitionContact(r.position(),r.position().add(1,0,0),null);
  tick(l);check(!r.pendingImpact && !r.terminated,"removed surface resumes without punch or explosion");
  r.pendingImpact=true;r.impact=r.position();r.contactState.sequence++;r.contact=new MunitionContact(r.position(),r.position().add(1,0,0),null);WorldShipRayClip.forced=r.position();TestContact.decision=MunitionContactDecision.DETONATE;
  tick(l);tick(l);check(r.terminated && MunitionRuntime.get(l).metrics.impacts==1,"terminal contact detonates once");
  var budget=new MunitionContactState();budget.sequence=1;var contact=new MunitionContact(new Vec3(1,160,1),new Vec3(3,160,1),new WorldShipRayHit(new Vec3(2,160,1),false));
  check(MunitionPenetrationAdapter.commit(l,r.representation,contact,budget)==MunitionContactDecision.PENETRATE && budget.remainingLayers==6,"AP consumes exact-cell resistance");
  check(MunitionPenetrationAdapter.commit(l,r.representation,contact,budget)==MunitionContactDecision.CONTINUE && com.yourname.radaraddon.munitions.EarthPenetratorOps.punches==1,"same AP sequence never punches twice");
  budget.sequence++;l.block.air=false;com.yourname.radaraddon.munitions.EarthPenetratorOps.cost=99;
  check(MunitionPenetrationAdapter.commit(l,r.representation,contact,budget)==MunitionContactDecision.DETONATE && com.yourname.radaraddon.munitions.EarthPenetratorOps.punches==1,"unbreakable surface does not get removed");
  l.source.chunks.clear();check(MunitionPenetrationAdapter.commit(l,r.representation,contact,budget)==MunitionContactDecision.WAIT,"AP cannot read unloaded cell as air");
  load(l,0,0);com.yourname.radaraddon.munitions.EarthPenetratorOps.cost=6;
  check(MunitionPenetrationAdapter.commit(l,r.representation,contact,budget)==MunitionContactDecision.DETONATE && budget.remainingLayers==0,"AP exhausted budget terminates");
  System.out.println("PASS "+checks+" G4 actual-runtime/codec contact assertions (world doubles)");
 }
}'''
if __name__=='__main__':base.main(('munition/runtime/MunitionPenetrationAdapter.java',))
