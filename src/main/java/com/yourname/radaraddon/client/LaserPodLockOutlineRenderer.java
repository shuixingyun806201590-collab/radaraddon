package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;

/**
 * 本机光电锁定的 VS 轮廓。其他人看不见（只在本客户端 AFTER_TRANSLUCENT 画）。
 */
@OnlyIn(Dist.CLIENT)
public final class LaserPodLockOutlineRenderer {
    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("laser_pod_outline", 8192);

    private static final Minecraft mc = Minecraft.getInstance();

    private LaserPodLockOutlineRenderer() {}

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        if (ShaderPipelineCompat.shadowPass()) return;
        if (!LaserPodClientController.isActive() && !MissileChaseCamController.isMitlSteer()) return;
        if (mc.level == null) return;
        if (MissileChaseCamController.isNoSignal()) return;

        boolean any = false;
        for (LaserPodTrackClient.Track t : LaserPodTrackClient.tracks()) {
            if (t.locked) {
                any = true;
                break;
            }
        }
        if (!any) return;

        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.lineWidth(2.2f);

        BufferBuilder buf = MESH.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
        Matrix4f mat = pose.last().pose();
        try {
            for (LaserPodTrackClient.Track t : LaserPodTrackClient.tracks()) {
                if (!t.locked) continue;
                Object ship = VS2ReflectionHelper.getShipById(mc.level, t.shipId);
                Vec3[] c = LaserPodTrackClient.worldCorners(ship);
                if (c == null) continue;
                float a = t.primary ? 0.92f : 0.55f;
                float g = t.primary ? 1f : 0.82f;
                edge(buf, mat, c, 0, 1, 0.22f, g, 0.38f, a);
                edge(buf, mat, c, 1, 2, 0.22f, g, 0.38f, a);
                edge(buf, mat, c, 2, 3, 0.22f, g, 0.38f, a);
                edge(buf, mat, c, 3, 0, 0.22f, g, 0.38f, a);
                edge(buf, mat, c, 4, 5, 0.22f, g, 0.38f, a);
                edge(buf, mat, c, 5, 6, 0.22f, g, 0.38f, a);
                edge(buf, mat, c, 6, 7, 0.22f, g, 0.38f, a);
                edge(buf, mat, c, 7, 4, 0.22f, g, 0.38f, a);
                edge(buf, mat, c, 0, 4, 0.22f, g, 0.38f, a);
                edge(buf, mat, c, 1, 5, 0.22f, g, 0.38f, a);
                edge(buf, mat, c, 2, 6, 0.22f, g, 0.38f, a);
                edge(buf, mat, c, 3, 7, 0.22f, g, 0.38f, a);
            }
            MESH.drawIfBuilding();
        } catch (Throwable ignored) {
            MESH.discardQuiet();
        }

        RenderSystem.lineWidth(1.0f);
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        pose.popPose();
    }

    private static void edge(BufferBuilder buf, Matrix4f mat, Vec3[] c, int a, int b,
                             float r, float g, float bl, float al) {
        Vec3 u = c[a], v = c[b];
        buf.vertex(mat, (float) u.x, (float) u.y, (float) u.z).color(r, g, bl, al).endVertex();
        buf.vertex(mat, (float) v.x, (float) v.y, (float) v.z).color(r, g, bl, al).endVertex();
    }
}
