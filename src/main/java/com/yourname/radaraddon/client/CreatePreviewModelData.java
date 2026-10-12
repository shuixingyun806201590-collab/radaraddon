package com.yourname.radaraddon.client;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;

import java.lang.reflect.Field;
import java.util.Locale;

/**
 * Create 预览：轴/齿轮的 {@code BracketedKineticBlockModel} 非 Virtual 时返回空面；
 * 龙门轴等 {@code ENTITYBLOCK_ANIMATED} 需强制走方块 baked model。
 */
public final class CreatePreviewModelData {

    private static final ModelData VIRTUAL_DATA;
    private static final ModelProperty<Boolean> VIRTUAL_PROPERTY;

    static {
        ModelData virtual = null;
        ModelProperty<Boolean> prop = null;
        try {
            Class<?> c = Class.forName("com.jozufozu.flywheel.core.model.ModelUtil");
            try {
                Object v = c.getField("VIRTUAL_DATA").get(null);
                if (v instanceof ModelData md) virtual = md;
            } catch (Throwable ignored) {
            }
            try {
                Object v = c.getField("VIRTUAL_PROPERTY").get(null);
                if (v instanceof ModelProperty<?> mp) {
                    @SuppressWarnings("unchecked")
                    ModelProperty<Boolean> cast = (ModelProperty<Boolean>) mp;
                    prop = cast;
                }
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
        if (virtual == null && prop != null) {
            virtual = ModelData.builder().with(prop, Boolean.TRUE).build();
        }
        VIRTUAL_DATA = virtual;
        VIRTUAL_PROPERTY = prop;
    }

    private CreatePreviewModelData() {}

    public static boolean isAvailable() {
        return VIRTUAL_DATA != null;
    }

    public static boolean isCreateBlock(BlockState state) {
        if (state == null || state.isAir()) return false;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id != null && "create".equals(id.getNamespace());
    }

    /** 轴/齿轮等：必须带 Flywheel virtual ModelData。 */
    public static boolean needsVirtualModelData(BlockState state) {
        if (!isCreateBlock(state)) return false;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (id == null) return false;
        String p = id.getPath().toLowerCase(Locale.ROOT);
        if (p.contains("gantry")) return false; // 走强制 baked，不靠 Bracketed 空面逻辑
        // Create 动能接口：轴/齿轮/变速箱等
        try {
            Class<?> irotate = Class.forName("com.simibubi.create.content.kinetics.base.IRotate");
            if (irotate.isInstance(state.getBlock())) return true;
        } catch (Throwable ignored) {
        }
        return p.equals("shaft")
                || p.equals("cogwheel")
                || p.equals("large_cogwheel")
                || p.contains("encased_shaft")
                || p.contains("encased_cogwheel")
                || p.contains("metal_girder_encased_shaft");
    }

    /** GUI 里不要走物品 BER，强制 baked 方块模型。 */
    public static boolean forceBakedModel(BlockState state) {
        if (!isCreateBlock(state)) return false;
        RenderShape shape = state.getRenderShape();
        return shape != RenderShape.MODEL && shape != RenderShape.INVISIBLE;
    }

    public static ModelData virtualData() {
        return VIRTUAL_DATA != null ? VIRTUAL_DATA : ModelData.EMPTY;
    }
}
