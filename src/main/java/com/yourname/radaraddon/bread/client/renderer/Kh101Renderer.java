package com.yourname.radaraddon.bread.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;

public final class Kh101Renderer<T extends AbstractArrow & ItemSupplier> extends EntityRenderer<T> {
    private final ItemRenderer items;

    public Kh101Renderer(EntityRendererProvider.Context context) {
        super(context);
        items = context.getItemRenderer();
    }

    @Override
    public void render(T round, float yaw, float partial, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(Mth.rotLerp(partial, round.yRotO, round.getYRot())));
        pose.mulPose(Axis.XP.rotationDegrees(-Mth.lerp(partial, round.xRotO, round.getXRot())));
        items.renderStatic(round.getItem(), ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY,
                pose, buffers, round.level(), round.getId());
        pose.popPose();
        super.render(round, yaw, partial, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(T round) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
