package com.yourname.radaraddon.client.perf;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.RadarAddonMod;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Immutable cutout geometry only. A weak owner allows cleanup on the render thread. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class FrozenBlockGpu {
    private static final boolean OFF=Boolean.getBoolean("radaraddon.disableFrozenGpu");
    private static ShaderInstance shader;
    private static final ArrayList<FrozenBlockGpu> resident=new ArrayList<>();
    private static long bytes, nextCheck;
    private final WeakReference<Object> owner;
    private final VertexBuffer vbo;
    private final int size;
    private final ShaderInstance generation;

    @SubscribeEvent public static void register(RegisterShadersEvent event) {
        shader=null;
        if(OFF)return;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    new ResourceLocation("radaraddon","frozen_blocks"),DefaultVertexFormat.NEW_ENTITY), loaded -> shader=loaded);
        } catch(IOException | RuntimeException error) {
            RadarAddonMod.LOGGER.warn("[FrozenMesh] shader unavailable, using CPU batches",error);
        }
    }

    private FrozenBlockGpu(Object lifetime, int count, VertexBuffer vbo){
        owner=new WeakReference<>(lifetime);
        this.vbo=vbo;
        generation=shader;
        size=count*FrozenVertices.STRIDE;
    }

    public static void collect(boolean all){
        if(resident.isEmpty())return;
        long now=System.nanoTime();
        if(!all && now<nextCheck)return;
        nextCheck=now+2_000_000_000L;
        collect(all,null);
    }

    /** Retire just one mesh pool synchronously on unload, without waiting for a GC. */
    public static void releaseOwner(Object lifetime){
        collect(false,lifetime);
    }

    private static void collect(boolean all,Object lifetime){
        for(int i=resident.size()-1;i>=0;i--){
            var entry=resident.get(i);
            if(all || entry.generation!=shader || entry.owner.get()==lifetime){
                entry.vbo.close();
                bytes-=entry.size;
                resident.remove(i);
            }
        }
    }

    public static boolean available(int vertices){
        return shader!=null && !ClientCapacity.tight() && vertices>=256 && bytes+(long)vertices*FrozenVertices.STRIDE<=ClientCapacity.CACHE
                && shader.getUniform("LocalPose")!=null && shader.getUniform("LocalNormal")!=null
                && shader.getUniform("OutsideLight")!=null;
    }

    /** Takes ownership of batch, including release via VertexBuffer.upload. */
    public static FrozenBlockGpu upload(FrozenVertices vertices,BufferBuilder.RenderedBuffer batch){
        return uploadStatic(vertices,batch);
    }

    /** Render thread, already checked NEW_ENTITY cutout geometry. No CPU mirror required. */
    public static FrozenBlockGpu uploadStatic(Object lifetime,BufferBuilder.RenderedBuffer batch){
        int count=batch.drawState().vertexCount();
        VertexBuffer buffer=new VertexBuffer(VertexBuffer.Usage.STATIC);
        try{
            buffer.bind();
            buffer.upload(batch);
        }catch(RuntimeException e){
            buffer.close();
            throw e;
        }finally{VertexBuffer.unbind();}
        var handle=new FrozenBlockGpu(lifetime,count,buffer);
        bytes+=handle.size;
        resident.add(handle);
        return handle;
    }

    public boolean draw(PoseStack.Pose pose,MultiBufferSource source,int light){
        return draw(pose,source,light,Sheets.cutoutBlockSheet());
    }

    public boolean valid(){
        return generation==shader && !vbo.isInvalid();
    }

    public boolean draw(PoseStack.Pose pose,MultiBufferSource source,int light,RenderType layer){
        if(!valid() || source!=Minecraft.getInstance().renderBuffers().bufferSource())return false;
        return drawPrepared(pose,light,layer);
    }

    /** Only a renderer-owned immediate source may be explicitly flushed here. */
    public boolean drawOwned(PoseStack.Pose pose,MultiBufferSource.BufferSource owned,int light,RenderType layer){
        if(!valid() || owned == Minecraft.getInstance().renderBuffers().bufferSource())return false;
        owned.endBatch();
        return drawPrepared(pose,light,layer);
    }

    private boolean drawPrepared(PoseStack.Pose pose,int light,RenderType layer){
        var previous=RenderSystem.getShader();
        layer.setupRenderState();
        try{
            shader.getUniform("LocalPose").set(pose.pose());
            shader.getUniform("LocalNormal").set(pose.normal());
            shader.getUniform("OutsideLight").set(light&65535,light>>>16);
            vbo.bind();
            vbo.drawWithShader(RenderSystem.getModelViewMatrix(),RenderSystem.getProjectionMatrix(),shader);
            return true;
        }finally{
            VertexBuffer.unbind();
            layer.clearRenderState();
            RenderSystem.setShader(()->previous);
        }
    }
}
