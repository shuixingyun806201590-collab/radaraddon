package com.yourname.radaraddon.client.console;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.console.ConsolePartItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * 部件物品 3D 图标（PL-008 A3）：与面板上同一份 {@link ConsolePartMesh}（最高细节、默认状态、"通电"外观——灯灭、旋钮在 0），
 * 平放在一块 1 px 厚的 A+ 灰绿小底板上，部件法线朝上；显示变换在物品 JSON（{@code builtin/entity}，同方块的 gui/手持角度）。
 * 选 BEWLR 而不是 JSON 方块模型：圆柱 / 圆环 / 任意角度在 JSON 元素里做不出来（只允许 22.5° 档），两份几何也会漂。
 */
public final class ConsolePartItemRenderer extends BlockEntityWithoutLevelRenderer {

    private static ConsolePartItemRenderer instance;
    private static final int C_PLATE = 0xFF5F6B61;
    private final ConsoleMeshVertices out = new ConsoleMeshVertices();
    private static final java.util.Map<com.yourname.radaraddon.console.ConsolePartType, CompoundTag> DEFAULTS = new java.util.HashMap<>();

    public static ConsolePartItemRenderer instance() {
        if (instance == null) instance = new ConsolePartItemRenderer();
        return instance;
    }

    private ConsolePartItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext ctx, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!(stack.getItem() instanceof ConsolePartItem item)) return;
        ConsoleMeshVertices.refreshSprites();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS));
        float[] fit = iconFit(item.w, item.h);
        pose.pushPose();
        pose.translate(0.5, 0.25, 0.5);
        pose.mulPose(Axis.XP.rotationDegrees(-90f));
        pose.scale(fit[0], fit[0], fit[0]);
        pose.translate(-item.w * 0.5f, -item.h * 0.5f, 0f);
        ConsoleMesh m = new ConsoleMesh(out.begin(vc, pose.last(), light, overlay));
        iconCached(item.type, item.w, item.h, m, out);
        pose.popPose();
    }

    /** 图标缩放：最长边占 0.85 方块。 */
    static float[] iconFit(int w, int h) {
        return new float[]{0.85f / Math.max(w, h)};
    }

    /** 底板 + 部件（默认状态）。纯网格，离线预览 / 测试同用。 */
    public static void iconMesh(com.yourname.radaraddon.console.ConsolePartType type, int w, int h, ConsoleMesh m) {
        float t = ConsoleMesh.PX;
        m.box(-0.08f, -0.08f, -t, w + 0.08f, h + 0.08f, 0f, ConsolePartSprite.PAINT, ConsoleMesh.FULL, ConsoleMesh.FULL, C_PLATE, false, true);
        CompoundTag s = new CompoundTag();
        type.initState(s);
        ConsolePartMesh.build(type, w, h, s, 2, true, m);
    }

    /** 物品栏每帧都画：底板现算（6 面），部件走 {@link ConsolePartMeshCache}。 */
    static void iconCached(com.yourname.radaraddon.console.ConsolePartType type, int w, int h, ConsoleMesh m, ConsoleMeshSink out) {
        float t = ConsoleMesh.PX;
        m.box(-0.08f, -0.08f, -t, w + 0.08f, h + 0.08f, 0f, ConsolePartSprite.PAINT, ConsoleMesh.FULL, ConsoleMesh.FULL, C_PLATE, false, true);
        CompoundTag s = DEFAULTS.computeIfAbsent(type, k -> {
            CompoundTag d = new CompoundTag();
            k.initState(d);
            return d;
        });
        ConsolePartMeshCache.draw(type, w, h, s, 2, true, out);
    }
}
