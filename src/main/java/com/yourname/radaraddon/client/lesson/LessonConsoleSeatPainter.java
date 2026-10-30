package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.radar.RadarSetState;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 思索操作台席位视角（示意）：坐在 {@code search_operator} 模板椅子上看出去——上排 4 块竖板、下排 4 块台面、右边核心端口座。
 * 部件位置、铭牌、种类照模板 JSON（data/radaraddon/console_templates/search_operator.json）；3×3 PPI 用琥珀荧光
 * （{@code PpiPalette.AMBER} #FFA826 / 底 #0E0B07）。这不是真机的面板渲染，只说明"哪个部件在哪、开了会怎样"。
 * vals：pwr、tx、tws、warm(预热中)、ok(开机完成)、range(0..5)、ctr(扇区中心度)、half(扇区半角度)、hot(高亮的部件铭牌)、
 * bar(动作栏：语言键|参数…)。必须顶层类。
 */
public final class LessonConsoleSeatPainter {

    public static final int NW = 420;
    public static final int NH = 250;

    private static final int AMBER = 0xFFFFA826;
    private static final int AMBER_DIM = 0xFF7A4E10;
    private static final int GLASS = 0xFF0E0B07;
    private static final int METAL = 0xFF2E3436;
    private static final int METAL_HI = 0xFF4A5256;
    private static final int LABEL = 0xFFD8D2C0;
    private static final int CELL = 22;
    private static final int WALL_Y = 14;
    private static final int DESK_Y = 120;
    private static final int X0 = 12;

    private LessonConsoleSeatPainter() {}

    public static boolean uses(LessonPlayer p) {
        return p != null && "console_seat".equals(p.gui);
    }

    /** 面板列号 0..3 = 操作员看出去从左到右：模板 -4,-3,-2,-1 列（w4/d4 在最左）。 */
    private static int col(int panel) {
        return X0 + (4 - panel) * (CELL * 4 + 6);
    }

    private static int cellX(int panel, int cx) {
        return col(panel) + cx * CELL;
    }

    private static int wallY(int cy, int h) {
        return WALL_Y + (4 - cy - h) * CELL;
    }

    private static int deskY(int cy, int h) {
        return DESK_Y + (4 - cy - h) * (CELL * 3 / 4);
    }

