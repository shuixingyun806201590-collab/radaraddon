package com.yourname.radaraddon.fleet.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.client.perf.FrozenBlockGpu;
import com.yourname.radaraddon.client.perf.FrozenVertices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;

import java.util.EnumMap;

/** One local-space VBO per static payload visual. Rack transforms, lighting, texture and
 * presence still come from this draw. Never used by items, deployed models or doors. */
final class FleetPayloadMesh {
    private static final boolean OFF=Boolean.getBoolean("radaraddon.disablePayloadMesh");
    private static final EnumMap<FleetVisual,FrozenBlockGpu> CACHE=new EnumMap<>(FleetVisual.class);
    private static BufferBuilder scratch;
    private static Object lifetime=new Object();
    private static boolean failed, building;
    private static int gpuDraws, uploads, fallback, wrapped, shaders, limited;
    private static long submitted, nextReport, retry;
    private static String alternate;

    private static void report(long now){
        if(nextReport!=0 && now<nextReport)return;
        if(gpuDraws+fallback!=0)
            RadarAddonMod.LOGGER.info("[FleetPayloadMesh] gpuDraws={} uploads={} uploadBytes={} fallback={} wrapped={} shaders={} limited={} alternate={}",
                    gpuDraws,uploads,submitted,fallback,wrapped,shaders,limited,alternate);
        nextReport=now+10_000_000_000L;
        gpuDraws=uploads=fallback=wrapped=shaders=limited=0;
        submitted=0;
        alternate=null;
    }

    static void reset(){
        CACHE.clear();
        lifetime=new Object(); // old VBOs collected by the existing render-thread sweep
        failed=false;
        retry=0;
    }

    static boolean draw(FleetVisual visual,PoseStack pose,MultiBufferSource source,int light,int overlay){
        if(OFF || building || !RenderSystem.isOnRenderThread())return false;
        long now=System.nanoTime();
        report(now);
        fallback++;
        if(failed || overlay!=OverlayTexture.NO_OVERLAY
                || DefaultVertexFormat.NEW_ENTITY.getVertexSize()!=FrozenVertices.STRIDE)return false;
        var mc=Minecraft.getInstance();
        if(mc.level==null)return false;
        if(ShaderPipelineCompat.packInUse() || ShaderPipelineCompat.shadowPass()){
            shaders++;
            return false;
        }
        if(source!=mc.renderBuffers().bufferSource()){
            if(alternate==null)alternate=source.getClass().getName();
            wrapped++;
            return false;
        }
        RenderType type=RenderType.entityCutoutNoCull(visual.texture);
        if(type.format()!=DefaultVertexFormat.NEW_ENTITY || type.mode()!=VertexFormat.Mode.QUADS)return false;
        try {
            var gpu=CACHE.get(visual);
            if(gpu==null || !gpu.valid()){
                if(now<retry || !FrozenBlockGpu.available(256)){
                    limited++;
                    return false;
                }
                gpu=bake(visual);
                if(gpu==null){
                    limited++;
                    retry=now+2_000_000_000L; // never re-bake a full cache every frame
                    return false;
                }
                CACHE.put(visual,gpu);
            }
            if(!gpu.draw(pose.last(),source,light,type))return false;
            gpuDraws++;
            fallback--;
            return true;
        }catch(RuntimeException error){
            failed=true;
            RadarAddonMod.LOGGER.warn("[FleetPayloadMesh] static path disabled until resource reload",error);
            return false;
        }
    }

    private static FrozenBlockGpu bake(FleetVisual visual){
        building=true;
        try {
            if(scratch==null)scratch=new BufferBuilder(131072);
            var baked=FleetModels.prepare(visual);
            scratch.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
            baked.model().renderToBuffer(new PoseStack(),scratch,0,OverlayTexture.NO_OVERLAY,1,1,1,1);
            var batch=scratch.endOrDiscardIfEmpty();
            if(batch==null)return null;
            if(!FrozenBlockGpu.available(batch.drawState().vertexCount())){
                batch.release();
                return null;
            }
            int count=batch.drawState().vertexCount();
            var mesh=FrozenBlockGpu.uploadStatic(lifetime,batch);
            submitted+=(long)count*FrozenVertices.STRIDE;
            uploads++;
            return mesh;
        }finally{
            building=false;
            if(scratch!=null && scratch.building()){
                var partial=scratch.endOrDiscardIfEmpty();
                if(partial!=null)partial.release();
            }
        }
    }
}
