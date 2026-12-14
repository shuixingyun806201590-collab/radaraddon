package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.parachute.RetroCanopyEntity;
import com.yourname.radaraddon.parachute.RetroViewPacket;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Draw only the canopy, never create a remote vehicle or run its physics. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class RetroView {
    private static final Map<Integer,Sample> samples=new HashMap<>();
    private static final MultiBufferSource.BufferSource buffers=MultiBufferSource.immediate(new BufferBuilder(131072));
    private static ClientLevel world;

    private record Sample(RetroViewPacket packet,Vec3 from,long tick) {
        Vec3 position(double time) {return from.lerp(packet.at(),Math.min(1,Math.max(0,(time-tick)/4))); }
    }

    public static void accept(RetroViewPacket packet) {
        var level=Minecraft.getInstance().level;
        if(level==null || !level.dimension().location().equals(packet.dimension()))return;
        if(level!=world){samples.clear();world=level;}
        long now=level.getGameTime();
        Sample old=samples.get(packet.id());
        Vec3 start=old==null || now-old.tick>12?packet.at():old.position(now);
        samples.put(packet.id(),new Sample(packet,start,now));
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload e) {
        if(e.getLevel()==world){samples.clear();world=null;}
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES || samples.isEmpty()
                || world==null || world!=Minecraft.getInstance().level || ParticleWaterDepth.skipFrame()
                || ShaderPipelineCompat.shadowPass())return;
        Vec3 camera=event.getCamera().getPosition();
        double now=world.getGameTime()+event.getPartialTick();
        var stack=event.getPoseStack();
        var it=samples.values().iterator();
        while(it.hasNext()){
            Sample s=it.next();
            var p=s.packet;
            double dt=now-s.tick;
            if(dt>16 || dt< -1 || (p.cutTicks()>=0 && p.cutTicks()+dt>RetroCanopyEntity.CUT_LIFE)){it.remove();continue;}
            if(world.getEntity(p.id()) instanceof RetroCanopyEntity)continue;
            Vec3 pos=s.position(now),delta=pos.subtract(camera);
            if(delta.lengthSqr()>RetroViewPacket.RANGE_SQ)continue;
            boolean far=FarMunitionPass.beyond(event,pos.x,pos.y,pos.z,64);
            float start=RenderSystem.getShaderFogStart(),end=RenderSystem.getShaderFogEnd();
            if(far)FarMunitionPass.begin(buffers);
            stack.pushPose();
            try {
                // Without the terrain composite, keep the silhouette just inside the vanilla far plane.
                var proj=event.getProjectionMatrix();
                double clip=proj.m32()/(proj.m22()+1);
                double scale=!far && clip>32?Math.min(1,clip*0.95/(delta.length()+64)):1;
                stack.translate(delta.x*scale,delta.y*scale,delta.z*scale);
                stack.scale((float)scale,(float)scale,(float)scale);
                RenderSystem.setShaderFogStart(1800);
                RenderSystem.setShaderFogEnd(2400);
                boolean cut=p.cutTicks()>=0;
                double collapse=cut?Math.min(1,(p.cutTicks()+dt)/RetroCanopyEntity.COLLAPSE_TICKS):0;
                RetroCanopyRenderer.draw(stack,buffers,0xf00000,0xf00000,pos,null,null,p.color(),
                        p.age()+dt,cut,collapse,p.ground());
                buffers.endBatch();
            } finally {
                stack.popPose();
                if(far)FarMunitionPass.end(buffers);
                RenderSystem.setShaderFogStart(start);
                RenderSystem.setShaderFogEnd(end);
            }
        }
    }
}
