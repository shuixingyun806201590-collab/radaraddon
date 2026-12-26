package com.yourname.radaraddon.client.hmd;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.client.GuiShaderSafeMesh;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * F-35 式头瞄符号：十字、TD、caret、航向/速度/高度带。ARGB，带 1px 磷光辉光。
 */
public final class HmdSymbology {

    public static final int DEF_PHOS = 0xFF3CFF6A;
    public static final int DEF_AMBER = 0xFFE8A830;
    /** IFF 友军：蓝色，不用磷光绿/青。 */
    public static final int DEF_FRIEND = 0xFF3D8BFF;
    public static final int DEF_MISSILE = 0xFFFF4040;
    public static final int DEF_CUE = 0xFFE8D040;

    public static int PHOS = DEF_PHOS;
    public static int AMBER = DEF_AMBER;
    public static int FRIEND = DEF_FRIEND;
    public static int MISSILE = DEF_MISSILE;
    public static int CUE = DEF_CUE;
    public static final int WHITE = 0xFFFFFFFF;
    public static final int DIM = 0xFF2A5A38;

    private static final boolean LEGACY_MARKS = Boolean.getBoolean("radaraddon.hudLegacyMarks");

    private HmdSymbology() {}

    /** 武器官面罩：琥珀投弹 HUD，和驾驶员青绿搜索面罩拆开。 */
    public static final int WSO_PHOS = 0xFFE8A830;
    public static final int WSO_AMBER = 0xFFFFC44A;
    public static final int WSO_CUE = 0xFFFFE08A;

    public static void applyHudPalette() {
        PHOS = HudLayoutPrefs.phos();
        AMBER = HudLayoutPrefs.amber();
        CUE = HudLayoutPrefs.cue();
        FRIEND = HudLayoutPrefs.friend();
        MISSILE = HudLayoutPrefs.missile();
    }

    public static void applyWsoHudPalette() {
        applyHudPalette();
        PHOS = WSO_PHOS;
        AMBER = WSO_AMBER;
        CUE = WSO_CUE;
    }

    public static void restoreHudPalette() {
        PHOS = DEF_PHOS;
        AMBER = DEF_AMBER;
        CUE = DEF_CUE;
        FRIEND = DEF_FRIEND;
        MISSILE = DEF_MISSILE;
    }

    public static int pushPhos(int color) {
        int prev = PHOS;
        PHOS = color == 0 ? prev : (0xFF000000 | (color & 0x00FFFFFF));
        return prev;
    }

    public static int withAlpha(int argb, float a01) {
        int a = Mth.clamp((int) (((argb >>> 24) & 0xFF) * a01), 0, 255);
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    public static int glowOf(int argb) {
        int a = Math.min(0x66, Math.max(0x28, ((argb >>> 24) & 0xFF) * 2 / 5));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    // Keep adjacent marks in the same GUI batch as the lines and radar grid.
    // Leave text, scissor and item boundaries to their existing callers.
    static void fillMark(GuiGraphics g, int left, int top, int right, int bottom, int color) {
        if (LEGACY_MARKS || left >= right || top >= bottom) {
            g.fill(left, top, right, bottom, color);
            return;
        }
        bar(g, left, top, right, bottom, color);
    }

    private static void bar(GuiGraphics g,int left,int top,int right,int bottom,int color){
        var out=com.yourname.radaraddon.client.GuiShaderSafeMesh.quads(g);
        com.yourname.radaraddon.client.GuiShaderSafeMesh.quad(out,g.pose().last().pose(),
                right,bottom,right,top,left,top,left,bottom,
                ((color>>>16)&255)/255f,((color>>>8)&255)/255f,(color&255)/255f,(color>>>24)/255f);
    }

    public static void hLine(GuiGraphics g, int x0, int x1, int y, int color) {
        if (x1 < x0) {
            int t = x0;
            x0 = x1;
            x1 = t;
        }
        bar(g,x0, y - 1, x1 + 1, y + 2, glowOf(color));
        bar(g,x0, y, x1 + 1, y + 1, color);
    }

    public static void vLine(GuiGraphics g, int x, int y0, int y1, int color) {
        if (y1 < y0) {
            int t = y0;
            y0 = y1;
            y1 = t;
        }
        bar(g,x - 1, y0, x + 2, y1 + 1, glowOf(color));
        bar(g,x, y0, x + 1, y1 + 1, color);
    }

    public static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        stroke(g, x0, y0, x1, y1, color);
    }

    /**
     * 一段一个四边形，走 {@link GuiShaderSafeMesh}，不逐像素 fill。
     * 半宽约 0.75，端点略伸出，圆上的段才能接上。
     */
    private static void stroke(GuiGraphics g, float x0, float y0, float x1, float y1, int color) {
        int a8 = (color >>> 24) & 0xFF;
        if (g == null || a8 == 0) return;
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 0.5f) {
            int x = Math.round(x0);
            int y = Math.round(y0);
            fillMark(g, x, y, x + 1, y + 1, color);
            return;
        }
        float ix = dx / len;
        float iy = dy / len;
        float hw = 0.75f;
        float nx = -iy * hw;
        float ny = ix * hw;
        float ex = ix * 0.6f;
        float ey = iy * 0.6f;
        float ax = x0 - ex;
        float ay = y0 - ey;
        float bx = x1 + ex;
        float by = y1 + ey;
        float r = ((color >> 16) & 0xFF) / 255f;
        float gg = ((color >> 8) & 0xFF) / 255f;
        float b = (color & 0xFF) / 255f;
        float a = a8 / 255f;
        Matrix4f mat = g.pose().last().pose();
        VertexConsumer vc = GuiShaderSafeMesh.quads(g);
        GuiShaderSafeMesh.quad(vc, mat,
                ax + nx, ay + ny,
                bx + nx, by + ny,
                bx - nx, by - ny,
                ax - nx, ay - ny,
                r, gg, b, a);
    }

