package com.yourname.radaraddon.antimissile.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.antimissile.SeaSparrowPortableantimissileEntity;
import com.yourname.radaraddon.fleet.client.SamModels;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** RIM-7 in flight: art mesh (nose -Y) on the arrow's heading, as HeavyBombRenderer; the bread trail particles stay. */
public class SeaSparrowRenderer extends EntityRenderer<SeaSparrowPortableantimissileEntity> {
    public SeaSparrowRenderer(EntityRendererProvider.Context c) { super(c); }

    @Override
    public ResourceLocation getTextureLocation(SeaSparrowPortableantimissileEntity e) { return SamModels.texture("rim7_sea_sparrow"); }

    @Override
    public void render(SeaSparrowPortableantimissileEntity e, float yaw, float pt, PoseStack p, MultiBufferSource b, int light) {
        p.pushPose();
        p.mulPose(Axis.YP.rotationDegrees(Mth.rotLerp(pt, e.yRotO, e.getYRot())));
        p.mulPose(Axis.XP.rotationDegrees(-90 - Mth.lerp(pt, e.xRotO, e.getXRot())));
        SamModels.raw("rim7_sea_sparrow", -1, null, p, b, light, OverlayTexture.NO_OVERLAY);
        p.popPose();
        super.render(e, yaw, pt, p, b, light);
    }
}