    public static void paintNative(GuiGraphics g, Font font, LessonPlayer p) {
        g.fillGradient(0, 0, NW, NH, 0xFF15181A, 0xFF0A0C0D);
        for (int panel = 1; panel <= 4; panel++) {
            int x = col(panel);
            g.fill(x - 2, WALL_Y - 2, x + CELL * 4 + 2, WALL_Y + CELL * 4 + 2, METAL);
            LessonUiKit.stroke(g, x - 2, WALL_Y - 2, CELL * 4 + 4, CELL * 4 + 4, METAL_HI);
            int dh = CELL * 3;
            g.fill(x - 6, DESK_Y - 2, x + CELL * 4 + 6, DESK_Y + dh + 2, 0xFF262B2D);
            LessonUiKit.stroke(g, x - 6, DESK_Y - 2, CELL * 4 + 12, dh + 4, METAL_HI);
        }
        int coreX = col(1) + CELL * 4 + 10;
        g.fill(coreX, WALL_Y + CELL * 2, NW - 6, DESK_Y + CELL * 3, 0xFF3A3F42);
        LessonUiKit.stroke(g, coreX, WALL_Y + CELL * 2, NW - 6 - coreX, DESK_Y + CELL * 3 - WALL_Y - CELL * 2, METAL_HI);
        g.drawCenteredString(font, "CORE", (coreX + NW - 6) / 2, WALL_Y + CELL * 2 + 4, LABEL);
        boolean on = p.on("ok");
        boolean tx = on && p.on("tx");

        // 竖板 w1：指示灯与表
        lamp(g, font, p, 1, 0, 3, "PWR OK", on, 0xFF3CFF6A);
        lamp(g, font, p, 1, 1, 3, "WARM", p.on("warm") && LessonUiKit.blink(p, 6), AMBER);
        lamp(g, font, p, 1, 2, 3, "TX ON", tx, 0xFFFF6040);
        lamp(g, font, p, 1, 3, 3, "ANT", p.on("pwr"), 0xFF3CFF6A);
        lamp(g, font, p, 1, 0, 2, "JAM", false, 0xFFFF6040);
        lamp(g, font, p, 1, 1, 2, "DLINK", false, 0xFF3CFF6A);
        meter(g, font, p, 1, 0, 0, "ANT AZ", on ? (p.tick % 360) / 360f : 0f);
        meter(g, font, p, 1, 1, 0, "RANGE", on ? p.num("range", 2) / 5f : 0f);
        // w2：3×3 PPI
        ppi(g, font, p, cellX(2, 0), wallY(0, 3), CELL * 3, on, tx);
        label(g, font, p, cellX(2, 3), wallY(3, 1), "PPI");
        // w3：B 显 2×2、A 显 2×1
        scope(g, cellX(3, 0), wallY(0, 2), CELL * 2, CELL * 2, on && tx, p, false);
        scope(g, cellX(3, 2), wallY(3, 1), CELL * 2, CELL, on && tx, p, true);
        label(g, font, p, cellX(3, 2), wallY(0, 1), "B-SCOPE");
        label(g, font, p, cellX(3, 2), wallY(2, 1), "A-SCOPE");
        // w4：数码管
        digits(g, font, p, 4, 0, 3, "ANT AZ", on ? String.format("%03d", p.tick % 360) : "---");
        digits(g, font, p, 4, 2, 3, "CONTACTS", tx ? "2" : "-");
        digits(g, font, p, 4, 0, 2, "RANGE M", on ? String.valueOf(RadarSetState.RANGE_STEPS[clampRange(p)]) : "----");

        // 台面 d1：拨杆与旋钮
        toggle(g, font, p, 1, 0, 3, "PWR", p.on("pwr"));
        toggle(g, font, p, 1, 1, 3, "TX", p.on("tx"));
        toggle(g, font, p, 1, 2, 3, "TWS", p.on("tws"));
        toggle(g, font, p, 1, 3, 3, "MTI", false);
        toggle(g, font, p, 1, 0, 2, "DLINK", false);
        knob(g, font, p, 1, 1, 2, "RANGE", clampRange(p) / 5f);
        knob(g, font, p, 1, 2, 2, "GAIN", 0.6f);
        knob(g, font, p, 1, 3, 2, "BRIGHT", 0.8f);
        knob(g, font, p, 1, 0, 1, "FREQ", 0.5f);
        // d2：扇区手轮
        wheel(g, font, p, 2, 0, 0, "SECTOR", p.num("ctr", 0));
        wheel(g, font, p, 2, 2, 0, "WIDTH", p.num("half", 45));
        // d3：方位标线手轮、距离标线旋钮
        wheel(g, font, p, 3, 0, 0, "AZ MARK", 30);
        knob(g, font, p, 3, 2, 0, "RNG MARK", 0.4f);
        // d4：按钮与端子
        button(g, font, p, 4, 0, 3, "IFF");
        button(g, font, p, 4, 1, 3, "MARK");
        button(g, font, p, 4, 2, 3, "FCR");

        String bar = p.val("bar", "");
        if (!bar.isEmpty()) {
            String[] parts = bar.split("\\|");
            Object[] args = new Object[parts.length - 1];
            System.arraycopy(parts, 1, args, 0, args.length);
            g.drawCenteredString(font, LessonUiKit.tr(parts[0], args), NW / 2, NH - 14, 0xFFFFFFFF);
        }
        g.fill(NW / 2, NH / 2 - 3, NW / 2 + 1, NH / 2 + 4, 0xC0FFFFFF);
        g.fill(NW / 2 - 3, NH / 2, NW / 2 + 4, NH / 2 + 1, 0xC0FFFFFF);
        LessonUiKit.keycap(g, font, p, NW);
    }

    private static int clampRange(LessonPlayer p) {
        return Math.max(0, Math.min(RadarSetState.RANGE_STEPS.length - 1, p.num("range", 2)));
    }

    private static boolean hot(LessonPlayer p, String lab) {
        return lab.equals(p.val("hot", ""));
    }

