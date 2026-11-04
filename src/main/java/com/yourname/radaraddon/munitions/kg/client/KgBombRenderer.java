package com.yourname.radaraddon.munitions.kg.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.fleet.client.SamModels;
import com.yourname.radaraddon.munitions.kg.KgBombtansheEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Falling KG bomb: the art mesh (nose -Y, lugs +Z) turned onto the arrow's velocity, as HeavyBombRenderer. */
public class KgBombRenderer extends EntityRenderer<KgBombtansheEntity> {
    public KgBombRenderer(EntityRendererProvider.Context c) { super(c); }

    @Override
    public ResourceLocation getTextureLocation(KgBombtansheEntity e) { return SamModels.texture(e.kind().id + "_bomb"); }

    @Override
    public void render(KgBombtansheEntity e, float yaw, float pt, PoseStack p, MultiBufferSource b, int light) {
        p.pushPose();
        p.mulPose(Axis.YP.rotationDegrees(Mth.rotLerp(pt, e.yRotO, e.getYRot())));
        p.mulPose(Axis.XP.rotationDegrees(-90 - Mth.lerp(pt, e.xRotO, e.getXRot())));
        if (e.compact()) p.scale(0.5f, 0.5f, 0.5f);
        SamModels.raw(e.kind().id + "_bomb", -1, null, p, b, light, OverlayTexture.NO_OVERLAY);
        p.popPose();
        super.render(e, yaw, pt, p, b, light);
    }
}
