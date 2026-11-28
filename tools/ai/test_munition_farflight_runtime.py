"""Actual Runtime + terrain + RK4 work implementation; Minecraft/Forge boundaries are doubles.

Validates state advancement, independent waits, lease lifetime and one-shot events.
It is not an in-game TPS, terrain-generation, fluid-shape or VS integration test.
"""
from pathlib import Path
import subprocess
import tempfile
from test_munition_terrain import STUBS as TERRAIN, java_tools
from test_munition_runtime import STUBS as STORAGE

ROOT=Path(__file__).resolve().parents[2]/'src/main/java/com/yourname/radaraddon'
S=dict(TERRAIN)
S['com/yourname/radaraddon/world/ChunkFreeWeapons.java'] = """package com.yourname.radaraddon.world;
public class ChunkFreeWeapons {public static boolean supportsLogicalFlight(net.minecraft.world.entity.Entity e){return ChunkDemand.fresh;}}"""
S.update(STORAGE)
# This suite models an ordinary world with campaign disabled. The production runtime now
# queries the campaign boundary even in that case; these doubles do not certify campaign combat.
S.update({
 'com/yourname/radaraddon/deadlystrike/FoxGuideLog.java':
  'package com.yourname.radaraddon.deadlystrike; public class FoxGuideLog {public static void emit(String h,String l,String m,String d){}}',
 'com/yourname/radaraddon/guidance/SeekerGLimit.java':
  'package com.yourname.radaraddon.guidance; public class SeekerGLimit {public static final double AI_G_MUL=.92;}',
 'com/yourname/radaraddon/campaign/CampaignRuntime.java':
  'package com.yourname.radaraddon.campaign; public class CampaignRuntime {public static boolean enabled(Object l){return false;}}',
 'com/yourname/radaraddon/campaign/CampaignContact.java':
  'package com.yourname.radaraddon.campaign; public record CampaignContact(Object unit,net.minecraft.world.phys.Vec3 point){}',
 'com/yourname/radaraddon/campaign/CampaignCollision.java':
  '''package com.yourname.radaraddon.campaign; public class CampaignCollision {
  public static boolean nearby(Object l,Object box){return false;}
  public static CampaignContact trace(Object l,Object from,Object to){return null;}
  public static void commit(Object l,Object id,Object unit,double damage,Object owner){throw new AssertionError("campaign disabled in fixture");}}''',
})
S['com/yourname/radaraddon/vs2/WorldShipRayHit.java']=TERRAIN['com/yourname/radaraddon/vs2/WorldShipRayHit.java']
for name in ('TerrainHarness.java','BaseHeightHarness.java','FarFlightHarness.java'):
    S.pop(name,None)

def augment(name,text,stubs=S):
    old=stubs[name];n=old.rfind('}');stubs[name]=old[:n]+text+old[n:]