    public static void dashedLine(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        int dx = x1 - x0;
        int dy = y1 - y0;
        int n = Math.max(Math.abs(dx), Math.abs(dy));
        if (n <= 0) {
            stroke(g, x0, y0, x1, y1, color);
            return;
        }
        int dash = 3;
        int i = 0;
        while (i <= n) {
            int j = Math.min(n, i + dash - 1);
            stroke(g,
                    x0 + dx * i / (float) n, y0 + dy * i / (float) n,
                    x0 + dx * j / (float) n, y0 + dy * j / (float) n,
                    color);
            i = j + 1 + dash;
        }
    }

    /** 屏幕固定的机头 W（水平仪飞机符号）。 */
    public static void drawWaterlineW(GuiGraphics g, int cx, int cy, int color) {
        hLine(g, cx - 26, cx - 7, cy, color);
        hLine(g, cx + 7, cx + 26, cy, color);
        line(g, cx - 7, cy, cx - 3, cy + 6, color);
        line(g, cx - 3, cy + 6, cx, cy + 1, color);
        line(g, cx, cy + 1, cx + 3, cy + 6, color);
        line(g, cx + 3, cy + 6, cx + 7, cy, color);
        vLine(g, cx, cy - 5, cy - 1, color);
    }

    public static void drawLosCross(GuiGraphics g, int cx, int cy, int arm, boolean flashWhite, boolean tdcDot, float alpha) {
        int col = withAlpha(flashWhite ? WHITE : PHOS, alpha);
        hLine(g, cx - arm, cx - 4, cy, col);
        hLine(g, cx + 4, cx + arm, cy, col);
        vLine(g, cx, cy - arm, cy - 4, col);
        vLine(g, cx, cy + 4, cy + arm, col);
        fillMark(g, cx - 1, cy - 1, cx + 2, cy + 2, glowOf(col));
        fillMark(g, cx, cy, cx + 1, cy + 1, col);
        if (tdcDot) {
            fillMark(g, cx - 2, cy - 2, cx + 3, cy + 3, glowOf(col));
            fillMark(g, cx - 1, cy - 1, cx + 2, cy + 2, col);
        }
    }

