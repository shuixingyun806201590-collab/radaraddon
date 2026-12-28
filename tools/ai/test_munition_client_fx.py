"""Exercise real display, sound and rocket FX classes against minimal client API doubles.

No Minecraft launch, renderer/audio backend or networking is simulated here. Assertions
cover lifecycle ownership, ticking and budget admission; visual/audio quality needs game QA.
"""
from pathlib import Path
import subprocess
import tempfile
from test_munition_terrain import java_tools

STUBS = {}


def stub(name, body):
    package, _, short = name.rpartition('.')
    STUBS[name.replace('.', '/') + '.java'] = f'package {package};\n' + body


stub('com.yourname.radaraddon.client.director.DirectorRecorder', '''public final class DirectorRecorder {
 public static void munition(net.minecraft.client.multiplayer.ClientLevel level,
                              com.yourname.radaraddon.munition.runtime.net.MunitionSnapshot row) {}
}''')
stub('org.joml.Quaternionf', '''public class Quaternionf {
 public Quaternionf set(float x,float y,float z,float w){return this;}
 public Quaternionf set(Quaternionf q){return this;}
 public Quaternionf normalize(){return this;} public Quaternionf slerp(Quaternionf q,float a){return this;}}
''')
stub('org.joml.Vector3f', '''public class Vector3f { public float x,y,z;
 public Vector3f set(float x,float y,float z){this.x=x;this.y=y;this.z=z;return this;}
 public Vector3f rotate(Quaternionf q){return this;}}
''')
stub('com.mojang.blaze3d.vertex.BufferBuilder', 'public class BufferBuilder {public BufferBuilder(int size){}}')
stub('com.mojang.blaze3d.vertex.PoseStack', '''public class PoseStack {
 public void pushPose(){} public void popPose(){} public void translate(double x,double y,double z){}
 public void mulPose(org.joml.Quaternionf q){}}
''')
stub('net.minecraft.core.BlockPos', '''public record BlockPos(int x,int y,int z) {
 public int getX(){return x;} public int getZ(){return z;}
 public static BlockPos containing(double x,double y,double z){return new BlockPos((int)Math.floor(x),(int)Math.floor(y),(int)Math.floor(z));}}
''')
stub('net.minecraft.world.phys.Vec3', '''public class Vec3 {
 public final double x,y,z; public static final Vec3 ZERO=new Vec3(0,0,0);
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public double length(){return Math.sqrt(x*x+y*y+z*z);} public double lengthSqr(){return x*x+y*y+z*z;} public Vec3 scale(double n){return new Vec3(x*n,y*n,z*n);}
 public double distanceTo(Vec3 v){return new Vec3(x-v.x,y-v.y,z-v.z).length();}}
''')
stub('net.minecraft.world.phys.AABB', 'public record AABB(double a,double b,double c,double d,double e,double f){}')
stub('net.minecraft.core.particles.SimpleParticleType', 'public class SimpleParticleType {}')
stub('net.minecraft.tags.FluidTags','public class FluidTags { public static final Object WATER=new Object(); }')
stub('net.minecraft.world.level.material.FluidState', 'public record FluidState(boolean isEmpty){public boolean is(Object tag){return !isEmpty;}}')
stub('net.minecraft.world.level.LevelAccessor', '''public interface LevelAccessor {
 boolean isClientSide(); net.minecraft.world.level.material.FluidState getFluidState(net.minecraft.core.BlockPos p);
 java.util.Random getRandom(); void addParticle(net.minecraft.core.particles.SimpleParticleType p,double x,double y,double z,double vx,double vy,double vz);}
''')
stub('net.minecraft.client.multiplayer.ClientLevel', '''public class ClientLevel implements net.minecraft.world.level.LevelAccessor {
 public int getMinBuildHeight(){return -64;}
 public java.util.function.IntBinaryOperator surfaceHeight=(x,z)->63;
 public int getHeight(net.minecraft.world.level.levelgen.Heightmap.Types type,int x,int z){
  if(!loaded)throw new AssertionError("unloaded height query");return surfaceHeight.applyAsInt(x,z);}
 public long tick; public boolean loaded=true, wet; public int smoke, flame, fluidReads;
 public final java.util.Map<Integer,net.minecraft.world.entity.Entity> entities=new java.util.HashMap<>();
 public long getGameTime(){return tick;} public boolean isClientSide(){return true;}
 public net.minecraft.world.entity.Entity getEntity(int id){return entities.get(id);}
 public ClientLevel dimension(){return this;} public String location(){return "test";}
 public boolean hasChunkAt(net.minecraft.core.BlockPos p){return loaded;}
 public net.minecraft.world.level.material.FluidState getFluidState(net.minecraft.core.BlockPos p){
  if(!loaded)throw new AssertionError("unloaded fluid query"); fluidReads++;
  return new net.minecraft.world.level.material.FluidState(!wet);}
 public java.util.Random getRandom(){return new java.util.Random(1);}
 public void addParticle(net.minecraft.core.particles.SimpleParticleType p,double x,double y,double z,double vx,double vy,double vz){
  if(p==com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get())smoke++;else flame++;}}
''')
stub('net.minecraft.nbt.CompoundTag', 'public class CompoundTag {public float getFloat(String k){return 0;} public boolean getBoolean(String k){return false;} public double getDouble(String k){return 0;} public boolean contains(String k){return false;} public byte[] getByteArray(String k){return new byte[0];}}')
stub('net.minecraft.world.entity.Entity', '''public class Entity {
 private static int NEXT=1; private int id=NEXT++; private java.util.UUID uuid=java.util.UUID.randomUUID();
 private final net.minecraft.client.multiplayer.ClientLevel world; private double x,y,z; private float yaw,pitch;
 public double xo,yo,zo; public float yRotO,xRotO; public int tickCount; public boolean removed; public int physicsWrites;
 private net.minecraft.world.phys.Vec3 velocity=net.minecraft.world.phys.Vec3.ZERO;
 public Entity(Object type,net.minecraft.client.multiplayer.ClientLevel world){this.world=world;}
 public Entity(net.minecraft.world.level.Level level){this(null,level instanceof net.minecraft.client.multiplayer.ClientLevel client?client:null);}
 public net.minecraft.client.multiplayer.ClientLevel level(){return world;}
 public int getId(){return id;} public void setId(int n){id=n;} public java.util.UUID getUUID(){return uuid;} public void setUUID(java.util.UUID u){uuid=u;}
 public void setPos(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public double getX(){return x;} public double getY(){return y;} public double getZ(){return z;}
 public float getYRot(){return yaw;} public float getXRot(){return pitch;}
 public void setYRot(float n){yaw=n;} public void setXRot(float n){pitch=n;}
 public boolean isRemoved(){return removed;} public boolean isAlive(){return !removed;}
 public boolean isInWater(){return false;} public boolean isUnderWater(){return false;}
 public void setDeltaMovement(double x,double y,double z){setDeltaMovement(new net.minecraft.world.phys.Vec3(x,y,z));}
 public void setDeltaMovement(net.minecraft.world.phys.Vec3 v){physicsWrites++;velocity=v;}
 public net.minecraft.world.phys.Vec3 getDeltaMovement(){return velocity;}
 public void setNoGravity(boolean b){physicsWrites++;} public void discard(){removed=true;physicsWrites++;}
 public net.minecraft.nbt.CompoundTag getPersistentData(){return new net.minecraft.nbt.CompoundTag();}}
''')
stub('net.minecraft.util.Mth', '''public class Mth {
 public static float wrapDegrees(float f){return f;} public static double clamp(double v,double a,double b){return Math.max(a,Math.min(b,v));}
 public static float rotLerp(float t,float a,float b){return a+wrapDegrees(b-a)*t;}
 public static double nextDouble(java.util.Random r,double a,double b){return a+(b-a)*r.nextDouble();}}
''')
for entity in ('BombtansheEntity', 'RocketstanshewuEntity', 'MediumBombtansheEntity', 'Closemissile1tansheEntity', 'GlidebombtansheEntity'):
    stub('com.yourname.radaraddon.bread.entity.'+entity, f'''public class {entity} extends net.minecraft.world.entity.Entity {{
 public {entity}(Object type,net.minecraft.client.multiplayer.ClientLevel world){{super(type,world);}}}}
''')
stub('com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities', '''public class MianbaosModernwarfareModEntities {
 public static final java.util.function.Supplier<Object> BOMBTANSHE=Object::new, ROCKETSTANSHEWU=Object::new, MEDIUM_BOMBTANSHE=Object::new, CLOSEMISSILE_1TANSHE=Object::new, GLIDEBOMBTANSHE=Object::new;}
''')
stub('com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes', '''public class MianbaosModernwarfareModParticleTypes {
 private static final net.minecraft.core.particles.SimpleParticleType SMOKE=new net.minecraft.core.particles.SimpleParticleType(), FLAME=new net.minecraft.core.particles.SimpleParticleType();
 public static final java.util.function.Supplier<net.minecraft.core.particles.SimpleParticleType> NEWSMOKE_2=()->SMOKE, ROCKETMISSILETRAIL_3SMALL=()->FLAME;}
''')
stub('com.yourname.radaraddon.bread.cannon.RocketpodOps', 'public class RocketpodOps {public static String NBT_MOTOR_CAP="cap";public static float LIGHT_MOTOR_CAP=2;}')
stub('com.yourname.radaraddon.combat.MunitionFlightBudget', 'public class MunitionFlightBudget {public static void rememberLaunch(net.minecraft.world.entity.Entity e){throw new AssertionError("flight invoked from FX");}}')
stub('com.yourname.radaraddon.client.MunitionSmoothing','public class MunitionSmoothing { public static net.minecraft.world.phys.Vec3 takeNativeDraw(java.util.UUID id,double x,double y,double z,double rate){return null;} public static net.minecraft.world.phys.Vec3 drawPosition(net.minecraft.world.entity.Entity e,float partial){return new net.minecraft.world.phys.Vec3(e.getX(),e.getY(),e.getZ());} }')
stub('com.yourname.radaraddon.client.MissileFarTrail', 'public class MissileFarTrail {public static void stopEmission(java.util.UUID id){} public static void noteModel(net.minecraft.world.entity.Entity e,double x,double y,double z){if(e.getX()!=x || e.getY()!=y || e.getZ()!=z)throw new AssertionError("trail point differs from rendered proxy");}}')
stub('com.yourname.radaraddon.client.RackFlightSound', 'public class RackFlightSound {static void finish(java.util.UUID id){}}')
stub('com.yourname.radaraddon.client.RackDropVisual','public class RackDropVisual { public static net.minecraft.world.phys.Vec3 position(java.util.UUID id,float partial,double x,double y,double z){return null;} }')
stub('com.yourname.radaraddon.munition.MissileBurnout', 'public class MissileBurnout {public static boolean overRange(net.minecraft.world.entity.Entity e,int r){throw new AssertionError("flight invoked from FX");}}')
stub('com.yourname.radaraddon.RadarAddonMod', 'public class RadarAddonMod {public static final String MOD_ID="test";}')
stub('net.minecraft.world.level.levelgen.Heightmap','public class Heightmap { public enum Types {MOTION_BLOCKING} }')
stub('com.yourname.radaraddon.vs2.VsPhysics','''public class VsPhysics {
 public static double offset; public static Object loadedShipById(net.minecraft.client.multiplayer.ClientLevel w,long id){return id==7?w:null;}
 public static net.minecraft.world.phys.Vec3 pointToWorld(Object ship,net.minecraft.world.phys.Vec3 p,boolean render){
  return ship==null?null:new net.minecraft.world.phys.Vec3(p.x+offset,p.y,p.z);} }''')