S['net/minecraft/world/phys/Vec3.java']=TERRAIN['net/minecraft/world/phys/Vec3.java']
augment('net/minecraft/world/phys/Vec3.java',' public double length(){return Math.sqrt(x*x+y*y+z*z);} public double lengthSqr(){return x*x+y*y+z*z;} public double distanceTo(Vec3 v){return Math.sqrt(distanceToSqr(v));}')
S['net/minecraft/world/phys/AABB.java']='''package net.minecraft.world.phys;
import java.util.Optional;
public class AABB {
 public final double minX,minY,minZ,maxX,maxY,maxZ;
 public AABB(double x,double y,double z,double a,double b,double c){minX=Math.min(x,a);minY=Math.min(y,b);minZ=Math.min(z,c);maxX=Math.max(x,a);maxY=Math.max(y,b);maxZ=Math.max(z,c);}
 public AABB(Vec3 a,Vec3 b){this(a.x,a.y,a.z,b.x,b.y,b.z);}
 public AABB inflate(double n){return new AABB(minX-n,minY-n,minZ-n,maxX+n,maxY+n,maxZ+n);}
 public AABB minmax(AABB b){return new AABB(Math.min(minX,b.minX),Math.min(minY,b.minY),Math.min(minZ,b.minZ),Math.max(maxX,b.maxX),Math.max(maxY,b.maxY),Math.max(maxZ,b.maxZ));}
 public boolean contains(Vec3 v){return v.x>=minX&&v.x<=maxX&&v.y>=minY&&v.y<=maxY&&v.z>=minZ&&v.z<=maxZ;}
 public boolean intersects(AABB b){return maxX>=b.minX&&minX<=b.maxX&&maxY>=b.minY&&minY<=b.maxY&&maxZ>=b.minZ&&minZ<=b.maxZ;}
 public Optional<Vec3> clip(Vec3 a,Vec3 b){return Optional.empty();}
}'''
S['net/minecraft/world/level/Level.java']='package net.minecraft.world.level; public class Level {public boolean isClientSide(){return false;}}'
S['net/minecraft/server/level/ServerLevel.java']=TERRAIN['net/minecraft/server/level/ServerLevel.java'].replace('class ServerLevel {','class ServerLevel extends net.minecraft.world.level.Level {')
augment('net/minecraft/server/level/ServerLevel.java','''
 public final java.util.Map<java.util.UUID,net.minecraft.world.entity.Entity> entities=new java.util.HashMap<>();
 public final java.util.List<net.minecraft.world.entity.Entity> players=new java.util.ArrayList<>();
 public boolean entitiesReady=true;
 private final net.minecraft.world.level.storage.DimensionDataStorage storage=new net.minecraft.world.level.storage.DimensionDataStorage();
 public net.minecraft.world.level.storage.DimensionDataStorage getDataStorage(){return storage;}
 public net.minecraft.world.entity.Entity getEntity(java.util.UUID id){return entities.get(id);}
 public boolean addFreshEntity(net.minecraft.world.entity.Entity e){return entities.putIfAbsent(e.getUUID(),e)==null;}
 public java.util.List<net.minecraft.world.entity.Entity> players(){return players;}
 public java.util.List<net.minecraft.world.entity.Entity> getEntities(net.minecraft.world.entity.Entity ignored,net.minecraft.world.phys.AABB box,java.util.function.Predicate<net.minecraft.world.entity.Entity> filter){return java.util.List.of();}
 public boolean isPositionEntityTicking(net.minecraft.core.BlockPos p){return entitiesReady;}
 public boolean areEntitiesLoaded(long chunk){return entitiesReady&&source.chunks.containsKey(chunk);}
''')
augment('net/minecraft/world/entity/Entity.java','''

 public Vec3 position(){return new Vec3(getX(),getY(),getZ());}
 public Vec3 getDeltaMovement(){return velocity;}
 public boolean isPickable(){return true;}
 public net.minecraft.world.phys.AABB getBoundingBox(){return new net.minecraft.world.phys.AABB(position(),position()).inflate(.5);}
 public RemovalReason getRemovalReason(){return RemovalReason.DISCARDED;}
 public enum RemovalReason {UNLOADED_TO_CHUNK,UNLOADED_WITH_PLAYER,DISCARDED}
''')
S['net/minecraft/world/phys/EntityHitResult.java']='package net.minecraft.world.phys; import net.minecraft.world.entity.Entity; public class EntityHitResult {public EntityHitResult(Entity e){} public EntityHitResult(Entity e,Vec3 p){}}'
for name in ['BombtansheEntity','RocketstanshewuEntity']:
    if 'onHitEntity(' not in S[f'com/yourname/radaraddon/bread/entity/{name}.java']: augment(f'com/yourname/radaraddon/bread/entity/{name}.java',' public void onHitEntity(net.minecraft.world.phys.EntityHitResult hit){}')
augment('com/yourname/radaraddon/vs2/WorldShipRayHit.java',' public net.minecraft.core.BlockPos blockPos(){return net.minecraft.core.BlockPos.containing(location);} public net.minecraft.world.phys.BlockHitResult toBlockHit(){return new net.minecraft.world.phys.BlockHitResult(location);}')
S['com/yourname/radaraddon/observer/ReplayCombatHooks.java']='''package com.yourname.radaraddon.observer; import com.yourname.radaraddon.vs2.WorldShipRayHit; public class ReplayCombatHooks{
 public static int contacts;public static WorldShipRayHit last;
 public static void hull(Object l,Object round,WorldShipRayHit h){if(h!=null){last=h;contacts++;}}
}'''
S['com/yourname/radaraddon/vs2/WorldShipRayTarget.java']='package com.yourname.radaraddon.vs2; public record WorldShipRayTarget(Object ship,long id,net.minecraft.world.phys.AABB bounds){}'
vs_key='com/yourname/radaraddon/vs2/VS2ReflectionHelper.java'
if 'chunkRegionTouchesShipyard' not in S.get(vs_key,''):
    S[vs_key]=TERRAIN[vs_key]
