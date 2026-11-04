package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.aps.CiwsTracerBurst;
import com.yourname.radaraddon.block.entity.CiwsBlockEntity;
import com.yourname.radaraddon.client.model.CiwsTurretModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * 面包近防炮 Java 实体模型，作为方块实体渲染（含发光层 + 转管）。
 */
public class CiwsBlockEntityRenderer implements BlockEntityRenderer<CiwsBlockEntity> {

    private static final ResourceLocation TEXTURE =
            new ResourceLocation(RadarAddonMod.MOD_ID, "textures/entities/jin_fang_pao_shi_ti_.png");
    private static final ResourceLocation GLOW =
            new ResourceLocation(RadarAddonMod.MOD_ID, "textures/entities/jin_fang_pao_shi_ti_fa_guang_.png");

    /** Gun pivot in the block frame (as CiwsBlockEntity.muzzleWorld), barrel length, streak length and half width (blocks). */
    static final float PIVOT_X = 0.5f, PIVOT_Y = 1.5f, PIVOT_Z = 0.5f;
    static final double BARREL = 1.4, STREAK = 2.6, WIDTH = 0.045;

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
        renderRounds(be, partialTicks, poseStack, buffer);
    }

    /**
     * Fake CBC-autocannon-style rounds (not entities): CiwsTracerBurst state per gun, drawn in the gun's own block frame, so on a
     * VS hull the ship transform of this renderer places them (the old CRIT particles used block coordinates, i.e. the shipyard
     * on a ship). Glowing streaks on the block entity's own buffer; a short muzzle flash while rounds leave.
     */
    private static void renderRounds(CiwsBlockEntity be, float partialTicks, PoseStack poseStack, MultiBufferSource buffer) {
        if (be.getLevel() == null) return;
        if (be.clientTracers == null) {
            if (!be.firing()) return;
            be.clientTracers = new CiwsTracerBurst(be.getBlockPos().asLong() * 31 + 7);
        }
        CiwsTracerBurst burst = be.clientTracers;
        float yaw = be.yawRad(partialTicks), pitch = be.pitchRad(partialTicks);
        double bx = -Mth.sin(yaw) * Mth.cos(pitch), by = -Mth.sin(pitch), bz = Mth.cos(yaw) * Mth.cos(pitch);
        double now = be.getLevel().getGameTime() + partialTicks;
        burst.advance(now, be.firing(), bx, by, bz, be.clientTargetDist);
        if (burst.size() == 0 && !be.firing()) return;
        VertexConsumer vc = buffer.getBuffer(RenderType.lightning());
        poseStack.pushPose();
        poseStack.translate(PIVOT_X, PIVOT_Y, PIVOT_Z);
        Matrix4f m = poseStack.last().pose();
        for (int i = 0; i < burst.size(); i++) {
            double d = BARREL + burst.travelled(i, now);
            double len = Math.min(STREAK, Math.max(0.2, d - BARREL));
            double fx = burst.dirX(i), fy = burst.dirY(i), fz = burst.dirZ(i);
            // fade over the last blocks of flight so a round does not blink out at the target
            double left = burst.life(i) + BARREL - d;
            float a = (float) Math.max(0.0, Math.min(1.0, left / 6.0));
            streak(vc, m, fx, fy, fz, d - len, d, a);
        }
        if (be.firing() && burst.sinceShot(now) < 0.35) flash(vc, m, bx, by, bz, (float) (0.35 + 0.25 * ((now * 7.3) % 1.0)));
        poseStack.popPose();
    }

    /** Two crossed quads along the flight line from s0 to s1 (blocks from the pivot): hot head, cooling orange tail. */
    private static void streak(VertexConsumer vc, Matrix4f m, double fx, double fy, double fz, double s0, double s1, float alpha) {
        double ux, uy, uz;
        if (Math.abs(fy) < 0.9) { ux = fz; uy = 0; uz = -fx; } else { ux = 0; uy = -fz; uz = fy; }
        double ul = Math.sqrt(ux * ux + uy * uy + uz * uz);
        ux /= ul; uy /= ul; uz /= ul;
        double vx = fy * uz - fz * uy, vy = fz * ux - fx * uz, vz = fx * uy - fy * ux;
        float hx = (float) (fx * s1), hy = (float) (fy * s1), hz = (float) (fz * s1);
        float tx = (float) (fx * s0), ty = (float) (fy * s0), tz = (float) (fz * s0);
        for (int k = 0; k < 2; k++) {
            double px = (k == 0 ? ux : vx) * WIDTH, py = (k == 0 ? uy : vy) * WIDTH, pz = (k == 0 ? uz : vz) * WIDTH;
            float ax = (float) px, ay = (float) py, az = (float) pz;
            quad(vc, m, tx - ax, ty - ay, tz - az, tx + ax, ty + ay, tz + az, hx + ax, hy + ay, hz + az, hx - ax, hy - ay, hz - az,
                    1.0f, 0.42f, 0.08f, 0.0f, 1.0f, 0.86f, 0.5f, 0.9f * alpha);
        }
    }

    private static void flash(VertexConsumer vc, Matrix4f m, double bx, double by, double bz, float size) {
        float cx = (float) (bx * BARREL), cy = (float) (by * BARREL), cz = (float) (bz * BARREL);
        float[][] axes = {{size, 0, 0}, {0, size, 0}, {0, 0, size}};
        for (int i = 0; i < 3; i++) {
            float[] a = axes[i], b = axes[(i + 1) % 3];
            quad(vc, m, cx - a[0], cy - a[1], cz - a[2], cx - b[0], cy - b[1], cz - b[2], cx + a[0], cy + a[1], cz + a[2],
                    cx + b[0], cy + b[1], cz + b[2], 1.0f, 0.8f, 0.4f, 0.55f, 1.0f, 0.95f, 0.75f, 0.55f);
        }
    }

    private static void quad(VertexConsumer vc, Matrix4f m, float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3,
                             float r0, float g0, float b0, float a0, float r1, float g1, float b1, float a1) {
        vc.vertex(m, x0, y0, z0).color(r0, g0, b0, a0).endVertex();
        vc.vertex(m, x1, y1, z1).color(r0, g0, b0, a0).endVertex();
        vc.vertex(m, x2, y2, z2).color(r1, g1, b1, a1).endVertex();
        vc.vertex(m, x3, y3, z3).color(r1, g1, b1, a1).endVertex();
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
