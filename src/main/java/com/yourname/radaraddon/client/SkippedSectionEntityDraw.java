package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.munition.runtime.MunitionTypes;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class SkippedSectionEntityDraw {
    private static final MultiBufferSource.BufferSource BUFFERS=MultiBufferSource.immediate(new BufferBuilder(65536));
    private static final IntOpenHashSet DRAWN=new IntOpenHashSet();
    private static final Matrix4f view=new Matrix4f();
    private static final Vector3f seatInView=new Vector3f();
    private static Vec3 cameraPosition;
    private static int extra;
    private SkippedSectionEntityDraw() {}
    public static int extraDraws(){return extra;}
    static void projectileDrawn(Entity e) {
        if (cameraPosition!=null) DRAWN.add(e.getId());
    }
    private static Vec3 mountedPosition(Player rider) {
        if (!(rider.getVehicle() instanceof SeatEntity seat)) return null;
        Object ship=VsPhysics.shipAt(rider.level(),seat.blockPosition());
        if(ship==null)return null;
        double height=seat.getPassengersRidingOffset()+rider.getMyRidingOffset()+SeatEntity.getCustomEntitySeatOffset(rider);
        return VsPhysics.pointToWorld(ship,seat.position().add(0,height,0),true);
    }
    @SubscribeEvent public static void drawn(RenderPlayerEvent.Pre event){
        Player rider=event.getEntity();
        DRAWN.add(rider.getId());
        var mc=Minecraft.getInstance();
        if (cameraPosition==null || rider.level()!=mc.level) return;
        Vec3 mounted=mountedPosition(rider);
        if(mounted==null)return;
        // Preserve the ship's orientation. Only replace the origin if this draw pass put the rider away from the seat.
        seatInView.set((float)(mounted.x-cameraPosition.x),(float)(mounted.y-cameraPosition.y),(float)(mounted.z-cameraPosition.z));
        view.transformPosition(seatInView);
        var pose=event.getPoseStack().last().pose();
        if(seatInView.distanceSquared(pose.m30(),pose.m31(),pose.m32())>0.01f*0.01f)
            pose.setTranslation(seatInView);
    }
    public static boolean eligible(Entity e, Minecraft mc, boolean detached) {
        if(e==mc.player)return detached;
        if(e instanceof Player)return e.getVehicle() instanceof SeatEntity || (mc.player!=null && mc.player.isPassenger() && e.isPassenger()
                && e.getRootVehicle()==mc.player.getRootVehicle());
        return (MunitionTypes.CATALOG.byEntity(e)!=null || com.yourname.radaraddon.weaponecho.WeaponEchoTags.visible(e))
                && !MunitionDisplay.drawsDetached(e.getUUID());
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(event.getStage()==RenderLevelStageEvent.Stage.AFTER_SKY){DRAWN.clear();cameraPosition=null;return;}
        if(event.getStage()==RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS){
            cameraPosition=event.getCamera().getPosition();
            view.set(event.getPoseStack().last().pose());
            return;
        }
        if(event.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL){cameraPosition=null;return;}
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES)return;
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null||!VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)){DRAWN.clear();return;}
        var camera=event.getCamera();var cam=camera.getPosition();var d=mc.getEntityRenderDispatcher();float pt=event.getPartialTick();
        boolean any=false;
        try {
            for(Entity e:mc.level.entitiesForRendering()){
                if(!eligible(e,mc,camera.isDetached())||DRAWN.contains(e.getId()))continue;
                var at=e.blockPosition();
                boolean inView=(e==mc.player && e.getVehicle() instanceof SeatEntity && camera.isDetached())
                        || d.shouldRender(e,event.getFrustum(),cam.x,cam.y,cam.z)||(mc.player!=null && e.hasIndirectPassenger(mc.player));
                Vec3 anchor=e instanceof Player rider?mountedPosition(rider):null;
                boolean seatVisible=anchor!=null && event.getFrustum().isVisible(net.minecraft.world.phys.AABB.ofSize(anchor,2,4,2));
                if(!seatVisible && !ParachuteSkippedDraw.skippedForSection(inView,mc.level.isOutsideBuildHeight(at.getY()),mc.levelRenderer.isChunkCompiled(at)))continue;
                int light=mc.level.hasChunkAt(at)?d.getPackedLightCoords(e,pt):LightTexture.FULL_BRIGHT;
                any=true;
                d.render(e,Mth.lerp(pt,e.xOld,e.getX())-cam.x,Mth.lerp(pt,e.yOld,e.getY())-cam.y,
                        Mth.lerp(pt,e.zOld,e.getZ())-cam.z,Mth.lerp(pt,e.yRotO,e.getYRot()),pt,event.getPoseStack(),BUFFERS,light);
                extra++;
            }
        } finally {if(any)BUFFERS.endBatch();DRAWN.clear();}
    }
}
