package com.yourname.radaraddon.vehicle.building.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.vehicle.building.FallingStructureEntity;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.RenderShape;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Matrix4f;

/** Immutable snapshot in pivot-local coordinates. Only transparent material needs a second pass. */
final class StructureMesh {
    private static final Direction[] SIDES = Direction.values();
    private static final BufferBuilder SOLID = new BufferBuilder(32768), GLASS = new BufferBuilder(4096);
    private VertexBuffer solid, glass;

    StructureMesh(FallingStructureEntity e, int fallback) {
        SOLID.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        GLASS.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        try {
            bake(e, fallback);
            solid = upload(SOLID);
            glass = upload(GLASS);
        } catch (RuntimeException ex) {
            close();
            throw ex;
        } finally {
            VertexBuffer.unbind();
            discard(SOLID);
            discard(GLASS);
        }
    }

    private static void discard(BufferBuilder builder) {
        if (builder.building()) {
            var data = builder.endOrDiscardIfEmpty();
            if (data != null) data.release();
        }
    }

    private static void bake(FallingStructureEntity e, int fallback) {
        var mc = Minecraft.getInstance();
        var level = e.level();
        var index = new Long2IntOpenHashMap(e.cellCount());
        index.defaultReturnValue(-1);
        for (int i = 0; i < e.cellCount(); i++)
            index.put(BlockPos.asLong(e.relX(i), e.relY(i), e.relZ(i)), i);
        RandomSource random = RandomSource.create(0);
        var pose = new PoseStack().last();
        for (int i = 0; i < e.cellCount(); i++) {
            var state = e.state(i);
            if (state.getRenderShape() != RenderShape.MODEL) continue;
            int x = e.relX(i), y = e.relY(i), z = e.relZ(i);
            var pos = e.origin().offset(x,y,z);
            boolean loaded = level.hasChunkAt(pos);
            int light = loaded ? LevelRenderer.getLightColor(level, pos) : fallback;
            long seed = state.getSeed(pos);
            var model = mc.getBlockRenderer().getBlockModel(state);
            pose.pose().translation((float)(x-e.pivotX()), (float)(y-e.pivotY()), (float)(z-e.pivotZ()));
            random.setSeed(seed);
            for (var type : model.getRenderTypes(state, random, ModelData.EMPTY)) {
                var out = type == RenderType.translucent() ? GLASS : SOLID;
                for (int f = 0; f <= SIDES.length; f++) {
                    Direction side = f == SIDES.length ? null : SIDES[f];
                    if (side != null) {
                        int near = index.get(BlockPos.asLong(x+side.getStepX(), y+side.getStepY(), z+side.getStepZ()));
                        if (near >= 0 && (e.state(near).isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)
                                || state.skipRendering(e.state(near),side))) continue;
                    }
                    random.setSeed(seed);
                    for (var quad : model.getQuads(state, side, random, ModelData.EMPTY, type)) {
                        int rgb = quad.isTinted() && loaded ? mc.getBlockColors().getColor(state,level,pos,quad.getTintIndex()) : -1;
                        out.putBulkData(pose,quad, (rgb>>16&255)/255f, (rgb>>8&255)/255f, (rgb&255)/255f,
                                light, OverlayTexture.NO_OVERLAY);
                    }
                }
            }
        }
    }

    private static VertexBuffer upload(BufferBuilder builder) {
        var data = builder.endOrDiscardIfEmpty();
        if (data == null) return null;
        var buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        try {
            buffer.bind();
            buffer.upload(data);
            return buffer;
        } catch (RuntimeException ex) {
            buffer.close();
            throw ex;
        }
    }

    void draw(Matrix4f view) {
        if (solid != null) draw(solid, RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS), view);
        if (glass != null) draw(glass, RenderType.entityTranslucent(InventoryMenu.BLOCK_ATLAS), view);
    }

    private static void draw(VertexBuffer buffer, RenderType layer, Matrix4f view) {
        layer.setupRenderState();
        try {
            buffer.bind();
            buffer.drawWithShader(view, RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
        } finally {
            VertexBuffer.unbind();
            layer.clearRenderState();
        }
    }

    void close() {
        if (solid != null) solid.close();
        if (glass != null) glass.close();
    }
}
