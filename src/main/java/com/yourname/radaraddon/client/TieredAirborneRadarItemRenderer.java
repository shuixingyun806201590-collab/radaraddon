package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.item.TieredAirborneRadarBlockItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

public final class TieredAirborneRadarItemRenderer extends BlockEntityWithoutLevelRenderer {
    public TieredAirborneRadarItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose,
                             MultiBufferSource buffers, int light, int overlay) {
        if (stack.getItem() instanceof TieredAirborneRadarBlockItem item) {
            TieredAirborneRadarModels.INSTANCE.render(item.hardware(), pose, buffers, light, Direction.NORTH);
        }
    }
}
