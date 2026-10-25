package com.yourname.radaraddon.munitions.heavy.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.fleet.client.SamModels;
import com.yourname.radaraddon.munitions.heavy.HeavyBombItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Item icon: the bomb mesh laid diagonally and scaled to its length (FleetItemRenderer's ammo pose). */
public class HeavyBombItemRenderer extends BlockEntityWithoutLevelRenderer {
    private static HeavyBombItemRenderer instance;

    public static HeavyBombItemRenderer instance() {
        if (instance == null) instance = new HeavyBombItemRenderer();
        return instance;
    }

    private HeavyBombItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack s, ItemDisplayContext ctx, PoseStack p, MultiBufferSource b, int light, int overlay) {
        if (!(s.getItem() instanceof HeavyBombItem item)) return;
        float contextScale = ctx == ItemDisplayContext.GUI ? 1.18f : ctx == ItemDisplayContext.GROUND ? .65f : .9f;
        float scale = (float) (contextScale / (item.type.lengthM * .82));
        p.pushPose();
        p.translate(.5, .5, .5);
        p.mulPose(Axis.YP.rotationDegrees(-25));
        p.mulPose(Axis.ZP.rotationDegrees(55));
        p.scale(scale, scale, scale);
        SamModels.raw(item.type.id, -1, null, p, b, light, overlay);
        p.popPose();
    }
}
