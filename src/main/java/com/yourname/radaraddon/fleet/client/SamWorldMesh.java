package com.yourname.radaraddon.fleet.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.client.perf.FrozenBlockGpu;
import com.yourname.radaraddon.client.perf.FrozenVertices;
import java.util.IdentityHashMap;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Local space per articulated node. The full and simplified lists have distinct identities. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class SamWorldMesh {
    private static final IdentityHashMap<List<float[]>, FrozenBlockGpu> CACHE=new IdentityHashMap<>();
    private static final PoseStack.Pose IDENTITY=new PoseStack().last();
    private static BufferBuilder staging;
    private final MultiBufferSource source;
    private final RenderType layer;

    private SamWorldMesh(MultiBufferSource source,RenderType layer) {
        this.source=source;
        this.layer=layer;
    }

    static SamWorldMesh begin(MultiBufferSource source,VertexConsumer out,RenderType layer,int overlay) {
        if (!RenderSystem.isOnRenderThread() || overlay!=OverlayTexture.NO_OVERLAY ||
                !(out instanceof BufferBuilder) || layer.format()!=DefaultVertexFormat.NEW_ENTITY ||
                layer.mode()!=VertexFormat.Mode.QUADS || layer.format().getVertexSize()!=FrozenVertices.STRIDE ||
                ShaderPipelineCompat.packInUse() || ShaderPipelineCompat.shadowPass()) return null;
        var mc=Minecraft.getInstance();
        if (mc.level==null || source!=mc.renderBuffers().bufferSource() || FleetIconCache.baking()) return null;
        return new SamWorldMesh(source,layer);
    }

    boolean draw(List<float[]> quads,boolean[] flat,PoseStack.Pose pose,int light) {
        // A separate draw for tiny screws and caps costs more than appending them.
        if (quads.size()<64) return false;
        var gpu=CACHE.get(quads);
        if (gpu==null || !gpu.valid()) {
            if (!FrozenBlockGpu.available(quads.size()*4)) return false;
            if (staging==null) staging=new BufferBuilder(131072);
            staging.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
            SamMeshVertices.draw(quads,flat,IDENTITY,staging,0,OverlayTexture.NO_OVERLAY);
            gpu=FrozenBlockGpu.uploadStatic(CACHE,staging.end());
            CACHE.put(quads,gpu);
        }
        return gpu.draw(pose,source,light,layer);
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) reset();
    }

    static void reset() {
        if (!RenderSystem.isOnRenderThread()) {
            RenderSystem.recordRenderCall(SamWorldMesh::reset);
            return;
        }
        FrozenBlockGpu.releaseOwner(CACHE);
        CACHE.clear();
    }
}
