package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.carrier.CarrierConfig;
import com.yourname.radaraddon.carrier.CarrierMocapStudio;
import com.yourname.radaraddon.carrier.CarrierMocapStudio.EditFrame;
import com.yourname.radaraddon.carrier.CarrierSteer;
import com.yourname.radaraddon.compat.ia.IaBbModelBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Studio 世界可视化：轨迹 + 当前帧 + 洋葱皮（前后关键帧）+ 轴向。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CarrierMocapStudioRenderer {

    private static final List<Integer> ONION_PREV = new ArrayList<>();
    private static final List<Integer> ONION_NEXT = new ArrayList<>();

    private CarrierMocapStudioRenderer() {}

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        CarrierMocapStudio studio = CarrierMocapStudio.get();
        if (!studio.isActive() || studio.length() < 2) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        float pt = event.getPartialTick();

        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        Matrix4f mat = pose.last().pose();
        Matrix3f nrm = pose.last().normal();
        var frames = studio.framesView();

        // 轨迹：只画可见窗口附近可减少线量；全画更直观，778 帧可接受
        int step = Math.max(1, frames.size() / 400);
        for (int i = 0; i < frames.size() - step; i += step) {
            int j = Math.min(frames.size() - 1, i + step);
            Vec3 a = studio.worldPos(frames.get(i));
            Vec3 b = studio.worldPos(frames.get(j));
            float r = frames.get(i).key ? 0.35f : 0.18f;
            float g = frames.get(i).release ? 0.9f : 0.7f;
            float bl = frames.get(i).key ? 1f : 0.4f;
            line(lines, mat, nrm, cam, a, b, r, g, bl, 0.85f);
        }

        // 洋葱皮：前=蓝紫半透，后=橙半透
        studio.collectOnionIndices(ONION_PREV, ONION_NEXT);
        ResourceLocation model = ResourceLocation.tryParse(CarrierConfig.DEFAULT_MODEL);
        for (int k = 0; k < ONION_PREV.size(); k++) {
            int idx = ONION_PREV.get(k);
            float alpha = 0.55f - k * 0.15f;
            drawGhostAt(studio, frames.get(idx), pose, buffers, cam, model, pt,
                    0.35f, 0.45f, 1f, alpha, false);
        }
        for (int k = 0; k < ONION_NEXT.size(); k++) {
            int idx = ONION_NEXT.get(k);
            float alpha = 0.55f - k * 0.15f;
            drawGhostAt(studio, frames.get(idx), pose, buffers, cam, model, pt,
                    1f, 0.55f, 0.2f, alpha, false);
        }

        EditFrame cur = studio.current();
        if (cur != null) {
            drawGhostAt(studio, cur, pose, buffers, cam, model, pt,
                    1f, 0.75f, 0.2f, 1f, true);

            Vec3 p = studio.worldPos(cur);
            double[] along = new double[2];
            double[] cross = new double[2];
            CarrierSteer.dirFromYaw(studio.baseYaw(), along);
            CarrierSteer.dirFromYaw(studio.baseYaw() + 90f, cross);
            lines = buffers.getBuffer(RenderType.lines());
            mat = pose.last().pose();
            nrm = pose.last().normal();
            line(lines, mat, nrm, cam, p, p.add(along[0] * 8, 0, along[1] * 8), 0.2f, 0.9f, 1f, 1f);
            line(lines, mat, nrm, cam, p, p.add(cross[0] * 8, 0, cross[1] * 8), 1f, 0.85f, 0.2f, 1f);
            line(lines, mat, nrm, cam, p, p.add(0, 8, 0), 1f, 0.3f, 0.8f, 1f);
        }

        buffers.endBatch();
    }

    private static void drawGhostAt(CarrierMocapStudio studio, EditFrame f,
                                    PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 cam,
                                    ResourceLocation model, float pt,
                                    float cr, float cg, float cb, float alpha, boolean fullModel) {
        Vec3 p = studio.worldPos(f);
        float yaw = studio.renderYaw(f);
        int light = LevelRenderer.getLightColor(Minecraft.getInstance().level,
                BlockPos.containing(p.x, p.y, p.z));
        pose.pushPose();
        pose.translate(p.x - cam.x, p.y - cam.y, p.z - cam.z);
        boolean drawn = false;
        if (fullModel && IaBbModelBridge.isReady() && model != null) {
            drawn = IaBbModelBridge.renderGhost(pose, buffers, light,
                    model, yaw, f.pitch, f.roll, studio.isPlaying() ? 20f : 4f, pt);
        }
        if (!drawn) {
            drawTintedBox(pose, buffers, yaw, f.pitch, f.roll, cr, cg, cb, alpha);
        }
        pose.popPose();
    }

    private static void line(VertexConsumer vc, Matrix4f mat, Matrix3f nrm, Vec3 cam,
                             Vec3 a, Vec3 b, float r, float g, float bl, float alpha) {
        float ax = (float) (a.x - cam.x);
        float ay = (float) (a.y - cam.y);
        float az = (float) (a.z - cam.z);
        float bx = (float) (b.x - cam.x);
        float by = (float) (b.y - cam.y);
        float bz = (float) (b.z - cam.z);
        vc.vertex(mat, ax, ay, az).color(r, g, bl, alpha).normal(nrm, 0, 1, 0).endVertex();
        vc.vertex(mat, bx, by, bz).color(r, g, bl, alpha).normal(nrm, 0, 1, 0).endVertex();
    }

    private static void drawTintedBox(PoseStack pose, MultiBufferSource buffers,
                                      float yaw, float pitch, float roll,
                                      float r, float g, float b, float a) {
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
        pose.mulPose(Axis.ZP.rotationDegrees(roll));
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        float s = 1.0f + (1f - a) * 0.4f;
        lines.vertex(m, 0, 0, s).color(r, g, b, a).normal(n, 0, 1, 0).endVertex();
        lines.vertex(m, 0, 0, -s).color(r, g, b, a).normal(n, 0, 1, 0).endVertex();
        lines.vertex(m, -s, 0, 0).color(r, g, b, a).normal(n, 0, 1, 0).endVertex();
        lines.vertex(m, s, 0, 0).color(r, g, b, a).normal(n, 0, 1, 0).endVertex();
        lines.vertex(m, 0, s * 0.4f, 0).color(r, g, b, a).normal(n, 0, 1, 0).endVertex();
        lines.vertex(m, 0, -s * 0.2f, 0).color(r, g, b, a).normal(n, 0, 1, 0).endVertex();
    }
}
