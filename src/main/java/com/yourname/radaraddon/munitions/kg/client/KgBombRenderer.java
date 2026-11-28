package com.yourname.radaraddon.munitions.kg.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.fleet.client.SamModels;
import com.yourname.radaraddon.munitions.kg.KgBombRegistry;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import com.yourname.radaraddon.client.MunitionSmoothing;

/** Falling KG bomb: the art mesh (nose -Y, lugs +Z) turned onto the arrow's velocity, as HeavyBombRenderer. */
public class KgBombRenderer extends EntityRenderer<AbstractArrow> {
    public KgBombRenderer(EntityRendererProvider.Context c) { super(c); }

    @Override
    public ResourceLocation getTextureLocation(AbstractArrow e) { return SamModels.texture(KgBombRegistry.typeOf(e.getType()).id + "_bomb"); }

    @Override
    public void render(AbstractArrow e, float yaw, float pt, PoseStack p, MultiBufferSource b, int light) {
        p.pushPose();
        p.mulPose(Axis.YP.rotationDegrees(MunitionSmoothing.yaw(e, pt)));
        p.mulPose(Axis.XP.rotationDegrees(-90 - MunitionSmoothing.pitch(e, pt)));
        if (KgBombRegistry.isCompact(e.getType())) p.scale(0.5f, 0.5f, 0.5f);
        SamModels.raw(KgBombRegistry.typeOf(e.getType()).id + "_bomb", -1, null, p, b, light, OverlayTexture.NO_OVERLAY);
        p.popPose();
        super.render(e, yaw, pt, p, b, light);
    }
}
