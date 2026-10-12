package com.yourname.radaraddon.client.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * 驾驶台陀螺仪 / 航向仪：黄铜表圈 + 玻璃反光航空仪表。
 */
public final class AirshipHelmInstruments {

    private AirshipHelmInstruments() {}

    public static void drawGyro(GuiGraphics g, Font font,
                                int cx, int cy, int r,
                                float pitchDeg, float rollDeg,
                                float pitchCmd, float rollCmd,
                                boolean hot, boolean locked) {
        // 外黄铜圈（多层）
        fillCircle(g, cx, cy, r + 6, 0xFF1A1410);
        fillCircle(g, cx, cy, r + 5, AirshipHelmTheme.BRASS_DIM);
        fillCircle(g, cx, cy, r + 3, hot || locked ? AirshipHelmTheme.BRASS_HOT : AirshipHelmTheme.BRASS);
        fillCircle(g, cx, cy, r + 1, 0xFF0A0E14);
        // 表圈刻痕
        for (int a = 0; a < 360; a += 15) {
            double rad = Math.toRadians(a);
            boolean major = a % 45 == 0;
            int r0 = r + (major ? 2 : 3);
            int r1 = r + 5;
            int x0 = cx + (int) (Math.cos(rad) * r0);
            int y0 = cy + (int) (Math.sin(rad) * r0);
            int x1 = cx + (int) (Math.cos(rad) * r1);
            int y1 = cy + (int) (Math.sin(rad) * r1);
            thickLine(g, x0, y0, x1, y1, major ? AirshipHelmTheme.BRASS_HOT : 0x88C4A35A);
        }

        int r2 = r * r;
        float roll = rollDeg * Mth.DEG_TO_RAD;
        float pitchPx = Mth.clamp(pitchDeg, -45f, 45f) / 45f * (r * 0.70f);
        float cr = (float) Math.cos(roll);
        float sr = (float) Math.sin(roll);

        for (int dy = -r + 1; dy <= r - 1; dy++) {
            int half = (int) Math.sqrt(Math.max(0, r2 - dy * dy)) - 1;
            for (int dx = -half; dx <= half; dx++) {
                float ly = -dx * sr + dy * cr + pitchPx;
                int color = ly < 0 ? skyColor(ly / r) : groundColor(ly / r);
                g.fill(cx + dx, cy + dy, cx + dx + 1, cy + dy + 1, color);
            }
        }

        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(-rollDeg));
        for (int step = -30; step <= 30; step += 10) {
            if (step == 0) continue;
            float y = -step / 45f * (r * 0.70f) + pitchPx;
            if (Math.abs(y) > r - 7) continue;
            int w = Math.abs(step) % 20 == 0 ? 14 : 7;
            g.fill(-w / 2, (int) y, w / 2, (int) y + 1, 0xCCE8E0D0);
        }
        g.fill(-r + 7, (int) pitchPx, r - 7, (int) pitchPx + 1, 0xEEE8A040);
        g.pose().popPose();

        // 机符号（象牙色）
        int wing = 0xFFE8D090;
        g.fill(cx - 15, cy - 1, cx - 4, cy + 2, wing);
        g.fill(cx + 4, cy - 1, cx + 15, cy + 2, wing);
        g.fill(cx - 2, cy - 1, cx + 3, cy + 2, 0xFFF0E8D0);
        g.fill(cx - 1, cy - 6, cx + 2, cy + 5, wing);
        g.fill(cx - 4, cy + 4, cx + 5, cy + 6, wing);

        // 滚转指针（顶部黄铜楔）
        double ba = Math.toRadians(-rollDeg - 90);
        int bx = cx + (int) (Math.cos(ba) * (r - 1));
        int by = cy + (int) (Math.sin(ba) * (r - 1));
        g.fill(bx - 2, by - 2, bx + 3, by + 3, AirshipHelmTheme.AMBER);

        // 指令十字
        int cmdX = cx + Math.round(rollCmd * (r - 9));
        int cmdY = cy - Math.round(pitchCmd * (r - 9));
        g.fill(cmdX - 3, cmdY, cmdX + 4, cmdY + 1, 0xCCE8A040);
        g.fill(cmdX, cmdY - 3, cmdX + 1, cmdY + 4, 0xCCE8A040);

        // 玻璃高光弧
        drawGlassArc(g, cx, cy, r - 2);

