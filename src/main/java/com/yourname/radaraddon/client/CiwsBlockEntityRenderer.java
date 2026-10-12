package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.CiwsBlockEntity;
import com.yourname.radaraddon.client.model.CiwsTurretModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 面包近防炮 Java 实体模型，作为方块实体渲染（含发光层 + 转管）。
 */
public class CiwsBlockEntityRenderer implements BlockEntityRenderer<CiwsBlockEntity> {

    private static final ResourceLocation TEXTURE =
            new ResourceLocation(RadarAddonMod.MOD_ID, "textures/entities/jin_fang_pao_shi_ti_.png");
    private static final ResourceLocation GLOW =
            new ResourceLocation(RadarAddonMod.MOD_ID, "textures/entities/jin_fang_pao_shi_ti_fa_guang_.png");

    private final CiwsTurretModel model;

    public CiwsBlockEntityRenderer(BlockEntityRendererProvider.Context ctx) {
        this.model = new CiwsTurretModel(ctx.bakeLayer(CiwsTurretModel.LAYER_LOCATION));
    }

    @Override
    public void render(CiwsBlockEntity be, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        if (be.getLevel() == null || be.isRemoved()) return;
        poseStack.pushPose();
        poseStack.translate(0.5, 0.0, 0.5);
        poseStack.scale(-1.0F, -1.0F, 1.0F);
        poseStack.translate(0.0, -1.501, 0.0);
        float facing = CiwsBlockEntity.restYaw(be.getBlockState()) * Mth.DEG_TO_RAD;
        model.setupAnim(be.yawRad(partialTicks), be.pitchRad(partialTicks), be.firing(),
                be.fireAge(partialTicks), facing);
        VertexConsumer solid = buffer.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        model.renderToBuffer(poseStack, solid, packedLight, OverlayTexture.NO_OVERLAY, 1f, 1f, 1f, 1f);
        VertexConsumer glow = buffer.getBuffer(RenderType.eyes(GLOW));
        model.renderToBuffer(poseStack, glow, packedLight, OverlayTexture.NO_OVERLAY, 1f, 1f, 1f, 1f);
        poseStack.popPose();
        spawnClientTracers(be, partialTicks);
    }

    private static void spawnClientTracers(CiwsBlockEntity be, float partialTicks) {
        if (!be.firing() || be.getLevel() == null) return;
        long t = be.getLevel().getGameTime();
        if (t == be.lastClientTracerGameTime) return;
        be.lastClientTracerGameTime = t;
        float yaw = be.yawRad(partialTicks);
        float pitch = be.pitchRad(partialTicks);
        double lx = -Mth.sin(yaw) * Mth.cos(pitch);
        double ly = -Mth.sin(pitch);
        double lz = Mth.cos(yaw) * Mth.cos(pitch);
        Vec3 muzzle = Vec3.atCenterOf(be.getBlockPos()).add(0, 1.35, 0);
        for (int i = 1; i <= 3; i++) {
            be.getLevel().addParticle(ParticleTypes.CRIT,
                    muzzle.x + lx * i * 2.4,
                    muzzle.y + ly * i * 2.4,
                    muzzle.z + lz * i * 2.4,
                    0, 0, 0);
        }
    }

    @Override
    public boolean shouldRenderOffScreen(CiwsBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}