stub('net.minecraft.client.sounds.SoundManager', '''public class SoundManager {
 public int attempts;
 public void play(Object voice){attempts++;throw new AssertionError("whistle sent to Minecraft's sound engine");}
}''')
stub('com.yourname.radaraddon.client.FlightSoundPlayback', '''public class FlightSoundPlayback {
 static void whistle(java.util.UUID id,boolean incoming,net.minecraft.world.phys.Vec3 position,float volume,boolean first){
  BombWhistleOutput.observe(id,incoming,position,volume,first);
 }
}''')
stub('com.yourname.radaraddon.client.BombWhistleOutput', '''import java.util.*;
import net.minecraft.world.phys.Vec3;
public class BombWhistleOutput {
 static class Voice {
  final UUID id;
  final boolean incoming;
  double x,y,z;
  float volume;
  int updates;
  Voice(UUID id,boolean incoming){this.id=id;this.incoming=incoming;}
 }
 static final List<Voice> voices=new ArrayList<>();
 static boolean paused;
 static Voice find(UUID id,boolean incoming){
  return voices.stream().filter(v->v.id.equals(id) && v.incoming==incoming).findFirst().orElse(null);
 }
 static void observe(UUID id,boolean incoming,Vec3 p,float volume,boolean first){
  Voice voice=find(id,incoming);
  if(first!=(voice==null))throw new AssertionError("missing or repeated voice start for "+id+" incoming="+incoming);
  if(voice==null){voice=new Voice(id,incoming);voices.add(voice);}
  voice.x=p.x;voice.y=p.y;voice.z=p.z;voice.volume=volume;voice.updates++;
 }
 static void stop(UUID id,boolean incoming){voices.remove(find(id,incoming));}
 static void clear(){voices.clear();paused=false;}
 static void pause(boolean value){paused=value;}
 static int active(){return voices.size();}
}''')
stub('com.yourname.radaraddon.client.FarMunitionPass','public class FarMunitionPass { static boolean far; static int begins,ends; public static boolean beyond(Object event,double x,double y,double z,double extent){return far;} public static void begin(Object buffers){begins++;} public static void end(Object buffers){ends++;} }')
stub('net.minecraft.client.Camera', 'public class Camera {public net.minecraft.world.phys.Vec3 getPosition(){return net.minecraft.world.phys.Vec3.ZERO;}}')
stub('net.minecraft.client.renderer.GameRenderer', 'public class GameRenderer {public net.minecraft.client.Camera getMainCamera(){return new net.minecraft.client.Camera();}}')
stub('net.minecraft.client.renderer.MultiBufferSource', '''public class MultiBufferSource {
 public static BufferSource immediate(com.mojang.blaze3d.vertex.BufferBuilder b){return new BufferSource();}
 public static class BufferSource {public void endBatch(){}}}
''')
stub('net.minecraft.client.renderer.LevelRenderer', 'public class LevelRenderer {public static int getLightColor(net.minecraft.client.multiplayer.ClientLevel l,net.minecraft.core.BlockPos p){return 0;}}')
stub('net.minecraft.client.renderer.LightTexture', 'public class LightTexture {public static int pack(int block,int sky){return (sky<<20)|(block<<4);}}')
stub('net.minecraft.client.renderer.entity.EntityRenderDispatcher', '''public class EntityRenderDispatcher {
 public EntityRenderDispatcher getRenderer(net.minecraft.world.entity.Entity e){return this;}
 public void render(net.minecraft.world.entity.Entity e,int yaw,float tick,com.mojang.blaze3d.vertex.PoseStack p,net.minecraft.client.renderer.MultiBufferSource.BufferSource b,int light){}}
''')
stub('net.minecraft.client.Minecraft', '''public class Minecraft {
 public float getFrameTime(){return 0.5f;} private static final Minecraft INSTANCE=new Minecraft(); public static Minecraft getInstance(){return INSTANCE;}
 public net.minecraft.client.multiplayer.ClientLevel level; public boolean paused;
 public final net.minecraft.client.renderer.GameRenderer gameRenderer=new net.minecraft.client.renderer.GameRenderer();
 private final net.minecraft.client.sounds.SoundManager vanillaSounds=new net.minecraft.client.sounds.SoundManager();
 public net.minecraft.client.sounds.SoundManager getSoundManager(){return vanillaSounds;}
 public boolean isPaused(){return paused;}
 public net.minecraft.client.renderer.entity.EntityRenderDispatcher getEntityRenderDispatcher(){return new net.minecraft.client.renderer.entity.EntityRenderDispatcher();}}
''')
stub('net.minecraftforge.api.distmarker.Dist', 'public enum Dist {CLIENT}')
stub('net.minecraftforge.api.distmarker.OnlyIn', 'public @interface OnlyIn {Dist value();}')
stub('net.minecraftforge.fml.common.Mod', 'public @interface Mod {public @interface EventBusSubscriber {String modid();net.minecraftforge.api.distmarker.Dist value();}}')
stub('net.minecraftforge.eventbus.api.EventPriority', 'public enum EventPriority {NORMAL,HIGHEST}')
stub('net.minecraftforge.eventbus.api.SubscribeEvent', 'public @interface SubscribeEvent {EventPriority priority() default EventPriority.NORMAL;}')
stub('net.minecraftforge.event.TickEvent', 'public class TickEvent {public enum Phase {START,END} public static class ClientTickEvent {public Phase phase=Phase.END;} public static class RenderTickEvent {public Phase phase=Phase.START;}}')
stub('net.minecraftforge.client.event.ClientPlayerNetworkEvent', 'public class ClientPlayerNetworkEvent {public static class LoggingOut{}}')
stub('net.minecraftforge.event.level.LevelEvent', 'public class LevelEvent {public static class Unload{public Object getLevel(){return null;}}}')
stub('net.minecraftforge.client.event.RenderLevelStageEvent', '''public class RenderLevelStageEvent {
 public enum Stage{AFTER_ENTITIES} public Stage getStage(){return Stage.AFTER_ENTITIES;}
 public net.minecraft.client.Camera getCamera(){return new net.minecraft.client.Camera();}
 public com.mojang.blaze3d.vertex.PoseStack getPoseStack(){return new com.mojang.blaze3d.vertex.PoseStack();}
 public float getPartialTick(){return .5f;} public RenderLevelStageEvent getFrustum(){return this;}
 public boolean visible=true; public boolean isVisible(net.minecraft.world.phys.AABB b){return visible;}}
''')
stub('com.yourname.radaraddon.munition.runtime.net.MunitionBatchPacket', '''public record MunitionBatchPacket(java.util.UUID session,String dimension,long tick,
 java.util.List<MunitionSnapshot> snapshots,java.util.List<MunitionRemoval> removed){}
''')
stub('com.yourname.radaraddon.munition.runtime.MunitionRecord', '''public class MunitionRecord {
 public java.util.UUID id; public long generation; public int kind; public boolean virtual,pendingImpact,waitingTerrain; public int enginePhase; public double fuelMassKg;
 public net.minecraft.world.entity.Entity representation; public MunitionRecord state=this;
 public MunitionDefinition definition; public net.minecraft.nbt.CompoundTag profileSeed;
 public com.yourname.radaraddon.flight.FlightCommand command=new com.yourname.radaraddon.flight.FlightCommand();
 public double positionX,positionY,positionZ,velocityX,velocityY,velocityZ,quaternionX,quaternionY,quaternionZ,quaternionW;}
''')

