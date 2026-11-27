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
import java.util.HashSet;
import java.util.Set;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class SkippedSectionEntityDraw {
    private static final MultiBufferSource.BufferSource BUFFERS=MultiBufferSource.immediate(new BufferBuilder(65536));
    private static final Set<Integer> DRAWN=new HashSet<>();
    private static int extra;
    private SkippedSectionEntityDraw() {}
    public static int extraDraws(){return extra;}
    @SubscribeEvent public static void drawn(RenderPlayerEvent.Pre e){DRAWN.add(e.getEntity().getId());}
    public static boolean eligible(Entity e, Minecraft mc, boolean detached) {
        if(e==mc.player)return detached;
        if(e instanceof Player)return mc.player!=null && mc.player.isPassenger() && e.isPassenger()
                && e.getRootVehicle()==mc.player.getRootVehicle();
        return (MunitionTypes.CATALOG.byEntity(e)!=null || com.yourname.radaraddon.weaponecho.WeaponEchoTags.visible(e))
                && !MunitionDisplay.drawsDetached(e.getUUID());
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(event.getStage()==RenderLevelStageEvent.Stage.AFTER_SKY){DRAWN.clear();return;}
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES)return;
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null||!VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)){DRAWN.clear();return;}
        var camera=event.getCamera();var cam=camera.getPosition();var d=mc.getEntityRenderDispatcher();float pt=event.getPartialTick();
        boolean any=false;
        try {
            for(Entity e:mc.level.entitiesForRendering()){
                if(!eligible(e,mc,camera.isDetached())||DRAWN.contains(e.getId()))continue;
                var at=e.blockPosition();
                boolean inView=d.shouldRender(e,event.getFrustum(),cam.x,cam.y,cam.z)||(mc.player!=null && e.hasIndirectPassenger(mc.player));
                if(!ParachuteSkippedDraw.skippedForSection(inView,mc.level.isOutsideBuildHeight(at.getY()),mc.levelRenderer.isChunkCompiled(at)))continue;
                int light=mc.level.hasChunkAt(at)?d.getPackedLightCoords(e,pt):LightTexture.FULL_BRIGHT;
                any=true;
                d.render(e,Mth.lerp(pt,e.xOld,e.getX())-cam.x,Mth.lerp(pt,e.yOld,e.getY())-cam.y,
                        Mth.lerp(pt,e.zOld,e.getZ())-cam.z,Mth.lerp(pt,e.yRotO,e.getYRot()),pt,event.getPoseStack(),BUFFERS,light);
                extra++;
            }
        } finally {if(any)BUFFERS.endBatch();DRAWN.clear();}
    }
}
