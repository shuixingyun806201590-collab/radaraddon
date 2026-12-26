package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.eo.FlightPhotoBeam;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 本机操作者的 T 视角照射线与独立全屏吊舱提示。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LaserPodBeamRenderer {
    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldGlow("laser_pod_beam", 8192);

    private LaserPodBeamRenderer() {}

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        if (ShaderPipelineCompat.shadowPass()) return;
        if (MissileChaseCamController.isActive()) return;
        if (!LaserPodClientController.isActive()) {
            Minecraft mc = Minecraft.getInstance();
            if (CameraOwnership.feedCapturing() || event.getCamera() != mc.gameRenderer.getMainCamera() || mc.level == null) return;
            var beam = FlightPhotoBeam.current(mc);
            if (beam != null) drawSight(event, beam);
            return;
        }
        if (!LaserPodClientController.isLasing()) return;

        double range = LaserPodClientController.getAimRange();
        if (range < 0.5 || range > LaserTargetingPodBlockEntity.MAX_LASE_RANGE + 1) return;

        Vec3 tip = LaserPodClientController.getTipPos();
        Vec3 aim = LaserPodClientController.getAimPoint();
        if (tip == null || aim == null) return;
        if (tip.lengthSqr() < 1.0e-6 || aim.lengthSqr() < 1.0e-6) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);

        // 只画靠近落点的一段，避免整条粗激光占满视野
        Vec3 dir = aim.subtract(tip);
        double len = dir.length();
        if (len < 0.5) {
            pose.popPose();
            return;
        }
        dir = dir.scale(1.0 / len);
        double drawStart = Math.max(0, len - Math.min(48.0, len * 0.35));
        Vec3 a = tip.add(dir.scale(drawStart));
        Vec3 b = aim;

        float pulse = 0.45f + 0.35f * (float) Math.sin(System.currentTimeMillis() / 220.0);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.lineWidth(2.0f);

        BufferBuilder buf = MESH.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
        try {
            line(buf, pose, a.x, a.y, a.z, b.x, b.y, b.z, 1f, 0.2f, 0.15f, pulse);
            double s = 0.35;
            line(buf, pose, b.x - s, b.y, b.z, b.x + s, b.y, b.z, 1f, 0.35f, 0.25f, 0.85f);
            line(buf, pose, b.x, b.y, b.z - s, b.x, b.y, b.z + s, 1f, 0.35f, 0.25f, 0.85f);
            MESH.drawIfBuilding();
        } finally {
            MESH.discardQuiet();
        }

        RenderSystem.lineWidth(1.0f);
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        pose.popPose();
    }

    /** One depth-tested segment, at default line width. Subtract the eye before float conversion. */
    private static void drawSight(RenderLevelStageEvent event, FlightPhotoBeam beam) {
        if (!MESH.tryEnter()) return;
        try {
            Vec3 cam = event.getCamera().getPosition();
            Vec3 a = beam.tip().subtract(cam), b = beam.aim().subtract(cam);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(false);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.lineWidth(1f);
            BufferBuilder buf = MESH.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
            line(buf, event.getPoseStack(), a.x, a.y, a.z, b.x, b.y, b.z, 1f, .43f, .24f, .58f);
            MESH.drawIfBuilding();
        } finally {
            MESH.discardQuiet();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            MESH.exit();
        }
    }

    private static void line(BufferBuilder buf, PoseStack pose,
                             double x0, double y0, double z0,
                             double x1, double y1, double z1,
                             float r, float g, float b, float a) {
        var mat = pose.last().pose();
        buf.vertex(mat, (float) x0, (float) y0, (float) z0).color(r, g, b, a).endVertex();
        buf.vertex(mat, (float) x1, (float) y1, (float) z1).color(r, g, b, a).endVertex();
    }
}