    private static void label(GuiGraphics g, Font font, LessonPlayer p, int x, int y, String lab) {
        g.fill(x + 1, y + 6, x + CELL * 2 - 1, y + 16, 0xFF1C1F20);
        g.drawString(font, font.plainSubstrByWidth(lab, CELL * 2 - 4), x + 3, y + 7, LABEL, false);
    }

    private static void lamp(GuiGraphics g, Font font, LessonPlayer p, int panel, int cx, int cy, String lab, boolean lit, int col) {
        int x = cellX(panel, cx);
        int y = wallY(cy, 1);
        g.fill(x + 7, y + 3, x + 15, y + 11, lit ? col : 0xFF202426);
        LessonUiKit.stroke(g, x + 6, y + 2, 10, 10, 0xFF111111);
        small(g, font, x, y + 13, lab, hot(p, lab));
    }

    private static void meter(GuiGraphics g, Font font, LessonPlayer p, int panel, int cx, int cy, String lab, float v) {
        int x = cellX(panel, cx);
        int y = wallY(cy, 1);
        g.fill(x + 2, y + 2, x + CELL - 2, y + 13, 0xFFE8E2CC);
        int nx = x + 4 + Math.round(v * (CELL - 8));
        g.fill(nx, y + 4, nx + 1, y + 12, 0xFFB01010);
        small(g, font, x, y + 14, lab, hot(p, lab));
    }

    private static void digits(GuiGraphics g, Font font, LessonPlayer p, int panel, int cx, int cy, String lab, String v) {
        int x = cellX(panel, cx);
        int y = wallY(cy, 1);
        g.fill(x + 1, y + 2, x + CELL * 2 - 1, y + 13, 0xFF100404);
        g.drawString(font, v, x + CELL * 2 - 3 - font.width(v), y + 4, 0xFFFF4020, false);
        small(g, font, x, y + 14, lab, hot(p, lab));
    }

    private static void toggle(GuiGraphics g, Font font, LessonPlayer p, int panel, int cx, int cy, String lab, boolean up) {
        int x = cellX(panel, cx);
        int y = deskY(cy, 1);
        g.fill(x + 8, y + 2, x + 14, y + 12, 0xFF151718);
        g.fill(x + 10, up ? y - 2 : y + 8, x + 12, up ? y + 6 : y + 15, 0xFFC8C8C8);
        small(g, font, x, y + 11, lab, hot(p, lab));
    }

    private static void knob(GuiGraphics g, Font font, LessonPlayer p, int panel, int cx, int cy, String lab, float v) {
        int x = cellX(panel, cx) + CELL / 2;
        int y = deskY(cy, 1) + 6;
        g.fill(x - 5, y - 5, x + 6, y + 6, 0xFF101213);
        double a = Math.toRadians(-135 + 270 * v - 90);
        int tx = x + (int) Math.round(Math.cos(a) * 4);
        int ty = y + (int) Math.round(Math.sin(a) * 4);
        g.fill(Math.min(x, tx), Math.min(y, ty), Math.max(x, tx) + 1, Math.max(y, ty) + 1, 0xFFE0E0E0);
        small(g, font, x - CELL / 2, y + 5, lab, hot(p, lab));
    }

    private static void wheel(GuiGraphics g, Font font, LessonPlayer p, int panel, int cx, int cy, String lab, int deg) {
        int x = cellX(panel, cx) + CELL;
        int y = deskY(cy, 2) + CELL * 3 / 4;
        com.yourname.radaraddon.client.screen.RadarGuiTheme.drawCircle(g, x, y, 12, 0xFF8A8F92);
        com.yourname.radaraddon.client.screen.RadarGuiTheme.drawCircle(g, x, y, 11, 0xFF5A5F62);
        double a = Math.toRadians(deg - 90);
        com.yourname.radaraddon.client.screen.RadarGuiTheme.drawLine(g, x, y,
                x + (int) Math.round(Math.cos(a) * 11), y + (int) Math.round(Math.sin(a) * 11), 0xFFE0E0E0);
        small(g, font, x - CELL, y + 13, lab + " " + deg + "°", hot(p, lab));
    }

