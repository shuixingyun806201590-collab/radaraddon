package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.carrier.CarrierConfig;
import com.yourname.radaraddon.carrier.CarrierGhostPlane;
import com.yourname.radaraddon.compat.ia.IaBbModelBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * 世界空间绘制幽灵机（~800 格）。LOD：近距 BBModel，远距 Fallback；同帧全模上限。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CarrierVisualRenderer {

    private CarrierVisualRenderer() {}

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        if (CarrierClientGhosts.count() == 0) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        Vec3 cam = event.getCamera().getPosition();
        double rangeSq = CarrierClientGhosts.viewRangeSq();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        float pt = event.getPartialTick();

        boolean ia = IaBbModelBridge.isReady();
        int fullDrawn = 0;
        double midSq = CarrierConfig.RENDER_LOD_MID * CarrierConfig.RENDER_LOD_MID;
        double farSq = CarrierConfig.RENDER_LOD_FAR * CarrierConfig.RENDER_LOD_FAR;

        CarrierTacticalHud.beginFrameMarkers();
        java.util.Map<Integer, double[]> centroids = new java.util.HashMap<>();
        java.util.Map<Integer, Integer> centroidN = new java.util.HashMap<>();

        for (CarrierGhostPlane g : CarrierClientGhosts.sample(pt)) {
            if (Double.isNaN(g.x) || Double.isNaN(g.y) || Double.isNaN(g.z)) continue;
            double dx = g.x - cam.x;
            double dy = g.y - cam.y;
            double dz = g.z - cam.z;
            double distSq = dx * dx + dy * dy + dz * dz;
            if (distSq > rangeSq) continue;

            // 与渲染同帧：缓存屏幕坐标供 HUD 对齐
            CarrierTacticalHud.cachePlaneScreen(g.id, g.squadronId, g.x, g.y, g.z, null, null, cam, pt);
            if (g.squadronId > 0) {
                double[] c = centroids.computeIfAbsent(g.squadronId, k -> new double[3]);
                c[0] += g.x; c[1] += g.y; c[2] += g.z;
                centroidN.merge(g.squadronId, 1, Integer::sum);
            }

            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(g.x, g.y, g.z));

            pose.pushPose();
            pose.translate(dx, dy, dz);

            boolean wantFull = ia && distSq <= farSq && fullDrawn < CarrierConfig.RENDER_FULL_MODEL_CAP;
            float engine = distSq > midSq ? g.engineRot * 0.5f : g.engineRot;
            float gear = g.gearState;

            boolean drawn = false;
            if (wantFull) {
                drawn = IaBbModelBridge.renderGhost(pose, buffers, light,
                        g.modelId, g.yaw, g.pitch, g.roll, engine, gear, pt);
                if (drawn) fullDrawn++;
            }
            if (!drawn) {
                drawFallback(pose, buffers, light, g.yaw, g.pitch, g.roll);
            }
            pose.popPose();
        }
        for (var e : centroids.entrySet()) {
            int n = Math.max(1, centroidN.getOrDefault(e.getKey(), 1));
            double[] c = e.getValue();
            c[0] /= n;
            c[1] /= n;
            c[2] /= n;
            c[1] += 1.2;
        }
        CarrierTacticalHud.finishSquadCentroids(centroids);
        buffers.endBatch();
    }

    /** 无 IA / 远距：可读机身轮廓（机身+双翼+垂尾） */
    private static void drawFallback(PoseStack pose, MultiBufferSource buffers, int light,
                                     float yaw, float pitch, float roll) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
        pose.mulPose(Axis.ZP.rotationDegrees(roll));
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        VertexConsumer vc = buffers.getBuffer(RenderType.lines());
        float r = 0.45f, g = 0.75f, b = 0.95f;
        // 机身
        line(vc, m, n, light, -0.9f, 0, 0, 1.8f, 0, 0, r, g, b);
        line(vc, m, n, light, -0.9f, 0.05f, 0, 1.8f, 0.05f, 0, r, g, b);
        line(vc, m, n, light, -0.9f, -0.05f, 0, 1.8f, -0.05f, 0, r, g, b);
        // 机翼
        line(vc, m, n, light, 0.2f, 0, -1.7f, 0.2f, 0, 1.7f, r, g, b);
        line(vc, m, n, light, 0.55f, 0, -1.5f, 0.55f, 0, 1.5f, r, g, b);
        line(vc, m, n, light, 0.2f, 0, -1.7f, 0.55f, 0, -1.5f, r, g, b);
        line(vc, m, n, light, 0.2f, 0, 1.7f, 0.55f, 0, 1.5f, r, g, b);
        // 垂尾
        line(vc, m, n, light, -0.7f, 0, 0, -0.7f, 0.65f, 0, r, g, b);
        line(vc, m, n, light, -0.7f, 0.65f, 0, -0.4f, 0.35f, 0, r, g, b);
        // 机头三角
        line(vc, m, n, light, 1.8f, 0, 0, 1.4f, 0.2f, 0, r, g, b);
        line(vc, m, n, light, 1.8f, 0, 0, 1.4f, -0.15f, 0, r, g, b);
        pose.popPose();
    }

    private static void line(VertexConsumer vc, Matrix4f m, Matrix3f n, int light,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float r, float g, float b) {
        vc.vertex(m, x0, y0, z0).color(r, g, b, 1f).normal(n, 0, 1, 0).endVertex();
        vc.vertex(m, x1, y1, z1).color(r, g, b, 1f).normal(n, 0, 1, 0).endVertex();
    }
}
