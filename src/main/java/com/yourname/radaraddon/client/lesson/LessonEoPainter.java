package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.client.KeyBindings;
import com.yourname.radaraddon.client.eo.EoCameraMath;
import com.yourname.radaraddon.client.eo.EoKeys;
import com.yourname.radaraddon.client.eo.EoTgpLayout;
import com.yourname.radaraddon.client.eo.EoTgpText;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.Locale;

/**
 * 思索光电吊舱画面：位置全部来自 {@link EoTgpLayout#of}，文字来自 {@link EoTgpText}（与 {@code EoTgpHud} 同源）：
 * 十字线、左上通道 / 视场 / 跟踪码 / 激光行、上方航向带、右上视场档、底部距离与武器、两行按键提示（玩家当前键位）。
 * vals：ch(TV|WHT|BHT)、zoom(0-4)、trk(SRCH|ACQ|PT|AREA)、laser、gps、wpn。画面是灰度示意，不是真实世界渲染。
 * 必须顶层类。
 */
public final class LessonEoPainter {

    public static final int NW = 480;
    public static final int NH = 270;

    private static final int SYM = 0xFFF2F2F2;
    private static final int SYM_DIM = 0xB0F2F2F2;
    private static final int LASE = 0xFFFF5A4A;

    private LessonEoPainter() {}

    public static boolean uses(LessonPlayer p) {
        return p != null && "eo_tgp".equals(p.gui);
    }

    public static void paintNative(GuiGraphics g, Font font, LessonPlayer p) {
        EoTgpLayout L = EoTgpLayout.of(NW, NH);
        String ch = p.val("ch", "TV");
        boolean thermal = !"TV".equals(ch);
        boolean black = "BHT".equals(ch);
        int sky = thermal ? (black ? 0xFFB8B8B8 : 0xFF2A2A2A) : 0xFF8C949A;
        int sea = thermal ? (black ? 0xFFA0A0A0 : 0xFF3A3A3A) : 0xFF5E676C;
        int hot = thermal ? (black ? 0xFF161616 : 0xFFF0F0F0) : 0xFF3C4246;
        g.fill(0, 0, NW, NH, sky);
        g.fill(0, NH * 45 / 100, NW, NH, sea);
        int zoom = Math.max(0, Math.min(4, p.num("zoom", 1)));
        double fov = EoCameraMath.POD_FOV[zoom];
        int shipW = (int) Math.round(60 * EoCameraMath.POD_FOV[1] / fov);
        int sx = L.cx - shipW / 2 + 6;
        int sy = NH * 45 / 100 - shipW / 10;
        g.fill(sx, sy, sx + shipW, sy + Math.max(3, shipW / 8), hot);
        g.fill(sx + shipW / 3, sy - shipW / 8, sx + shipW / 2, sy, hot);

        crosshair(g, L, "PT".equals(p.val("trk", "SRCH")) ? 26 : 16);
        gate(g, font, p, L.cx + 6, sy + 2, Math.max(8, shipW / 2 + 4));
        int x = L.statusX;
        int y = L.statusY;
        LessonUiKit.outlined(g, font, EoTgpText.channel(thermal, black), x, y, SYM);
        LessonUiKit.outlined(g, font, EoTgpText.fov(zoom, fov) + "  " + EoTgpText.magnification(fov), x, y + 10, SYM);
        String code = p.val("trk", "SRCH");
        LessonUiKit.outlined(g, font, code, x, y + 20, SYM);
        boolean laser = p.on("laser");
        LessonUiKit.outlined(g, font, EoTgpText.laserLine(1688, laser, laser ? (p.tick / 20) % 30 : 0), x, y + 30,
                laser ? LASE : SYM_DIM);
        int ly = y + 40;
        if (p.on("gps")) {
            LessonUiKit.outlined(g, font, "GPS SET  " + EoTgpText.range(2430), x, ly, SYM);
            ly += 10;
        }
        LessonUiKit.outlined(g, font, "STB", x, ly, SYM_DIM);
        heading(g, font, L);
        for (int i = 0; i < EoCameraMath.POD_FOV.length; i++) {
            int bx = L.fovX + i * 12;
            LessonUiKit.stroke(g, bx, L.fovY, 9, 9, SYM_DIM);
            if (i == zoom) g.fill(bx + 2, L.fovY + 2, bx + 7, L.fovY + 7, SYM);
        }
        boolean tracking = "PT".equals(code) || "AREA".equals(code);
        String range = EoTgpText.range(tracking ? 2430 : 3120);
        if (tracking) range += String.format(Locale.ROOT, "   TOF %.1f", 2430 / 180.0);
        centered(g, font, range, L.cx, L.rangeY, SYM);
        String wpn = p.val("wpn", "NO WPN");
        centered(g, font, wpn, L.cx, L.weaponY, SYM_DIM);
        if (!p.on("nohint")) hints(g, font, L);
        LessonUiKit.keycap(g, font, p, NW);
    }