augment(vs_key,' public static net.minecraft.world.phys.AABB getShipAABB(Object ship){return null;}')
S['com/yourname/radaraddon/vs2/VsPhysics.java']='package com.yourname.radaraddon.vs2; public class VsPhysics {public static java.util.List<Object> allShips(net.minecraft.server.level.ServerLevel l){return java.util.List.of();} public static long shipId(Object s){return 0;}}'
S['com/yourname/radaraddon/BreadMissileVsSafety.java']='''package com.yourname.radaraddon;
import net.minecraft.world.entity.Entity;public class BreadMissileVsSafety {
 public static void rememberLaunchContext(Entity e){} public static void applyLaunchInertia(Entity e){} public static long launchShipId(Entity e){return 0;}
 public static boolean isVsCollider(Entity e){return false;}
 public static boolean shouldIgnoreImpact(Entity e,net.minecraft.world.phys.BlockHitResult h){return false;}
 public static boolean skipLaunchHit(Entity e,net.minecraft.world.phys.EntityHitResult h){return false;}
}'''
# FX-02 doubles: record WHEN the runtime freezes and what it hands over at commit (Astra B2 timing).
S['com/yourname/radaraddon/destruction/ImpactSnapshot.java']='package com.yourname.radaraddon.destruction; public record ImpactSnapshot(long tick,long collidedAt) {}'
S['com/yourname/radaraddon/destruction/RuntimeImpactFreeze.java']='package com.yourname.radaraddon.destruction; public final class RuntimeImpactFreeze {public static int freezes; public static long lastFreezeTick=-1; public static boolean lastHadContact; public static net.minecraft.world.phys.Vec3 lastHit; public static ImpactSnapshot freeze(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 v,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b,com.yourname.radaraddon.vs2.WorldShipRayHit h,long tick){freezes++;lastFreezeTick=tick;lastHadContact=h!=null&&a!=null&&b!=null;lastHit=h==null?null:h.location();return new ImpactSnapshot(tick,tick);} public static ImpactSnapshot release(ImpactSnapshot f,net.minecraft.world.phys.Vec3 v,long now,long max){return f==null?new ImpactSnapshot(now,-1):new ImpactSnapshot(now,f.collidedAt());}}'
S['com/yourname/radaraddon/destruction/ImpactSnapshots.java']='package com.yourname.radaraddon.destruction; public final class ImpactSnapshots {public static int puts; public static long lastCollidedAt=-2, lastTick=-2; public static void putRuntime(net.minecraft.world.entity.Entity e,ImpactSnapshot s){puts++;lastCollidedAt=s.collidedAt();lastTick=s.tick();}}'
# TC-1: MunitionRuntime logs swallowed impacts / lifetime ends through TerminalDiag.
S['com/yourname/radaraddon/destruction/TerminalDiag.java']='package com.yourname.radaraddon.destruction; public final class TerminalDiag {public static int declined; public static boolean declined(net.minecraft.world.entity.Entity e,String r,net.minecraft.world.phys.Vec3 at){declined++;return false;}}'
S['com/yourname/radaraddon/BombDropSafe.java']='package com.yourname.radaraddon; public class BombDropSafe {public static boolean blockDetonation(net.minecraft.world.entity.Entity e){return false;} public static boolean suppressGuidance(net.minecraft.world.entity.Entity e){return false;}}'
S['com/yourname/radaraddon/eo/OpticalSeekerAdapter.java']='''package com.yourname.radaraddon.eo; public class OpticalSeekerAdapter {
 public static int calls;
 public static void observe(net.minecraft.server.level.ServerLevel level,net.minecraft.world.entity.Entity e,com.yourname.radaraddon.flight.MunitionState state,com.yourname.radaraddon.flight.FlightCommand command){calls++;command.guidance.set(.4,-.1,.8,true,Math.PI,state.elapsedSeconds+.3);}
}'''
S['com/yourname/radaraddon/ActiveMissileIndex.java']='package com.yourname.radaraddon; public class ActiveMissileIndex {public static void put(net.minecraft.server.level.ServerLevel l,java.util.UUID id,net.minecraft.world.phys.Vec3 p){} public static void remove(net.minecraft.server.level.ServerLevel l,java.util.UUID id){}}'
for name in ['BombexplodeProcedure','Rocket_explodeProcedure']:
    S[f'com/yourname/radaraddon/bread/procedures/{name}.java']=f'''package com.yourname.radaraddon.bread.procedures; public class {name} {{public static int calls;public static void execute(net.minecraft.server.level.ServerLevel l,double x,double y,double z,net.minecraft.world.entity.Entity e){{calls++;}}}}'''