    private static void button(GuiGraphics g, Font font, LessonPlayer p, int panel, int cx, int cy, String lab) {
        int x = cellX(panel, cx);
        int y = deskY(cy, 1);
        g.fill(x + 6, y + 2, x + 16, y + 10, 0xFF8A1A10);
        LessonUiKit.stroke(g, x + 5, y + 1, 12, 10, 0xFF111111);
        small(g, font, x, y + 11, lab, hot(p, lab));
    }

    private static void small(GuiGraphics g, Font font, int x, int y, String lab, boolean hot) {
        g.pose().pushPose();
        g.pose().translate(x + CELL / 2f, y, 0);
        g.pose().scale(0.5f, 0.5f, 1f);
        g.drawCenteredString(font, lab, 0, 0, hot ? AMBER : LABEL);
        g.pose().popPose();
        if (hot) LessonUiKit.stroke(g, x - 1, y - 14, CELL + 2, 20, AMBER);
    }

    /** 琥珀 PPI：圆扫或扇扫，开机前暗屏噪点。 */
    private static void ppi(GuiGraphics g, Font font, LessonPlayer p, int x, int y, int size, boolean on, boolean tx) {
        g.fill(x, y, x + size, y + size, GLASS);
        int cx = x + size / 2;
        int cy = y + size / 2;
        int r = size / 2 - 3;
        if (!on) {
            for (int i = 0; i < 40; i++) {
                int nx = x + (int) ((i * 37 + p.tick * 13) % size);
                int ny = y + (int) ((i * 53 + p.tick * 7) % size);
                g.fill(nx, ny, nx + 1, ny + 1, 0x40FFA826);
            }
            return;
        }
        com.yourname.radaraddon.client.screen.RadarGuiTheme.drawCircle(g, cx, cy, r, AMBER_DIM);
        com.yourname.radaraddon.client.screen.RadarGuiTheme.drawCircle(g, cx, cy, r / 2, 0x807A4E10);
        boolean tws = p.on("tws");
        int ctr = p.num("ctr", 0);
        int half = Math.max(10, Math.min(75, p.num("half", 45)));
        double sweep;
        if (tws) {
            double ph = (p.tick * 2.5) % (half * 4);
            sweep = ctr - half + (ph < half * 2 ? ph : half * 4 - ph);
            for (int s : new int[]{ctr - half, ctr + half}) {
                double a = Math.toRadians(s - 90);
                com.yourname.radaraddon.client.screen.RadarGuiTheme.drawLine(g, cx, cy,
                        cx + (int) Math.round(Math.cos(a) * r), cy + (int) Math.round(Math.sin(a) * r), AMBER_DIM);
            }
        } else {
            sweep = (p.tick * 3.4) % 360;
        }
        if (tx) {
            double a = Math.toRadians(sweep - 90);
            com.yourname.radaraddon.client.screen.RadarGuiTheme.drawLine(g, cx, cy,
                    cx + (int) Math.round(Math.cos(a) * r), cy + (int) Math.round(Math.sin(a) * r), AMBER);
            g.fill(cx + r / 3, cy - r / 2, cx + r / 3 + 2, cy - r / 2 + 2, AMBER);
            g.fill(cx - r / 2, cy + r / 4, cx - r / 2 + 2, cy + r / 4 + 2, 0xC0FFA826);
        }
        g.fill(cx, cy, cx + 1, cy + 1, AMBER);
    }

    private static void scope(GuiGraphics g, int x, int y, int w, int h, boolean live, LessonPlayer p, boolean aScope) {
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, GLASS);
        if (!live) return;
        int base = y + h - 4;
        if (aScope) {
            for (int i = 2; i < w - 2; i++) {
                int amp = (i % 9 == 0 || i == w / 2) ? h / 2 : ((i * 7 + p.tick) % 3);
                g.fill(x + i, base - amp, x + i + 1, base, AMBER);
            }
        } else {
            g.fill(x + w / 3, y + h / 3, x + w / 3 + 3, y + h / 3 + 2, AMBER);
            g.fill(x + w * 2 / 3, y + h / 2, x + w * 2 / 3 + 3, y + h / 2 + 2, 0xC0FFA826);
        }
    }
}
