package com.yourname.radaraddon.client.eventveh;

import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * PL-010 采集目标荧光线框：船坞盒八角按渲染姿态转世界，自有 BufferBuilder（不复用全局 Tesselator），状态用完恢复。
 * 顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EventVehWorldRenderer {

    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("event_vehicle", 1024);
    private static final int[][] EDGES = {{0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4},
            {0, 4}, {1, 5}, {2, 6}, {3, 7}};

    private EventVehWorldRenderer() {}

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        if (ShaderPipelineCompat.shadowPass()) return;
        Object ship = EventVehTarget.target();
        if (ship == null || Minecraft.getInstance().level == null) return;
        Vec3[] c = corners(ship);
        if (c == null) return;
        float pulse = 0.55f + 0.45f * (float) Math.sin(System.currentTimeMillis() / 160.0);
        float r = 0.24f, g = 1.0f, b = 0.85f, a = 0.45f + 0.5f * pulse;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.disableDepthTest();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.lineWidth(3.0f);
        try {
            BufferBuilder buf = MESH.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
            Matrix4f mat = pose.last().pose();
            for (int[] e : EDGES) {
                Vec3 u = c[e[0]], v = c[e[1]];
                buf.vertex(mat, (float) u.x, (float) u.y, (float) u.z).color(r, g, b, a).endVertex();
                buf.vertex(mat, (float) v.x, (float) v.y, (float) v.z).color(r, g, b, a).endVertex();
            }
            MESH.drawIfBuilding();
        } finally {
            RenderSystem.lineWidth(1.0f);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            pose.popPose();
        }
    }

    /** 0-3 底，4-7 顶；船坞盒按渲染姿态转世界，失败退回世界 AABB。 */
    private static Vec3[] corners(Object ship) {
        AABB yard = VsPhysics.localBounds(ship);
        if (yard != null) {
            double p = 0.1;
            double x0 = yard.minX - p, y0 = yard.minY - p, z0 = yard.minZ - p;
            double x1 = yard.maxX + p, y1 = yard.maxY + p, z1 = yard.maxZ + p;
            Vec3[] c = {w(ship, x0, y0, z0), w(ship, x1, y0, z0), w(ship, x1, y0, z1), w(ship, x0, y0, z1),
                    w(ship, x0, y1, z0), w(ship, x1, y1, z0), w(ship, x1, y1, z1), w(ship, x0, y1, z1)};
            boolean ok = true;
            for (Vec3 v : c) ok &= v != null;
            if (ok) return c;
        }
        AABB box = VsPhysics.worldBounds(ship);
        if (box == null) return null;
        box = box.inflate(0.12);
        return new Vec3[]{new Vec3(box.minX, box.minY, box.minZ), new Vec3(box.maxX, box.minY, box.minZ),
                new Vec3(box.maxX, box.minY, box.maxZ), new Vec3(box.minX, box.minY, box.maxZ),
                new Vec3(box.minX, box.maxY, box.minZ), new Vec3(box.maxX, box.maxY, box.minZ),
                new Vec3(box.maxX, box.maxY, box.maxZ), new Vec3(box.minX, box.maxY, box.maxZ)};
    }

    private static Vec3 w(Object ship, double x, double y, double z) {
        return VsPhysics.pointToWorld(ship, new Vec3(x, y, z), true);
    }
}
