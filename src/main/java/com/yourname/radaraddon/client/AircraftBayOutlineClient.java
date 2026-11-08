package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 客户端半透明线框：显示库坞 15×8×4，持续约 12 秒。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AircraftBayOutlineClient {

    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("bay_outline", 4096);

    private static AABB outline;
    private static boolean clear;
    private static long expireAtMs;

    private AircraftBayOutlineClient() {}

    public static void show(AABB box, boolean spaceClear, int durationMs) {
        outline = box;
        clear = spaceClear;
        expireAtMs = System.currentTimeMillis() + durationMs;
    }

    public static void clear() {
        outline = null;
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        if (outline == null) return;
        if (System.currentTimeMillis() > expireAtMs) {
            outline = null;
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (!MESH.tryEnter()) return;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            pose.translate(-cam.x, -cam.y, -cam.z);

            float r = clear ? 0.2f : 1.0f;
            float g = clear ? 0.95f : 0.3f;
            float b = clear ? 0.4f : 0.2f;
            float a = 0.95f;

            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.lineWidth(3.0f);

            BufferBuilder buf = MESH.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
            AABB box = outline;
            line(buf, pose, box.minX, box.minY, box.minZ, box.maxX, box.minY, box.minZ, r, g, b, a);
            line(buf, pose, box.maxX, box.minY, box.minZ, box.maxX, box.minY, box.maxZ, r, g, b, a);
            line(buf, pose, box.maxX, box.minY, box.maxZ, box.minX, box.minY, box.maxZ, r, g, b, a);
            line(buf, pose, box.minX, box.minY, box.maxZ, box.minX, box.minY, box.minZ, r, g, b, a);
            line(buf, pose, box.minX, box.maxY, box.minZ, box.maxX, box.maxY, box.minZ, r, g, b, a);
            line(buf, pose, box.maxX, box.maxY, box.minZ, box.maxX, box.maxY, box.maxZ, r, g, b, a);
            line(buf, pose, box.maxX, box.maxY, box.maxZ, box.minX, box.maxY, box.maxZ, r, g, b, a);
            line(buf, pose, box.minX, box.maxY, box.maxZ, box.minX, box.maxY, box.minZ, r, g, b, a);
            line(buf, pose, box.minX, box.minY, box.minZ, box.minX, box.maxY, box.minZ, r, g, b, a);
            line(buf, pose, box.maxX, box.minY, box.minZ, box.maxX, box.maxY, box.minZ, r, g, b, a);
            line(buf, pose, box.maxX, box.minY, box.maxZ, box.maxX, box.maxY, box.maxZ, r, g, b, a);
            line(buf, pose, box.minX, box.minY, box.maxZ, box.minX, box.maxY, box.maxZ, r, g, b, a);
            MESH.drawIfBuilding();
        } catch (Throwable t) {
            MESH.discardQuiet();
        } finally {
            try {
                RenderSystem.lineWidth(1.0f);
                RenderSystem.enableCull();
                RenderSystem.disableBlend();
                pose.popPose();
            } catch (Throwable ignored) {
            }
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
