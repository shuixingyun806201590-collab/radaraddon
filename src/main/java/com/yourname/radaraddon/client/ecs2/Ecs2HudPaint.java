package com.yourname.radaraddon.client.ecs2;

import com.yourname.radaraddon.client.screen.EcsUi;
import com.yourname.radaraddon.ecs2.Ecs2Hud;
import com.yourname.radaraddon.ecs2.EcsHudThreat;
import com.yourname.radaraddon.ecs2.EcsThreatClass;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * On-board ECS HUD: graded banner at the top, semi-automatic confirm prompt, and an arrow at the screen
 * edge for every incoming threat (bearing relative to where the player looks) with its TTI.
 */
public final class Ecs2HudPaint {
    private Ecs2HudPaint() {}

    /**
     * @param playerYaw Minecraft yaw (0 = south, 90 = west)
     * @param keyLabel  current binding of the confirm-all key
     */
    public static void render(GuiGraphics g, Font font, int w, int h, Ecs2Hud hud, float playerYaw, String keyLabel, long millis) {
        if (hud == null || (hud.alert() == 0 && hud.pending() == 0)) return;
        boolean blink = (millis / 300L) % 2 == 0;
        int n = hud.threats().size();
        double nearest = -1;
        for (EcsHudThreat t : hud.threats()) if (t.inbound() && t.ttiSec() >= 0 && (nearest < 0 || t.ttiSec() < nearest)) nearest = t.ttiSec();
        int color = hud.alert() >= 3 ? EcsUi.WARN : hud.alert() == 2 ? EcsUi.AMBER : EcsUi.PHOS;
        String title = hud.alert() >= 3 ? "末端来袭" : hud.alert() == 2 ? "导弹来袭" : "ECS 航迹";
        String text = title + " " + n + (nearest >= 0 ? " · 最近 " + EcsUi.seconds(nearest) : "") + "   [" + modeLabel(hud.mode()) + "]";
        int tw = font.width(text) + 16, bx = (w - tw) / 2, by = 4;
        g.fill(bx, by, bx + tw, by + 13, 0xB0020805);
        EcsUi.frame(g, bx, by, tw, 13, hud.alert() >= 3 && !blink ? EcsUi.alpha(color, 0x60) : color);
        g.drawString(font, text, bx + 8, by + 3, color, false);
        if (hud.pending() > 0) {
            String p = "待确认 " + hud.pending() + " · 按 [" + keyLabel + "] 全部确认";
            int pw = font.width(p) + 12, px = (w - pw) / 2, py = by + 16;
            g.fill(px, py, px + pw, py + 12, 0xB0020805);
            EcsUi.frame(g, px, py, pw, 12, blink ? EcsUi.AMBER : EcsUi.alpha(EcsUi.AMBER, 0x50));
            g.drawString(font, p, px + 6, py + 2, EcsUi.AMBER, false);
        }
        for (EcsHudThreat t : hud.threats()) {
            double rel = relative(t.bearingDeg(), playerYaw);
            int[] at = anchor(w, h, rel);
            int ax = at[0], ay = at[1];
            int c = !t.inbound() ? EcsUi.MUTED : t.ttiSec() >= 0 && t.ttiSec() < 8 ? EcsUi.WARN : EcsUi.threatColor(t.value());
            arrow(g, ax, ay, rel, c);
            String label = EcsThreatClass.fromCode(t.cls()).tag + (t.ttiSec() >= 0 && t.inbound() ? " " + EcsUi.seconds(t.ttiSec())
                    : " " + EcsUi.range(t.distance()));
            int lx = Math.max(2, Math.min(w - font.width(label) - 2, ax - font.width(label) / 2));
            int ly = Math.max(2, Math.min(h - 10, ay + (Math.cos(rel) > 0 ? 7 : -15)));
            g.drawString(font, label, lx, ly, c, false);
        }
    }

    /** Screen angle (radians, 0 = straight ahead / up, clockwise) of a compass bearing for a player with this yaw. */
    public static double relative(double bearingDeg, float playerYaw) {
        double heading = ((playerYaw + 180) % 360 + 360) % 360;
        return Math.toRadians(bearingDeg - heading);
    }

    /** Arrow position on the ellipse around the crosshair. */
    public static int[] anchor(int w, int h, double rel) {
        return new int[]{w / 2 + (int) Math.round(Math.sin(rel) * w * 0.40), h / 2 - (int) Math.round(Math.cos(rel) * h * 0.36)};
    }

    /** Outward-pointing triangle at (x, y) along the screen angle (0 = up, clockwise). */
    private static void arrow(GuiGraphics g, int x, int y, double rel, int color) {
        double dx = Math.sin(rel), dy = -Math.cos(rel);
        for (int i = 0; i < 7; i++) {
            int half = (6 - i) / 2;
            int px = x + (int) Math.round(dx * i), py = y + (int) Math.round(dy * i);
            int ox = (int) Math.round(-dy * half), oy = (int) Math.round(dx * half);
            int x0 = Math.min(px - ox, px + ox), x1 = Math.max(px - ox, px + ox), y0 = Math.min(py - oy, py + oy), y1 = Math.max(py - oy, py + oy);
            g.fill(x0, y0, x1 + 1, y1 + 1, color);
        }
    }

    private static String modeLabel(int mode) {
        return switch (mode) {
            case 0 -> "观察";
            case 1 -> "半自动";
            case 2 -> "全自动";
            case 3 -> "手动";
            default -> "?";
        };
    }
}
