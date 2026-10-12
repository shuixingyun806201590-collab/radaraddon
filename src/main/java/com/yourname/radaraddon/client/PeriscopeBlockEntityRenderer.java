package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.block.PeriscopeBlock;
import com.yourname.radaraddon.block.entity.PeriscopeBlockEntity;
import com.yourname.radaraddon.client.PeriscopeClientController;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * 可伸缩桅杆：底座用 JSON，本 BER 画伸出的镜筒与镜头头。
 */
public class PeriscopeBlockEntityRenderer implements BlockEntityRenderer<PeriscopeBlockEntity> {

    private static final ResourceLocation METAL = new ResourceLocation("radaraddon", "textures/block/periscope_metal.png");
    private static final ResourceLocation SIDE = new ResourceLocation("radaraddon", "textures/block/periscope_side.png");
    private static final ResourceLocation BRASS = new ResourceLocation("radaraddon", "textures/block/periscope_brass.png");
    private static final ResourceLocation LENS = new ResourceLocation("radaraddon", "textures/block/periscope_lens.png");

    /** 收回时镜筒从底座伸出的基础长度（格） */
    public static final float BASE_MAST = 0.55f;

    public PeriscopeBlockEntityRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(PeriscopeBlockEntity be, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof PeriscopeBlock)) return;

        float mast = be.getRenderMastHeight(partialTick);
        float tubeLen = BASE_MAST + mast;

        pose.pushPose();
        // 桅杆始终沿方块本地 +Y（船体上方）垂直升起；FACING 只影响底座朝向（blockstate y 旋转）
        pose.translate(0.5, 0.5, 0.5);
        pose.translate(0, -0.15, 0);

        float outerR = 0.14f;
        drawTube(pose, buffers.getBuffer(RenderType.entitySolid(SIDE)), light, 0f, tubeLen, outerR, 0.55f, 0.58f, 0.60f);

        if (mast > 0.05f) {
            float innerStart = BASE_MAST * 0.35f;
            float innerR = 0.11f;
            drawTube(pose, buffers.getBuffer(RenderType.entitySolid(METAL)), light,
                    innerStart, tubeLen, innerR, 0.42f, 0.44f, 0.46f);
        }

        pose.pushPose();
        pose.translate(0, tubeLen, 0);

        float headRel = 0f;
        BlockPos bePos = be.getBlockPos();
        if (PeriscopeClientController.isActive
                && PeriscopeClientController.activePeriscopePos != null
                && PeriscopeClientController.activePeriscopePos.equals(bePos)) {
            headRel = PeriscopeClientController.getYawOffset();
        } else {
            // BE 存相对 FACING 的水平偏移
            headRel = be.getLensYaw();
        }
        while (headRel > 180f) headRel -= 360f;
        while (headRel < -180f) headRel += 360f;
        if (Math.abs(headRel) > 0.05f) {
            pose.mulPose(Axis.YP.rotationDegrees(headRel));
        }

        drawBox(pose, buffers.getBuffer(RenderType.entitySolid(BRASS)), light,
                -0.18f, -0.02f, -0.18f, 0.18f, 0.12f, 0.18f, 0.72f, 0.58f, 0.32f);
        drawBox(pose, buffers.getBuffer(RenderType.entitySolid(LENS)), light,
                -0.12f, 0.12f, -0.12f, 0.12f, 0.16f, 0.12f, 0.35f, 0.55f, 0.75f);
        pose.popPose();

        pose.popPose();
    }

    private static void drawTube(PoseStack pose, VertexConsumer vc, int light,
                                 float y0, float y1, float r, float cr, float cg, float cb) {
        drawBox(pose, vc, light, -r, y0, -r, r, y1, r, cr, cg, cb);
    }

    private static void drawBox(PoseStack pose, VertexConsumer vc, int light,
                                float x0, float y0, float z0, float x1, float y1, float z1,
                                float cr, float cg, float cb) {
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        int overlay = OverlayTexture.NO_OVERLAY;
        // +Y
        quad(vc, m, n, light, overlay, cr, cg, cb, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, 0, 1, 0);
        // -Y
        quad(vc, m, n, light, overlay, cr * 0.7f, cg * 0.7f, cb * 0.7f, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, 0, -1, 0);
        // +Z
        quad(vc, m, n, light, overlay, cr, cg, cb, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1);
        // -Z
        quad(vc, m, n, light, overlay, cr, cg, cb, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0, 0, -1);
        // +X
        quad(vc, m, n, light, overlay, cr * 0.9f, cg * 0.9f, cb * 0.9f, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1, 0, 0);
        // -X
        quad(vc, m, n, light, overlay, cr * 0.9f, cg * 0.9f, cb * 0.9f, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, int light, int overlay,
                             float cr, float cg, float cb,
                             float x0, float y0, float z0,
                             float x1, float y1, float z1,
                             float x2, float y2, float z2,
                             float x3, float y3, float z3,
                             float nx, float ny, float nz) {
        vc.vertex(m, x0, y0, z0).color(cr, cg, cb, 1f).uv(0f, 0f).overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
        vc.vertex(m, x1, y1, z1).color(cr, cg, cb, 1f).uv(1f, 0f).overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
        vc.vertex(m, x2, y2, z2).color(cr, cg, cb, 1f).uv(1f, 1f).overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
        vc.vertex(m, x3, y3, z3).color(cr, cg, cb, 1f).uv(0f, 1f).overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
    }

    @Override
    public boolean shouldRenderOffScreen(PeriscopeBlockEntity be) {
        return be.getMastHeight() > 1f;
    }

    @Override
    public int getViewDistance() {
        return 256;
    }
}
