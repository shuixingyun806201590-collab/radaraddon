package com.yourname.radaraddon.cannon.client;

import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.cannon.AircraftCannonBlockEntity;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import java.util.IdentityHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/** Local moving feed only. The body and all rigid parts stay shared by profile. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CannonBeltBuffer {
    private static final IdentityHashMap<AircraftCannonBlockEntity,CannonBeltBuffer> ACTIVE=new IdentityHashMap<>();
    private static final BufferBuilder BUILD=new BufferBuilder(196608);
    private static final Matrix4f MODEL_VIEW=new Matrix4f();
    private static final PoseStack LOCAL=new PoseStack();
    private final VertexBuffer buffer=new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
    private CannonBeltModel model;
    private float advance,quiver;
    private long sequence;
    private int light,rounds;
    private boolean visible;

    private CannonBeltBuffer() {}

    static void clear() {
        for (var entry:ACTIVE.values()) entry.buffer.close();
        ACTIVE.clear();
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            if (RenderSystem.isOnRenderThread()) CannonWorldMesh.clear();
            else RenderSystem.recordRenderCall(CannonWorldMesh::clear);
        }
    }

    @SubscribeEvent public static void chunkUnload(ChunkEvent.Unload event) {
        if (!(event.getChunk() instanceof LevelChunk chunk) || !chunk.getLevel().isClientSide()
                || (RenderSystem.isOnRenderThread() && ACTIVE.isEmpty())) return;
        for (var block:chunk.getBlockEntities().values()) {
            if (block instanceof AircraftCannonBlockEntity gun) {
                if (RenderSystem.isOnRenderThread()) release(gun);
                else RenderSystem.recordRenderCall(()->release(gun));
            }
        }
    }

    private static void release(AircraftCannonBlockEntity gun) {
        var old=ACTIVE.remove(gun);
        if (old!=null) old.buffer.close();
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        var level=Minecraft.getInstance().level;
        var it=ACTIVE.keySet().iterator();
        while (it.hasNext()) {
            var gun=it.next();
            if (gun.isRemoved() || gun.getLevel()!=level) {
                ACTIVE.get(gun).buffer.close();
                it.remove();
            }
        }
    }

    static boolean draw(CannonBeltModel model, AircraftCannonBlockEntity gun, MultiBufferSource source,
                        PoseStack pose, int light, int overlay, float advance, float quiver, long sequence) {
        // A shader pack may require the block entity ID, extended vertices or a shadow wrapper.
        // Keep that consumer and submit the decoded attributes through it, without bulk conversion.
        var mc=Minecraft.getInstance();
        if (!RenderSystem.isOnRenderThread() || mc.level==null || mc.level!=gun.getLevel() || gun.isRemoved()
                || source!=mc.renderBuffers().bufferSource() || overlay!=OverlayTexture.NO_OVERLAY
                || ShaderPipelineCompat.packInUse() || ShaderPipelineCompat.shadowPass()) return false;
        // Cylindrical fog splits transformed XZ/Y. Folding the mount into ModelView
        // would change that distance, so keep camera-relative vertices in the fog band.
        if (RenderSystem.getShaderFogShape()==FogShape.CYLINDER) {
            var m=pose.last().pose();
            float clear=RenderSystem.getShaderFogStart()-8;
            if (clear<=0 || m.m30()*m.m30()+m.m31()*m.m31()+m.m32()*m.m32()>=clear*clear) return false;
        }
        var entry=ACTIVE.get(gun);
        if (entry==null) {
            if (ACTIVE.size()>=256) return false;
            ACTIVE.put(gun,entry=new CannonBeltBuffer());
        }
        int rounds=gun.rounds();
        if (entry.model!=model || entry.light!=light || entry.rounds!=rounds || entry.sequence!=sequence
                || entry.advance!=advance || entry.quiver!=quiver) {
            BUILD.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.BLOCK);
            model.write(LOCAL,BUILD,light,overlay,rounds,advance,quiver,sequence);
            var batch=BUILD.endOrDiscardIfEmpty();
            if (batch!=null) {
                entry.buffer.bind();
                try { entry.buffer.upload(batch); }
                finally { VertexBuffer.unbind(); }
            }
            entry.visible=batch!=null;
            entry.model=model; entry.light=light; entry.rounds=rounds; entry.sequence=sequence;
            entry.advance=advance; entry.quiver=quiver;
        }
        if (!entry.visible) return true;
        var layer=RenderType.cutout();
        var previous=RenderSystem.getShader();
        layer.setupRenderState();
        try {
            MODEL_VIEW.set(RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
            entry.buffer.bind();
            entry.buffer.drawWithShader(MODEL_VIEW,RenderSystem.getProjectionMatrix(),RenderSystem.getShader());
        } finally {
            VertexBuffer.unbind();
            layer.clearRenderState();
            RenderSystem.setShader(()->previous);
        }
        return true;
    }
}