HARNESS = r'''package com.yourname.radaraddon.client;
import com.yourname.radaraddon.munition.runtime.net.*;
import com.yourname.radaraddon.munition.MissileSmokeBudget;
import com.yourname.radaraddon.bread.entity.*;
import com.yourname.radaraddon.bread.procedures.Rocket_trailProcedure;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import java.util.*;
public class FxHarness {
 static int checks; static Minecraft mc=Minecraft.getInstance(); static UUID session=UUID.randomUUID();
 static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
 static MunitionSnapshot row(UUID id,long gen,int kind,int entityId,boolean virtual){
  return new MunitionSnapshot(id,gen,kind,entityId,virtual,4,kind==0?78:120,6,40,kind==0?-8:0,0,0,0,0,1);}
 static void accept(MunitionSnapshot row,long tick){MunitionDisplay.accept(new MunitionBatchPacket(session,"test",tick,List.of(row),List.of()));}
 static void remove(UUID id,long gen,long tick){MunitionDisplay.accept(new MunitionBatchPacket(session,"test",tick,List.of(),List.of(new MunitionRemoval(id,gen))));}
 static void tick(long now){mc.level.tick=now;MunitionFrameClock.tick(new TickEvent.ClientTickEvent());MunitionFrameClock.frame(new TickEvent.RenderTickEvent());MunitionDisplay.onTick(new TickEvent.ClientTickEvent());}
 static Entity proxy(UUID id)throws Exception{
  var f=MunitionDisplay.class.getDeclaredField("TRACKS");f.setAccessible(true);
  return ((Map<UUID,MunitionDisplayTrack>)f.get(null)).get(id).proxy;}
 static double compareRepresentations(int tps, int transitMs, boolean burst) {
  var logical=new MunitionDisplayTrack();
  var echo=new WeaponEchoTrack();
  UUID id=UUID.randomUUID();
  int stamp=0,n=0;double oldLogical=0,oldEcho=0,lag=0,maxDifference=0;
  for(int i=0;i<=720;i++){
   double clock=i*.25;
   while(stamp+(burst && stamp%8==2?2:0)<=clock){
    long receipt=Math.round(clock*1e9/tps)+transitMs*1_000_000L;
    var row=new MunitionSnapshot(id,1,1,-1,true,stamp*10,0,0,200,0,0,0,0,0,1);
    logical.update(row,stamp,(long)clock,clock,receipt,tps/20.0);
    echo.update(new com.yourname.radaraddon.weaponecho.WeaponEchoRow(id,1,stamp*10,0,0,10,0,0,0,0,(byte)0),
        stamp,(long)clock,clock,receipt,tps/20.0);
    stamp+=2;
   }
   double at=logical.presentationTime(clock);
   logical.sample(at);
   logical.present(at,logical.x,logical.y,logical.z,null);
   echo.sample(clock);
   if(clock>=100){
    double dl=logical.shownX-oldLogical,de=echo.x-oldEcho;
    if(dl<.8 || dl>4 || de<.8 || de>4)throw new AssertionError("visual speed during flush "+dl+"/"+de);
    maxDifference=Math.max(maxDifference,Math.abs(logical.shownX-echo.x)/10);
    lag+=clock-echo.x/10;n++;
    double before=echo.x;
    logical.sample(logical.presentationTime(clock));logical.present(at,logical.x,0,0,null);echo.sample(clock);
    if(before!=echo.x)throw new AssertionError("time advances without a frame");
   }
   oldLogical=logical.shownX;oldEcho=echo.x;
  }
  check(maxDifference<.8,"switching representation does not double the adaptive buffer");
  System.out.printf(java.util.Locale.ROOT,"logical/echo %d TPS transit=%dms coalesced=%s mean-buffer=%.3f ticks max-gap=%.3f ticks%n",
      tps,transitMs,burst,lag/n,maxDifference);
  return lag/n;
 }
 public static void main(String[] args)throws Exception{
  mc.level=new ClientLevel();UUID bomb=UUID.randomUUID(),rocket=UUID.randomUUID();
  double stable=compareRepresentations(20,20,false);
  check(Math.abs(stable-compareRepresentations(20,160,false))<.001,"steady transit is not added to the buffer");
  check(Math.abs(stable-compareRepresentations(8,20,false))<.001,"lower TPS preserves measured server cadence");
  check(compareRepresentations(20,20,true)>stable+.4,"coalesced samples increase jitter reserve");
  var display = new MunitionDisplayTrack();
  for(int tick=0;tick<=30;tick+=10){
   display.update(new MunitionSnapshot(rocket,1,1,-1,true,tick*10,0,0,200,0,0,0,0,0,1),tick,tick,tick,tick*50_000_000L,1);
   if(tick>=20)for(int frame=0;frame<40;frame++){
    double time=display.presentationTime(tick+frame*.25);
    display.sample(time);check(Math.abs(display.x-time*10)<.001,"managed round continuous at packet boundary");
   }
  }
  var swap=new MunitionDisplayTrack();
  swap.update(new MunitionSnapshot(rocket,1,1,-1,true,0,0,0,850,0,0,0,0,0,1),1,1,1,50_000_000L,1);
  swap.sample(1);
  swap.present(1,swap.x,0,0,new net.minecraft.world.phys.Vec3(100,0,0));
  for(int i=1;i<=12;i++){
    double time=1+i*.25, last=swap.shownX;
    if(i%4==0)swap.update(new MunitionSnapshot(rocket,2,1,-1,true,(time-1)*42.5,0,0,850,0,0,0,0,0,1),(long)time,(long)time,time,(long)(time*50_000_000L),1);
    swap.sample(time);swap.present(time,swap.x,0,0,null);
    check(swap.shownX>last && swap.shownX-last<15,"each high-speed handoff frame advances without snapping");
  }
  double airborne=swap.shownX;
  swap.sample(1);swap.present(1,swap.x,0,0,null);
  check(swap.shownX==airborne,"a rebased clock preserves the last rendered position");
  swap.sample(4.25);swap.present(4.25,swap.x,0,0,null);
  check(swap.shownX>airborne,"rendering resumes when the monotone playout cursor advances again");
  var late=new MunitionDisplayTrack();
  late.update(new MunitionSnapshot(rocket,1,1,-1,true,0,0,0,850,0,0,0,0,0,1),100,100,120,5_000_000_000L,1);
  double at=late.presentationTime(120);late.sample(at);late.present(at,late.x,0,0,null);
  at=late.presentationTime(120.5);late.sample(at);late.present(at,late.x,0,0,null);
  check(late.shownX>5,"fresh packet still moves when the integrated server runs behind the render clock");
  at=late.presentationTime(130);late.sample(at);late.present(at,late.x,0,0,null);double held=late.shownX;
  at=late.presentationTime(132);late.sample(at);late.present(at,late.x,0,0,null);
  check(late.shownX==held,"unreceived packet cannot drift indefinitely");
  var bracket=new MunitionDisplayTrack();
  bracket.update(new MunitionSnapshot(rocket,1,1,-1,true,100,0,0,200,0,0,0,0,0,1),50,50,50,2_500_000_000L,1);
  bracket.sample(45);check(bracket.x==80,"cold-start lookback limited to the first two ticks");
  bracket.sample(49);check(bracket.x==90,"cold-start release advances before the first tick stamp");
  bracket.update(new MunitionSnapshot(rocket,1,1,-1,true,120,0,0,900,0,0,0,0,0,1),52,52,52,2_600_000_000L,1);
  for(double t=50;t<=52;t+=.125){
   bracket.sample(t);bracket.present(t,bracket.x,0,0,null);
   check(bracket.shownX==100+(t-50)*10,"bracketed frame follows authority even when the latest velocity differs");
  }
  bracket.sample(53);bracket.present(53,bracket.x,0,0,null);
  check(bracket.shownX==165,"unbracketed frame uses packet velocity");
  bracket.update(new MunitionSnapshot(rocket,1,1,-1,true,140,0,0,200,0,0,0,0,0,1),54,54,54,2_700_000_000L,1);
  bracket.sample(53.25);bracket.present(53.25,bracket.x,0,0,null);
  check(bracket.shownX>165 && bracket.shownX<=167.5,"replacement for an actual prediction cannot rewind or jump");
  bracket.update(new MunitionSnapshot(rocket,1,1,-1,true,140,0,0,200,0,0,0,0,0,1),56,56,56,2_800_000_000L,1);
  bracket.sample(56);bracket.present(56,bracket.x,0,0,null);double parked=bracket.shownX;
  bracket.sample(61);bracket.present(61,bracket.x,0,0,null);
  check(bracket.shownX==parked,"repeated authoritative positions stay parked despite stale nonzero velocity");
  for(int i=1;i<=20;i++)
   bracket.update(new MunitionSnapshot(rocket,1,1,-1,true,140+i*10,0,0,200,0,0,0,0,0,1),56+i,56+i,56+i,(56L+i)*50_000_000,1);
  bracket.sample(49);
  check(bracket.x==190,"sampling before a wrapped history clamps to the oldest retained coordinate");
  accept(row(bomb,1,0,-1,true),100);accept(row(rocket,1,1,-1,true),100);tick(0);
  check(BombWhistleOutput.active()==1,"virtual bomb sound does not require level.getEntity");
  check(mc.level.flame==1 && mc.level.smoke==1,"virtual rocket emits before any render");
  Entity rp=proxy(rocket), bp=proxy(bomb);
  accept(row(bomb,2,1,-1,true),101);tick(0);
  check(proxy(bomb)==bp && mc.level.flame==1,"new generation cannot change a logical bomb into a rocket");
  Entity wrongType=new RocketstanshewuEntity(null,mc.level);wrongType.setUUID(bomb);
  check(!MunitionDisplay.apply(wrongType),"pose writer rejects entity of another registered type");
  check(mc.level.entities.isEmpty(),"FX proxies never registered as entities");
  Entity collision=new BombtansheEntity(null,mc.level);collision.setId(bp.getId());mc.level.entities.put(collision.getId(),collision);
  collision.setPos(0,90,0); collision.setDeltaMovement(0,-1,0);
  JdamFallLoopSound.ensure(collision);JdamFallLoopSound.tickAll();
  check(BombWhistleOutput.active()==2,"logical UUID and vanilla numeric ID cannot alias sounds");
  mc.level.entities.clear();JdamFallLoopSound.tickAll();
  check(BombWhistleOutput.active()==1,"vanilla removal cannot stop colliding logical sound");
  check(rp.physicsWrites==0 && bp.physicsWrites==0,"FX never ticks or changes flight");
  tick(0);check(mc.level.flame==1,"same client tick cannot duplicate emissions");
  check(MunitionDisplay.cameraModel(bomb)==bp && !MunitionDisplay.drawsDetached(bomb),"catalog fallback does not claim an undrawn model");
  FarMunitionPass.far=true;
  for(int n=0;n<12;n++)MunitionDisplay.onRender(new RenderLevelStageEvent());
  check(FarMunitionPass.begins==12 && FarMunitionPass.ends==12,"two far models share one pass per view");
  check(MunitionDisplay.drawsDetached(bomb) && MunitionDisplay.drawsDetached(rocket),"far pass owns both submitted models");
  FarMunitionPass.far=false;
  RenderLevelStageEvent culled=new RenderLevelStageEvent();culled.visible=false;
  MunitionDisplay.onRender(culled);
  check(!MunitionDisplay.drawsDetached(bomb),"same frame, next frustum: culled model yields to chase camera");
  MunitionDisplay.onRender(new RenderLevelStageEvent());
  check(MunitionDisplay.drawsDetached(bomb),"near detached pass reclaims model when visible");
  check(mc.level.flame==1 && BombWhistleOutput.active()==1,"render/PiP does not emit or start sounds");

  Entity nearBomb=new BombtansheEntity(null,mc.level);nearBomb.setUUID(bomb);mc.level.entities.put(nearBomb.getId(),nearBomb);
  Entity nearRocket=new RocketstanshewuEntity(null,mc.level);nearRocket.setUUID(rocket);mc.level.entities.put(nearRocket.getId(),nearRocket);
  mc.level.tick=1;accept(row(bomb,2,0,nearBomb.getId(),false),101);accept(row(rocket,2,1,nearRocket.getId(),false),101);
  check(MunitionDisplay.apply(nearBomb) && MunitionDisplay.apply(nearRocket),"near entities stay snapshot managed");
  FarMunitionPass.far=true;
  MunitionDisplay.onRender(new RenderLevelStageEvent());
  check(!MunitionDisplay.drawsDetached(bomb) && FarMunitionPass.begins==12,"native model beats FAR before enqueue");
  FarMunitionPass.far=false;
  com.yourname.radaraddon.debug.AirCombatProbe.enable(true);
  MunitionDisplay.onRender(new RenderLevelStageEvent());
  long[] counters=new long[com.yourname.radaraddon.debug.AirCombatProbe.WORDS];
  com.yourname.radaraddon.debug.AirCombatProbe.drain(counters,0);
  check(counters[5]==0 && FarMunitionPass.begins==12,"native near models do not get duplicate proxy passes");
  com.yourname.radaraddon.debug.AirCombatProbe.enable(false);
  nearBomb.setYRot(83); nearBomb.setXRot(25);
  check(MunitionDisplay.modelAngle(nearBomb,.2f,false)==0 && MunitionDisplay.modelAngle(nearBomb,.8f,true)==0,
      "native managed renderer reads the presented identity pose independent of client entity angles");
  check(Float.isNaN(MunitionDisplay.modelAngle(bp,.5f,false)) && Float.isNaN(MunitionDisplay.modelAngle(wrongType,.5f,true)),
      "a proxy with a pre-rotated matrix and an unrelated entity with the same UUID retain their existing local rotation");
  JdamFallLoopSound.ensure(nearBomb);tick(1);
  check(BombWhistleOutput.active()==1 && proxy(bomb)==bp,"near transition preserves one logical sound");
  check(mc.level.flame==2 && proxy(rocket)==rp,"near transition preserves one emitter identity");
  mc.level.entities.clear();mc.level.tick=2;
  accept(row(bomb,3,0,-1,true),102);accept(row(rocket,3,1,-1,true),102);tick(2);
  check(BombWhistleOutput.active()==1 && mc.level.flame==3,"return to virtual keeps FX");
  mc.level.wet=true;tick(3);check(BombWhistleOutput.active()==0 && mc.level.flame==3,"loaded water stops sound and trail");
  mc.level.wet=false;mc.level.loaded=false;int reads=mc.level.fluidReads;tick(4);
  check(mc.level.fluidReads==reads && BombWhistleOutput.active()==0,"unknown terrain never acquires an incoming voice or loads a chunk");
  mc.level.loaded=true;
  mc.paused=true;tick(5);check(mc.level.flame==4,"pause produces no FX");mc.paused=false;
  remove(bomb,3,104);remove(rocket,3,104);
  check(BombWhistleOutput.active()==0,"terminal snapshot immediately stops sound");
  tick(6);check(mc.level.flame==4,"removed rocket stops emitting");
  accept(row(bomb,2,0,-1,true),103);tick(7);check(BombWhistleOutput.active()==0,"stale snapshot cannot restart a removed sound");
  accept(row(bomb,4,0,-1,true),105);tick(8);check(BombWhistleOutput.active()==0,"submerged bomb does not restart when resubscribed");
  MunitionDisplay.detonated(bomb);
  check(MunitionDisplay.finished(bomb) && BombWhistleOutput.active()==0,"detonation immediately ends logical body and loop");
  accept(row(bomb,5,0,-1,true),106);tick(8);
  check(MunitionDisplay.soundPosition(bomb,.5f)==null && !MunitionDisplay.drawsDetached(bomb),"snapshots during event-ticket wait cannot resurrect an exploded body");
  MunitionFrameClock.startFrame(2_000_000_000L,false);
  double first=MunitionFrameClock.present(.1f);
  long firstNanos=MunitionFrameClock.frameNanos();
  check(first==MunitionFrameClock.present(.93f),"all passes and audio use the exact same presented time");
  MunitionFrameClock.startFrame(2_008_000_000L,false);
  check(MunitionFrameClock.present(.1f)>first && MunitionFrameClock.frameNanos()-firstNanos==8_000_000L,"a new frame advances between game ticks");
  long beforePause=MunitionFrameClock.frameNanos();
  double beforePauseTicks=MunitionFrameClock.present(.2f);
  MunitionFrameClock.startFrame(2_200_000_000L,true);
  MunitionFrameClock.startFrame(4_200_000_000L,true);
  check(MunitionFrameClock.frameNanos()==beforePause && MunitionFrameClock.present(.9f)==beforePauseTicks,"paused frames freeze presentation");
  MunitionFrameClock.startFrame(4_300_000_000L,false);
  MunitionFrameClock.startFrame(4_310_000_000L,false);
  check(MunitionFrameClock.frameNanos()-beforePause==10_000_000L,"resume advances only unpaused time");
  session=UUID.randomUUID();accept(row(rocket,1,1,-1,true),1);
  check(BombWhistleOutput.active()==0,"new session releases previous sound");
  tick(9);int flames=mc.level.flame;tick(70);check(mc.level.flame==flames,"stale far track cannot emit indefinitely");

  mc.level=new ClientLevel();MunitionDisplay.clear();MissileSmokeBudget.clear();
  Entity legacy=new BombtansheEntity(null,mc.level);mc.level.entities.put(legacy.getId(),legacy);
  legacy.setPos(0,90,0); legacy.setDeltaMovement(0,-1,0);
  JdamFallLoopSound.ensure(legacy);JdamFallLoopSound.tickAll();check(BombWhistleOutput.active()==1,"legacy sound still works");
  var firstWhistle=BombWhistleOutput.voices.get(0); UUID handover=legacy.getUUID();accept(row(handover,1,0,legacy.getId(),false),10);tick(0);
  check(BombWhistleOutput.active()==1 && BombWhistleOutput.voices.get(0)==firstWhistle,"handover keeps playback cursor on the same whistle");
  tick(61);check(BombWhistleOutput.active()==0,"stale near track stops sound too");
  check(MunitionDisplay.apply(legacy),"stale near entity never resumes local physics");
  accept(row(handover,1,0,legacy.getId(),false),11);tick(62);check(BombWhistleOutput.active()==1,"fresh update resumes sound");
  MunitionDisplay.clear();check(BombWhistleOutput.active()==0,"world/session cleanup stops all logical sounds");
  Entity unmanaged=new BombtansheEntity(null,mc.level);mc.level.entities.put(unmanaged.getId(),unmanaged);
  unmanaged.setPos(0,90,0);unmanaged.setDeltaMovement(0,-1,0);
  JdamFallLoopSound.ensure(unmanaged);JdamFallLoopSound.tickAll();check(BombWhistleOutput.active()==1,"unmanaged sound starts before logout");
  mc.level=new ClientLevel();MunitionDisplay.clear();
  check(BombWhistleOutput.active()==0,"logout clears legacy sounds even if audio engine no longer ticks them");
  var live=JdamFallLoopSound.class.getDeclaredField("LIVE");live.setAccessible(true);
  check(((Map<?,?>)live.get(null)).isEmpty(),"logout releases source entity and old world references");

  mc.level=new ClientLevel();MunitionDisplay.clear();
  Entity drop=new BombtansheEntity(null,mc.level);mc.level.entities.put(drop.getId(),drop);
  drop.setPos(0,600,0);drop.setDeltaMovement(0,-2,0);
  var rail=new net.minecraft.world.phys.Vec3(0,80,0);
  JdamFallLoopSound.release(drop.getUUID(),7,rail);
  JdamFallLoopSound.ensure(drop);tick(0);
  var carrier=Objects.requireNonNull(BombWhistleOutput.find(drop.getUUID(),false));
  float initialCarrier=carrier.volume;check(initialCarrier>.85 && BombWhistleOutput.active()==1,"first elapsed client tick starts at the carrier with no idle ground channel");
  BombWhistleOutput.Voice incoming=null;
  double lockedX=Double.NaN;
  for(int i=1;i<=30;i++){
   com.yourname.radaraddon.vs2.VsPhysics.offset=i;
   drop.setPos(i*1.5,600-i*16,0);
   if(i==15)JdamFallLoopSound.release(drop.getUUID(),7,rail);
   JdamFallLoopSound.ensure(drop);tick(i);
   check(carrier.x==i && carrier.y==80 && carrier.z==0,"release stays with the moving ship");
   if(BombWhistleOutput.active()==2) {
    incoming=Objects.requireNonNull(BombWhistleOutput.find(drop.getUUID(),true));
    if(!Double.isFinite(lockedX)){lockedX=incoming.x;check(lockedX>i*1.5,"ground anchor leads the observed horizontal track");}
    check(incoming.x==lockedX && incoming.y==63 && incoming.z==0,"approach stays at one loaded surface point");
    check(carrier.volume+incoming.volume<=1.0001,"overlap has bounded gain");
   }
  }
  check(carrier.volume<.08 && incoming!=null && incoming.volume>.60 && BombWhistleOutput.active()==2,"approach fades up without restarting either loop");
  accept(row(drop.getUUID(),1,0,-1,true),31);tick(31);
  check(BombWhistleOutput.voices.contains(incoming) && BombWhistleOutput.voices.contains(carrier),"both cursors survive logical takeover");
  for(int i=32;i<=40;i++)tick(i);
  check(BombWhistleOutput.active()==1 && BombWhistleOutput.voices.contains(incoming),"expired release voice stays off");
  MunitionDisplay.detonated(drop.getUUID());check(BombWhistleOutput.active()==0,"both voices end on explosion");
  Entity nativeOnly=new BombtansheEntity(null,mc.level);mc.level.entities.put(nativeOnly.getId(),nativeOnly);
  nativeOnly.setPos(0,90,0);nativeOnly.setDeltaMovement(0,-1,0);
  JdamFallLoopSound.release(nativeOnly.getUUID(),7,rail);JdamFallLoopSound.ensure(nativeOnly);tick(41);
  check(BombWhistleOutput.active()==2,"native-only bomb starts both sources");
  MunitionDisplay.detonated(nativeOnly.getUUID());JdamFallLoopSound.ensure(nativeOnly);
  check(BombWhistleOutput.active()==0,"terminal UUID with no logical track cannot restart");

  Entity escaped=new BombtansheEntity(null,mc.level);mc.level.entities.put(escaped.getId(),escaped);
  escaped.setPos(10,72,0);escaped.setDeltaMovement(0,-2,0);
  JdamFallLoopSound.release(escaped.getUUID(),7,rail);JdamFallLoopSound.ensure(escaped);tick(42);
  var departing=Objects.requireNonNull(BombWhistleOutput.find(escaped.getUUID(),false));
  check(BombWhistleOutput.active()==2,"bounded carrier and ground sources in hearing range");
  mc.level.entities.clear();float initial=departing.volume;
  tick(40);check(BombWhistleOutput.active()==1 && BombWhistleOutput.voices.contains(departing) && departing.volume<initial,
     "loss and world-time rollback keep only the existing release, fading monotonically");
  float pausedGain=departing.volume;
  int pausedUpdates=departing.updates;
  mc.paused=true;tick(400);check(departing.volume==pausedGain && departing.updates==pausedUpdates && BombWhistleOutput.paused,"pause freezes departure age and independent voice");mc.paused=false;
  mc.level.entities.put(escaped.getId(),escaped);JdamFallLoopSound.ensure(escaped);tick(39);
  check(!BombWhistleOutput.paused,"resume unpauses the independent output");
  check(BombWhistleOutput.voices.contains(departing) && BombWhistleOutput.voices.stream().filter(s->!s.incoming).count()==1,"retracking does not restart the carrier");
  mc.level.entities.clear();
  for(int n=3;n<40;n++)tick(38-n);
  check(!BombWhistleOutput.voices.contains(departing) && BombWhistleOutput.active()==0,"lost native evicts its tail exactly after local elapsed ticks");

  UUID echoOnly=UUID.randomUUID();var zero=net.minecraft.world.phys.Vec3.ZERO;
  for(int n=0;n<=12;n++){
   JdamFallLoopSound.echo(echoOnly,new net.minecraft.world.phys.Vec3(5,84-Math.min(10,n)*2,0),
      n<10?new net.minecraft.world.phys.Vec3(0,-2,0):zero);tick(100+n);
  }
  check(BombWhistleOutput.active()==1 && BombWhistleOutput.voices.get(0)==BombWhistleOutput.find(echoOnly,true) && BombWhistleOutput.voices.get(0).volume>.9,
     "echo-only falling approach and stationary fuse wait keep one full ground voice");
  var echoVoice=BombWhistleOutput.voices.get(0);Entity nearEcho=new BombtansheEntity(null,mc.level);nearEcho.setUUID(echoOnly);
  mc.level.entities.put(nearEcho.getId(),nearEcho);nearEcho.setPos(5,64,0);JdamFallLoopSound.ensure(nearEcho);tick(113);
  check(BombWhistleOutput.active()==1 && BombWhistleOutput.voices.get(0)==echoVoice,"echo to native reuses the ground cursor");
  mc.level.entities.clear();JdamFallLoopSound.echo(echoOnly,new net.minecraft.world.phys.Vec3(5,64,0),zero);tick(114);
  check(BombWhistleOutput.active()==1 && BombWhistleOutput.voices.get(0)==echoVoice,"native to echo reuses the ground cursor");
  JdamFallLoopSound.terminalIfBound(echoOnly);JdamFallLoopSound.echo(echoOnly,new net.minecraft.world.phys.Vec3(5,65,0),zero);
  tick(115);check(BombWhistleOutput.active()==0,"native-source explosion ends echo and rejects a late row");
  UUID stale=UUID.randomUUID();JdamFallLoopSound.echo(stale,new net.minecraft.world.phys.Vec3(5,70,0),new net.minecraft.world.phys.Vec3(0,-2,0));
  tick(116);check(BombWhistleOutput.active()==1,"fresh unbound echo can sound");
  tick(117);tick(118);tick(119);check(BombWhistleOutput.active()==0,"missing echo stops without guessing new positions");

  mc.level.loaded=false;
  Entity missedApproach=new BombtansheEntity(null,mc.level);
  mc.level.entities.put(missedApproach.getId(),missedApproach);
  missedApproach.setPos(5,71,30);missedApproach.setDeltaMovement(0,-1,-12);JdamFallLoopSound.ensure(missedApproach);tick(120);
  check(BombWhistleOutput.active()==0,"a missed approach over unavailable terrain remains silent");
  missedApproach.setPos(5,64,10);missedApproach.setDeltaMovement(0,0,-12);
  tick(121);mc.level.loaded=true;tick(122);
  var lateVoice=BombWhistleOutput.find(missedApproach.getUUID(),true);
  check(lateVoice!=null && lateVoice.y==63 && lateVoice.volume>0,
     "stationary positions after inaudible approach start fuse-wait sound despite stale horizontal motion");
  MunitionDisplay.detonated(missedApproach.getUUID());mc.level.entities.remove(missedApproach.getId());

  UUID firstParked=UUID.randomUUID();
  JdamFallLoopSound.echo(firstParked,new net.minecraft.world.phys.Vec3(5,64,10),zero);tick(123);
  var firstParkedVoice=BombWhistleOutput.find(firstParked,true);
  check(firstParkedVoice!=null && firstParkedVoice.x==5 && firstParkedVoice.y==63 && firstParkedVoice.z==10,
     "first observation during a near-surface fuse wait starts at the loaded surface");
  JdamFallLoopSound.terminalIfBound(firstParked);
  UUID high=UUID.randomUUID();
  JdamFallLoopSound.echo(high,new net.minecraft.world.phys.Vec3(5,120,10),zero);tick(124);
  check(BombWhistleOutput.active()==0,"a stationary observation high above the surface stays silent");
  JdamFallLoopSound.terminalIfBound(high);

  List<Integer> readColumns=new ArrayList<>();
  mc.level.surfaceHeight=(x,z)->{readColumns.add(z);return z < -20 ? 228 : 213;};
  UUID ridge=UUID.randomUUID();
  JdamFallLoopSound.echo(ridge,new net.minecraft.world.phys.Vec3(-4.5,213.54,3.25),
      new net.minecraft.world.phys.Vec3(0,-.29,-32));tick(125);
  var ridgeVoice=BombWhistleOutput.find(ridge,true);
  check(readColumns.equals(List.of(-45,3)) && ridgeVoice!=null && ridgeVoice.x==-4.5 && ridgeVoice.y==213
      && ridgeVoice.z==3.25 && ridgeVoice.volume>0,"a steep ridge rejects the high forward surface and uses the loaded current column");
  JdamFallLoopSound.terminalIfBound(ridge);
  mc.level.surfaceHeight=(x,z)->63;
  UUID slowDrop=UUID.randomUUID();
  JdamFallLoopSound.echo(slowDrop,new net.minecraft.world.phys.Vec3(0,120,0),
      new net.minecraft.world.phys.Vec3(0,-.4,0));tick(130);
  check(BombWhistleOutput.find(slowDrop,true)==null,"reserve the one-shot recording during a long slow descent");
  JdamFallLoopSound.echo(slowDrop,new net.minecraft.world.phys.Vec3(0,71,0),
      new net.minecraft.world.phys.Vec3(0,-.4,0));tick(131);
  check(BombWhistleOutput.find(slowDrop,true)!=null,"the same slow drop becomes audible on its final approach");
  JdamFallLoopSound.terminalIfBound(slowDrop);

  // Four transient missing/ascending samples at the same offsets as the 09:54 ground-listener run.
  var mix=new BombWhistleMix(UUID.randomUUID());
  var fixedEar=new net.minecraft.world.phys.Vec3(0,77,24);
  var downward=new net.minecraft.world.phys.Vec3(1.5,-2,0);
  int dips=0;
  BombWhistleOutput.Voice fixedVoice=null;
  float last=0;
  for(int dt=17;dt<=34;dt++){
   boolean correction=dt==20 || dt==26;
   mc.level.loaded=dt!=24 && dt!=28;
   mix.echoTick=dt;mix.echoPosition=new net.minecraft.world.phys.Vec3((dt-17)*1.5,110-(dt-17),0);
   mix.echoVelocity=correction?new net.minecraft.world.phys.Vec3(1.5,.1,0):downward;
   mix.update(mc,fixedEar,dt);
   var playing=Objects.requireNonNull(BombWhistleOutput.find(mix.key,true));
   if(fixedVoice==null)fixedVoice=playing;
   check(playing==fixedVoice,"a terrain gap or upward render correction preserves the original cursor");
   if(playing.volume<last-.00001f)dips++;
   if(correction || !mc.level.loaded)System.out.printf(Locale.ROOT,"ground dt=%d %.6f -> %.6f%n",dt,last,playing.volume);
   last=playing.volume;
  }
  System.out.println("fixed listener dips="+dips);
  check(dips==0,"short terrain loss or upward render corrections cannot undo an approach");
  var distantEar=new net.minecraft.world.phys.Vec3(1200,77,24);
  for(int dt=35;dt<=45;dt++){
   mix.echoTick=dt;mix.echoPosition=new net.minecraft.world.phys.Vec3(30,82,0);mix.echoVelocity=downward;
   mix.update(mc,distantEar,dt);
  }
  System.out.printf(Locale.ROOT,"listener departure %.6f -> %.6f%n",last,fixedVoice.volume);
  check(fixedVoice.volume<last*.02,"listener receding beyond hearing range still fades away");
  for(int dt=46;dt<=53;dt++){
   mix.echoTick=dt;mix.echoPosition=new net.minecraft.world.phys.Vec3(30,64,0);mix.echoVelocity=zero;
   mix.update(mc,fixedEar,dt);
  }
  check(fixedVoice.volume>.95,"listener returning to a parked bomb hears its final approach");
  var newEar=new net.minecraft.world.phys.Vec3(260,77,0);
  mix.echoTick=54;mix.echoPosition=new net.minecraft.world.phys.Vec3(260,145,0);mix.echoVelocity=downward;
  mix.update(mc,newEar,54);
  check(fixedVoice.x>=260 && fixedVoice.volume<.05 && BombWhistleOutput.find(mix.key,true)==fixedVoice,
     "a distant new footprint pans from the new location without carrying over its predecessor's high gain");
  mc.level.loaded=false;
  float heldGain=0;
  for(int dt=55;dt<=63;dt++){
   mix.echoTick=dt;mix.echoPosition=new net.minecraft.world.phys.Vec3(260+(dt-54)*2,145,0);
   mix.update(mc,newEar,dt);
   if(dt==57)heldGain=fixedVoice.volume;
  }
  check(heldGain>.05 && fixedVoice.volume<heldGain*.10,"persistent missing terrain fades after the short grace interval");
  mc.level.loaded=true;mc.level.wet=true;mix.echoTick=64;
  mix.update(mc,newEar,64);
  check(BombWhistleOutput.find(mix.key,true)==null,"confirmed submersion ends the approach even during the fade");
  mc.level.wet=false;
  mix.end();

  var crossfade=new BombWhistleMix(UUID.randomUUID());
  crossfade.release=new BombWhistleRelease(7,rail,0);
  com.yourname.radaraddon.vs2.VsPhysics.offset=0;
  float lastCarrier=1;
  for(int dt=1;dt<=25;dt++){
   crossfade.echoTick=dt;
   crossfade.echoPosition=new net.minecraft.world.phys.Vec3(0,dt<17?64:340,0);
   crossfade.echoVelocity=dt<17?zero:new net.minecraft.world.phys.Vec3(0,2,0);
   crossfade.update(mc,rail,dt);
   float volume=Objects.requireNonNull(BombWhistleOutput.find(crossfade.key,false)).volume;
   check(volume<=lastCarrier,"onboard whistle keeps fading as the ground voice loses its anchor");
   lastCarrier=volume;
  }
  crossfade.end();

  // Use the actual rocket visual callsite: the old literal 40 allowed 6000 particles here.
  mc.level=new ClientLevel();MissileSmokeBudget.clear();Entity[] salvo=new Entity[100];
  for(int i=0;i<salvo.length;i++)salvo[i]=new RocketstanshewuEntity(null,mc.level);
  for(int t=0;t<120;t+=2){mc.level.tick=t;for(Entity e:salvo){e.tickCount=t;Rocket_trailProcedure.visual(mc.level,t*2,0,0,e);}}
  check(mc.level.smoke==4096,"actual rocket callsite respects true 134 tick smoke lifetime");
  check(MissileSmokeBudget.reservedAlive()==mc.level.smoke,"budget has no premature smoke expiry");
  for(Entity e:salvo)check(e.physicsWrites==0,"visual does not call legacy propulsion");
  mc.level=new ClientLevel();MunitionDisplay.clear();MissileSmokeBudget.clear();
  UUID cold=UUID.randomUUID();
  accept(new MunitionSnapshot(cold,1,1,-1,true,4,120,6,40,0,0,0,0,0,1,List.of(),false),1);tick(0);
  check(mc.level.flame==0 && mc.level.smoke==0,"unignited/coasting rocket emits no engine FX");
  accept(new MunitionSnapshot(cold,1,1,-1,true,4,120,6,40,0,0,0,0,0,1,List.of(),true),2);tick(1);
  check(mc.level.flame==1,"ignition snapshot starts rocket FX");
  accept(new MunitionSnapshot(cold,1,1,-1,true,4,120,6,40,0,0,0,0,0,1,List.of(),false),3);tick(2);
  check(mc.level.flame==1,"burnout snapshot stops rocket FX");
  UUID module=UUID.randomUUID();
  accept(new MunitionSnapshot(module,1,5,-1,true,4,120,6,40,0,0,0,0,0,1,List.of(0,1,4),true),4);tick(3);
  var mp=(com.yourname.radaraddon.ordnance.OrdinanceMissileEntity)proxy(module);
  check(mp.engineLit() && Arrays.equals(mp.layout(),new byte[]{0,1,4}),"virtual module receives layout and engine phase");
  check(com.yourname.radaraddon.ordnance.OrdinanceTrail.calls==1,"module FX dispatched from shared logical tick");
  byte[] layoutRef=mp.layout();tick(4);check(mp.layout()==layoutRef,"unchanged layout is not reinstalled");
  accept(new MunitionSnapshot(module,2,5,-1,true,4,120,6,40,0,0,0,0,0,1,List.of(0,1,4),false),5);tick(5);
  check(!mp.engineLit() && com.yourname.radaraddon.ordnance.OrdinanceTrail.calls==2,"module cutoff stops FX across representation generation");
  check(mc.getSoundManager().attempts==0,"bomb whistles never play on Minecraft's sound engine");
  System.out.println("PASS "+checks+" client FX assertions (API doubles, not game integration)");
 }
}
'''