    public static void drawBox(GuiGraphics g, int cx, int cy, int half, int color, boolean corners) {
        int x0 = cx - half, y0 = cy - half, x1 = cx + half, y1 = cy + half;
        if (!corners) {
            hLine(g, x0, x1, y0, color);
            hLine(g, x0, x1, y1, color);
            vLine(g, x0, y0, y1, color);
            vLine(g, x1, y0, y1, color);
            return;
        }
        int L = Math.max(3, half / 2);
        hLine(g, x0, x0 + L, y0, color);
        vLine(g, x0, y0, y0 + L, color);
        hLine(g, x1 - L, x1, y0, color);
        vLine(g, x1, y0, y0 + L, color);
        hLine(g, x0, x0 + L, y1, color);
        vLine(g, x0, y1 - L, y1, color);
        hLine(g, x1 - L, x1, y1, color);
        vLine(g, x1, y1 - L, y1, color);
    }

    /** 矩形四角括号（挂架站选中框）。 */
    public static void corners(GuiGraphics g, int x, int y, int w, int h, int len, int color) {
        int x1 = x + w - 1;
        int y1 = y + h - 1;
        int L = Math.max(3, Math.min(len, Math.min(w, h) / 2));
        hLine(g, x, x + L, y, color);
        vLine(g, x, y, y + L, color);
        hLine(g, x1 - L, x1, y, color);
        vLine(g, x1, y, y + L, color);
        hLine(g, x, x + L, y1, color);
        vLine(g, x, y1 - L, y1, color);
        hLine(g, x1 - L, x1, y1, color);
        vLine(g, x1, y1 - L, y1, color);
    }

    public static void drawDashedBox(GuiGraphics g, int cx, int cy, int half, int color) {
        int x0 = cx - half, y0 = cy - half, x1 = cx + half, y1 = cy + half;
        dashedLine(g, x0, y0, x1, y0, color);
        dashedLine(g, x1, y0, x1, y1, color);
        dashedLine(g, x1, y1, x0, y1, color);
        dashedLine(g, x0, y1, x0, y0, color);
    }

    public static void drawDiamond(GuiGraphics g, int cx, int cy, int r, int color) {
        line(g, cx, cy - r, cx + r, cy, color);
        line(g, cx + r, cy, cx, cy + r, color);
        line(g, cx, cy + r, cx - r, cy, color);
        line(g, cx - r, cy, cx, cy - r, color);
    }

    public static void drawTdBox(GuiGraphics g, int cx, int cy, int half, int color, boolean locked, boolean friend) {
        if (friend) {
            drawIffFriend(g, cx, cy, half, color);
            return;
        }
        if (locked) {
            drawBox(g, cx, cy, half, color, true);
            drawBox(g, cx, cy, half - 1, color, false);
        } else {
            drawDashedBox(g, cx, cy, half, color);
        }
    }

    /** NATO 友军：双环 + 内菱 + 十字刻度。圆用粗步进，避免逐像素 fill 打爆帧。 */
    public static void drawIffFriend(GuiGraphics g, int cx, int cy, int half, int color) {
        int r = Math.max(5, half < 8 ? half + 2 : Math.min(14, half));
        drawCircle(g, cx, cy, r, color, 20);
        drawCircle(g, cx, cy, Math.max(3, r - 3), withAlpha(color, 0.75f), 24);
        drawDiamond(g, cx, cy, Math.max(3, r / 3), color);
        vLine(g, cx, cy - r - 3, cy - r, color);
        vLine(g, cx, cy + r, cy + r + 3, color);
        hLine(g, cx - r - 3, cx - r, cy, color);
        hLine(g, cx + r, cx + r + 3, cy, color);
        fillMark(g, cx - 1, cy - 1, cx + 2, cy + 2, WHITE);
    }

    public static void drawCaret(GuiGraphics g, int x, int y, int dx, int dy, int color) {
        int ax = Math.abs(dx), ay = Math.abs(dy);
        if (ax >= ay) {
            int s = dx >= 0 ? 1 : -1;
            line(g, x, y, x - 7 * s, y - 6, color);
            line(g, x, y, x - 7 * s, y + 6, color);
            hLine(g, x - 3 * s, x, y, color);
        } else {
            int s = dy >= 0 ? 1 : -1;
            line(g, x, y, x - 6, y - 7 * s, color);
            line(g, x, y, x + 6, y - 7 * s, color);
            vLine(g, x, y - 3 * s, y, color);
        }
    }

