package com.yourname.radaraddon.client.observer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.client.CopycatPreviewModelData;
import com.yourname.radaraddon.client.CreatePreviewModelData;
import com.yourname.radaraddon.client.observer.replay.ReplayAppearanceCapture;
import com.yourname.radaraddon.client.observer.replay.ReplayBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.TagParser;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;

import java.util.LinkedHashMap;
import java.util.Map;

/** Offline baked models only. No world, block-entity renderer, item inventory, or ticker is created. */
public final class ReplayAppearanceRenderer {
    private ReplayAppearanceRenderer() {}

    public static boolean renderable(BlockState state) {
        return !state.isAir() && (state.getRenderShape() == RenderShape.MODEL || CreatePreviewModelData.forceBakedModel(state));
    }

    public static boolean approximate(BlockState state, ReplayBlock cell) {
        return ReplayAppearanceCapture.isCopycat(state) && cell.materials().isEmpty();
    }

    /** Returns true if missing recorded/installed materials required a default visual shell. */
    public static boolean render(BlockState state, ReplayBlock cell, PoseStack pose, MultiBufferSource source,
                                 Map<String, BlockState> palette) throws Exception {
        ModelData data = ModelData.EMPTY;
        boolean approximate = approximate(state, cell);
        if (ReplayAppearanceCapture.isCopycat(state)) {
            Map<String, BlockState> materials = new LinkedHashMap<>();
            for (var part : cell.materials().entrySet()) {
                BlockState material = palette.get(part.getValue());
                if (material == null) {
                    material = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), TagParser.parseTag(part.getValue()));
                    if (palette.size() >= 4096) palette.clear();
                    palette.put(part.getValue(), material);
                }
                if (!material.isAir()) materials.put(part.getKey(), material);
                else approximate = true;
            }
            data = CopycatPreviewModelData.forCopycat(state, materials);
        } else if (CreatePreviewModelData.needsVirtualModelData(state)) data = CreatePreviewModelData.virtualData();

        var dispatcher = Minecraft.getInstance().getBlockRenderer();
        if (!CreatePreviewModelData.forceBakedModel(state)) {
            dispatcher.renderSingleBlock(state, pose, source, 0xF000F0, OverlayTexture.NO_OVERLAY, data, null);
            return approximate;
        }
        // Create animated-shape blocks (e.g. gantry shafts) have a useful static baked model.
        // Never invoke their inventory/BE renderers, which require a live level.
        var model = dispatcher.getBlockModel(state);
        var types = model.getRenderTypes(state, RandomSource.create(42L), data);
        if (types == null || types.isEmpty()) {
            RenderType fallback = ItemBlockRenderTypes.getChunkRenderType(state);
            dispatcher.getModelRenderer().renderModel(pose.last(), source.getBuffer(fallback), state, model,
                    1, 1, 1, 0xF000F0, OverlayTexture.NO_OVERLAY, data, fallback);
        } else for (RenderType type : types) {
            dispatcher.getModelRenderer().renderModel(pose.last(), source.getBuffer(type), state, model,
                    1, 1, 1, 0xF000F0, OverlayTexture.NO_OVERLAY, data, type);
        }
        return approximate;
    }
}