S['com/yourname/radaraddon/flight/MunitionKinematics.java']='''package com.yourname.radaraddon.flight; import net.minecraft.world.entity.Entity; import net.minecraft.world.phys.Vec3; public class MunitionKinematics {public static Vec3 worldPos(Entity e){return e.position();}public static Vec3 worldDelta(Entity e){return e.getDeltaMovement();}public static Vec3 toWorldDir(Entity e,Vec3 v){return v;}}'''
S['org/joml/Vector3d.java']='package org.joml; public class Vector3d {public double x,y,z; public Vector3d(){} public Vector3d(double x,double y,double z){this.x=x;this.y=y;this.z=z;} public Vector3d cross(Vector3d v,Vector3d dest){return dest;}}'
S['org/joml/Quaterniond.java']='package org.joml; public class Quaterniond {public double x,y,z,w=1; public Quaterniond(){} public Quaterniond(double x,double y,double z,double w){this.x=x;this.y=y;this.z=z;this.w=w;} public Quaterniond rotationTo(Vector3d a,Vector3d b){return this;} public Vector3d transform(Vector3d v){return v;} public Quaterniond invert(){return this;}}'
S['com/yourname/radaraddon/munition/runtime/net/MunitionNetwork.java']='''package com.yourname.radaraddon.munition.runtime.net; public class MunitionNetwork {public static void sync(net.minecraft.server.level.ServerLevel l,java.util.Collection<com.yourname.radaraddon.munition.runtime.MunitionRecord> r,com.yourname.radaraddon.munition.runtime.MunitionMetrics m){}}'''
S['com/yourname/radaraddon/munition/runtime/net/MunitionClientBridge.java']='package com.yourname.radaraddon.munition.runtime.net; public class MunitionClientBridge {public static boolean apply(net.minecraft.world.entity.Entity e){return false;}}'
S['com/yourname/radaraddon/flight/FlightKernel.java']='''package com.yourname.radaraddon.flight;
public class FlightKernel {
 public static void step(MunitionProfile p,MunitionState s,FlightCommand c,EnvironmentSnapshot e,FlightStepResult r,FlightScratch w){FlightKernelWork.step(p,s,c,e,r,w);}
 public static void sampleEnvironment(long seed,long tick,double h,EnvironmentSnapshot e){FlightKernelWork.sampleEnvironment(seed,tick,h,e);}
}'''
# Keep the real registration/non-DETONATE runtime branch; control only the contact handler's decision.
S['com/yourname/radaraddon/ordnance/OrdinanceContact.java']='''package com.yourname.radaraddon.ordnance;
import com.yourname.radaraddon.munition.runtime.*;
public final class OrdinanceContact {
 public static MunitionContactDecision decision=MunitionContactDecision.WAIT;
 public static int calls;
 public static MunitionContactDecision commit(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e,MunitionContact c,MunitionContactState s){calls++;return decision;}
}'''
S['FarRuntimeHarness.java']=r'''
import com.yourname.radaraddon.munition.runtime.*;
import com.yourname.radaraddon.munition.terrain.*;
import com.yourname.radaraddon.vs2.*;
import net.minecraft.server.level.*;import net.minecraft.world.level.*;import net.minecraft.world.level.chunk.*;import net.minecraft.world.phys.*;
import java.util.*;
public class FarRuntimeHarness {
 static int checks;
 static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);checks++;}
 static MunitionRecord add(ServerLevel l,double x){return add(l,x,1);}
 static MunitionRecord add(ServerLevel l,double x,int kind){MunitionRecord r=new MunitionRecord(UUID.randomUUID(),kind);r.state.positionX=x;r.state.positionY=160;r.state.positionZ=1;r.state.velocityX=40;r.virtual=true;r.representation=RepresentationAdapter.prepare(l,r);MunitionSavedData.get(l).records.put(r.id,r);return r;}
 static void load(ServerLevel l,int x,int z){LevelChunk c=new LevelChunk();c.pos=new ChunkPos(x,z);l.source.chunks.put(c.pos.toLong(),c);}
 static void tick(ServerLevel l){l.time++;MunitionRuntime.get(l).tick();AmmoChunkLeases.tick(l);}
 static int frozenCount(ServerLevel l) {
  try {var f=MunitionRuntime.class.getDeclaredField("frozenImpacts");f.setAccessible(true);return ((java.util.Map<?,?>)f.get(MunitionRuntime.get(l))).size();}
  catch(ReflectiveOperationException e){throw new AssertionError(e);}
 }
 static void reconfirm(MunitionContactDecision decision) {
  ServerLevel l=new ServerLevel();l.entitiesReady=true;
  for(int x=-8;x<=8;x++)for(int z=-8;z<=8;z++)load(l,x,z);
  MunitionRecord r=add(l,1,5);
  check(r.definition.contactHandler()!=MunitionContactHandler.DETONATE,"ordinance registration exercises non-DETONATE branch");
  WorldShipRayClip.forced=new Vec3(1.1,160,1);
  for(int n=0;n<20&&!r.pendingImpact;n++)tick(l);
  check(r.pendingImpact&&frozenCount(l)==1,"reconfirm: initial contact frozen pending="+r.pendingImpact+" terminated="+r.terminated+" x="+r.position().x+" y="+r.position().y+" freezes="+frozenCount(l));
  // Change the exact result, not just the callback's decision.
  Vec3 changed=new Vec3((r.contact.from().x+r.contact.to().x)/2,(r.contact.from().y+r.contact.to().y)/2,(r.contact.from().z+r.contact.to().z)/2);
  WorldShipRayClip.forced=changed;l.entitiesReady=true;
  com.yourname.radaraddon.ordnance.OrdinanceContact.decision=MunitionContactDecision.WAIT;
  tick(l);
  check(r.pendingImpact&&r.impact.distanceToSqr(changed)<1e-10
    &&com.yourname.radaraddon.destruction.RuntimeImpactFreeze.lastHit==changed
    &&com.yourname.radaraddon.destruction.RuntimeImpactFreeze.lastFreezeTick==l.getGameTime(),
    "reconfirm: changed contact and frozen group share the new point/time");
  if(decision==null)WorldShipRayClip.forced=null;
  else com.yourname.radaraddon.ordnance.OrdinanceContact.decision=decision;
  int puts=com.yourname.radaraddon.destruction.ImpactSnapshots.puts;
  tick(l);
  if(decision==MunitionContactDecision.DETONATE) {
   check(r.terminated&&frozenCount(l)==0&&com.yourname.radaraddon.destruction.ImpactSnapshots.puts==puts+1,
     "reconfirm: terminal cleanup releases once and clears frozen state");
  } else {
   check(!r.pendingImpact&&r.contact==null&&!r.terminated&&frozenCount(l)==0
     &&com.yourname.radaraddon.destruction.ImpactSnapshots.puts==puts,
     "reconfirm: miss/continue/penetrate resumes without leaking the previous face");
   l.entitiesReady=true;WorldShipRayClip.forced=r.position().add(.1,0,0);
   for(int n=0;n<20&&!r.pendingImpact;n++)tick(l);
   check(r.pendingImpact&&frozenCount(l)==1
     &&com.yourname.radaraddon.destruction.RuntimeImpactFreeze.lastFreezeTick==l.getGameTime(),
     "reconfirm: next collision freezes a new event after flight resumed");
  }
  WorldShipRayClip.forced=null;
 }
 public static void main(String[] args){
  com.yourname.radaraddon.world.ChunkDemand.fresh=true;
  ServerLevel virgin=new ServerLevel();MunitionRecord dropped=add(virgin,1000);
  double releaseX=dropped.state.positionX;
  tick(virgin);
  check(dropped.state.positionX-releaseX>1 && dropped.state.elapsedSeconds>0 && !dropped.waitingTerrain,
    "confirmed ungenerated column advances actual launch state on the first tick");
  com.yourname.radaraddon.world.ChunkDemand.fresh=false;
  ServerLevel l=new ServerLevel();load(l,0,0);load(l,1,0);
  AmmoTerrainProvider.query(l,new Vec3(1,160,1),new Vec3(31,160,1),0);l.source.chunks.clear();
  MunitionRecord a=add(l,1),missing=add(l,1000);double fuel=a.state.fuelMassKg;
  tick(l);MunitionRuntime rt=MunitionRuntime.get(l);
  check(a.state.positionX>1&&a.state.elapsedSeconds==.05,"actual runtime advances approximate corridor");
  check(rt.metrics.approximateTicks==1&&rt.metrics.noDataWaits==1,"approximate advance and unknown wait counted separately");
  check(missing.state.positionX==1000&&missing.state.elapsedSeconds==0,"unknown munition alone waits with state retained");
  double x=a.state.positionX;rt.tick();check(a.state.positionX==x&&rt.metrics.duplicateTicks==1,"duplicate tick cannot advance twice");
  WorldShipRayClip.shipReady=false;tick(l);check(a.state.positionX==x&&rt.metrics.shipWaits==1,"missing ship geometry blocks actual runtime");WorldShipRayClip.shipReady=true;
  tick(l);check(a.state.positionX>x&&a.state.elapsedSeconds==.1,"resume exactly one step without catching up past unknown");
  check(a.state.fuelMassKg<=fuel,"terrain resume cannot refill fuel");
  // Same input with and without a waiting companion must produce identical trajectory.
  ServerLevel solo=new ServerLevel();load(solo,0,0);load(solo,1,0);AmmoTerrainProvider.query(solo,new Vec3(1,160,1),new Vec3(31,160,1),0);solo.source.chunks.clear();MunitionRecord only=add(solo,1);
  tick(solo);solo.time=2;WorldShipRayClip.shipReady=false;MunitionRuntime.get(solo).tick();WorldShipRayClip.shipReady=true;tick(solo);
  check(only.state.positionX==a.state.positionX&&only.state.fuelMassKg==a.state.fuelMassKg,"other munition count does not change flight state");
  // Event preparation must not detonate before entity readiness and must release all lease purposes.
  for(int cx=-8;cx<=8;cx++)for(int cz=-8;cz<=8;cz++)load(l,cx,cz);
  a.pendingImpact=true;a.impact=a.position();l.entitiesReady=false;tick(l);
  check(!a.terminated&&rt.metrics.eventWaits==1,"pending event waits for entities");
  l.entitiesReady=true;tick(l);tick(l);
  check(a.terminated&&rt.metrics.impacts==1&&com.yourname.radaraddon.bread.procedures.Rocket_explodeProcedure.calls==1,"event commits exactly once");
  check(!AmmoChunkLeases.ready(l,a.id),"termination drops collision preparation and event leases");
  for(int n=0;n<22;n++)tick(l);
  check(missing.state.positionX==1000&&missing.state.elapsedSeconds==0&&AmmoChunkLeases.active(l)>0,"failed height preparation falls back to local tickets without treating unknown as air");
  for(int n=0;n<180;n++)tick(l);
  check(missing.terminated&&rt.metrics.waitTimeouts>=1,"wait timeout isolates stalled munition");
  ServerLevel ev=new ServerLevel();ev.entitiesReady=false;
  for(int cx=-8;cx<=8;cx++)for(int cz=-8;cz<=8;cz++)load(ev,cx,cz);
  MunitionRecord bomb=add(ev,1,0);bomb.pendingImpact=true;bomb.impact=bomb.position();
  for(int n=0;n<24;n++)tick(ev);
  check(AmmoChunkLeases.eventTicketRadius(96)==6&&AmmoChunkLeases.active(ev,LeasePurpose.EVENT)<=1,"radius-96 event uses one ticket");
  check(!bomb.terminated,"event still waits without entity tick");
  ServerLevel sparse=new ServerLevel();sparse.entitiesReady=true;load(sparse,0,0);
  MunitionRecord edge=add(sparse,1,0);edge.pendingImpact=true;edge.impact=edge.position();
  tick(sparse);
  check(!edge.terminated&&MunitionRuntime.get(sparse).metrics.eventWaits>=1,"event waits for every eventRadius chunk not just the impact cell");
  // FX-02 Astra B2 through the real flight loop: contact on tick T, event chunks not ready for a few ticks,
  // commit later. The impact snapshot must be frozen on T (ship transform of T) and released, not taken at commit.
  ServerLevel hitL=new ServerLevel();hitL.entitiesReady=false;
  for(int cx=-8;cx<=8;cx++)for(int cz=-8;cz<=8;cz++)load(hitL,cx,cz);
  MunitionRecord h=add(hitL,1,1);
  int observedBefore=com.yourname.radaraddon.observer.ReplayCombatHooks.contacts;
  int freezesBefore=com.yourname.radaraddon.destruction.RuntimeImpactFreeze.freezes,putsBefore=com.yourname.radaraddon.destruction.ImpactSnapshots.puts;
  WorldShipRayClip.forced=new Vec3(6,160,1);
  for(int n=0;n<12&&!h.pendingImpact;n++)tick(hitL);
  long contactTick=hitL.getGameTime();
  check(h.pendingImpact&&h.contact!=null,"fx02 b2: the flight loop confirmed a contact");
  check(com.yourname.radaraddon.observer.ReplayCombatHooks.contacts==observedBefore+1&&com.yourname.radaraddon.observer.ReplayCombatHooks.last==h.contact.hit(),
    "recorder receives the swept physical contact on its tick");
  check(com.yourname.radaraddon.destruction.RuntimeImpactFreeze.freezes==freezesBefore+1&&com.yourname.radaraddon.destruction.RuntimeImpactFreeze.lastFreezeTick==contactTick
   &&com.yourname.radaraddon.destruction.RuntimeImpactFreeze.lastHadContact,"fx02 b2: snapshot frozen on the contact tick with its sweep and hit");
  for(int n=0;n<3;n++)tick(hitL);
  check(!h.terminated&&com.yourname.radaraddon.destruction.RuntimeImpactFreeze.freezes==freezesBefore+1,"fx02 b2: waiting for event chunks neither commits nor re-freezes");
  hitL.entitiesReady=true;tick(hitL);tick(hitL);
  check(h.terminated&&com.yourname.radaraddon.destruction.ImpactSnapshots.puts==putsBefore+1,"fx02 b2: the commit hands over exactly one snapshot");
  check(com.yourname.radaraddon.observer.ReplayCombatHooks.contacts==observedBefore+1,"chunk readiness wait and delayed detonation do not duplicate a physical contact");
  check(com.yourname.radaraddon.destruction.ImpactSnapshots.lastCollidedAt==contactTick&&com.yourname.radaraddon.destruction.ImpactSnapshots.lastTick>contactTick,
   "fx02 b2: handed over at commit, contact tick kept ("+com.yourname.radaraddon.destruction.ImpactSnapshots.lastCollidedAt+" vs "+contactTick+")");
  WorldShipRayClip.forced=null;
  reconfirm(null);
  reconfirm(MunitionContactDecision.CONTINUE);
  reconfirm(MunitionContactDecision.PENETRATE);
  reconfirm(MunitionContactDecision.DETONATE);
  AmmoBaseHeightService.setEnabled(true);
  ServerLevel idle=new ServerLevel();
  for(int n=0;n<110;n++){idle.time++;MunitionRuntime.get(idle).tick();}
  check(AmmoBaseHeightService.enabled(),"empty dimension idle discards that dimension only and does not disable the height service");
  MunitionRuntime.clearAll();AmmoChunkLeases.clearAll();AmmoBaseHeightService.setEnabled(false);
  System.out.println("PASS "+checks+" actual-runtime far-flight assertions (stubbed world/VS)");
 }
}'''

