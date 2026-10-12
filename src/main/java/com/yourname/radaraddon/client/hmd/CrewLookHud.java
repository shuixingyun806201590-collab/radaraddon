package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.client.CrewBusClient;
import com.yourname.radaraddon.client.display.PpiFx;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 同船机组：面罩上画对方准星朝向，以及武器官 F 反喊加强框。
 */
public final class CrewLookHud {

    private CrewLookHud() {}

    public static void drawVisor(GuiGraphics g, Font font, Minecraft mc,
                                 int cx, int cy, int sw, int sh, float alpha, boolean selfIsWso) {
        if (mc == null || mc.player == null || !CrewBusClient.fresh()) return;
        if (selfIsWso) {
            if (CrewBusClient.radarLookValid) {
                plotLook(g, font, mc, cx, cy, sw, sh,
                        CrewBusClient.radarLookYaw, CrewBusClient.radarLookPitch,
                        "PLT", HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha), false);
            }
        } else if (CrewBusClient.fcrLookValid) {
            boolean boost = CrewBusClient.cueBoosted();
            int col = HmdSymbology.withAlpha(boost ? HmdSymbology.WHITE : HmdSymbology.AMBER,
                    boost ? blink(alpha) : alpha);
            plotLook(g, font, mc, cx, cy, sw, sh,
                    CrewBusClient.fcrLookYaw, CrewBusClient.fcrLookPitch,
                    boost ? "WSO!" : "WSO", col, boost);
        }
        if (!selfIsWso) {
            drawWsoCue(g, font, mc, cx, cy, sw, sh, alpha);
        }
    }

    public static void drawWsoCue(GuiGraphics g, Font font, Minecraft mc,
                                  int cx, int cy, int sw, int sh, float alpha) {
        if (!CrewBusClient.fresh() || CrewBusClient.wsoCue == 0L) return;
        Vec3 pin = AirborneHmdHud.visorCenter(mc, CrewBusClient.wsoCue, CrewBusClient.wsoCuePos);
        if (pin == null || pin.lengthSqr() < 1) return;
        int[] p = HudWorldProjector.project(mc, pin, cx, cy, sw, sh);
        boolean on = p[2] != 0;
        boolean boost = CrewBusClient.cueBoosted();
        float a = boost ? blink(alpha) : alpha * 0.95f;
        int col = HmdSymbology.withAlpha(boost ? HmdSymbology.WHITE : HmdSymbology.AMBER, a);
        int half = Math.max(8, Math.round((boost ? 18 : 14) * HudLayoutPrefs.tdBox()));
        if (on) {
            HmdSymbology.drawDashedBox(g, p[0], p[1], half, col);
            if (boost) {
                HmdSymbology.drawBox(g, p[0], p[1], half + 3, col, true);
                int pulse = 6 + (int) ((System.currentTimeMillis() % 500L) / 500.0 * 10);
                HmdSymbology.drawCircle(g, p[0], p[1], half + pulse, col, 10);
            }
            HmdSymbology.text(g, font, boost ? "WSO CUE" : "WSO", p[0] + half + 3, p[1] - 5, col);
        } else {
            HmdSymbology.drawCaret(g, p[0], p[1], p[0] - cx, p[1] - cy, col);
            HmdSymbology.text(g, font, "WSO", p[0] + 6, p[1] - 4, col);
        }
        if (boost && CrewBusClient.fcrLookValid && on) {
            int[] look = projectLook(mc, CrewBusClient.fcrLookYaw, CrewBusClient.fcrLookPitch, cx, cy, sw, sh);
            if (look[2] != 0) {
                HmdSymbology.dashedLine(g, look[0], look[1], p[0], p[1], col);
            }
        }
    }

    public static void drawOnScope(GuiGraphics g, Font font, HudRadarLayout L,
                                   float ownHdg, int azHalf, int elHalf, float alpha, boolean selfIsWso) {
        if (L == null || !CrewBusClient.fresh()) return;
        if (selfIsWso && CrewBusClient.radarLookValid) {
            plotScope(g, font, L, ownHdg, azHalf, elHalf,
                    CrewBusClient.radarLookYaw, CrewBusClient.radarLookPitch,
                    "PLT", HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha * 0.95f));
        }
        if (!selfIsWso && CrewBusClient.fcrLookValid) {
            boolean boost = CrewBusClient.cueBoosted();
            int col = HmdSymbology.withAlpha(boost ? HmdSymbology.WHITE : HmdSymbology.AMBER,
                    boost ? blink(alpha) : alpha);
            plotScope(g, font, L, ownHdg, azHalf, elHalf,
                    CrewBusClient.fcrLookYaw, CrewBusClient.fcrLookPitch,
                    boost ? "WSO!" : "WSO", col);
        }
    }

    public static Vec3 lookVec(float yaw, float pitch) {
        return Vec3.directionFromRotation(pitch, yaw);
    }

    private static void plotLook(GuiGraphics g, Font font, Minecraft mc,
                                 int cx, int cy, int sw, int sh,
                                 float yaw, float pitch, String lab, int col, boolean boost) {
        int[] p = projectLook(mc, yaw, pitch, cx, cy, sw, sh);
        boolean on = p[2] != 0;
        int r = boost ? 8 : 6;
        if (on) {
            HmdSymbology.drawDiamond(g, p[0], p[1], r, col);
            HmdSymbology.drawDiamond(g, p[0], p[1], r - 2, col);
            g.fill(p[0] - 1, p[1] - 1, p[0] + 2, p[1] + 2, col);
            HmdSymbology.text(g, font, lab, p[0] + r + 3, p[1] - 4, col);
        } else {
            HmdSymbology.drawCaret(g, p[0], p[1], p[0] - cx, p[1] - cy, col);
            HmdSymbology.text(g, font, lab, p[0] + 6, p[1] - 4, col);
        }
    }

    private static int[] projectLook(Minecraft mc, float yaw, float pitch, int cx, int cy, int sw, int sh) {
        Vec3 look = lookVec(yaw, pitch);
        Vec3 cam = com.yourname.radaraddon.client.ControlCraftCameraCompat.eyePos(mc);
        return HudWorldProjector.project(mc, cam.add(look.scale(80)), cx, cy, sw, sh);
    }

    private static void plotScope(GuiGraphics g, Font font, HudRadarLayout L,
                                  float ownHdg, int azHalf, int elHalf,
                                  float yaw, float pitch, String lab, int col) {
        Vec3 look = lookVec(yaw, pitch);
        float az = HmdSymbology.wrap180(PpiFx.worldDirToPpiHeading(look.x, look.z) - ownHdg);
        float el = (float) Math.toDegrees(Math.atan2(look.y, Math.hypot(look.x, look.z)));
        if (Math.abs(az) > azHalf + 8 || Math.abs(el) > elHalf + 8) return;
        float tx = Mth.clamp(az / Math.max(1, azHalf), -1f, 1f);
        float ty = Mth.clamp(el / Math.max(1, elHalf), -1f, 1f);
        int px = L.gx + (int) ((tx * 0.5f + 0.5f) * (L.gw - 1));
        int py = L.gy + (int) ((0.5f - ty * 0.5f) * (L.gh - 1));
        HmdSymbology.drawDiamond(g, px, py, 5, col);
        dashedH(g, L.gx, L.gx + L.gw - 1, py, col);
        dashedV(g, px, L.gy, L.gy + L.gh - 1, col);
        HmdSymbology.text(g, font, lab, px + 6, py - 10, col);
    }

    private static void dashedH(GuiGraphics g, int x0, int x1, int y, int col) {
        for (int x = x0; x < x1; x += 5) {
            g.fill(x, y, Math.min(x1, x + 3), y + 1, col);
        }
    }

    private static void dashedV(GuiGraphics g, int x, int y0, int y1, int col) {
        for (int y = y0; y < y1; y += 5) {
            g.fill(x, y, x + 1, Math.min(y1, y + 3), col);
        }
    }

    private static float blink(float alpha) {
        long t = System.currentTimeMillis() % 420L;
        return t < 210L ? alpha : alpha * 0.35f;
    }
}
