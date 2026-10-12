package com.yourname.radaraddon.client.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * 飞艇驾驶台专属视觉：深海舰桥木饰 + 黄铜仪表，告别廉价青色赛博框。
 */
public final class AirshipHelmTheme {

    private AirshipHelmTheme() {}

    // 深海舰桥
    public static final int WOOD_DEEP = 0xFF1A1410;
    public static final int WOOD_MID = 0xFF2A2218;
    public static final int WOOD_LIGHT = 0xFF3A3024;
    public static final int PANEL = 0xFF121820;
    public static final int PANEL_INSET = 0xFF0A0E14;
    public static final int BRASS = 0xFFC4A35A;
    public static final int BRASS_DIM = 0xFF8A7040;
    public static final int BRASS_HOT = 0xFFE8D090;
    public static final int BRASS_GLOW = 0x44C4A35A;
    public static final int IVORY = 0xFFE8E0D0;
    public static final int IVORY_DIM = 0xFF9A9080;
    public static final int SEA = 0xFF2A6A8A;
    public static final int SEA_BRIGHT = 0xFF4AB0D0;
    public static final int AMBER = 0xFFE8A040;
    public static final int EMERALD = 0xFF5AD080;
    public static final int CRIMSON = 0xFFD05050;
    public static final int HEADER_H = 26;

