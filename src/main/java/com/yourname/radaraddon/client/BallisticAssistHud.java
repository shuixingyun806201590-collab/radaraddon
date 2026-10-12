package com.yourname.radaraddon.client;

import com.yourname.radaraddon.network.BallisticAssistHudPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * War Thunder 式弹道辅助：目标绿框 + 炮口到瞄准点连线 + 命中圈。
 * 客户端按目标速度外推，减轻飞机刷新滞后感。
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class BallisticAssistHud {

    private static volatile BallisticAssistHudPacket last;
    private static volatile long lastPacketMs;

    private BallisticAssistHud() {}

    public static void apply(BallisticAssistHudPacket pkt) {
        if (pkt == null || !pkt.active) {
            last = null;
            lastPacketMs = 0;
            return;
        }
        last = pkt;
        lastPacketMs = System.currentTimeMillis();
    }

    @SubscribeEvent
    public static void onOverlay(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.CROSSHAIR.type()) return;
        BallisticAssistHudPacket p = last;
        if (p == null || !p.active) return;
        if (System.currentTimeMillis() - lastPacketMs > 1500L) {
            last = null;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) return;

        // 包间隙外推（最多 0.35s，避免飞丢）
        double age = Math.min(0.35, (System.currentTimeMillis() - lastPacketMs) / 1000.0);
        double tx = p.tx + p.tvx * age;
        double ty = p.ty + p.tvy * age;
        double tz = p.tz + p.tvz * age;
        // 瞄准圈随目标同速平移，保持相对关系
        double ax = p.ax + p.tvx * age;
        double ay = p.ay + p.tvy * age;
        double az = p.az + p.tvz * age;

        GuiGraphics g = event.getGuiGraphics();
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int cx = sw / 2;
        int cy = sh / 2;

        String header = p.hasLock
                ? (p.hasSolution
                    ? String.format("§a弹道解  #%d  %.0fm  ToF %.1fs  n=%.1f",
                        p.targetId, p.range, p.tof, p.charge)
                    : String.format("§e有锁无解  #%d  %s", p.targetId, p.status))
                : String.format("§7无雷达锁  n=%.1f  (潜行右键改手动装药=初速)", p.charge);
        g.drawString(mc.font, header, 8, 8, 0xFFFFFFFF, true);
        if (p.hasSolution && p.status != null && !p.status.isEmpty()) {
            g.drawString(mc.font, "§7" + p.status, 8, 18, 0xFFB0B0B0, true);
        }

        if (!p.hasLock) {
            drawCornerBox(g, cx, cy, 40, 18, 2, 0xFF666666);
            return;
        }

        int[] targetScreen = project(mc, new Vec3(tx, ty, tz));
        int[] aimScreen = p.hasSolution ? project(mc, new Vec3(ax, ay, az)) : null;

        if (targetScreen != null) {
            int tsx = targetScreen[0];
            int tsy = targetScreen[1];
            double dist = Math.sqrt(
                    Math.pow(tx - mc.player.getX(), 2)
                            + Math.pow(ty - mc.player.getY(), 2)
                            + Math.pow(tz - mc.player.getZ(), 2));
            double sizeHint = Math.max(p.tdx, Math.max(p.tdy, p.tdz));
            int halfW = (int) Math.max(10, Math.min(48, sizeHint * 180.0 / Math.max(20.0, dist)));
            int halfH = (int) Math.max(8, Math.min(36, sizeHint * 120.0 / Math.max(20.0, dist)));
            drawCornerBox(g, tsx, tsy, halfW, halfH, 2, 0xFF40FF60);
            g.drawCenteredString(mc.font, "#" + p.targetId, tsx, tsy - halfH - 10, 0xFF40FF60);
        }

        if (aimScreen != null) {
            int asx = aimScreen[0];
            int asy = aimScreen[1];
            drawCircle(g, asx, asy, 14, 0xFF40FF60);
            drawCircle(g, asx, asy, 2, 0xFFA0FFB0);
            drawLine(g, cx, cy, asx, asy, 0x8040FF60);
            int dx = asx - cx;
            int dy = asy - cy;
            double err = Math.sqrt(dx * dx + dy * dy);
            if (err < 10) {
                g.drawCenteredString(mc.font, "§aON TARGET", cx, cy + 28, 0xFF40FF60);
            }
        }

        if (p.hasSolution) {
            String foot = String.format("§7仰角 %.1f°  方位 %.1f°", p.pitchDeg, p.yawDeg);
            g.drawString(mc.font, foot, 8, sh - 16, 0xFFB0B0B0, true);
        } else if (targetScreen != null) {
            g.drawCenteredString(mc.font, "§c" + (p.status.isEmpty() ? "NO SOLUTION" : p.status),
                    cx, cy + 36, 0xFFFF6060);
        }
    }

    private static int[] project(Minecraft mc, Vec3 world) {
        var camera = mc.gameRenderer.getMainCamera();
        Vec3 camPos = camera.getPosition();
        Vec3 look = Vec3.directionFromRotation(camera.getXRot(), camera.getYRot());
        Vec3 worldUp = new Vec3(0, 1, 0);
        Vec3 right = look.cross(worldUp);
        if (right.lengthSqr() < 1e-8) right = new Vec3(1, 0, 0);
        else right = right.normalize();
        Vec3 up = right.cross(look).normalize();

        Vec3 to = world.subtract(camPos);
        double depth = to.dot(look);
        if (depth < 0.25) return null;

        var window = mc.getWindow();
        double sw = window.getWidth();
        double sh = window.getHeight();
        if (sw < 1 || sh < 1) return null;
        double fovDeg = mc.options.fov().get();
        double tanHalf = Math.tan(Math.toRadians(fovDeg) / 2.0);
        double aspect = sw / sh;

        double rx = to.dot(right);
        double ry = to.dot(up);
        double ndcX = rx / (depth * tanHalf * aspect);
        double ndcY = ry / (depth * tanHalf);
        if (Math.abs(ndcX) > 2.8 || Math.abs(ndcY) > 2.8) return null;

        double guiScale = window.getGuiScale();
        int guiX = (int) Math.round(((ndcX + 1.0) * 0.5 * sw) / guiScale);
        int guiY = (int) Math.round(((1.0 - ndcY) * 0.5 * sh) / guiScale);
        int gsw = window.getGuiScaledWidth();
        int gsh = window.getGuiScaledHeight();
        if (guiX < -80 || guiX > gsw + 80 || guiY < -80 || guiY > gsh + 80) return null;
        return new int[]{guiX, guiY};
    }

    private static void drawCornerBox(GuiGraphics g, int cx, int cy, int halfW, int halfH, int len, int color) {
        int x0 = cx - halfW, x1 = cx + halfW;
        int y0 = cy - halfH, y1 = cy + halfH;
        g.fill(x0, y0, x0 + len, y0 + 1, color);
        g.fill(x0, y0, x0 + 1, y0 + len, color);
        g.fill(x1 - len, y0, x1, y0 + 1, color);
        g.fill(x1 - 1, y0, x1, y0 + len, color);
        g.fill(x0, y1 - 1, x0 + len, y1, color);
        g.fill(x0, y1 - len, x0 + 1, y1, color);
        g.fill(x1 - len, y1 - 1, x1, y1, color);
        g.fill(x1 - 1, y1 - len, x1, y1, color);
    }

    private static void drawCircle(GuiGraphics g, int cx, int cy, int r, int color) {
        for (int a = 0; a < 360; a += 6) {
            double rad = Math.toRadians(a);
            int x = cx + (int) Math.round(Math.cos(rad) * r);
            int y = cy + (int) Math.round(Math.sin(rad) * r);
            g.fill(x, y, x + 1, y + 1, color);
        }
    }

    private static void drawLine(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        int dx = Math.abs(x1 - x0), sx = x0 < x1 ? 1 : -1;
        int dy = -Math.abs(y1 - y0), sy = y0 < y1 ? 1 : -1;
        int err = dx + dy;
        int x = x0, y = y0;
        for (int i = 0; i < 2000; i++) {
            g.fill(x, y, x + 1, y + 1, color);
            if (x == x1 && y == y1) break;
            int e2 = 2 * err;
            if (e2 >= dy) { err += dy; x += sx; }
            if (e2 <= dx) { err += dx; y += sy; }
        }
    }
}