def runtime_stubs():
    stubs=dict(S)
    stubs['com/yourname/radaraddon/munition/runtime/MunitionRuntimeConfig.java']='package com.yourname.radaraddon.munition.runtime; public class MunitionRuntimeConfig {public static boolean defaultEnabled(){return true;}}'
    stubs['com/yourname/radaraddon/weaponecho/FarExplosionEcho.java']='package com.yourname.radaraddon.weaponecho; public class FarExplosionEcho {public static void noteLogical(Object level,Object id,Object pos){}}'
    stubs['com/yourname/radaraddon/munition/runtime/net/MunitionEventPacket.java']='package com.yourname.radaraddon.munition.runtime.net; public record MunitionEventPacket(Object dimension,long tick,java.util.UUID id,int kind,byte event,double x,double y,double z,float radius){}'
    augment('com/yourname/radaraddon/munition/runtime/net/MunitionNetwork.java','public static void sendEvent(Object level,Object owner,long launchShip,MunitionEventPacket event){}',stubs)
    augment('net/minecraft/world/entity/Entity.java','public boolean isAddedToWorld(){return level.getEntity(getUUID())==this;} public net.minecraft.core.BlockPos blockPosition(){return net.minecraft.core.BlockPos.containing(position());}',stubs)
    augment('net/minecraft/server/level/ServerLevel.java','public net.minecraft.resources.ResourceKey<?> dimension(){return new net.minecraft.resources.ResourceKey<>("minecraft:overworld");}',stubs)
    augment('com/yourname/radaraddon/vs2/WorldShipRayHit.java','public WorldShipRayKind kind(){return miss()?WorldShipRayKind.MISS:WorldShipRayKind.BLOCK;}',stubs)
    return stubs

