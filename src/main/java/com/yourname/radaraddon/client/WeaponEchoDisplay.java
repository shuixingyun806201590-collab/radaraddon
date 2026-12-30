package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.weaponecho.*;
import com.yourname.radaraddon.bread.BombWhistleTier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

/** Detached game models are never inserted into the client world. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class WeaponEchoDisplay {
    private static final Map<UUID,WeaponEchoTrack> TRACKS=new LinkedHashMap<>();
    private static final Set<UUID> NATIVE=new HashSet<>();
    private static final Set<Integer> BLACKLIST=new HashSet<>();
    private static final ArrayList<WeaponEchoTrack> DRAW=new ArrayList<>();
    private static final MultiBufferSource.BufferSource BUFFERS=MultiBufferSource.immediate(new BufferBuilder(131072));
    private static ClientLevel world;
    private static long ticks,lastPacket=Long.MIN_VALUE;
    private static UUID submittedFollow;
    private WeaponEchoDisplay(){}
    private static boolean ensureWorld(){
        ClientLevel next=Minecraft.getInstance().level;
        if(world!=next){TRACKS.clear();NATIVE.clear();BLACKLIST.clear();DRAW.clear();ticks=0;lastPacket=Long.MIN_VALUE;world=next;}
        return world!=null;
    }
    public static void accept(WeaponEchoPacket packet){
        if(!ensureWorld()||!world.dimension().location().equals(packet.dimension())||packet.tick()<lastPacket)return;
        MunitionFrameClock.observe(packet.tick());
        lastPacket=packet.tick();
        double time = MunitionFrameClock.present(Minecraft.getInstance().getFrameTime());
        long receiptNanos = MunitionFrameClock.receiptNanos();
        for(UUID id:packet.removed())removeTrack(id);
        for(var pose:packet.rows()){
            var row=pose.snapshot();
            if(!row.valid())continue;
            if(row.typeId()>=BuiltInRegistries.ENTITY_TYPE.size())continue;
            var track=TRACKS.get(row.id());
            if(track!=null&&packet.tick()<=track.currentTick)continue;
            if(track==null){
                if(TRACKS.size()>=WeaponEchoPolicy.MAX_ACTIVE)removeTrack(TRACKS.keySet().iterator().next());
                track=new WeaponEchoTrack();TRACKS.put(row.id(),track);
            }
            var type=BuiltInRegistries.ENTITY_TYPE.byId(row.typeId());
            if (track.current == null || track.current.typeId() != row.typeId())
                track.missile = type != null && MunitionSmoothing.missile(type);
            boolean tagged=type!=null && type.is(WeaponEchoTags.FALL_WHISTLE);
            boolean whistle=tagged && row.whistleTier()!=0;
            if(tagged && !whistle)JdamFallLoopSound.terminalIfBound(row.id());
            else if(track.fallWhistle && !whistle)JdamFallLoopSound.echoEnded(row.id());
            track.fallWhistle=whistle;
            if(whistle){
                var pos=BlockPos.containing(row.x(),row.y(),row.z());
                if(world.hasChunkAt(pos) && world.getFluidState(pos).is(FluidTags.WATER))
                    JdamFallLoopSound.terminalIfBound(row.id());
            }
            track.update(row,packet.tick(),ticks,time,receiptNanos,MunitionFrameClock.rate());
        }
    }
    private static void removeTrack(UUID id){
        var removed=TRACKS.remove(id);
        if(removed!=null && removed.fallWhistle)JdamFallLoopSound.echoEnded(id);
    }
    static net.minecraft.world.phys.Vec3 lastDrawn(UUID id) {
        var t = TRACKS.get(id);
        if (t == null || t.lastDrawTime == 0) return null;
        long elapsed = System.nanoTime() - t.lastDrawTime;
        if (elapsed > 400_000_000L) return null;
        double dt = WeaponEchoTrack.handoffTicks(elapsed, MunitionFrameClock.rate());
        return new net.minecraft.world.phys.Vec3(t.lastDrawX + t.current.vx() * dt,
                t.lastDrawY + t.current.vy() * dt, t.lastDrawZ + t.current.vz() * dt);
    }
    static net.minecraft.world.phys.Vec3 soundPosition(java.util.UUID id, float partial) {
        var t = TRACKS.get(id);
        if (t == null || MunitionDisplay.finished(id)) return null;
        t.sample(MunitionFrameClock.present(partial));
        return new net.minecraft.world.phys.Vec3(t.x, t.y, t.z);
    }
    @SubscribeEvent(priority=EventPriority.HIGH) public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!ensureWorld())return;
        if (Minecraft.getInstance().isPaused()) return;
        ticks++;
        if(TRACKS.isEmpty())return;
        double time=MunitionFrameClock.present(Minecraft.getInstance().getFrameTime());
        Vec3 listener=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        var tracks=TRACKS.values().iterator();
        while(tracks.hasNext()){
            var t=tracks.next();
            var row=t.current;
            if(WeaponEchoPolicy.expired(ticks-t.received)){
                if(t.fallWhistle)JdamFallLoopSound.echoEnded(row.id());
                tracks.remove();
            }else if(t.fallWhistle && !MunitionDisplay.finished(row.id())){
                t.sample(time);
                double dx=t.x-listener.x, dy=t.y-listener.y, dz=t.z-listener.z;
                var tier=BombWhistleTier.fromWire(row.whistleTier());
                if(tier!=null && dx*dx+dy*dy+dz*dz<=tier.range*tier.range)
                    JdamFallLoopSound.echo(row.id(),new Vec3(t.x,t.y,t.z),t.stationary()?Vec3.ZERO:
                            new Vec3(row.vx(),row.vy(),row.vz()),tier);
            }
        }
    }
    static boolean drawsDetached(UUID id) {
        return submittedFollow != null && submittedFollow.equals(id);
    }

    /** Unmigrated rounds expose their registered EntityType only through the UUID-bound echo. */
    static Entity cameraModel(UUID id) {
        var track=ensureWorld()?TRACKS.get(id):null;
        return track==null || BLACKLIST.contains(track.current.typeId()) ? null : model(track);
    }

    private static Entity model(WeaponEchoTrack track) {
        if(track.proxy!=null)return track.proxy;
        try {
            var type=BuiltInRegistries.ENTITY_TYPE.byId(track.current.typeId());
            Entity e=type==null?null:type.create(world);
            if(e==null)throw new IllegalStateException("no render proxy");
            e.setUUID(track.current.id());
            return track.proxy=e;
        } catch(RuntimeException|LinkageError ex) {
            if(BLACKLIST.add(track.current.typeId()))RadarAddonMod.LOGGER.warn("[HSE-VIS-2] echo model disabled for type {}",track.current.typeId(),ex);
            return null;
        }
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES)return;
        submittedFollow=null;
        if(!ensureWorld()||TRACKS.isEmpty())return;
        UUID watching=MissileChaseCamController.watchingUuid();
        Minecraft mc=Minecraft.getInstance();var cam=event.getCamera().getPosition();var pose=event.getPoseStack();
        NATIVE.clear();DRAW.clear();
        for(Entity e:world.entitiesForRendering())if(TRACKS.containsKey(e.getUUID()))NATIVE.add(e.getUUID());
        double time = MunitionFrameClock.present(event.getPartialTick());
        for(var entry:TRACKS.entrySet()){
            var t=entry.getValue();
            if(NATIVE.contains(entry.getKey())||MunitionDisplay.tracked(entry.getKey())||BLACKLIST.contains(t.current.typeId())){t.proxy=null;continue;}
            t.sample(time);
            t.farPass=FarMunitionPass.beyond(event,t.x,t.y,t.z,2);
            if(!t.farPass && !event.getFrustum().isVisible(new AABB(t.x-2,t.y-2,t.z-2,t.x+2,t.y+2,t.z+2))){t.proxy=null;continue;}
            var nativeDraw = MunitionSmoothing.takeNativeDraw(t.current, MunitionFrameClock.rate());
            if (nativeDraw != null) t.handoff(nativeDraw.x,nativeDraw.y,nativeDraw.z,time);
            DRAW.add(t);
        }
        DRAW.sort(Comparator.comparingDouble(t->cam.distanceToSqr(t.x,t.y,t.z)));
        boolean any=false;
        try{
            for(int i=0;i<DRAW.size();i++){
                var t=DRAW.get(i);if(i>=WeaponEchoPolicy.MAX_PROXIES){t.proxy=null;continue;}
                if(BLACKLIST.contains(t.current.typeId()))continue;
                try{
                    Entity e=model(t);
                    if(e==null)continue;
                    e.setPos(t.x,t.y,t.z);e.xOld=e.xo=t.x;e.yOld=e.yo=t.y;e.zOld=e.zo=t.z;
                    e.setYRot(t.yaw);e.yRotO=t.yaw;e.setXRot(t.pitch);e.xRotO=t.pitch;
                    e.setDeltaMovement(t.current.vx(),t.current.vy(),t.current.vz());
                    var pos=BlockPos.containing(t.x,t.y,t.z);
                    int light=MunitionDisplay.modelLight(world,pos);
                    pose.pushPose();
                    try{
                        pose.translate(t.x-cam.x,t.y-cam.y,t.z-cam.z);
                        any=true;
                        if(t.farPass)FarMunitionPass.begin(BUFFERS);
                        try {mc.getEntityRenderDispatcher().getRenderer(e).render(e,t.yaw,event.getPartialTick(),pose,BUFFERS,light);}
                        finally {if(t.farPass)FarMunitionPass.end(BUFFERS);}
                        if(t.current.id().equals(watching))submittedFollow=watching;
                        t.lastDrawX=t.x; t.lastDrawY=t.y; t.lastDrawZ=t.z; t.lastDrawTime=System.nanoTime();
                        MissileFarTrail.noteModel(e,t.x,t.y,t.z);
                    }finally{pose.popPose();}
                }catch(RuntimeException|LinkageError ex){
                    if(BLACKLIST.add(t.current.typeId()))RadarAddonMod.LOGGER.warn("[HSE-VIS-2] echo renderer disabled for type {}",t.current.typeId(),ex);
                    t.proxy=null;
                }
            }
        }finally{if(any)BUFFERS.endBatch();DRAW.clear();}
    }
}
