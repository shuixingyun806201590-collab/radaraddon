package com.yourname.radaraddon.client.backpack;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** 背负电台的物品图标 / 手持 / 掉落物：直接画同一份网格（不画鞭状天线），面板朝外的四分之三视角。顶层类。 */
public final class BackpackRadioItemRenderer extends BlockEntityWithoutLevelRenderer {
    private static BackpackRadioItemRenderer instance;

    public static BackpackRadioItemRenderer instance() {
        if (instance == null) instance = new BackpackRadioItemRenderer();
        return instance;
    }

    private BackpackRadioItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext ctx, PoseStack p, MultiBufferSource buffers, int light, int overlay) {
        BackpackRadioMesh m = BackpackRadioRender.mesh();
        if (m == null) return;
        float s = switch (ctx) {
            case GUI -> 1.0f;
            case GROUND -> 0.6f;
            case FIXED -> 0.95f;
            case HEAD -> 0.8f;
            default -> 0.75f;
        };
        p.pushPose();
        p.translate(0.5, 0.5, 0.5);
        if (ctx == ItemDisplayContext.GUI || ctx == ItemDisplayContext.FIXED) {
            p.mulPose(Axis.XP.rotationDegrees(18));
            p.mulPose(Axis.YP.rotationDegrees(-32));
        } else {
            p.mulPose(Axis.YP.rotationDegrees(-90));
        }
        p.scale(s, s, s);
        // 去掉鞭状天线后网格（含肩带）在这个视角下的包围盒中心对到格子中心；GUI 投影落在 0.07..0.93（离线测过）
        p.translate(-0.03f, -1.19f, -0.16f);
        BackpackRadioRender.draw(p.last(), buffers.getBuffer(RenderType.entityCutoutNoCull(BackpackRadioRender.TEXTURE)),
                light, overlay, 1f, 1f, 1f, 1f, true);
        p.popPose();
    }
}