    private static void crosshair(GuiGraphics g, EoTgpLayout L, int gap) {
        int cx = L.cx;
        int cy = L.cy;
        g.fill(0, cy, cx - gap, cy + 1, SYM_DIM);
        g.fill(cx + gap, cy, NW, cy + 1, SYM_DIM);
        g.fill(cx, L.crossTop, cx + 1, cy - gap, SYM_DIM);
        g.fill(cx, cy + gap, cx + 1, L.crossBottom, SYM_DIM);
        int step = Math.max(24, Math.min(NW, NH) / 10);
        for (int i = 1; i <= 4; i++) {
            int d = gap + step * i;
            g.fill(cx - d, cy - 3, cx - d + 1, cy + 4, SYM_DIM);
            g.fill(cx + d, cy - 3, cx + d + 1, cy + 4, SYM_DIM);
        }
        g.fill(cx, cy, cx + 1, cy + 1, SYM);
    }

    private static void gate(GuiGraphics g, Font font, LessonPlayer p, int x, int y, int half) {
        String code = p.val("trk", "SRCH");
        if ("PT".equals(code)) {
            int l = Math.max(5, half / 2);
            corner(g, x - half, y - half, l, 1, 1);
            corner(g, x + half, y - half, l, -1, 1);
            corner(g, x - half, y + half, l, 1, -1);
            corner(g, x + half, y + half, l, -1, -1);
        } else if ("ACQ".equals(code)) {
            int h = half + (int) (half * 0.6 * (1 - (p.tick % 6) / 6.0));
            for (int i = -h; i <= h; i += 8) {
                int e = Math.min(h, i + 4);
                g.fill(x + i, y - h, x + e, y - h + 1, SYM);
                g.fill(x + i, y + h, x + e, y + h + 1, SYM);
                g.fill(x - h, y + i, x - h + 1, y + e, SYM);
                g.fill(x + h, y + i, x + h + 1, y + e, SYM);
            }
        } else if ("AREA".equals(code)) {
            corner(g, x - 14, y - 14, 14, 1, 1);
            corner(g, x + 14, y + 14, 14, -1, -1);
        } else {
            return;
        }
        centered(g, font, code, x, y - half - 11, SYM);
        if (p.on("laser") && LessonUiKit.blink(p, 3)) centered(g, font, "L", x + half + 7, y - 4, LASE);
        if (p.on("rdy")) centered(g, font, "RDY", x, y + half + 4, SYM);
    }

    private static void corner(GuiGraphics g, int x, int y, int l, int sx, int sy) {
        int x1 = x + sx * l;
        int y1 = y + sy * l;
        g.fill(Math.min(x, x1), y, Math.max(x, x1) + 1, y + 1, SYM);
        g.fill(x, Math.min(y, y1), x + 1, Math.max(y, y1) + 1, SYM);
    }

    private static void heading(GuiGraphics g, Font font, EoTgpLayout L) {
        int y = L.headingY;
        int half = L.headingHalf;
        float hdg = 87f;
        float px = half / 45f;
        for (int d = 40; d <= 130; d += 10) {
            int xx = L.cx + Math.round((d - hdg) * px);
            if (xx < L.cx - half || xx > L.cx + half) continue;
            g.fill(xx, y + (d % 30 == 0 ? 6 : 9), xx + 1, y + 12, SYM_DIM);
            if (d % 30 == 0) centered(g, font, String.format(Locale.ROOT, "%02d", d / 10), xx, y - 3, SYM_DIM);
        }
        g.fill(L.cx, y + 13, L.cx + 1, y + 18, SYM);
        centered(g, font, String.format(Locale.ROOT, "%03.0f", hdg), L.cx, y + 20, SYM);
    }

    /** EoTgpHud.hints 两行，键名取玩家当前绑定。 */
    private static void hints(GuiGraphics g, Font font, EoTgpLayout L) {
        String a = LessonUiKit.key(EoKeys.TRACK) + " 锁定/解锁   " + LessonUiKit.key(EoKeys.LASER) + " 激光   "
                + LessonUiKit.key(EoKeys.CHANNEL) + " TV/白热/黑热   滚轮 视场   Shift+滚轮 挂架";
        String b = LessonUiKit.key(EoKeys.SEEKER) + " 弹头   " + LessonUiKit.key(EoKeys.PREVIOUS)
                + LessonUiKit.key(EoKeys.NEXT) + " 选弹   " + LessonUiKit.key(EoKeys.GPS) + " 装定GPS   "
                + LessonUiKit.key(EoKeys.PANEL) + " 面板   " + LessonUiKit.key(EoKeys.DECLUTTER) + " 完整显示   "
                + LessonUiKit.key(KeyBindings.HUD_EO) + " 退出";
        LessonUiKit.outlined(g, font, a, L.statusX, L.hintY0, SYM_DIM);
        LessonUiKit.outlined(g, font, b, L.statusX, L.hintY1, SYM_DIM);
    }

    private static void centered(GuiGraphics g, Font font, String s, int cx, int y, int c) {
        LessonUiKit.outlined(g, font, s, cx - font.width(s) / 2, y, c);
    }
}
