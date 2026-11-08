package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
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
 * 现场审查：对准的 VS 船体画线框高亮。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BlueprintReviewWorldRenderer {

    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("blueprint_review", 512);

    private BlueprintReviewWorldRenderer() {}

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        if (ShaderPipelineCompat.shadowPass()) return;
        if (!BlueprintReviewHud.isActive()) return;
        Object ship = BlueprintReviewHud.targetShip();
        if (ship == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        Vec3[] corners = corners(ship);
        if (corners == null) return;

        float pulse = 0.55f + 0.45f * (float) Math.sin(System.currentTimeMillis() / 180.0);
        float r, g, b, a;
        if (BlueprintReviewHud.failedHighlight()) {
            r = 1f; g = 0.38f; b = 0.25f; a = 0.55f + 0.35f * pulse;
        } else if (BlueprintReviewHud.passedHighlight()) {
            r = 0.24f; g = 1f; b = 0.42f; a = 0.5f + 0.4f * pulse;
        } else {
            r = 0.77f; g = 0.64f; b = 0.35f; a = 0.45f + 0.45f * pulse;
        }

        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.lineWidth(2.5f);
        BufferBuilder buf = MESH.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
        Matrix4f mat = pose.last().pose();
        edge(buf, mat, corners, 0, 1, r, g, b, a);
        edge(buf, mat, corners, 1, 2, r, g, b, a);
        edge(buf, mat, corners, 2, 3, r, g, b, a);
        edge(buf, mat, corners, 3, 0, r, g, b, a);
        edge(buf, mat, corners, 4, 5, r, g, b, a);
        edge(buf, mat, corners, 5, 6, r, g, b, a);
        edge(buf, mat, corners, 6, 7, r, g, b, a);
        edge(buf, mat, corners, 7, 4, r, g, b, a);
        edge(buf, mat, corners, 0, 4, r, g, b, a);
        edge(buf, mat, corners, 1, 5, r, g, b, a);
        edge(buf, mat, corners, 2, 6, r, g, b, a);
        edge(buf, mat, corners, 3, 7, r, g, b, a);
        MESH.drawIfBuilding();
        RenderSystem.lineWidth(1.0f);
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        pose.popPose();
    }

    /** 0-3 底，4-7 顶；船坞盒转世界，失败则用世界 AABB。 */
    private static Vec3[] corners(Object ship) {
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yard != null) {
            double pad = 0.08;
            double minX = yard.minX - pad, minY = yard.minY - pad, minZ = yard.minZ - pad;
            double maxX = yard.maxX + pad, maxY = yard.maxY + pad, maxZ = yard.maxZ + pad;
            Vec3[] c = new Vec3[]{
                    w(ship, minX, minY, minZ), w(ship, maxX, minY, minZ),
                    w(ship, maxX, minY, maxZ), w(ship, minX, minY, maxZ),
                    w(ship, minX, maxY, minZ), w(ship, maxX, maxY, minZ),
                    w(ship, maxX, maxY, maxZ), w(ship, minX, maxY, maxZ)
            };
            for (Vec3 v : c) {
                if (v == null) {
                    c = null;
                    break;
                }
            }
            if (c != null) return c;
        }
        AABB box = VS2ReflectionHelper.getShipAABB(ship);
        if (box == null) return null;
        box = box.inflate(0.12);
        return new Vec3[]{
                new Vec3(box.minX, box.minY, box.minZ), new Vec3(box.maxX, box.minY, box.minZ),
                new Vec3(box.maxX, box.minY, box.maxZ), new Vec3(box.minX, box.minY, box.maxZ),
                new Vec3(box.minX, box.maxY, box.minZ), new Vec3(box.maxX, box.maxY, box.minZ),
                new Vec3(box.maxX, box.maxY, box.maxZ), new Vec3(box.minX, box.maxY, box.maxZ)
        };
    }

    private static Vec3 w(Object ship, double x, double y, double z) {
        return VS2ReflectionHelper.shipyardPosToWorld(ship, x, y, z);
    }

    private static void edge(BufferBuilder buf, Matrix4f mat, Vec3[] c, int a, int b,
                             float r, float g, float bl, float al) {
        Vec3 u = c[a], v = c[b];
        buf.vertex(mat, (float) u.x, (float) u.y, (float) u.z).color(r, g, bl, al).endVertex();
        buf.vertex(mat, (float) v.x, (float) v.y, (float) v.z).color(r, g, bl, al).endVertex();
    }
}