def main(extra_files=()):
    # Runtime test worlds do not implement server SavedData; command persistence has its own probe.
    S['com/yourname/radaraddon/flight/MissileTuning.java']='''package com.yourname.radaraddon.flight;
public final class MissileTuning { public static MissileFlightScale get(net.minecraft.server.level.ServerLevel l){return MissileFlightScale.DEFAULT;} }'''
    files=[ROOT/'flight'/f'{n}.java' for n in ('MunitionProfile','MunitionState','FlightCommand','FlightGuidance','ControlSurfaceProfile','FlightMassCenters','FlightAssemblyInput','FlightAssemblyModule','FlightAssemblyEngine','EnvironmentSnapshot','FlightStepResult','FlightScratch','FlightKernelWork','FlightSample','FlightWrite')]
    files += [ROOT/'flight/MissileFlightScale.java', ROOT/'munition/runtime/MunitionPresentationPolicy.java', ROOT/'vs2/WorldShipRayKind.java']
    stubs=runtime_stubs()
    files += list((ROOT/'munition/terrain').glob('*.java'))
    files += [ROOT/'munition/runtime'/f'{n}.java' for n in ('MunitionRecord','MunitionHandle','MunitionCodec','MunitionSavedData','RepresentationAdapter','MunitionRuntime','MunitionMetrics','MunitionTiming','MunitionInteractionFrame','CloseMissileCommand','GlideBombGuidance')]
    from munition_registry_test_support import NAMES
    files += [ROOT/"munition/runtime"/f"{n}.java" for n in NAMES]
    files += [ROOT/name for name in extra_files]
    files=[p for p in files if "com/yourname/radaraddon/"+p.relative_to(ROOT).as_posix() not in stubs]
    javac,java=java_tools()
    with tempfile.TemporaryDirectory(prefix='munition-far-runtime-') as folder:
        work=Path(folder)
        for name,body in stubs.items():
            path=work/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(body,encoding='utf-8')
        subprocess.run([javac,'-encoding','UTF-8','-d',str(work/'out'),*map(str,files),*map(str,work.rglob('*.java'))],check=True)
        subprocess.run([java,'-cp',str(work/'out'),'FarRuntimeHarness'],check=True)

if __name__=='__main__':main()
