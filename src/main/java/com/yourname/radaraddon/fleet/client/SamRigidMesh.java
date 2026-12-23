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
import java.util.*;

/** Whole, unanimated art meshes only. The model-space stream includes the
 * authored rest transforms. Each submission uses the live pose and lighting. */
final class SamRigidMesh {
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disablePayloadMesh");
    private static final Map<String,SamRigidMesh> cache = new HashMap<>();
    private static BufferBuilder scratch;
    private static boolean baking;
    private static long nextBake;
    private final FrozenBlockGpu[] detail = new FrozenBlockGpu[2];
    private final RenderType layer;
    private final List<SamNode> nodes;

    private SamRigidMesh(String id,List<SamNode> model) {
        layer = RenderType.entityCutoutNoCull(SamModels.texture(id));
        nodes = model;
    }

    static void reset() { cache.clear(); nextBake=0; }

    static boolean draw(String id,List<SamNode> model,PoseStack pose,MultiBufferSource source,
                        int light,int overlay,boolean lod,boolean owned) {
        if (OFF || baking || !RenderSystem.isOnRenderThread() || overlay!=OverlayTexture.NO_OVERLAY
                || DefaultVertexFormat.NEW_ENTITY.getVertexSize()!=FrozenVertices.STRIDE
                || ShaderPipelineCompat.packInUse() || ShaderPipelineCompat.shadowPass()) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level==null || (owned ? !(source instanceof MultiBufferSource.BufferSource)
                : source!=mc.renderBuffers().bufferSource())) return false;
        SamRigidMesh mesh = cache.get(id);
        if (mesh==null || mesh.nodes!=model) {
            mesh = new SamRigidMesh(id,model);
            cache.put(id,mesh);
        }
        if (mesh.layer.format()!=DefaultVertexFormat.NEW_ENTITY || mesh.layer.mode()!=VertexFormat.Mode.QUADS)
            return false;
        int slot = lod ? 1 : 0;
        FrozenBlockGpu handle = mesh.detail[slot];
        if (handle==null || !handle.valid()) {
            long now=System.nanoTime();
            if ((nextBake!=0 && now-nextBake<0) || !FrozenBlockGpu.available(256)) return false;
            nextBake=now+50_000_000L;
            baking=true;
            try {
                if (scratch==null) scratch=new BufferBuilder(131072);
                var batch=build(model,scratch,lod);
                if (batch==null) return false;
                int count=batch.drawState().vertexCount();
                if (!FrozenBlockGpu.available(count)) {
                    batch.release();
                    nextBake=now+2_000_000_000L;
                    return false;
                }
                mesh.detail[slot]=handle=FrozenBlockGpu.uploadStatic(mesh,batch);
                RadarAddonMod.LOGGER.info("[SamRigidMesh] cached {} lod={} vertices={}",id,lod,count);
            } catch(RuntimeException ex) {
                nextBake=now+10_000_000_000L;
                RadarAddonMod.LOGGER.warn("[SamRigidMesh] using ordinary mesh for {}",id,ex);
                return false;
            } finally {
                baking=false;
                if (scratch!=null && scratch.building()) {
                    var partial=scratch.endOrDiscardIfEmpty();
                    if (partial!=null) partial.release();
                }
            }
        }
        return owned ? handle.drawOwned(pose.last(),(MultiBufferSource.BufferSource)source,light,mesh.layer)
                : handle.draw(pose.last(),source,light,mesh.layer);
    }

    static BufferBuilder.RenderedBuffer build(List<SamNode> model,BufferBuilder buffer,boolean lod) {
        var pose=new PoseStack();
        buffer.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
        for (SamNode node:model) node.draw(pose,buffer,0,OverlayTexture.NO_OVERLAY,-1,null,lod);
        return buffer.endOrDiscardIfEmpty();
    }
}
