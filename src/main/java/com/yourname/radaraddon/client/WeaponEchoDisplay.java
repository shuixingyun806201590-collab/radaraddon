package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.weaponecho.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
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
    private static final ServerClock CLOCK = new ServerClock();
    private static long ticks,lastPacket=Long.MIN_VALUE;
    private WeaponEchoDisplay(){}
    private static boolean ensureWorld(){
        ClientLevel next=Minecraft.getInstance().level;
        if(world!=next){TRACKS.clear();NATIVE.clear();BLACKLIST.clear();DRAW.clear();CLOCK.reset();ticks=0;lastPacket=Long.MIN_VALUE;world=next;}
        return world!=null;
    }
    public static void accept(WeaponEchoPacket packet){
        if(!ensureWorld()||!world.dimension().location().equals(packet.dimension())||packet.tick()<lastPacket)return;
        if (packet.tick() > lastPacket) CLOCK.observe(packet.tick(), ticks);
        lastPacket=packet.tick();
        double time = presentationTime(Minecraft.getInstance().getFrameTime());
        for(UUID id:packet.removed())TRACKS.remove(id);
        for(var pose:packet.rows()){
            var row=pose.snapshot();
            if(!row.valid()||BLACKLIST.contains(row.typeId()))continue;
            if(row.typeId()>=BuiltInRegistries.ENTITY_TYPE.size())continue;
            var track=TRACKS.get(row.id());
            if(track!=null&&packet.tick()<=track.currentTick)continue;
            if(track==null){
                if(TRACKS.size()>=WeaponEchoPolicy.MAX_ACTIVE)TRACKS.remove(TRACKS.keySet().iterator().next());
                track=new WeaponEchoTrack();TRACKS.put(row.id(),track);
            }
            track.update(row,packet.tick(),ticks,time);
        }
    }
    static net.minecraft.world.phys.Vec3 lastDrawn(UUID id) {
        var t = TRACKS.get(id);
        if (t == null || t.lastDrawTime == 0) return null;
        long elapsed = System.nanoTime() - t.lastDrawTime;
        if (elapsed > 400_000_000L) return null;
        double dt = WeaponEchoTrack.handoffTicks(elapsed, CLOCK.rate);
        return new net.minecraft.world.phys.Vec3(t.lastDrawX + t.current.vx() * dt,
                t.lastDrawY + t.current.vy() * dt, t.lastDrawZ + t.current.vz() * dt);
    }
    static net.minecraft.world.phys.Vec3 soundPosition(java.util.UUID id, float partial) {
        var t = TRACKS.get(id);
        if (t == null) return null;
        t.sample(presentationTime(partial));
        return new net.minecraft.world.phys.Vec3(t.x, t.y, t.z);
    }
    private static double presentationTime(float partial) {
        return CLOCK.present(partial, System.nanoTime(), Minecraft.getInstance().isPaused());
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!ensureWorld())return;
        if (Minecraft.getInstance().isPaused()) return;
        CLOCK.advance();
        ticks++;if(!TRACKS.isEmpty())TRACKS.values().removeIf(t->WeaponEchoPolicy.expired(ticks-t.received));
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES||!ensureWorld()||TRACKS.isEmpty())return;
        Minecraft mc=Minecraft.getInstance();var cam=event.getCamera().getPosition();var pose=event.getPoseStack();
        NATIVE.clear();DRAW.clear();
        for(Entity e:world.entitiesForRendering())if(TRACKS.containsKey(e.getUUID()))NATIVE.add(e.getUUID());
        double time = presentationTime(event.getPartialTick());
        for(var entry:TRACKS.entrySet()){
            var t=entry.getValue();
            if(MunitionDisplay.tracked(entry.getKey())||BLACKLIST.contains(t.current.typeId())){t.proxy=null;continue;}
            var nativeDraw = MunitionSmoothing.takeNativeDraw(t.current, CLOCK.rate);
            if (nativeDraw != null) t.handoff(nativeDraw.x,nativeDraw.y,nativeDraw.z,time);
            else t.sample(time);
            t.farPass=FarMunitionPass.beyond(event,t.x,t.y,t.z,2);
            if(!t.farPass && (NATIVE.contains(entry.getKey()) ||
                    !event.getFrustum().isVisible(new AABB(t.x-2,t.y-2,t.z-2,t.x+2,t.y+2,t.z+2)))){t.proxy=null;continue;}
            DRAW.add(t);
        }
        DRAW.sort(Comparator.comparingDouble(t->cam.distanceToSqr(t.x,t.y,t.z)));
        boolean any=false;
        try{
            for(int i=0;i<DRAW.size();i++){
                var t=DRAW.get(i);if(i>=WeaponEchoPolicy.MAX_PROXIES){t.proxy=null;continue;}
                if(BLACKLIST.contains(t.current.typeId()))continue;
                try{
                    if(t.proxy==null){
                        var type=BuiltInRegistries.ENTITY_TYPE.byId(t.current.typeId());
                        t.proxy=type==null?null:type.create(world);
                        if(t.proxy==null)throw new IllegalStateException("no render proxy");
                        t.proxy.setUUID(t.current.id());
                    }
                    Entity e=t.proxy;e.setPos(t.x,t.y,t.z);e.xOld=e.xo=t.x;e.yOld=e.yo=t.y;e.zOld=e.zo=t.z;
                    e.setYRot(t.yaw);e.yRotO=t.yaw;e.setXRot(t.pitch);e.xRotO=t.pitch;
                    e.setDeltaMovement(t.current.vx(),t.current.vy(),t.current.vz());
                    var pos=BlockPos.containing(t.x,t.y,t.z);
                    int light=world.hasChunkAt(pos)?net.minecraft.client.renderer.LevelRenderer.getLightColor(world,pos):LightTexture.FULL_BRIGHT;
                    pose.pushPose();
                    try{
                        pose.translate(t.x-cam.x,t.y-cam.y,t.z-cam.z);
                        any=true;
                        if(t.farPass)FarMunitionPass.begin(BUFFERS);
                        try {mc.getEntityRenderDispatcher().getRenderer(e).render(e,t.yaw,event.getPartialTick(),pose,BUFFERS,light);}
                        finally {if(t.farPass)FarMunitionPass.end(BUFFERS);}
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
