package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.vehicle.catapult.CatapultTuning;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 思索电磁弹射控制台：320×206 跟 {@code EmalsControllerScreen} 同一套——标题、三盏灯、BIND 框（绑定轨道 / 解除绑定）、
 * STATUS 框（轨道 / 状态 / 末速，来自语言文件）、V-S 剖面与梭车竖线、底排原版按钮 挂钩 / 弹射 / 脱钩 / V− / V+。
 * vals：bind(ship|world|adjacent|none)、phase(ready|hooked|tension|stroke|retract)、v(末速)、len(轨道格数)、s(梭车行程 0-100)、
 * btn(按下的那个键)。必须顶层类。
 */
public final class LessonEmalsPainter {

    public static final int NW = 320;
    public static final int NH = 206;

    private LessonEmalsPainter() {}

    public static boolean uses(LessonPlayer p) {
        return p != null && "emals".equals(p.gui);
    }

    public static void paintNative(GuiGraphics g, Font font, LessonPlayer p) {
        RadarWorkstationUi.drawMilFrame(g, 0, 0, NW, NH);
        RadarGuiTheme.drawScanlines(g, 2, 16, NW - 4, NH - 18);
        g.drawString(font, LessonUiKit.tr("radaraddon.emals.ui.title"), 8, 4, RadarWorkstationUi.MIL_PHOS, false);
        String phase = p.val("phase", "ready");
        RadarGuiTheme.drawLamp(g, NW - 38, 5, 5, RadarWorkstationUi.MIL_PHOS, "ready".equals(phase));
        RadarGuiTheme.drawLamp(g, NW - 28, 5, 5, RadarWorkstationUi.MIL_AMBER, "hooked".equals(phase) || "tension".equals(phase));
        RadarGuiTheme.drawLamp(g, NW - 18, 5, 5, RadarWorkstationUi.MIL_WARN, "stroke".equals(phase));

        RadarWorkstationUi.drawGroupBox(g, font, 8, 20, NW - 162, 22, "BIND");
        String bind = p.val("bind", "adjacent");
        String bindLine = "ship".equals(bind) ? LessonUiKit.tr("radaraddon.emals.bind.ship", "1")
                : "world".equals(bind) ? LessonUiKit.tr("radaraddon.emals.bind.world")
                : "none".equals(bind) ? LessonUiKit.tr("radaraddon.emals.bind.none")
                : LessonUiKit.tr("radaraddon.emals.bind.adjacent");
        g.drawString(font, font.plainSubstrByWidth(bindLine, NW - 176), 14, 28, RadarWorkstationUi.MIL_TEXT, false);
        String btn = p.val("btn", "");
        LessonUiKit.vanilla(g, font, NW - 150, 22, 68, 18, LessonUiKit.tr("radaraddon.emals.ui.bind"), "bind".equals(btn));
        LessonUiKit.vanilla(g, font, NW - 78, 22, 68, 18, LessonUiKit.tr("radaraddon.emals.ui.unbind"), "unbind".equals(btn));

        int sy = 48;
        int sh = NH - 80;
        RadarWorkstationUi.drawGroupBox(g, font, 8, sy, 176, sh, "STATUS");
        int len = p.num("len", 40);
        int v = p.num("v", 60);
        int ly = sy + 8;
        String[] lines = {
                LessonUiKit.tr("radaraddon.emals.goggle.track", len, String.valueOf(len - (int) CatapultTuning.BRAKE_ZONE)),
                LessonUiKit.tr("radaraddon.emals.goggle.phase", LessonUiKit.tr("radaraddon.emals.phase." + phase)),
                LessonUiKit.tr("radaraddon.emals.goggle.speed", v)
        };
        for (String line : lines) {
            for (var seq : font.split(net.minecraft.network.chat.Component.literal(line), 164)) {
                if (ly > sy + sh - 10) break;
                g.drawString(font, seq, 14, ly, RadarWorkstationUi.MIL_TEXT, false);
                ly += 10;
            }
        }
        profile(g, font, p, 190, sy, NW - 198, sh, len, v);

        int by = NH - 26;
        int bw = 58;
        int gap = 4;
        int bx = 10;
        LessonUiKit.vanilla(g, font, bx, by, bw, 18, LessonUiKit.tr("radaraddon.emals.ui.hook"), "hook".equals(btn));
        LessonUiKit.vanilla(g, font, bx + (bw + gap), by, bw, 18, LessonUiKit.tr("radaraddon.emals.ui.fire"), "fire".equals(btn));
        LessonUiKit.vanilla(g, font, bx + 2 * (bw + gap), by, bw, 18, LessonUiKit.tr("radaraddon.emals.ui.unhook"), "unhook".equals(btn));
        LessonUiKit.vanilla(g, font, bx + 3 * (bw + gap), by, 26, 18, LessonUiKit.tr("radaraddon.emals.ui.speed_down"), "vdown".equals(btn));
        LessonUiKit.vanilla(g, font, bx + 3 * (bw + gap) + 30, by, 26, 18, LessonUiKit.tr("radaraddon.emals.ui.speed_up"), "vup".equals(btn));
    }

    /** EmalsControllerScreen.drawProfile：v(s) = v末·√(s/行程)，虚线 = 设定末速，竖线 = 梭车。 */
    private static void profile(GuiGraphics g, Font font, LessonPlayer p, int x, int y, int w, int h, int len, int vEnd) {
        RadarWorkstationUi.drawGroupBox(g, font, x, y, w, h, "V-S");
        double stroke = len - CatapultTuning.BRAKE_ZONE;
        double vMax = 85.0;
        int gx = x + 6;
        int gy = y + 10;
        int gw = w - 12;
        int gh = h - 26;
        int py = gy + gh - (int) Math.round(gh * vEnd / vMax);
        RadarWorkstationUi.dashedLine(g, gx, py, gx + gw, py, RadarWorkstationUi.MIL_PHOS_DIM, 3, 3);
        int prevX = gx;
        int prevY = gy + gh;
        for (int i = 1; i <= gw; i++) {
            double v = vEnd * Math.sqrt((double) i / gw);
            int yy = gy + gh - (int) Math.round(gh * v / vMax);
            g.fill(Math.min(prevX, gx + i), Math.min(prevY, yy), Math.max(prevX, gx + i) + 1, Math.max(prevY, yy) + 1,
                    RadarWorkstationUi.MIL_PHOS);
            prevX = gx + i;
            prevY = yy;
        }
        int s = Math.max(0, Math.min(100, p.num("s", 0)));
        int sx = gx + gw * s / 100;
        g.fill(sx, gy, sx + 1, gy + gh, RadarWorkstationUi.MIL_AMBER);
        g.drawString(font, vEnd + " m/s", gx, gy + gh + 4, RadarWorkstationUi.MIL_TEXT, false);
        String l = String.format(java.util.Locale.ROOT, "%.0f m", stroke);
        g.drawString(font, l, gx + gw - font.width(l), gy + gh + 4, RadarWorkstationUi.MIL_MUTED, false);
    }

    public static float[] at(String id) {
        int y = NH - 26 + 9;
        return switch (id) {
            case "bind" -> n(NW - 150 + 34, 31);
            case "hook" -> n(10 + 29, y);
            case "fire" -> n(10 + 62 + 29, y);
            case "unhook" -> n(10 + 124 + 29, y);
            case "vup" -> n(10 + 186 + 30 + 13, y);
            default -> new float[]{-1f, -1f};
        };
    }

    private static float[] n(int x, int y) {
        return new float[]{x / (float) NW, y / (float) NH};
    }
}
