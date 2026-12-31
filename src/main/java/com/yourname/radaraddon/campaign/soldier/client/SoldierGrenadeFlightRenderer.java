package com.yourname.radaraddon.campaign.soldier.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.campaign.soldier.SoldierGrenadeEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;

/** A world-space tumbling model. Stop the rotation on landing instead of always facing the camera. */
public final class SoldierGrenadeFlightRenderer extends EntityRenderer<SoldierGrenadeEntity> {
    public SoldierGrenadeFlightRenderer(EntityRendererProvider.Context context) { super(context); }
    @Override public ResourceLocation getTextureLocation(SoldierGrenadeEntity entity) { return InventoryMenu.BLOCK_ATLAS; }
    @Override public void render(SoldierGrenadeEntity grenade, float yaw, float partial, PoseStack pose,
                                 MultiBufferSource buffers, int light) {
        var speed = grenade.getDeltaMovement();
        boolean resting = grenade.attached() || speed.lengthSqr() < .0064;
        pose.pushPose();
        var at = grenade.surface(partial);
        if (at != null) {
            var offset = at.subtract(grenade.getPosition(partial));
            pose.translate(offset.x, offset.y, offset.z);
        } else if (resting && !grenade.attached()) pose.translate(0, .08, 0);
        pose.mulPose(Axis.YP.rotationDegrees(resting ? grenade.getId()*31f
                : (float)Math.toDegrees(Math.atan2(speed.x,speed.z))));
        pose.mulPose(Axis.XP.rotationDegrees(resting ? 90 : (grenade.tickCount + partial) * 23));
        float scale=grenade.bundle()?.68f:.5f;
        pose.scale(scale,scale,scale);
        Minecraft.getInstance().getItemRenderer().renderStatic(grenade.getItem(), ItemDisplayContext.NONE,
                light, OverlayTexture.NO_OVERLAY, pose, buffers, grenade.level(), grenade.getId());
        pose.popPose();
    }
}