    public static void drawTriangle(GuiGraphics g, int cx, int cy, int r, int color) {
        line(g, cx, cy - r, cx + r, cy + r / 2, color);
        line(g, cx + r, cy + r / 2, cx - r, cy + r / 2, color);
        line(g, cx - r, cy + r / 2, cx, cy - r, color);
    }

    public static void drawAircraft(GuiGraphics g, int cx, int cy, int color) {
        vLine(g, cx, cy - 5, cy + 6, color);
        hLine(g, cx - 6, cx + 6, cy, color);
        hLine(g, cx - 2, cx + 2, cy + 5, color);
    }

    public static void drawArrow(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        line(g, x0, y0, x1, y1, color);
        double ang = Math.atan2(y1 - y0, x1 - x0);
        int ax = x1 - (int) Math.round(Math.cos(ang - 0.5) * 8);
        int ay = y1 - (int) Math.round(Math.sin(ang - 0.5) * 8);
        int bx = x1 - (int) Math.round(Math.cos(ang + 0.5) * 8);
        int by = y1 - (int) Math.round(Math.sin(ang + 0.5) * 8);
        line(g, x1, y1, ax, ay, color);
        line(g, x1, y1, bx, by, color);
    }

    public static void drawX(GuiGraphics g, int cx, int cy, int r, int color) {
        int arm = Math.max(4, r);
        line(g, cx - arm, cy - arm, cx + arm, cy + arm, color);
        line(g, cx - arm, cy + arm, cx + arm, cy - arm, color);
    }

    public static void drawCircle(GuiGraphics g, int cx, int cy, int r, int color, int stepDeg) {
        if (r < 2) {
            fillMark(g, cx, cy, cx + 1, cy + 1, color);
            return;
        }
        int step = Math.max(6, stepDeg);
        int segs = Math.max(12, 360 / step);
        ring(g, cx, cy, r, color, segs);
    }

    /** 面罩大环：约 48 段，每段一个四边形。半径、颜色由调用方决定。 */
    public static void drawHudRing(GuiGraphics g, int cx, int cy, int r, int color) {
        if (r < 2) return;
        ring(g, cx, cy, r, color, 48);
    }

    private static void ring(GuiGraphics g, int cx, int cy, int r, int color, int segs) {
        int n = Math.max(8, segs);
        float prevX = cx + r;
        float prevY = cy;
        for (int i = 1; i <= n; i++) {
            double a = (Math.PI * 2.0 * i) / n;
            float x = cx + (float) (r * Math.cos(a));
            float y = cy + (float) (r * Math.sin(a));
            stroke(g, prevX, prevY, x, y, color);
            prevX = x;
            prevY = y;
        }
    }

    /** 投弹最远距离白圈：隔段画，避免实心环糊成饼。 */
    public static void dashedCircle(GuiGraphics g, int cx, int cy, int r, int color) {
        if (r < 4) return;
        int step = Math.max(12, 360 / Math.max(8, r));
        int prevX = cx + r, prevY = cy;
        boolean on = true;
        for (int i = step; i <= 360; i += step) {
            double a = Math.toRadians(i);
            int x = cx + (int) Math.round(r * Math.cos(a));
            int y = cy + (int) Math.round(r * Math.sin(a));
            if (on) line(g, prevX, prevY, x, y, color);
            on = !on;
            prevX = x;
            prevY = y;
        }
    }

    public static void drawArc(GuiGraphics g, int cx, int cy, int r, float startDeg, float spanDeg, int color) {
        int steps = Math.max(3, (int) Math.abs(spanDeg) / 8);
        float prev = startDeg;
        for (int i = 1; i <= steps; i++) {
            float a0 = (float) Math.toRadians(prev);
            float a1 = (float) Math.toRadians(startDeg + spanDeg * i / (float) steps);
            int x0 = cx + (int) Math.round(r * Math.sin(a0));
            int y0 = cy - (int) Math.round(r * Math.cos(a0));
            int x1 = cx + (int) Math.round(r * Math.sin(a1));
            int y1 = cy - (int) Math.round(r * Math.cos(a1));
            line(g, x0, y0, x1, y1, color);
            prev = startDeg + spanDeg * i / (float) steps;
        }
    }

