package com.yourname.radaraddon.client.observer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.observer.replay.ReplayBlock;
import com.yourname.radaraddon.client.observer.replay.ReplayBody;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Bounded, incrementally baked meshes from recorded block states; never reads a live level. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ReplayMeshes implements AutoCloseable {
    public static final int BODY_BUDGET = 12;
    private static final long GPU_BUDGET = 64L * 1024 * 1024;
    private static int resourceGeneration;
    private static final java.util.Set<ReplayMeshes> LIVE=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    // BufferBuilder owns native storage without close in 1.20.1. Reuse a bounded render-thread pool.
    private static final Map<RenderType, BufferBuilder> BUILDERS = new LinkedHashMap<>();
    private static final Map<RenderType,Long> HIGH_WATER = new HashMap<>();
    private static long poolBytes;
    private static final long NATIVE_VERTEX_BUDGET = 24L*1024*1024;
    private final Map<RenderType,Long> written = new HashMap<>();
    private final Map<RenderType,ReplayMeshesConsumer> consumers = new HashMap<>();
    private final LinkedHashMap<Long, ReplayMeshesBody> cache = new LinkedHashMap<>();
    private final Map<String, BlockState> palette = new HashMap<>();
    private final PoseStack bakePose = new PoseStack();
    private ReplayBody building;
    private int cursor, skipped, generation = resourceGeneration;
    private long bytes;
    private long vertices;
    private long focusId=Long.MIN_VALUE;
    private boolean logged;

    public ReplayMeshes() { LIVE.add(this); }

    public void retainWanted(java.util.List<ReplayBody> wanted) {
        java.util.Set<Long> ids=new java.util.HashSet<>();
        for(ReplayBody body:wanted)if(body!=null)ids.add(body.id());
        bytes-=ReplayMeshesRetention.retain(cache,ids,ReplayMeshesBody::bytes,ReplayMeshesBody::close);
        if(building!=null&&!ids.contains(building.id()))cancelBuild();
        long nextFocus=wanted.isEmpty()?Long.MIN_VALUE:wanted.get(0).id();
        if(nextFocus!=focusId) {
            focusId=nextFocus;
            ReplayMeshesBody selected=cache.get(focusId);
            if(selected!=null&&selected.parts().isEmpty()&&selected.skipped()>0) {
                cache.remove(focusId);bytes-=selected.bytes();selected.close();
            }
        }
    }

    @SubscribeEvent public static void reload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resources ->
                RenderSystem.recordRenderCall(() -> {
                    for(ReplayMeshes meshes:new ArrayList<>(LIVE))meshes.close();
                    resourceGeneration++;
                }));
    }

    /** At most 256 cells and about 3 ms of work per call; one call per rendered frame. */
    public void advance(ReplayBody body) {
        if (generation != resourceGeneration) { close(); generation = resourceGeneration; }
        LIVE.add(this);
        if (body == null || cache.containsKey(body.id())) return;
        if (building == null || building.id() != body.id()) {
            cancelBuild(); building = body; cursor = skipped = 0; vertices = 0;
        }
        long deadline = System.nanoTime() + 3_000_000;
        int count = 0;
        MultiBufferSource source = type -> {
            // Fabulous' item sheet targets a live-world item FBO, absent on the title screen.
            // Keep the same translucent block atlas/material while drawing into the caller target.
            type=ReplayMeshesRenderTypes.standalone(type);
            BufferBuilder buffer = BUILDERS.get(type);
            if (buffer == null) {
                if (BUILDERS.size() >= 16) throw new IllegalStateException("Replay model has too many render layers");
                buffer = new BufferBuilder(131072); BUILDERS.put(type, buffer);
            }
            if (!buffer.building()) buffer.begin(type.mode(), type.format());
            ReplayMeshesConsumer consumer=consumers.get(type);
            if(consumer==null) { consumer=new ReplayMeshesConsumer(buffer,this,type);consumers.put(type,consumer); }
            return consumer;
        };
        while (cursor < body.blocks().size() && count++ < 256) {
            ReplayBlock cell = body.blocks().get(cursor++);
            bakePose.pushPose();
            bakePose.translate(body.originOffset().x()+cell.x(), body.originOffset().y()+cell.y(), body.originOffset().z()+cell.z());
            try {
                BlockState state = palette.get(cell.state());
                if (state == null) {
                    state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), TagParser.parseTag(cell.state()));
                    if(palette.size()>=4096)palette.clear();
                    palette.put(cell.state(), state);
                }
                // Dynamic block-entity renderers require a live world and are deliberately not invented.
                if (state.isAir() || state.getRenderShape() != RenderShape.MODEL) skipped++;
                else {
                    long before=vertices;
                    Minecraft.getInstance().getBlockRenderer().renderSingleBlock(
                            state, bakePose, source, 0xF000F0, OverlayTexture.NO_OVERLAY);
                    if(vertices==before)skipped++;
                }
            } catch (ReplayMeshesBudget limit) {
                skipped+=Math.max(1,body.blocks().size()-cursor+1);cursor=body.blocks().size();
            } catch (Exception failure) {
                skipped++;
                if (!logged) { logged = true; RadarAddonMod.LOGGER.warn("[ObserverReplay] recorded model unavailable", failure); }
            } finally { bakePose.popPose(); }
            if (System.nanoTime() >= deadline) break;
        }
        if (cursor == body.blocks().size()) finish();
    }

    void reserve(RenderType type) {
        long next=written.getOrDefault(type,0L)+type.format().getVertexSize();
        long high=HIGH_WATER.getOrDefault(type,0L),growth=Math.max(0,next-high);
        // Builders grow in coarse native chunks. A 24 MiB aggregate high-water cap plus at
        // most 16 growth chunks keeps the persistent pool bounded, not just the GPU uploads.
        if(poolBytes+growth>NATIVE_VERTEX_BUDGET)throw new ReplayMeshesBudget();
        if(growth>0) { HIGH_WATER.put(type,next);poolBytes+=growth; }
        written.put(type,next);
        vertices++;
    }

    private void finish() {
        ArrayList<ReplayMeshesPart> parts = new ArrayList<>();
        long builtBytes = 0;
        try {
            for (var entry : BUILDERS.entrySet()) {
                BufferBuilder builder = entry.getValue();
                if (!builder.building()) continue;
                BufferBuilder.RenderedBuffer rendered = builder.end();
                long size = (long) rendered.drawState().vertexCount() * entry.getKey().format().getVertexSize()
                        + (long) rendered.drawState().indexCount()*4;
                if (size == 0 || builtBytes + size > GPU_BUDGET) {
                    rendered.release();
                    if (size > 0) skipped++;
                    continue;
                }
                VertexBuffer gpu = new VertexBuffer(VertexBuffer.Usage.STATIC);
                try { gpu.bind(); gpu.upload(rendered); }
                catch (RuntimeException failure) { gpu.close(); throw failure; }
                finally { VertexBuffer.unbind(); }
                parts.add(new ReplayMeshesPart(entry.getKey(), gpu, size)); builtBytes += size;
            }
            if(building.id()==focusId && bytes+builtBytes>GPU_BUDGET) {
                for(Long key:new ArrayList<>(cache.keySet())) {
                    ReplayMeshesBody old=cache.get(key);bytes-=old.bytes();old.close();
                    cache.put(key,new ReplayMeshesBody(java.util.List.of(),1,0));
                    if(bytes+builtBytes<=GPU_BUDGET)break;
                }
            }
            if(bytes+builtBytes>GPU_BUDGET) {
                for(ReplayMeshesPart part:parts)part.close();parts.clear();builtBytes=0;skipped++;
            }
            cache.put(building.id(), new ReplayMeshesBody(java.util.List.copyOf(parts), skipped, builtBytes));
            bytes += builtBytes; building = null; written.clear();consumers.clear();
        } catch (RuntimeException failure) {
            for (ReplayMeshesPart part : parts) part.close();
            RadarAddonMod.LOGGER.warn("[ObserverReplay] mesh upload failed", failure);
            if (building != null) cache.put(building.id(), new ReplayMeshesBody(java.util.List.of(), 1, 0));
            cancelBuild();
        }
    }

    public boolean ready(long id) { return generation == resourceGeneration && cache.containsKey(id); }
    public boolean hasGeometry(long id) {
        ReplayMeshesBody body = cache.get(id); return body != null && !body.parts().isEmpty();
    }
    public String note(long id) {
        ReplayMeshesBody body = cache.get(id);
        if (body != null) return body.skipped() == 0 ? "" : body.parts().isEmpty()
                ? "模型/内存限制：仅显示轮廓" : "部分外观无法重建（" + body.skipped() + "）";
        if (building != null && building.id() == id) return "正在准备外观 " + cursor + "/" + building.blocks().size();
        return "外观未加载；轮廓仅表示尺寸";
    }
    public void draw(long id, Matrix4f viewModel, Matrix4f projection) {
        ReplayMeshesBody body = cache.get(id);
        if (body == null || generation != resourceGeneration) return;
        for (ReplayMeshesPart part : body.parts()) {
            try {
                part.type().setupRenderState();
                RenderSystem.enableDepthTest(); RenderSystem.depthMask(true);
                part.buffer().bind();
                if (RenderSystem.getShader() != null) part.buffer().drawWithShader(viewModel, projection, RenderSystem.getShader());
            } finally { VertexBuffer.unbind(); part.type().clearRenderState(); }
        }
    }
    private void cancelBuild() {
        for (BufferBuilder buffer : BUILDERS.values()) if (buffer.building()) buffer.end().release();
        building = null;
        written.clear();consumers.clear();
    }
    @Override public void close() {
        cancelBuild();
        for (ReplayMeshesBody body : cache.values()) body.close();
        cache.clear(); palette.clear(); bytes = 0;
        LIVE.remove(this);
    }
}
