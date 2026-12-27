package com.yourname.radaraddon.campaign.soldier.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.campaign.soldier.SoldierSmokeCloud;
import com.yourname.radaraddon.campaign.soldier.SquadSmoke;
import com.yourname.radaraddon.client.LaserPodFlirEffects;
import com.yourname.radaraddon.client.ParticleWaterDepth;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.client.display.RcwsFeedCapture;
import com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer;
import com.yourname.radaraddon.weather.client.WeatherAtmosphere;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Volumetric-looking billows in world space, also drawn on low particle settings. */
public final class SoldierSmokeRenderer extends EntityRenderer<SoldierSmokeCloud> {
    private static final ResourceLocation TEXTURE = new ResourceLocation("radaraddon", "textures/entity/infantry_smoke.png");
    // entityNoOutline keeps the entity lightmap, fog, LEQUAL and alpha blending, but writes only colour.
    private static final RenderType SMOKE = RenderType.entityNoOutline(TEXTURE);
    private static final int MAX_CLOUDS = 128;
    private static BufferBuilder batch;
    private static int queued;
    private static boolean collecting;

    public static void beginFrame() {
        // A cancelled world render may not have reached the fog composite.
        if (batch != null && batch.building()) batch.end().release();
        queued = 0;
        collecting = true;
    }

    public static void drawAfterFog() {
        collecting = false;
        if (queued == 0) return;
        queued = 0;
        SMOKE.end(batch, RenderSystem.getVertexSorting());
    }

    public SoldierSmokeRenderer(EntityRendererProvider.Context context) { super(context); }
    @Override public ResourceLocation getTextureLocation(SoldierSmokeCloud cloud) { return TEXTURE; }
    @Override public void render(SoldierSmokeCloud cloud, float yaw, float partial, PoseStack pose,
                                 MultiBufferSource buffers, int light) {
        float age = cloud.age() + partial;
        if (age < 0 || age >= SquadSmoke.DURATION) return;
        boolean thermal = LaserPodFlirEffects.isFlirActive() || RcwsFeedCapture.thermalActive();
        float radius = 6 * Math.min(1, .25f + age/60);
        float density = Math.min(1, (SquadSmoke.DURATION - age)/40);
        // Keep the original camera-space vertices until the opaque scene has received its own fog.
        // Secondary views, shader packs and overflow use the same depth-safe vanilla material.
        VertexConsumer out;
        float brightness = 1;
        if (collecting && CumulusRenderer.active() && queued < MAX_CLOUDS
                && !ParticleWaterDepth.skipFrame() && !ShaderPipelineCompat.shadowPass()) {
            if (batch == null) batch = new BufferBuilder(16384);
            if (queued++ == 0) batch.begin(SMOKE.mode(), SMOKE.format());
            out = batch;
            brightness = WeatherAtmosphere.distant().brightness;
        } else {
            out = buffers.getBuffer(SMOKE);
        }
        double spin = cloud.getId() * 1.3 + age*.002;
        for (int i=0; i<27; i++) {
            double phase = spin + i * 2.39996;
            double drift = radius * (.16 + .53 * (i%9)/8.0);
            double y = radius * (.24 * (i/9 - 1) + .10 * Math.sin(i*7+age*.035));
            float scale = radius * (.63f + .08f*(float)Math.sin(i+age*.03));
            int shade = Math.round((193 + i%5*7) * brightness);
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