    public static void drawOwnshipBox(GuiGraphics g, Font font, int x, int y, String tag, String value, int color) {
        int w = Math.max(42, font.width(value) + 10);
        int h = 22;
        g.fill(x, y, x + w, y + h, 0x99020406);
        g.fill(x, y, x + w, y + 1, color);
        text(g, font, tag, x + 2, y + 1, withAlpha(color, 0.6f));
        textScaled(g, font, value, x + 2, y + 9, color, 1.5f);
    }

    /**
     * 垂直滚动带。ticksTowardCenter=true 表示刻度朝屏幕中心（左带向右、右带向左）。
     */
    public static void drawVerticalTape(GuiGraphics g, Font font, int x, int y, int w, int h,
                                        float value, float span, float step,
                                        String tag, String readout, int color, boolean ticksTowardCenter) {
        int y1 = y + h;
        int cy = y + h / 2;
        g.fill(x, y, x + w, y1, 0x99020406);
        if (ticksTowardCenter) {
            vLine(g, x + w - 1, y, y1, color);
        } else {
            vLine(g, x, y, y1, color);
        }
        float px = h / Math.max(1f, span);
        float v0 = (float) (Math.floor((value - span / 2f) / step) * step);
        for (float v = v0; v <= value + span / 2f + step; v += step) {
            int ty = cy - (int) ((v - value) * px);
            if (ty < y + 2 || ty > y1 - 2) continue;
            boolean major = Math.round(v / step) % 2 == 0;
            int tick = major ? 7 : 4;
            if (ticksTowardCenter) {
                hLine(g, x + w - tick, x + w - 1, ty, color);
            } else {
                hLine(g, x, x + tick, ty, color);
            }
            if (major && Math.abs(v - value) > step * 0.6f) {
                String lab = String.format("%.0f", (double) v);
                int lx = ticksTowardCenter ? x + 1 : x + tick + 2;
                text(g, font, lab, lx, ty - 4, withAlpha(color, 0.75f));
            }
        }
        g.fill(x + 1, cy - 8, x + w - 1, cy + 9, 0xCC020406);
        hLine(g, x, x + w - 1, cy - 8, color);
        hLine(g, x, x + w - 1, cy + 8, color);
        text(g, font, tag, x + 2, y + 2, withAlpha(color, 0.65f));
        int rw = font.width(readout);
        textScaled(g, font, readout, x + Math.max(2, (w - (int) (rw * 1.5f)) / 2), cy - 6, color, 1.5f);
        // 静止时也有一条扫描线，避免「死章」
        int scan = y + 2 + (int) ((System.currentTimeMillis() / 40) % Math.max(1, h - 4));
        g.fill(x + 1, scan, x + w - 1, scan + 1, withAlpha(color, 0.18f));
    }

    /**
     * 航向带：中心倒三角 = 头盔朝向；带下大数字 = 当前航向；琥珀针 = 机头。
     */
    public static void drawHeadingTape(GuiGraphics g, Font font, int cx, int y, int width,
                                       float helmetHdg, float acHdg, int color) {
        drawHeadingTape(g, font, cx, y, width, helmetHdg, acHdg, color, "AC");
    }

    /** LIMB-11: the same tape with the amber needle's own label (the limb helmet: the hull, not an aircraft). */
    public static void drawHeadingTape(GuiGraphics g, Font font, int cx, int y, int width,
                                       float helmetHdg, float acHdg, int color, String needle) {
        if ((color >>> 24) < 4) return;
        int x0 = cx - width / 2;
        int x1 = cx + width / 2;
        float step = width / 60f;
        int first = (int)Math.floor(helmetHdg / 5f) * 5;
        for (int mark = first - 30; mark <= first + 30; mark += 5) {
            int x = cx + Math.round((mark - helmetHdg) * step);
            if (x < x0 || x > x1 || Math.abs(x-cx) < 16) continue;
            boolean major = mark % 10 == 0;
            vLine(g, x+1, y+10, y+(major ? 15 : 12), 0x99001219);
            vLine(g, x, y+9, y+(major ? 14 : 11), color);
            if (major && Math.abs(x-cx) > 24 && width >= 145) {
                String label = Integer.toString(Math.floorMod(mark, 360));
                g.drawString(font, label, x-font.width(label)/2, y, color);
            }
        }
        String now = Integer.toString(Math.round(helmetHdg) % 360);
        g.fill(cx-15, y, cx+15, y+14, 0x99031920);
        g.fill(cx-5, y+13, cx+5, y+14, color);
        g.drawString(font, now, cx-font.width(now)/2, y+3, WHITE);
        float delta = wrap180(acHdg - helmetHdg);
        int ax = cx + Math.round(Math.max(-30f, Math.min(30f, delta)) * step);
        if (Math.abs(delta) > 30) needle += " " + Math.round(acHdg)%360;
        g.drawString(font, needle, ax-font.width(needle)/2, y+16, AMBER);
    }

