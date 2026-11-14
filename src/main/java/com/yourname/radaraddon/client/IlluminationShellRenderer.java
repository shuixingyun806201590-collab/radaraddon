package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.munitions.big_cannon.IlluminationShellProjectile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonProjectileRenderer;

/**
 * Soft flare: particle-heavy, small roundish core — no giant square billboards.
 */
public class IlluminationShellRenderer extends BigCannonProjectileRenderer<IlluminationShellProjectile> {

    private static final ResourceLocation FLARE = new ResourceLocation("minecraft", "textures/particle/generic_0.png");

    public IlluminationShellRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(IlluminationShellProjectile entity, float entityYaw, float partialTicks,
                       PoseStack pose, MultiBufferSource buffer, int packedLight) {
        if (entity.isDeployed()) {
            spawnClientFlareParticles(entity, partialTicks);
            renderFlareCore(entity, partialTicks, pose, buffer);
            return;
        }
        super.render(entity, entityYaw, partialTicks, pose, buffer, packedLight);
    }

    private void spawnClientFlareParticles(IlluminationShellProjectile entity, float partialTicks) {
        var level = entity.level();
        if (level == null) return;
        if (entity.lastFlareFxTick == entity.tickCount) return;
        entity.lastFlareFxTick = entity.tickCount;
        double x = Mth.lerp(partialTicks, entity.xo, entity.getX());
        double y = Mth.lerp(partialTicks, entity.yo, entity.getY());
        double z = Mth.lerp(partialTicks, entity.zo, entity.getZ());
        var rand = level.random;

        for (int i = 0; i < 4; i++) {
            double ox = (rand.nextDouble() - 0.5) * 5.0;
            double oy = (rand.nextDouble() - 0.5) * 5.0;
            double oz = (rand.nextDouble() - 0.5) * 5.0;
            level.addParticle(ParticleTypes.END_ROD, x + ox, y + oy, z + oz,
                    ox * 0.01, 0.03 + rand.nextDouble() * 0.04, oz * 0.01);
        }
        for (int i = 0; i < 2; i++) {
            level.addParticle(ParticleTypes.FLAME,
                    x + (rand.nextDouble() - 0.5) * 2.0,
                    y + (rand.nextDouble() - 0.5) * 2.0,
                    z + (rand.nextDouble() - 0.5) * 2.0,
                    0, 0.015, 0);
        }
        if ((entity.tickCount & 1) == 0) {
            level.addParticle(ParticleTypes.FIREWORK, x, y, z, 0, 0.04, 0);
        }
        if (entity.tickCount % 5 == 0) {
            level.addParticle(ParticleTypes.FLASH, x, y, z, 0, 0, 0);
        }
        if (entity.tickCount % 2 == 0) {
            level.addParticle(ParticleTypes.LAVA, x, y - 0.5, z, 0, -0.02, 0);
            level.addParticle(ParticleTypes.SMOKE, x, y - 1.0, z, 0, -0.05, 0);
        }
    }

    private void renderFlareCore(IlluminationShellProjectile entity, float partialTicks,
                                 PoseStack pose, MultiBufferSource buffer) {
        float pulse = 0.85f + 0.15f * Mth.sin((entity.tickCount + partialTicks) * 0.5f);
        int fullBright = 0xF000F0;

        pose.pushPose();
        pose.mulPose(Minecraft.getInstance().gameRenderer.getMainCamera().rotation());
        Matrix4f mat = pose.last().pose();
        VertexConsumer vc = LightOnlyLayer.buffer(buffer, RenderType.entityTranslucentEmissive(FLARE));
        // Compact bright core only (soft particle sprite, not a concrete square)
        softQuad(vc, mat, 1.8f * pulse, 1.0f, 0.98f, 0.75f, 0.95f, fullBright);
        softQuad(vc, mat, 3.6f * pulse, 1.0f, 0.85f, 0.35f, 0.45f, fullBright);
        softQuad(vc, mat, 5.5f * pulse, 1.0f, 0.65f, 0.15f, 0.18f, fullBright);
        pose.popPose();
    }

    private static void softQuad(VertexConsumer vc, Matrix4f mat, float half,
                                 float r, float g, float b, float a, int light) {
        float h = half;
        vc.vertex(mat, -h, -h, 0).color(r, g, b, a).uv(0, 1).overlayCoords(0, 10).uv2(light).normal(0, 0, 1).endVertex();
        vc.vertex(mat, h, -h, 0).color(r, g, b, a).uv(1, 1).overlayCoords(0, 10).uv2(light).normal(0, 0, 1).endVertex();
        vc.vertex(mat, h, h, 0).color(r, g, b, a).uv(1, 0).overlayCoords(0, 10).uv2(light).normal(0, 0, 1).endVertex();
        vc.vertex(mat, -h, h, 0).color(r, g, b, a).uv(0, 0).overlayCoords(0, 10).uv2(light).normal(0, 0, 1).endVertex();
    }

    @Override
    public boolean shouldRender(IlluminationShellProjectile entity, net.minecraft.client.renderer.culling.Frustum frustum,
                                double camX, double camY, double camZ) {
        if (entity.isDeployed()) {
            // ~400m 外仍可见照明弹特效（不依赖小碰撞箱的默认视距）
            Vec3 cam = new Vec3(camX, camY, camZ);
            return cam.distanceToSqr(entity.position()) < 400.0 * 400.0;
        }
        return super.shouldRender(entity, frustum, camX, camY, camZ);
    }
}
