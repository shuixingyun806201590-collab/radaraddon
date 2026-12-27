package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.debug.AirCombatProbe;
import com.yourname.radaraddon.munition.MissileTrailPublish;
import com.yourname.radaraddon.munition.runtime.net.MunitionTrailPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.ParticleStatus;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;
import com.yourname.radaraddon.dhground.client.FarFxDepth;
import net.minecraftforge.eventbus.api.EventPriority;
import java.util.*;

/** Cosmetic, world-space history: independent of client projectile ticking and chunk availability. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID,value=Dist.CLIENT)
public final class MissileFarTrail {
 private static final ImmediateMeshGuard MESH=ImmediateMeshGuard.worldColor("missileFarTrail",262144);
 private static final ImmediateMeshGuard DEPTH_MESH=new ImmediateMeshGuard("terrainMissileTrail",262144);
 private static final Map<UUID,MissileFarTrailTrack> TRACKS=new LinkedHashMap<>();
 private static final int MAX_TRACKS=96,MAX_SEGMENTS=2048;
 private static final MissileTrailSegment[] POOL=new MissileTrailSegment[MAX_SEGMENTS];
 private static final Vector3f RIGHT_AXIS=new Vector3f(), UP_AXIS=new Vector3f();
 private static net.minecraft.client.renderer.ShaderInstance restoreShader;
 private static final MissileTrailSegment[] SEGMENTS=new MissileTrailSegment[MAX_SEGMENTS];
 private static final PriorityQueue<MissileTrailSegment> VISIBLE=new PriorityQueue<>(MAX_SEGMENTS,
     Comparator.comparingDouble(MissileTrailSegment::distanceSquared).reversed());
 private static final Vec3[] POINTS=new Vec3[MissileFarTrailTrack.CAP],SIDES=new Vec3[MissileFarTrailTrack.CAP];
 private static final double[] AGES=new double[MissileFarTrailTrack.CAP],WIDTHS=new double[MissileFarTrailTrack.CAP];
 private static final TrailWindow WINDOW=new TrailWindow();
 private static final int[] OUTSIDE=new int[MissileFarTrailTrack.CAP];
 private static final int[] DETAILS=new int[MAX_SEGMENTS];
 private static final net.minecraft.resources.ResourceLocation SMOKE=new net.minecraft.resources.ResourceLocation(
     "radaraddon","textures/particle/newsmoke_4_28.png");
 private static final org.joml.Matrix4f IDENTITY=new org.joml.Matrix4f();
 private static ClientLevel world;
 private static long lastError;
 private static long frame;
 private MissileFarTrail(){}
 public static void clear(){TRACKS.clear();Arrays.fill(SEGMENTS,null);VISIBLE.clear();java.util.Arrays.fill(POINTS,null);java.util.Arrays.fill(SIDES,null);world=null;}
 private static boolean ensureWorld(){
  var now=Minecraft.getInstance().level;
  if(world!=now){clear();world=now;}return world!=null;
 }
 public static void accept(MunitionTrailPacket packet){
  if(!ensureWorld()||packet==null||!world.dimension().location().equals(packet.dimension()))return;
  Vec3 camera=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
  for(var h:packet.hints()){
   if(h==null||!h.valid()||MunitionDisplay.finished(h.id())||camera.distanceToSqr(h.x(),h.y(),h.z())>MissileTrailStyle.VIEW*MissileTrailStyle.VIEW)continue;
   var track=TRACKS.get(h.id());
   if(track==null){
    if(!h.powered())continue;
    if(TRACKS.size()>=MAX_TRACKS){
     var oldest=Collections.min(TRACKS.values(),Comparator.comparingLong(t->t.receivedTick));TRACKS.remove(oldest.id);
    }
    track=new MissileFarTrailTrack(h.id());TRACKS.put(h.id(),track);
   }
   track.push(h.x(),h.y(),h.z(),h.powered(),packet.tick(),world.getGameTime());
  }
 }
 static void stopEmission(UUID id){
  var track=TRACKS.get(id);
  if(track!=null)track.powered=false;
 }
 @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
  if(e.phase!=TickEvent.Phase.END||!ensureWorld()||Minecraft.getInstance().isPaused())return;
  TRACKS.values().removeIf(t->t.expired(world.getGameTime()));
  if(world.getGameTime()%20==0)TRACKS.values().forEach(t->t.compact(world.getGameTime()));
 }
 @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){clear();}
 @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel()==world)clear();}
 @SubscribeEvent(priority=EventPriority.LOWEST) public static void render(RenderLevelStageEvent e){
  if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_SKY){++frame;return;}
  if (e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES && e.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
  if (!ensureWorld() || TRACKS.isEmpty()) return;
  boolean terrain = FarFxDepth.enabled();
  if (terrain) FarFxDepth.request();
  if (e.getStage() != (terrain ? RenderLevelStageEvent.Stage.AFTER_LEVEL : RenderLevelStageEvent.Stage.AFTER_PARTICLES) ||com.yourname.radaraddon.client.perf.GpuProbe.off(com.yourname.radaraddon.client.perf.GpuProbe.AB_TRAILS))return;
  com.yourname.radaraddon.client.perf.GpuProbe.begin(com.yourname.radaraddon.client.perf.GpuProbe.TRAILS);
  try{trails(e);}finally{com.yourname.radaraddon.client.perf.GpuProbe.end(com.yourname.radaraddon.client.perf.GpuProbe.TRAILS);}
 }
 static boolean hasTrack(net.minecraft.world.entity.Entity entity) {
  return entity.level()==world && !TRACKS.isEmpty() && TRACKS.containsKey(entity.getUUID());
 }
 static void noteModel(net.minecraft.world.entity.Entity entity,double x,double y,double z) {
  if(TRACKS.isEmpty() || entity.level()!=world)return;
  var track=TRACKS.get(entity.getUUID());
  if(track==null || !track.powered || track.count<2)return;
  var origin=new Vec3(x,y,z);
  double length=MissileTrailPublish.nozzleLength(entity);
  if(length>0) {
   float partial=Minecraft.getInstance().getFrameTime();
   origin=MissileTrailPublish.atNozzle(entity,origin,length,
       MunitionSmoothing.yaw(entity,partial),MunitionSmoothing.pitch(entity,partial));
  }
  track.noteHead(frame,origin);
 }
 private static void trails(RenderLevelStageEvent e){
  long started=AirCombatProbe.enabled()?System.nanoTime():0;
  int count=0,detailCount=0;
  boolean masked = FarFxDepth.enabled() && FarFxDepth.available();
  ImmediateMeshGuard mesh = masked ? DEPTH_MESH : MESH;
  if(!mesh.tryEnter())return;
  boolean late=e.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL;
  if(late && !FarEffectView.begin(e)){mesh.exit();return;}
  int oldTexture=RenderSystem.getShaderTexture(0), oldDepth=RenderSystem.getShaderTexture(1);
  var oldShader=RenderSystem.getShader();
  int oldFunc=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_DEPTH_FUNC);
  try{
   var mc=Minecraft.getInstance();Vec3 camera=e.getCamera().getPosition();double now=world.getGameTime()+e.getPartialTick();
   // Out to MissileTrailStyle.VIEW (5 km) whatever the view distance: vertices past the far plane are pulled onto it along their ray.
   MissileTrailMesh.farCap(masked ? Double.POSITIVE_INFINITY : mc.gameRenderer.getDepthFar()*.9);
   Vector3f r=RIGHT_AXIS.set(1,0,0).rotate(e.getCamera().rotation()),u=UP_AXIS.set(0,1,0).rotate(e.getCamera().rotation());
   Vec3 right=new Vec3(r.x,r.y,r.z),up=new Vec3(u.x,u.y,u.z);
   var mat=late ? IDENTITY : e.getPoseStack().last().pose();
   WINDOW.set(RenderSystem.getProjectionMatrix(),RenderSystem.getModelViewMatrix(),mat);
   int pressure=com.yourname.radaraddon.world.FlightFramePressure.local();
   VISIBLE.clear();
   boolean possibleFlame=false;
   for(var t:TRACKS.values()){
    if(t.count<2)continue;
    if(t.powered&&t.joined[t.prev(0)]&&now-t.receivedTick<6)possibleFlame=true;
    Vec3 previous=null;
    Vec3 nozzle=t.modelHead(frame,now);
    Vec3 direction=nozzle==null?null:t.last().subtract(t.position[t.prev(1)]);
    // Include drift, billow extent, the smoothed nose and nozzle corrections.
    // Do the inexpensive plane tests before allocating any ribbon geometry.
    int common=15;
    for(int age=0;age<t.count;age++){
     Vec3 p=t.position[t.prev(age)];
     common &= WINDOW.outside(p.x-camera.x,p.y-camera.y,p.z-camera.z,48);
     if(common==0)break;
    }
    if(common!=0&&nozzle==null)continue;
    Vec3 localNozzle=nozzle==null?null:nozzle.subtract(camera);
    boolean trim=nozzle!=null;
    for(int age=0;age<t.count;age++){
     int i=t.prev(age);AGES[age]=Math.max(0,now-t.time[i]);
     Vec3 anchor=t.drifted(age,now,camera);
     if(trim){
      if(age==0 || (t.joined[t.prev(age-1)] && anchor.subtract(localNozzle).dot(direction)>0))anchor=localNozzle;
      else trim=false;
     }
     POINTS[age]=anchor;
     Vec3 pt=POINTS[age];
     OUTSIDE[age]=WINDOW.outside(pt.x,pt.y,pt.z,36);
     WIDTHS[age]=MissileTrailStyle.width(AGES[age],POINTS[age].length())
         *t.turbulence[i];
    }
    for(int age=0;age<t.count;age++){
     int i=t.prev(age);
     boolean newer=age>0&&t.joined[t.prev(age-1)],older=age<t.count-1&&t.joined[i];
     if(!newer)previous=null;
     SIDES[age]=MissileTrailCurve.side(newer?POINTS[age-1]:POINTS[age],POINTS[age],
         older?POINTS[age+1]:POINTS[age],right,previous);previous=SIDES[age];
    }
    for(int age=0;age<t.count-1;age++){
     int i=t.prev(age),j=t.prev(age+1);if(!t.joined[i]||AGES[age]>=MissileFarTrailTrack.LIFE)continue;
     if((OUTSIDE[age]&OUTSIDE[age+1])!=0)continue;
     Vec3 pa=POINTS[age],pb=POINTS[age+1];
     double mx=pa.x+pb.x,my=pa.y+pb.y,mz=pa.z+pb.z;
     double d=.25*(mx*mx+my*my+mz*mz);if(d>=MissileTrailStyle.VIEW*MissileTrailStyle.VIEW||pa.distanceToSqr(pb)<.0025)continue;
     // Never change a priority key while it is still in the heap.
     int slot=VISIBLE.size();
     MissileTrailSegment segment;
     if(slot==MAX_SEGMENTS){
      if(d>=VISIBLE.peek().distanceSquared())continue;
      segment=VISIBLE.remove();
     }else if((segment=POOL[slot])==null)POOL[slot]=segment=new MissileTrailSegment();
     segment.reset(pa,pb,SIDES[age],SIDES[age+1],AGES[age],AGES[age+1],
         WIDTHS[age],WIDTHS[age+1],d,t.id.getLeastSignificantBits()+(long)t.time[j]*31);
     VISIBLE.add(segment);
    }
   }
   if(VISIBLE.isEmpty()&&!possibleFlame)return;
   // The bounded heap is already ordered furthest first. Drain it once,
   // without a second sort or a temporary array for the whole batch.
   while(!VISIBLE.isEmpty())SEGMENTS[count++]=VISIBLE.remove();
   RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.enableDepthTest();RenderSystem.depthFunc(org.lwjgl.opengl.GL11.GL_LEQUAL);RenderSystem.depthMask(false);RenderSystem.disableCull();
   boolean indexed=!ShaderPipelineCompat.packInUse();
   var mode=indexed?VertexFormat.Mode.QUADS:VertexFormat.Mode.TRIANGLES;
   BufferBuilder out=null;
   if(count>0){
    if(masked)FarFxDepth.shader(false,0f);else RenderSystem.setShader(GameRenderer::getPositionColorShader);
    RenderSystem.setShaderColor(1,1,1,1);
    out=mesh.begin(mode,DefaultVertexFormat.POSITION_COLOR);
    for(int i=0;i<count;i++){
     var segment=SEGMENTS[i];
     MissileTrailMesh.smoke(out,mat,segment,MissileTrailStyle.thin(pressure,segment.distanceSquared(),segment.ageA()),indexed);
    }
    mesh.drawIfBuilding();
    int setting=mc.options.particles().get()==ParticleStatus.MINIMAL?2:mc.options.particles().get()==ParticleStatus.DECREASED?1:0;
    int budget=MissileTrailStyle.detailBudget(Math.max(setting,pressure));
    // Allocate near-to-far and draw far-to-near. Skip the rest once exhausted.
    int first=count;
    while(first>0&&detailCount<budget){
     int i=--first;
     DETAILS[i]=Math.min(budget-detailCount,MissileTrailStyle.detailCount(SEGMENTS[i],pressure));
     detailCount+=DETAILS[i];
    }
    if(detailCount>0){
     if(masked)FarFxDepth.shader(true,0f);else RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
     RenderSystem.setShaderTexture(0,SMOKE);
     out=mesh.beginWorldTexture(mode);
     for(int i=first;i<count;i++)MissileTrailMesh.billows(out,mat,SEGMENTS[i],right,up,DETAILS[i],indexed);
     mesh.drawIfBuilding();
    }
   }
   if(!possibleFlame)return;
   out=null;
   for(var t:TRACKS.values()){
    if(!t.powered||t.count<2||!t.joined[t.prev(0)])continue;
    float fresh=(float)Math.max(0,1-(now-t.receivedTick)/6);if(fresh<=0)continue;
    Vec3 head=t.flameHead(frame,now),delta=t.last().subtract(t.position[t.prev(1)]);
    if(head==null)head=t.smoothHead(now);
    if(delta.lengthSqr()<.0025)continue;
    if(WINDOW.outside(head.x-camera.x,head.y-camera.y,head.z-camera.z,12)!=0)continue;
    double distance=head.distanceTo(camera);if(distance>MissileTrailStyle.VIEW)continue;
    if(out==null){
     if(masked)FarFxDepth.shader(false,0f);else RenderSystem.setShader(GameRenderer::getPositionColorShader);
     RenderSystem.setShaderColor(1,1,1,1);
     out=mesh.begin(mode,DefaultVertexFormat.POSITION_COLOR);
    }
    double length=Math.min(4,.8+delta.length()*.25);
    // Flame length is in world units, not three packet intervals (which can span hundreds of blocks).
    MissileTrailMesh.flame(out,mat,head.subtract(camera),head.subtract(delta.normalize().scale(length)).subtract(camera),right,
        fresh*(float)Math.min(1,distance/48)*(float)Math.max(0,Math.min(1,(MissileTrailStyle.VIEW-distance)/200)),distance,indexed);
   }
   if(out!=null)mesh.drawIfBuilding();
  }catch(RuntimeException ex){
   mesh.discardQuiet();long now=System.currentTimeMillis();
   if(now-lastError>10000){lastError=now;RadarAddonMod.LOGGER.error("Missile trail render failed",ex);}
  }finally{
   for(int i=0;i<count+VISIBLE.size();i++)POOL[i].release();
   Arrays.fill(SEGMENTS,0,count,null);
   VISIBLE.clear();
   MissileTrailMesh.farCap(Double.POSITIVE_INFINITY);
   RenderSystem.setShaderTexture(0,oldTexture);RenderSystem.setShaderTexture(1,oldDepth);
   // RenderSystem consumes the supplier synchronously on the render thread.
   restoreShader=oldShader;
   try{RenderSystem.setShader(()->restoreShader);}finally{restoreShader=null;}
   RenderSystem.depthFunc(oldFunc);
   RenderSystem.depthMask(true);RenderSystem.enableCull();RenderSystem.defaultBlendFunc();RenderSystem.disableBlend();RenderSystem.setShaderColor(1,1,1,1);
   if(late)FarEffectView.end();
   mesh.exit();
   if(started!=0)AirCombatProbe.trail(System.nanoTime()-started,TRACKS.size(),count,detailCount);
  }
 }
}