        String title = locked ? "陀螺·锁" : "陀螺";
        g.drawCenteredString(font, title, cx, cy + r + 7,
                locked ? AirshipHelmTheme.EMERALD : AirshipHelmTheme.IVORY_DIM);
        g.drawCenteredString(font, String.format("%+.0f° / %+.0f°", pitchDeg, rollDeg),
                cx, cy + r + 17, AirshipHelmTheme.BRASS_HOT);
    }

    public static void drawHeading(GuiGraphics g, Font font,
                                   int cx, int cy, int r,
                                   float headingDeg, float pivotCmd,
                                   float holdTargetDeg,
                                   boolean hot) {
        boolean hold = !Float.isNaN(holdTargetDeg);
        fillCircle(g, cx, cy, r + 6, 0xFF1A1410);
        fillCircle(g, cx, cy, r + 5, AirshipHelmTheme.BRASS_DIM);
        fillCircle(g, cx, cy, r + 3, hot || hold ? AirshipHelmTheme.BRASS_HOT : AirshipHelmTheme.BRASS);
        fillCircle(g, cx, cy, r + 1, 0xFF0A1018);
        fillCircle(g, cx, cy, r - 1, 0xFF0E1620);

        float rot = -headingDeg;
        String[] labels = {"N", "3", "6", "E", "12", "15", "S", "21", "24", "W", "30", "33"};
        for (int i = 0; i < 36; i++) {
            float deg = i * 10f + rot;
            double a = Math.toRadians(deg - 90);
            boolean major = i % 3 == 0;
            int len = major ? 7 : 3;
            int x0 = cx + (int) (Math.cos(a) * (r - 2));
            int y0 = cy + (int) (Math.sin(a) * (r - 2));
            int x1 = cx + (int) (Math.cos(a) * (r - 2 - len));
            int y1 = cy + (int) (Math.sin(a) * (r - 2 - len));
            int col = (i == 0) ? AirshipHelmTheme.CRIMSON
                    : (major ? AirshipHelmTheme.IVORY : 0xFF5A5040);
            thickLine(g, x0, y0, x1, y1, col);
        }
        for (int i = 0; i < 12; i++) {
            float deg = i * 30f + rot;
            double a = Math.toRadians(deg - 90);
            int tx = cx + (int) (Math.cos(a) * (r - 16)) - font.width(labels[i]) / 2;
            int ty = cy + (int) (Math.sin(a) * (r - 16)) - 4;
            int col = i == 0 ? AirshipHelmTheme.CRIMSON
                    : (i % 3 == 0 ? AirshipHelmTheme.BRASS_HOT : AirshipHelmTheme.IVORY_DIM);
            g.drawString(font, labels[i], tx, ty, col, false);
        }

        if (hold) {
            float rel = holdTargetDeg - headingDeg;
            while (rel > 180f) rel -= 360f;
            while (rel < -180f) rel += 360f;
            double ta = Math.toRadians(rel - 90);
            for (int i = 0; i < 10; i++) {
                float t0 = i / 10f, t1 = (i + 0.4f) / 10f;
                int ax0 = cx + (int) (Math.cos(ta) * (r - 5) * t0);
                int ay0 = cy + (int) (Math.sin(ta) * (r - 5) * t0);
                int ax1 = cx + (int) (Math.cos(ta) * (r - 5) * t1);
                int ay1 = cy + (int) (Math.sin(ta) * (r - 5) * t1);
                thickLine(g, ax0, ay0, ax1, ay1, 0xCCE8A040);
            }
            int tx = cx + (int) (Math.cos(ta) * (r - 5));
            int ty = cy + (int) (Math.sin(ta) * (r - 5));
            g.fill(tx - 3, ty - 3, tx + 4, ty + 4, AirshipHelmTheme.AMBER);
            // 外圈目标虫标
            g.fill(tx - 1, ty - 6, tx + 2, ty - 1, AirshipHelmTheme.AMBER);
        }

        fillCircle(g, cx, cy, 11, 0xFF181410);
        drawRing(g, cx, cy, 11, AirshipHelmTheme.BRASS_DIM);

        // 船首箭头
        g.fill(cx - 1, cy - 9, cx + 2, cy + 7, AirshipHelmTheme.SEA_BRIGHT);
        for (int i = 0; i < 5; i++) {
            g.fill(cx - i / 2 - 1, cy - 9 + i, cx + i / 2 + 2, cy - 8 + i, AirshipHelmTheme.SEA_BRIGHT);
        }
        g.fill(cx - 5, cy + 4, cx + 6, cy + 6, AirshipHelmTheme.SEA);

        // lubber
        g.fill(cx - 1, cy - r - 2, cx + 2, cy - r + 7, AirshipHelmTheme.AMBER);
        g.fill(cx - 4, cy - r - 3, cx + 5, cy - r, AirshipHelmTheme.AMBER);

        if (Math.abs(pivotCmd) > 0.04f) {
            int dir = pivotCmd > 0 ? 1 : -1;
            int ax = cx + dir * 12;
            g.fill(ax, cy - r + 9, ax + dir * 7, cy - r + 12, AirshipHelmTheme.AMBER);
        }

        drawGlassArc(g, cx, cy, r - 2);

        String hdg = String.format("%03.0f", headingDeg);
        int bw = font.width(hdg) + 10;
        int bx = cx - bw / 2;
        int by = cy + r + 6;
        g.fill(bx - 1, by - 1, bx + bw + 1, by + 13, AirshipHelmTheme.BRASS_DIM);
        g.fill(bx, by, bx + bw, by + 12, 0xFF0A0C10);
        g.drawCenteredString(font, hdg, cx, by + 2, AirshipHelmTheme.BRASS_HOT);
        String sub = hold ? String.format("→%03.0f", holdTargetDeg) : "航向";
        g.drawCenteredString(font, sub, cx, by + 14,
                hold ? AirshipHelmTheme.AMBER : AirshipHelmTheme.IVORY_DIM);
    }

    private static void drawGlassArc(GuiGraphics g, int cx, int cy, int r) {
        for (int a = -50; a <= 20; a += 3) {
            double rad = Math.toRadians(a - 90);
            int x = cx + (int) (Math.cos(rad) * (r - 3));
            int y = cy + (int) (Math.sin(rad) * (r - 3));
            int alpha = 0x18 + (20 - Math.abs(a + 15)) / 2;
            g.fill(x, y, x + 2, y + 1, (Math.min(0x40, alpha) << 24) | 0xFFFFFF);
        }
    }

    public static float[] stickFromClick(double mx, double my, int cx, int cy, int r) {
        float nx = (float) ((mx - cx) / (double) Math.max(1, r));
        float ny = (float) ((cy - my) / (double) Math.max(1, r));
        float len = (float) Math.sqrt(nx * nx + ny * ny);
        if (len > 1f) {
            nx /= len;
            ny /= len;
        }
        return new float[]{Mth.clamp(nx, -1f, 1f), Mth.clamp(ny, -1f, 1f)};
    }

    public static boolean hit(double mx, double my, int cx, int cy, int r) {
        double dx = mx - cx;
        double dy = my - cy;
        return dx * dx + dy * dy <= (r + 8.0) * (r + 8.0);
    }

    private static void thickLine(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        int steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        if (steps < 1) {
            g.fill(x0, y0, x0 + 1, y0 + 1, color);
            return;
        }
        for (int i = 0; i <= steps; i++) {
            int x = x0 + (x1 - x0) * i / steps;
            int y = y0 + (y1 - y0) * i / steps;
            g.fill(x, y, x + 1, y + 1, color);
        }
    }

    private static int skyColor(float t) {
        t = Mth.clamp(-t, 0f, 1f);
        return 0xFF000000 | AirshipHelmTheme.lerpRgb(0x3A6A90, 0x152838, t);
    }

    private static int groundColor(float t) {
        t = Mth.clamp(t, 0f, 1f);
        return 0xFF000000 | AirshipHelmTheme.lerpRgb(0x6A5030, 0x2A2010, t);
    }

    private static void fillCircle(GuiGraphics g, int cx, int cy, int r, int color) {
        int r2 = r * r;
        for (int dy = -r; dy <= r; dy++) {
            int half = (int) Math.sqrt(Math.max(0, r2 - dy * dy));
            g.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, color);
        }
    }

    private static void drawRing(GuiGraphics g, int cx, int cy, int r, int color) {
        for (int a = 0; a < 360; a += 2) {
            double rad = Math.toRadians(a);
            int x = cx + (int) Math.round(Math.cos(rad) * r);
            int y = cy + (int) Math.round(Math.sin(rad) * r);
            g.fill(x, y, x + 1, y + 1, color);
        }
    }
}
