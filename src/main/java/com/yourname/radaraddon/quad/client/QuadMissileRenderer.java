package com.yourname.radaraddon.quad.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.quad.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

public final class QuadMissileRenderer extends EntityRenderer<QuadMissileEntity> {
    public QuadMissileRenderer(EntityRendererProvider.Context ctx) { super(ctx); }
    @Override public ResourceLocation getTextureLocation(QuadMissileEntity missile) { return TextureAtlas.LOCATION_BLOCKS; }
    @Override public boolean shouldRender(QuadMissileEntity missile, Frustum frustum, double x, double y, double z) {
        return missile.shouldRenderAtSqrDistance(missile.distanceToSqr(x, y, z)) &&
                frustum.isVisible(missile.getBoundingBox().inflate(missile.segmentCount() * .5 + 1)
                        .expandTowards(missile.xo - missile.getX(), missile.yo - missile.getY(), missile.zo - missile.getZ()));
    }
    @Override public void render(QuadMissileEntity missile, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(Mth.rotLerp(partial, missile.yRotO, missile.getYRot())));
        pose.mulPose(Axis.XP.rotationDegrees(-Mth.rotLerp(partial, missile.xRotO, missile.getXRot())));
        pose.translate(-.5, -.5, -missile.segmentCount() * .5);
        float angle = missile.wingAngle(partial);
        for (byte code : missile.layout()) {
            QuadPart part = QuadPart.fromLayout(code);
            if (part != null) QuadModels.render(part, angle, pose, buffers, light, OverlayTexture.NO_OVERLAY);
            pose.translate(0, 0, 1);
        }
        pose.popPose();
        super.render(missile, yaw, partial, pose, buffers, light);
    }
}
