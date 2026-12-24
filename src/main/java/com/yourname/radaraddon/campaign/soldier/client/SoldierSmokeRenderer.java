package com.yourname.radaraddon.campaign.soldier.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.campaign.soldier.SoldierSmokeCloud;
import com.yourname.radaraddon.campaign.soldier.SquadSmoke;
import com.yourname.radaraddon.client.LaserPodFlirEffects;
import com.yourname.radaraddon.client.display.RcwsFeedCapture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Volumetric-looking billows in world space, also drawn on low particle settings. */
public final class SoldierSmokeRenderer extends EntityRenderer<SoldierSmokeCloud> {
    private static final ResourceLocation TEXTURE = new ResourceLocation("radaraddon", "textures/entity/infantry_smoke.png");
    public SoldierSmokeRenderer(EntityRendererProvider.Context context) { super(context); }
    @Override public ResourceLocation getTextureLocation(SoldierSmokeCloud cloud) { return TEXTURE; }
    @Override public void render(SoldierSmokeCloud cloud, float yaw, float partial, PoseStack pose,
                                 MultiBufferSource buffers, int light) {
        float age = cloud.age() + partial;
        if (age < 0 || age >= SquadSmoke.DURATION) return;
        boolean thermal = LaserPodFlirEffects.isFlirActive() || RcwsFeedCapture.thermalActive();
        float radius = 6 * Math.min(1, .25f + age/60);
        float density = Math.min(1, (SquadSmoke.DURATION - age)/40);
        var out = buffers.getBuffer(RenderType.entityTranslucent(TEXTURE));
        double spin = cloud.getId() * 1.3 + age*.002;
        for (int i=0; i<27; i++) {
            double phase = spin + i * 2.39996;
            double drift = radius * (.16 + .53 * (i%9)/8.0);
            double y = radius * (.24 * (i/9 - 1) + .10 * Math.sin(i*7+age*.035));
            float scale = radius * (.63f + .08f*(float)Math.sin(i+age*.03));
            int shade = 193 + i%5*7;
            int alpha = (int)((thermal ? 13 : 176)*density);
            pose.pushPose();
            pose.translate(Math.cos(phase)*drift, y, Math.sin(phase)*drift);
            pose.mulPose(entityRenderDispatcher.cameraOrientation());
            pose.scale(scale, scale, scale);
            vertex(out, pose.last(), -1, -1, 0, 1, shade, alpha, light);
            vertex(out, pose.last(),  1, -1, 1, 1, shade, alpha, light);
            vertex(out, pose.last(),  1,  1, 1, 0, shade, alpha, light);
            vertex(out, pose.last(), -1,  1, 0, 0, shade, alpha, light);
            pose.popPose();
        }
    }
    private static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float u, float v,
                               int shade, int alpha, int light) {
        out.vertex(pose.pose(), x, y, 0).color(shade,shade+2,shade+3,alpha).uv(u,v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(pose.normal(),0,0,1).endVertex();
    }
}