def main():
    repo = Path(__file__).resolve().parents[2]
    package = repo / 'src/main/java/com/yourname/radaraddon'
    paths = ['client/MunitionDisplay.java', 'client/MunitionDisplayTrack.java',
             'client/MunitionDisplayStamp.java', 'client/JdamFallLoopSound.java', 'client/BombWhistleRelease.java', 'client/BombWhistleMix.java',
             'munition/runtime/net/MunitionSnapshot.java', 'munition/runtime/net/MunitionRemoval.java',
             'munition/runtime/net/MunitionSyncPolicy.java', 'munition/MissileSmokeBudget.java',
             'munition/MissileSmokeEmitterState.java', 'bread/procedures/Rocket_trailProcedure.java',
             'bread/procedures/RocketPlumeBudget.java', 'world/FlightFramePressure.java', 'debug/AirCombatProbe.java']
    particle = (package / 'bread/client/particle/Newsmoke2Particle.java').read_text(encoding='utf-8')
    assert 'this.lifetime = com.yourname.radaraddon.munition.MissileSmokeBudget.NEWSMOKE2_LIFETIME;' in particle
    javac, java = java_tools()
    from munition_registry_test_support import extend, NAMES
    extend(STUBS, client=True)
    paths += ["munition/runtime/"+n+".java" for n in NAMES]
    stub('com.yourname.radaraddon.munition.runtime.CloseMissileCommand', 'public class CloseMissileCommand {public static void observe(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e,com.yourname.radaraddon.flight.MunitionState s,com.yourname.radaraddon.flight.FlightCommand c){}}')
    key='net/minecraft/nbt/CompoundTag.java'
    pos=STUBS[key].rfind('}')
    STUBS[key]=STUBS[key][:pos]+' public CompoundTag copy(){return this;} public void putBoolean(String k,boolean v){}'+STUBS[key][pos:]
    paths.extend(['munition/runtime/GlideBombGuidance.java','client/ServerClock.java','client/MunitionFrameClock.java','client/FlightPlayout.java','client/FlightSnapshotHistory.java','client/WeaponEchoTrack.java','weaponecho/WeaponEchoPose.java','weaponecho/WeaponEchoRow.java','weaponecho/WeaponEchoPolicy.java','munition/ServerVel.java'])
    stub('com.yourname.radaraddon.deadlystrike.FoxGuideLog','public class FoxGuideLog {public static void emit(String h,String l,String m,String d){}}')
    stub('com.yourname.radaraddon.munition.runtime.MunitionRuntime', '''public final class MunitionRuntime {
 public static MunitionRecord live(net.minecraft.world.entity.Entity entity){return null;}}
''')
    paths += ["flight/"+n+".java" for n in ("MunitionProfile","MunitionState","ControlSurfaceProfile", "FlightMassCenters", "FlightAssemblyInput", "FlightAssemblyModule", "FlightAssemblyEngine","FlightCommand","FlightGuidance")]
    with tempfile.TemporaryDirectory(prefix='munition-client-fx-') as directory:
        work = Path(directory)
        for name, body in STUBS.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(body, encoding='utf-8')
        (work / 'FxHarness.java').write_text(HARNESS, encoding='utf-8')
        sources = [package / name for name in paths] + list(work.rglob('*.java'))
        subprocess.run([javac, '-encoding', 'UTF-8', '-d', str(work / 'out')] + [str(p) for p in sources], check=True)
        subprocess.run([java, '-cp', str(work / 'out'), 'com.yourname.radaraddon.client.FxHarness'], check=True)


if __name__ == '__main__':
    main()
