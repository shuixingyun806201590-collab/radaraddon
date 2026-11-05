package com.yourname.radaraddon.client.backpack;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.RenderType;

/**
 * 胸甲层里画背负电台：挂在躯干骨骼上（蹲下、挥手时跟着躯干转）。盔甲层先把玩家模型的姿态拷进 {@code base}，
 * 这里只取它的 body。网格坐标是"脚底原点、Y 向上、方块单位"，躯干骨骼原点在脖子（离脚 1.5 格）、Y 向下、X 镜像，
 * 所以先 scale(-1,-1,1) 再下移 1.5。客户端渲染线程用，顶层类。
 */
public final class BackpackRadioArmorModel extends Model {
    private static final BackpackRadioArmorModel INSTANCE = new BackpackRadioArmorModel();
    /** 网格原点（脚底）到躯干骨骼原点（脖子）的高度，格。 */
    public static final float NECK = 1.5f;

    private HumanoidModel<?> base;

    private BackpackRadioArmorModel() {
        super(RenderType::armorCutoutNoCull);
    }

    /** 本次盔甲层传进来的玩家姿态模型。 */
    public static BackpackRadioArmorModel with(HumanoidModel<?> original) {
        INSTANCE.base = original;
        return INSTANCE;
    }

    @Override
    public void renderToBuffer(PoseStack pose, VertexConsumer vc, int light, int overlay,
                               float r, float g, float b, float a) {
        HumanoidModel<?> m = base;
        if (m == null || !m.body.visible) return;
        pose.pushPose();
        m.body.translateAndRotate(pose);
        pose.scale(-1f, -1f, 1f);
        pose.translate(0f, -NECK, 0f);
        BackpackRadioRender.draw(pose.last(), vc, light, overlay, r, g, b, a, false);
        pose.popPose();
    }
}
