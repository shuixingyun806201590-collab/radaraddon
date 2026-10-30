package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 思索声纳：按 {@code SonarScreen} 在 360×280 窗口下的自适应布局（scope 240、侧栏 x 258）与同一套颜色重画——
 * 标题「SONAR / ACOUSTIC」、三层水色圆、四圈距离环与米数、N/E/W、被动水听器扇区（12° 半角）或主动扫描楔、
 * 锁定黄圈「L 距离」、侧栏 MODE/RANGE/TERRAIN/SEA Y/LOCK/UNLOCK/PWR/CNT/HYDRO 与三个原版按钮、底部提示行。
 * vals：pwr、mode(ACTIVE|PASSIVE)、lock(1)、hydro(度)、hud(1)。必须顶层类。
 */
public final class LessonSonarPainter {

    public static final int NW = 360;
    public static final int NH = 280;

    private static final int SCOPE = 240;
    private static final int SIDE_X = 8 + SCOPE + 10;
    private static final int C_BG0 = 0xFF020C0A;
    private static final int C_BG1 = 0xFF061A16;
    private static final int C_WATER = 0xFF0A2E28;
    private static final int C_PHOS = 0xFF3DFF9A;
    private static final int C_RING = 0x3320FFAA;
    private static final int C_TEXT = 0xFFB8F0D0;
    private static final int C_MUTED = 0xFF4A8870;
    private static final int C_ACCENT = 0xFF2AFFAA;
    private static final int C_WARN = 0xFFFF6A4A;
    private static final int C_TRACK = 0xFFFFE066;
    private static final int C_HYDRO = 0xFFFF4050;
    private static final int C_HYDRO_IDLE = 0xFF2A6050;

    private LessonSonarPainter() {}

    public static boolean uses(LessonPlayer p) {
        return p != null && "sonar".equals(p.gui);
    }

    private static boolean active(LessonPlayer p) {
        return "ACTIVE".equals(p.val("mode", "PASSIVE"));
    }

    public static void paintNative(GuiGraphics g, Font font, LessonPlayer p) {
        g.fill(0, 0, NW, NH, C_BG0);
        g.fill(1, 1, NW - 1, 18, C_BG1);
        g.fill(1, 17, NW - 1, 18, C_ACCENT);
        g.drawCenteredString(font, "SONAR  /  ACOUSTIC", NW / 2, 5, C_ACCENT);
        LessonUiKit.stroke(g, 0, 0, NW, NH, 0x6600FFAA);
        scope(g, font, p);
        side(g, font, p);
        String tip = active(p) ? "主动：滚轮升降地形切片 · 点击锁定 · HUD 关界面后看船体滤镜"
                : "被动：滚轮转水听器 · 点击回波锁定 · HUD 关界面后看船体滤镜";
        g.drawString(font, tip, 8, NH - 12, C_MUTED, false);
        LessonUiKit.keycap(g, font, p, NW);
    }

    private static void disc(GuiGraphics g, int cx, int cy, int r, int col) {
        for (int dy = -r; dy <= r; dy++) {
            int w = (int) Math.sqrt((double) r * r - dy * dy);
            g.fill(cx - w, cy + dy, cx + w + 1, cy + dy + 1, col);
        }
    }

    private static void scope(GuiGraphics g, Font font, LessonPlayer p) {
        int sx = 8;
        int sy = 24;
        int cx = sx + SCOPE / 2;
        int cy = sy + SCOPE / 2;
        int r = SCOPE / 2 - 2;
        boolean on = p.on("pwr");
        boolean act = active(p);
        int range = act ? 1500 : 750;
        disc(g, cx, cy, r, C_WATER);
        disc(g, cx, cy, r * 2 / 3, 0xFF082820);
        disc(g, cx, cy, r / 3, C_BG0);
        for (int ring = 1; ring <= 4; ring++) {
            int rr = r * ring / 4;
            RadarGuiTheme.drawCircle(g, cx, cy, rr, C_RING);
            if (on) g.drawString(font, String.valueOf(range * ring / 4), cx + 3, cy - rr + 2, C_MUTED, false);
        }
        RadarGuiTheme.drawLine(g, cx - r + 4, cy, cx + r - 4, cy, 0x28FFFFFF);
        RadarGuiTheme.drawLine(g, cx, cy - r + 4, cx, cy + r - 4, 0x28FFFFFF);
        g.drawCenteredString(font, "N", cx, cy - r + 6, C_MUTED);
        g.drawString(font, "E", cx + r - 10, cy - 3, C_MUTED, false);
        g.drawString(font, "W", cx - r + 4, cy - 3, C_MUTED, false);
        if (!on) {
            g.fill(sx, sy, sx + SCOPE, sy + SCOPE, 0xBB020808);
            g.drawCenteredString(font, "OFFLINE", cx, cy - 4, C_MUTED);
            return;
        }
        // 目标：东北方向一艘船，距离按量程摆
        int tx = cx + (int) (r * 0.42);
        int ty = cy - (int) (r * 0.38);
        double tgtDeg = Math.toDegrees(Math.atan2(ty - cy, tx - cx));
        if (act) {
            double sweep = (p.tick * 6) % 360;
            for (int i = 0; i <= 14; i++) {
                double a = Math.toRadians(sweep - i);
                int al = (int) (0x28 * (1 - i / 14.0));
                RadarGuiTheme.drawLine(g, cx, cy, cx + (int) (Math.cos(a) * (r - 1)), cy + (int) (Math.sin(a) * (r - 1)),
                        (al << 24) | 0x00AAFFCC);
            }
            int pr = (int) (r * ((p.tick % 40) / 40f));
            RadarGuiTheme.drawCircle(g, cx, cy, pr, 0x6066FFCC);
        } else {
            int hydro = p.num("hydro", 0);
            boolean hit = Math.abs(((hydro - tgtDeg) % 360 + 540) % 360 - 180) <= 12;
            int col = hit ? C_HYDRO : C_HYDRO_IDLE;
            for (int i = -12; i <= 12; i += 2) {
                double a = Math.toRadians(hydro + i);
                RadarGuiTheme.drawLine(g, cx, cy, cx + (int) (Math.cos(a) * (r - 1)), cy + (int) (Math.sin(a) * (r - 1)),
                        (col & 0x00FFFFFF) | 0x50000000);
            }
            double a = Math.toRadians(hydro);
            int hx = cx + (int) (Math.cos(a) * (r - 6));
            int hy = cy + (int) (Math.sin(a) * (r - 6));
            g.fill(hx - 2, hy - 2, hx + 3, hy + 3, hit ? C_HYDRO : C_ACCENT);
        }
        g.fill(cx - 3, cy - 1, cx + 4, cy + 2, 0xAA1A6B48);
        boolean lock = p.on("lock");
        boolean seen = act || p.on("heard");
        if (seen || lock) {
            int col = lock ? C_TRACK : C_PHOS;
            int size = lock ? 5 : 3;
            g.fill(tx - size / 2, ty - size / 2, tx + size / 2 + 1, ty + size / 2 + 1, col);
            if (lock) {
                RadarGuiTheme.drawCircle(g, tx, ty, size + 3, C_TRACK);
                g.drawString(font, "L 640", tx + 6, ty - 4, C_TRACK, false);
            }
        }
        int scanY = sy + (p.tick * 2) % SCOPE;
        g.fill(sx + 2, scanY, sx + SCOPE - 2, scanY + 1, 0x1800FFAA);
    }

