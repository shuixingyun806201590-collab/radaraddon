package com.yourname.radaraddon.bread.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.bread.client.model.ModelLmur305;
import com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity;
import com.yourname.radaraddon.client.MunitionSmoothing;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;

public final class Lmur305Renderer extends EntityRenderer<Lmur305TvguidedtansheEntity> {
    public Lmur305Renderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(Lmur305TvguidedtansheEntity entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }

    @Override
    public void render(Lmur305TvguidedtansheEntity e, float yaw, float partial, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        pose.pushPose();
        // JSON nose is -Z. AbstractArrow yaw zero points along +Z, positive pitch climbs.
        pose.mulPose(Axis.YP.rotationDegrees(MunitionSmoothing.yaw(e, partial) + 180f));
        pose.mulPose(Axis.XP.rotationDegrees(MunitionSmoothing.pitch(e, partial)));
        ModelLmur305.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(e))),
                light, e.tickCount + partial);
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }
}