    public static float pulse() {
        return 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 520.0);
    }

    public static float breath() {
        return 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 900.0);
    }

    /** 整窗外框：木饰底板 + 黄铜双边 + 铆钉角。 */
    public static void drawBridgeWindow(GuiGraphics g, Font font, String title,
                                        int x, int y, int w, int h) {
        // 投下阴影
        g.fill(x + 5, y + 5, x + w + 5, y + h + 5, 0x80000000);
        g.fill(x + 2, y + 2, x + w + 2, y + h + 2, 0x50000000);

        // 外层黄铜边
        g.fill(x, y, x + w, y + h, BRASS_DIM);
        // 木饰主体
        g.fillGradient(x + 3, y + 3, x + w - 3, y + h - 3, WOOD_DEEP, WOOD_MID);
        // 细密木纹
        for (int i = 6; i < h - 6; i += 5) {
            int c = (i / 5) % 2 == 0 ? 0x0CFFFFFF : 0x08000000;
            g.fill(x + 4, y + i, x + w - 4, y + i + 1, c);
        }
        // 内黄铜线
        drawBorder(g, x + 3, y + 3, w - 6, h - 6, BRASS);
        drawBorder(g, x + 5, y + 5, w - 10, h - 10, 0x66C4A35A);

        // 顶栏铭牌
        g.fill(x + 4, y + 4, x + w - 4, y + HEADER_H, 0xFF0E1218);
        g.fillGradient(x + 4, y + 4, x + w - 4, y + HEADER_H, 0x33C4A35A, 0x00000000);
        float p = pulse();
        int lineA = 0x60 + (int) (0x50 * p);
        g.fill(x + 6, y + HEADER_H - 2, x + w - 6, y + HEADER_H - 1, (lineA << 24) | 0xC4A35A);

        // 标题黄铜牌
        int tw = font.width(title);
        int plateW = tw + 28;
        int plateX = x + (w - plateW) / 2;
        int plateY = y + 6;
        g.fill(plateX, plateY, plateX + plateW, plateY + 14, BRASS_DIM);
        g.fill(plateX + 1, plateY + 1, plateX + plateW - 1, plateY + 13, 0xFF1A1810);
        g.fill(plateX + 2, plateY + 2, plateX + plateW - 2, plateY + 3, 0x44E8D090);
        g.drawString(font, title, plateX + 14, plateY + 3, BRASS_HOT, false);
        // 牌两侧装饰线
        g.fill(x + 14, plateY + 7, plateX - 4, plateY + 8, BRASS_GLOW);
        g.fill(plateX + plateW + 4, plateY + 7, x + w - 14, plateY + 8, BRASS_GLOW);

        // 四角铆钉
        drawRivet(g, x + 8, y + 8);
        drawRivet(g, x + w - 12, y + 8);
        drawRivet(g, x + 8, y + h - 12);
        drawRivet(g, x + w - 12, y + h - 12);

        // 底部内凹工作区
        g.fill(x + 8, y + HEADER_H + 2, x + w - 8, y + h - 8, PANEL_INSET);
        g.fillGradient(x + 8, y + HEADER_H + 2, x + w - 8, y + HEADER_H + 10, 0x28000000, 0x00000000);
    }

    public static void drawRivet(GuiGraphics g, int x, int y) {
        g.fill(x, y, x + 4, y + 4, BRASS_DIM);
        g.fill(x + 1, y + 1, x + 3, y + 3, BRASS_HOT);
        g.fill(x + 1, y + 1, x + 2, y + 2, 0x88FFFFFF);
    }

    /** 凹入仪表井（带黄铜边框与内阴影）。 */
    public static void drawWell(GuiGraphics g, int x, int y, int w, int h, boolean hot) {
        g.fill(x, y, x + w, y + h, BRASS_DIM);
        g.fill(x + 2, y + 2, x + w - 2, y + h - 2, hot ? 0xFF1A2830 : PANEL);
        g.fillGradient(x + 3, y + 3, x + w - 3, y + h - 3, 0xFF0C1018, 0xFF151C28);
        g.fill(x + 3, y + 3, x + w - 3, y + 4, hot ? 0x55C4A35A : 0x22C4A35A);
        g.fill(x + 3, y + h - 5, x + w - 3, y + h - 3, 0x40000000);
        drawBorder(g, x + 1, y + 1, w - 2, h - 2, hot ? BRASS_HOT : BRASS);
        // 角螺丝
        drawRivet(g, x + 3, y + 3);
        drawRivet(g, x + w - 7, y + 3);
        drawRivet(g, x + 3, y + h - 7);
        drawRivet(g, x + w - 7, y + h - 7);
    }

    public static void drawSectionPlate(GuiGraphics g, Font font, String label, int x, int y, int w) {
        g.fill(x, y, x + w, y + 11, 0xFF0A0C10);
        g.fill(x, y, x + 3, y + 11, BRASS);
        g.fill(x + 3, y, x + 4, y + 11, BRASS_GLOW);
        g.drawString(font, label, x + 7, y + 2, BRASS_HOT, false);
        int lx = x + 8 + font.width(label);
        if (lx < x + w - 6) {
            g.fill(lx, y + 5, x + w - 4, y + 6, 0x44C4A35A);
        }
    }

    /** 状态灯：玻璃灯罩风格。 */
    public static int drawLampChip(GuiGraphics g, Font font, String text, int x, int y,
                                   int color, boolean on) {
        int tw = font.width(text);
        int w = tw + 16;
        int h = 13;
        g.fill(x, y, x + w, y + h, 0xFF080A0E);
        drawBorder(g, x, y, w, h, on ? color : BRASS_DIM);
        // 灯珠
        int lx = x + 3;
        int ly = y + 3;
        g.fill(lx, ly, lx + 6, ly + 7, on ? color : 0xFF303038);
        if (on) {
            float b = breath();
            int glow = (int) (0x40 + 0x50 * b);
            g.fill(lx - 1, ly - 1, lx + 7, ly + 8, (glow << 24) | (color & 0x00FFFFFF));
            g.fill(lx + 1, ly + 1, lx + 3, ly + 3, 0xAAFFFFFF);
        }
        g.drawString(font, text, x + 12, y + 3, on ? IVORY : IVORY_DIM, false);
        return w;
    }

    /** 航空高度带。 */
    public static void drawAltitudeTape(GuiGraphics g, Font font,
                                        int x, int y, int w, int h,
                                        float cur, float tgt,
                                        float minY, float maxY,
                                        boolean connected, boolean hover) {
        drawWell(g, x, y, w, h, hover);
        int ix = x + 4, iy = y + 4, iw = w - 8, ih = h - 8;
        // 天/地分层
        float seaAlt = 63f;
        int seaPx = iy + altToPx(seaAlt, ih, minY, maxY);
        seaPx = Mth.clamp(seaPx, iy + 2, iy + ih - 3);
        for (int row = iy; row < seaPx; row++) {
            float t = (row - iy) / (float) Math.max(1, seaPx - iy);
            int c = lerpRgb(0x2A4A68, 0x0E1828, t);
            g.fill(ix, row, ix + iw, row + 1, 0xFF000000 | c);
        }
        for (int row = seaPx; row < iy + ih; row++) {
            float t = (row - seaPx) / (float) Math.max(1, iy + ih - seaPx);
            int c = lerpRgb(0x2A3820, 0x101808, t);
            g.fill(ix, row, ix + iw, row + 1, 0xFF000000 | c);
        }
        g.fill(ix, seaPx, ix + iw, seaPx + 1, 0xAAC4A35A);

        // 刻度
        for (int alt = (int) minY; alt <= (int) maxY; alt += 40) {
            int py = iy + altToPx(alt, ih, minY, maxY);
            if (py < iy + 2 || py > iy + ih - 2) continue;
            boolean major = alt % 80 == 0;
            g.fill(ix, py, ix + (major ? 8 : 4), py + 1, major ? BRASS : BRASS_DIM);
            if (major) {
                String s = Integer.toString(alt);
                g.drawString(font, s, ix + 9, py - 3, IVORY_DIM, false);
            }
        }

        int tgtPx = Mth.clamp(iy + altToPx(tgt, ih, minY, maxY), iy + 3, iy + ih - 4);
        int curPx = Mth.clamp(iy + altToPx(cur, ih, minY, maxY), iy + 5, iy + ih - 6);
        // 目标—当前连线
        int a0 = Math.min(curPx, tgtPx), a1 = Math.max(curPx, tgtPx);
        if (a1 - a0 > 2) {
            g.fill(ix + iw / 2 - 2, a0, ix + iw / 2 + 3, a1, 0x44C4A35A);
        }
        // 目标虫标（黄铜三角）
        g.fill(ix + 1, tgtPx - 1, ix + 6, tgtPx + 2, AMBER);
        g.fill(ix + iw - 6, tgtPx - 1, ix + iw - 1, tgtPx + 2, AMBER);
        g.fill(ix + 6, tgtPx, ix + iw - 6, tgtPx + 1, 0x88E8A040);

        // 当前高度盒
        int mark = connected ? EMERALD : IVORY_DIM;
        g.fill(ix + iw / 2 - 5, curPx - 6, ix + iw / 2 + 6, curPx + 7, 0xCC0A0C10);
        drawBorder(g, ix + iw / 2 - 5, curPx - 6, 11, 13, mark);
        g.fill(ix + iw / 2 - 1, curPx - 2, ix + iw / 2 + 2, curPx + 3, mark);
    }

    private static int altToPx(float alt, int h, float minY, float maxY) {
        float t = (alt - minY) / (maxY - minY);
        return (int) ((1f - Mth.clamp(t, 0f, 1f)) * h);
    }

    /** 双极油门/舵条：黄铜端盖 + 刻度 + 游标。 */
    public static void drawBipolarHelmBar(GuiGraphics g, Font font,
                                          int x, int y, int w, int h,
                                          float v, int fillColor, String label) {
        g.drawString(font, label, x, y - 10, IVORY_DIM, false);
        String val = String.format("%+.0f%%", v * 100f);
        g.drawString(font, val, x + w - font.width(val), y - 10, fillColor, false);

        // 端盖
        g.fill(x, y, x + 4, y + h, BRASS_DIM);
        g.fill(x + w - 4, y, x + w, y + h, BRASS_DIM);
        g.fill(x + 1, y + 1, x + 3, y + h - 1, BRASS);
        g.fill(x + w - 3, y + 1, x + w - 1, y + h - 1, BRASS);

        // 轨道
        g.fill(x + 4, y, x + w - 4, y + h, 0xFF080A0E);
        drawBorder(g, x + 4, y, w - 8, h, BRASS_DIM);
        g.fill(x + 5, y + 1, x + w - 5, y + 2, 0x22C4A35A);

        int mid = x + w / 2;
        g.fill(mid - 1, y + 1, mid + 1, y + h - 1, BRASS_DIM);
        // 刻度
        for (int i = 1; i < 8; i++) {
            int tx = x + 4 + (w - 8) * i / 8;
            g.fill(tx, y + h - 4, tx + 1, y + h - 1, 0x66C4A35A);
        }

        int px = x + (int) ((Mth.clamp(v, -1f, 1f) + 1f) * 0.5f * w);
        int x0 = Math.min(mid, px);
        int x1 = Math.max(mid, px);
        if (x1 > x0 + 1) {
            g.fill(x0, y + 3, x1, y + h - 3, 0x55000000 | (fillColor & 0x00FFFFFF));
            g.fill(x0, y + 4, x1, y + h - 4, fillColor);
            g.fill(x0, y + 4, x1, y + 5, 0x66FFFFFF);
        }
        // 黄铜游标
        g.fill(px - 2, y - 1, px + 3, y + h + 1, BRASS);
        g.fill(px - 1, y, px + 2, y + h, BRASS_HOT);
        g.fill(px, y + 2, px + 1, y + h - 2, 0x88FFFFFF);
    }

    /** 底部指标铭牌。 */
    public static void drawMetricPlate(GuiGraphics g, Font font,
                                       int x, int y, int w, int h,
                                       String label, String value, int accent) {
        g.fill(x, y, x + w, y + h, BRASS_DIM);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF101418);
        g.fill(x + 2, y + 2, x + w - 2, y + 3, 0x33C4A35A);
        g.fill(x + 2, y + 2, x + 4, y + h - 2, accent);
        g.drawString(font, label, x + 8, y + 3, IVORY_DIM, false);
        g.drawString(font, value, x + 8, y + 13, accent, false);
    }

    public static void drawBorder(GuiGraphics g, int x, int y, int w, int h, int c) {
        g.fill(x, y, x + w, y + 1, c);
        g.fill(x, y + h - 1, x + w, y + h, c);
        g.fill(x, y, x + 1, y + h, c);
        g.fill(x + w - 1, y, x + w, y + h, c);
    }

    public static int lerpRgb(int a, int b, float t) {
        t = Mth.clamp(t, 0f, 1f);
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return ((int) (ar + (br - ar) * t) << 16)
                | ((int) (ag + (bg - ag) * t) << 8)
                | (int) (ab + (bb - ab) * t);
    }
}
