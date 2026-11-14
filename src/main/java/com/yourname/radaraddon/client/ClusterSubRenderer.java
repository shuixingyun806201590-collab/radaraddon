package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.munitions.big_cannon.ClusterSubProjectile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;

/**
 * Visible submunition: small block + smoke trail.
 */
public class ClusterSubRenderer extends EntityRenderer<ClusterSubProjectile> {

    private static final ResourceLocation WHITE = new ResourceLocation("minecraft", "textures/block/white_concrete.png");

    public ClusterSubRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.15f;
    }

    @Override
    public ResourceLocation getTextureLocation(ClusterSubProjectile entity) {
        return WHITE;
    }

    @Override
    public void render(ClusterSubProjectile entity, float entityYaw, float partialTicks,
                       PoseStack pose, MultiBufferSource buffer, int packedLight) {
        pose.pushPose();
        pose.translate(-0.12, 0.0, -0.12);
        pose.scale(0.35f, 0.35f, 0.35f);
        BlockState state = Blocks.TNT.defaultBlockState();
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(
                state, pose, buffer, packedLight, OverlayTexture.NO_OVERLAY);
        pose.popPose();

        // Client trail
        if (entity.tickCount % 2 == 0) {
            entity.level().addParticle(ParticleTypes.SMOKE, entity.getX(), entity.getY(), entity.getZ(), 0, 0, 0);
        }

        // Tiny bright marker so they stay readable at range
        pose.pushPose();
        pose.mulPose(Minecraft.getInstance().gameRenderer.getMainCamera().rotation());
        Matrix4f mat = pose.last().pose();
        VertexConsumer vc = LightOnlyLayer.buffer(buffer, RenderType.entityTranslucentEmissive(
                new ResourceLocation("minecraft", "textures/particle/glow.png")));
        float h = 0.35f;
        int light = 0xF000F0;
        vc.vertex(mat, -h, -h, 0).color(1f, 0.45f, 0.1f, 0.85f).uv(0, 1).overlayCoords(0, 10).uv2(light).normal(0, 0, 1).endVertex();
        vc.vertex(mat, h, -h, 0).color(1f, 0.45f, 0.1f, 0.85f).uv(1, 1).overlayCoords(0, 10).uv2(light).normal(0, 0, 1).endVertex();
        vc.vertex(mat, h, h, 0).color(1f, 0.45f, 0.1f, 0.85f).uv(1, 0).overlayCoords(0, 10).uv2(light).normal(0, 0, 1).endVertex();
        vc.vertex(mat, -h, h, 0).color(1f, 0.45f, 0.1f, 0.85f).uv(0, 0).overlayCoords(0, 10).uv2(light).normal(0, 0, 1).endVertex();
        pose.popPose();

        super.render(entity, entityYaw, partialTicks, pose, buffer, packedLight);
    }
}