    private static void side(GuiGraphics g, Font font, LessonPlayer p) {
        int x = SIDE_X;
        int y = 24;
        boolean act = active(p);
        boolean on = p.on("pwr");
        boolean lock = p.on("lock");
        g.drawString(font, "MODE", x, y, C_MUTED, false);
        g.fill(x, y + 12, x + 3, y + 28, act ? C_WARN : C_ACCENT);
        LessonUiKit.vanilla(g, font, x, y + 12, 52, 16, act ? "ACTIVE" : "PASSIVE", false);
        LessonUiKit.vanilla(g, font, x + 54, y + 12, 34, 16, p.on("hud") ? "HUD*" : "HUD", false);
        g.drawString(font, "RANGE", x, y + 36, C_MUTED, false);
        g.drawString(font, (act ? 1500 : 750) + " m", x, y + 46, C_TEXT, false);
        g.drawString(font, "TERRAIN", x, y + 62, C_MUTED, false);
        if (act) {
            g.drawString(font, "37 echo", x, y + 72, C_PHOS, false);
            g.drawString(font, "<=400m", x, y + 82, C_MUTED, false);
            g.drawString(font, "SLICE Y52", x, y + 92, C_ACCENT, false);
            g.drawString(font, "DEP 11m", x, y + 102, C_MUTED, false);
        } else {
            g.drawString(font, "need ACTIVE", x, y + 72, C_MUTED, false);
        }
        g.drawString(font, "SEA Y", x, y + 116, C_MUTED, false);
        g.drawString(font, "63", x, y + 126, C_TEXT, false);
        g.drawString(font, "LOCK", x, y + 142, C_MUTED, false);
        if (lock) {
            g.fill(x, y + 152, x + 88, y + 168, 0xFF302010);
            g.drawCenteredString(font, "#41", x + 44, y + 156, C_TRACK);
        } else {
            g.drawString(font, "NONE", x, y + 156, C_MUTED, false);
        }
        g.fill(x, y + 172, x + 88, y + 188, lock ? 0xFF401818 : 0xFF0A2018);
        g.drawCenteredString(font, lock ? "UNLOCK" : "-", x + 44, y + 176, lock ? C_WARN : C_MUTED);
        LessonUiKit.vanilla(g, font, x, y + 186, 88, 20, on ? "ON / CLICK" : "OFF / CLICK", false);
        g.drawString(font, "CNT " + ((act || p.on("heard")) && on ? 1 : 0), x, y + 220,
                (act || p.on("heard")) && on ? C_PHOS : C_MUTED, false);
        if (!act) {
            g.drawString(font, "HYDRO", x, y + 232, C_MUTED, false);
            g.drawString(font, String.valueOf(p.num("hydro", 0)), x + 40, y + 232, C_HYDRO, false);
        }
    }

    public static float[] at(String id) {
        int x = SIDE_X;
        int y = 24;
        return switch (id) {
            case "power" -> n(x + 44, y + 196);
            case "mode" -> n(x + 26, y + 20);
            case "target" -> n(8 + SCOPE / 2 + (int) ((SCOPE / 2 - 2) * 0.42), 24 + SCOPE / 2 - (int) ((SCOPE / 2 - 2) * 0.38));
            case "scope" -> n(8 + SCOPE / 2, 24 + SCOPE / 2 + 30);
            default -> new float[]{-1f, -1f};
        };
    }

    private static float[] n(int x, int y) {
        return new float[]{x / (float) NW, y / (float) NH};
    }
}
