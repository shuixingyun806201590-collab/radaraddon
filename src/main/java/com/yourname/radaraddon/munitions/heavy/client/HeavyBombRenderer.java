package com.yourname.radaraddon.munitions.heavy.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.fleet.client.SamModels;
import com.yourname.radaraddon.munitions.heavy.HeavyBombEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import com.yourname.radaraddon.client.MunitionSmoothing;

/**
 * Falling heavy bomb. AbstractArrow keeps yRot = atan2(vx, vz) and xRot = elevation; the mesh nose is -Y, so
 * XP(-90 - xRot) puts it on +Z pitched up by xRot and YP(yRot) turns it onto the velocity (as FleetMissileRenderer).
 */
public class HeavyBombRenderer extends EntityRenderer<HeavyBombEntity> {
    public HeavyBombRenderer(EntityRendererProvider.Context c) { super(c); }

    @Override
    public ResourceLocation getTextureLocation(HeavyBombEntity e) { return SamModels.texture(e.kind().id); }

    @Override
    public void render(HeavyBombEntity e, float yaw, float pt, PoseStack p, MultiBufferSource b, int light) {
        p.pushPose();
        p.mulPose(Axis.YP.rotationDegrees(MunitionSmoothing.yaw(e, pt)));
        p.mulPose(Axis.XP.rotationDegrees(-90 - MunitionSmoothing.pitch(e, pt)));
        SamModels.raw(e.kind().id, -1, e.kind().glide() ? new float[]{e.glideAge(pt)} : null, p, b, light, OverlayTexture.NO_OVERLAY);
        p.popPose();
        super.render(e, yaw, pt, p, b, light);
    }
}
