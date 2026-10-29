package com.yourname.radaraddon.client.lesson;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 思索操作台说明书：268×224 跟 {@code ConsoleManualScreen} 同一套——琥珀框、标题、目标核心、模板选择键、四行摆法说明、
 * 原版按钮 摆放模板 / 只接线 / 修复 / 设为完好、五行功能说明、底部创造模式提示。字样全走语言文件。
 * vals：core(1 = 已对准核心)、btn(place|wire|repair|save)、creative(1 = 创造模式，不显示底部红字)。必须顶层类。
 */
public final class LessonConsoleManualPainter {

    public static final int NW = 268;
    public static final int NH = 224;

    private static final int AMBER = 0xFFFFA826;
    private static final int AMBER_DIM = 0xFF8A5A14;
    private static final int BG = 0xFF0E0B07;
    private static final int PANEL = 0xFF1A130A;
    private static final int TEXT = 0xFFFFD9A0;
    private static final int MUTED = 0xFFB08040;
    private static final int WARN = 0xFFFF6040;
    private static final int DESC_LINES = 4;
    private static final String[] OPS = {"console.manual.place", "console.manual.wire", "console.manual.repair", "console.manual.save"};
    private static final String[] OP_IDS = {"place", "wire", "repair", "save"};

    private LessonConsoleManualPainter() {}

    public static boolean uses(LessonPlayer p) {
        return p != null && "console_manual".equals(p.gui);
    }

    public static void paintNative(GuiGraphics g, Font font, LessonPlayer p) {
        g.fill(0, 0, NW, NH, BG);
        g.fill(1, 1, NW - 1, 14, PANEL);
        LessonUiKit.stroke(g, 0, 0, NW, NH, AMBER_DIM);
        g.drawString(font, LessonUiKit.tr("item.radaraddon.console_manual"), 6, 4, AMBER, false);
        boolean core = p.on("core");
        line(g, font, 20, core ? LessonUiKit.tr("console.manual.target", 12, 64, -30)
                : LessonUiKit.tr("console.manual.no_core"), core ? TEXT : WARN);
        line(g, font, 30, LessonUiKit.tr("console.manual.template"), MUTED);
        LessonUiKit.vanilla(g, font, 8, 40, NW - 16, 18, LessonUiKit.tr("console.template.search_operator"), false);
        int y = 40 + 18 + 6;
        for (int i = 1; i <= DESC_LINES; i++) {
            line(g, font, y, LessonUiKit.tr("console.template.search_operator.l" + i), TEXT);
            y += 10;
        }
        int bw = (NW - 16 - 4 * (OPS.length - 1)) / OPS.length;
        int by = 40 + 18 + 8 + DESC_LINES * 10 + 6;
        String btn = p.val("btn", "");
        for (int op = 0; op < OPS.length; op++) {
            LessonUiKit.vanilla(g, font, 8 + op * (bw + 4), by, bw, 20, LessonUiKit.tr(OPS[op]), OP_IDS[op].equals(btn));
        }
        int dy = by + 26;
        line(g, font, dy, LessonUiKit.tr("console.manual.place_desc"), MUTED);
        line(g, font, dy + 10, LessonUiKit.tr("console.manual.wire_desc"), MUTED);
        line(g, font, dy + 20, LessonUiKit.tr("console.manual.repair_desc"), MUTED);
        line(g, font, dy + 30, LessonUiKit.tr("console.manual.save_desc"), MUTED);
        line(g, font, dy + 42, LessonUiKit.tr("console.manual.record_desc"), MUTED);
        if (!p.on("creative")) line(g, font, NH - 12, LessonUiKit.tr("console.err.creative_only"), WARN);
    }

    private static void line(GuiGraphics g, Font font, int y, String s, int color) {
        g.drawString(font, font.plainSubstrByWidth(s, NW - 12), 6, y, color, false);
    }

    /** 四个按钮中心（归一化），给假鼠标。 */
    public static float[] at(String id) {
        int bw = (NW - 16 - 12) / 4;
        int by = 40 + 18 + 8 + DESC_LINES * 10 + 6 + 10;
        return switch (id) {
            case "place" -> n(8 + bw / 2, by);
            case "wire" -> n(8 + (bw + 4) + bw / 2, by);
            case "repair" -> n(8 + 2 * (bw + 4) + bw / 2, by);
            case "save" -> n(8 + 3 * (bw + 4) + bw / 2, by);
            case "template" -> n(NW / 2, 49);
            default -> new float[]{-1f, -1f};
        };
    }

    private static float[] n(int x, int y) {
        return new float[]{x / (float) NW, y / (float) NH};
    }
}