    public static void text(GuiGraphics g, Font font, String s, int x, int y, int color) {
        if (s == null || s.isEmpty()) return;
        g.drawString(font, s, x, y, color, true);
    }

    public static void textCentered(GuiGraphics g, Font font, String s, int cx, int y, int color) {
        if (s == null || s.isEmpty()) return;
        g.drawString(font, s, cx - font.width(s) / 2, y, color, true);
    }

    public static void textScaled(GuiGraphics g, Font font, String s, int x, int y, int color, float scale) {
        if (s == null || s.isEmpty()) return;
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(scale, scale, 1f);
        g.drawString(font, s, 0, 0, color, false);
        pose.popPose();
    }

    public static float wrap360(float a) {
        a %= 360f;
        if (a < 0) a += 360f;
        return a;
    }

    public static float wrap180(float a) {
        return wrap360(a + 180f) - 180f;
    }

    /** GUI 坐标绕 (cx,cy) 旋转；正角顺时针（Y 向下）。 */
    public static int[] rot(int cx, int cy, float rollDeg, int x, int y) {
        float r = rollDeg * Mth.DEG_TO_RAD;
        float c = Mth.cos(r), s = Mth.sin(r);
        float dx = x - cx, dy = y - cy;
        return new int[]{
                cx + Math.round(dx * c - dy * s),
                cy + Math.round(dx * s + dy * c)
        };
    }

    public static void lineRot(GuiGraphics g, int cx, int cy, float rollDeg,
                               int x0, int y0, int x1, int y1, int color) {
        int[] a = rot(cx, cy, rollDeg, x0, y0);
        int[] b = rot(cx, cy, rollDeg, x1, y1);
        line(g, a[0], a[1], b[0], b[1], color);
    }

    public static void dashedRot(GuiGraphics g, int cx, int cy, float rollDeg,
                                 int x0, int y0, int x1, int y1, int color) {
        int[] a = rot(cx, cy, rollDeg, x0, y0);
        int[] b = rot(cx, cy, rollDeg, x1, y1);
        dashedLine(g, a[0], a[1], b[0], b[1], color);
    }

    /** CCRP 投弹环：双圈 + 十字，叠在预测落点上。 */
    public static void drawPipper(GuiGraphics g, int cx, int cy, int r, int color) {
        int rr = Math.max(6, r);
        drawCircle(g, cx, cy, rr, color, 15);
        drawCircle(g, cx, cy, Math.max(3, rr / 3), color, 18);
        hLine(g, cx - rr - 5, cx - rr + 1, cy, color);
        hLine(g, cx + rr - 1, cx + rr + 5, cy, color);
        vLine(g, cx, cy - rr - 5, cy - rr + 1, color);
        vLine(g, cx, cy + rr - 1, cy + rr + 5, color);
        fillMark(g, cx - 1, cy - 1, cx + 2, cy + 2, color);
    }

    /** 航向误差条：中心=机头，菱形=目标方位。 */
    public static void drawSteerBar(GuiGraphics g, Font font, int cx, int y, int half, float hdgErr, int color) {
        int x0 = cx - half;
        int x1 = cx + half;
        hLine(g, x0, x1, y, withAlpha(color, 0.5f));
        vLine(g, cx, y - 4, y + 4, color);
        int nx = cx + Mth.clamp(Math.round(hdgErr * 2.2f), -half + 5, half - 5);
        drawDiamond(g, nx, y, 4, color);
        String lab = Math.abs(hdgErr) < 1.5f ? "ON CRS"
                : (hdgErr > 0 ? "STEER R " + Math.round(hdgErr) : "STEER L " + Math.round(-hdgErr));
        textCentered(g, font, lab, cx, y + 6, color);
    }
}
