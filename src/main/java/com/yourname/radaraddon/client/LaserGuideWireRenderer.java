package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.LaserGuideWirePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * 被激光引导弹药的绿色荧光虚线。自有 ImmediateMeshGuard，不碰全局 Tesselator / FAR_MESH。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class LaserGuideWireRenderer {

    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("lgb_wire", 8192);
    private static double[][] segs = new double[0][];

    private LaserGuideWireRenderer() {}

    public static void accept(LaserGuideWirePacket pkt) {
        segs = pkt == null || pkt.segs == null ? new double[0][] : pkt.segs;
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (segs.length == 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (!LaserPointerClient.isLasingHeld()) return;
        if (!MESH.tryEnter()) return;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            pose.translate(-cam.x, -cam.y, -cam.z);
            Matrix4f mat = pose.last().pose();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.lineWidth(2.4f);
            BufferBuilder buf = MESH.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
            float pulse = 0.55f + 0.35f * (float) Math.sin(System.currentTimeMillis() / 220.0);
            for (double[] s : segs) {
                if (s == null || s.length < 6) continue;
                dashed(buf, mat, s[0], s[1], s[2], s[3], s[4], s[5], 0.25f, 1.0f, 0.35f, pulse);
            }
            MESH.drawIfBuilding();
        } catch (Throwable t) {
            MESH.discardQuiet();
        } finally {
            try {
                RenderSystem.lineWidth(1.0f);
                RenderSystem.depthMask(true);
                RenderSystem.enableCull();
                RenderSystem.disableBlend();
                pose.popPose();
            } catch (Throwable ignored) {
            }
            MESH.exit();
        }
    }

    private static void dashed(BufferBuilder buf, Matrix4f mat,
                               double x0, double y0, double z0, double x1, double y1, double z1,
                               float r, float g, float b, float a) {
        double dx = x1 - x0;
        double dy = y1 - y0;
        double dz = z1 - z0;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 0.4) return;
        double step = 4.0;
        int n = Math.max(2, (int) (len / step));
        for (int i = 0; i < n; i += 2) {
            double t0 = i / (double) n;
            double t1 = Math.min(1.0, (i + 1) / (double) n);
            buf.vertex(mat, (float) (x0 + dx * t0), (float) (y0 + dy * t0), (float) (z0 + dz * t0))
                    .color(r, g, b, a).endVertex();
            buf.vertex(mat, (float) (x0 + dx * t1), (float) (y0 + dy * t1), (float) (z0 + dz * t1))
                    .color(r, g, b, a).endVertex();
        }
    }
}
