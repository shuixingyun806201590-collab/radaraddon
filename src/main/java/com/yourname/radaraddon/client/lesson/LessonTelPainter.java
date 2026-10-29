package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 思索模块化转台设定：248×168 跟 {@code OrdinanceTelScreen} 同一套——标题、「当前 x° 水平/垂直」、右上 已组装/未组装、
 * 四个输入框（目标角 / 转速 °/s / 最小角 / 最大角）、应用、底排 组装 / 拆开 / 开火。字样全部走语言文件。
 * vals：axis(yaw|pitch)、cur、tgt、spd、min、max、asm、btn。必须顶层类。
 */
public final class LessonTelPainter {

    public static final int NW = 248;
    public static final int NH = 168;

    private LessonTelPainter() {}

    public static boolean uses(LessonPlayer p) {
        return p != null && "tel".equals(p.gui);
    }

    public static void paintNative(GuiGraphics g, Font font, LessonPlayer p) {
        RadarWorkstationUi.drawMilFrame(g, 0, 0, NW, NH);
        g.drawCenteredString(font, LessonUiKit.tr("block.radaraddon.ordinance_tel"), NW / 2, 6, RadarWorkstationUi.MIL_PHOS);
        String axis = LessonUiKit.tr("pitch".equals(p.val("axis", "yaw"))
                ? "gui.radaraddon.ordinance_tel.axis_pitch" : "gui.radaraddon.ordinance_tel.axis_yaw");
        g.drawString(font, LessonUiKit.tr("gui.radaraddon.ordinance_tel.current", p.val("cur", "0.0"), axis), 14, 22,
                RadarWorkstationUi.MIL_TEXT, false);
        g.drawString(font, LessonUiKit.tr(p.on("asm") ? "gui.radaraddon.ordinance_tel.assembled" : "gui.radaraddon.ordinance_tel.idle"),
                178, 22, RadarWorkstationUi.MIL_AMBER, false);
        label(g, font, "gui.radaraddon.ordinance_tel.target", 44);
        label(g, font, "gui.radaraddon.ordinance_tel.speed", 66);
        label(g, font, "gui.radaraddon.ordinance_tel.min", 88);
        label(g, font, "gui.radaraddon.ordinance_tel.max", 110);
        String focus = p.val("focus", "");
        LessonUiKit.edit(g, font, 88, 40, 80, 16, p.val("tgt", "0.0"), "tgt".equals(focus));
        LessonUiKit.edit(g, font, 88, 62, 80, 16, p.val("spd", "10.0"), "spd".equals(focus));
        LessonUiKit.edit(g, font, 88, 84, 80, 16, p.val("min", "-180.0"), "min".equals(focus));
        LessonUiKit.edit(g, font, 88, 106, 80, 16, p.val("max", "180.0"), "max".equals(focus));
        LessonUiKit.primary(g, font, 178, 40, 54, 18, LessonUiKit.tr("gui.radaraddon.ordinance_tel.apply"));
        String btn = p.val("btn", "");
        LessonUiKit.styled(g, font, 14, 132, 70, 20, LessonUiKit.tr("gui.radaraddon.ordinance_tel.assemble"), "asm".equals(btn), true);
        LessonUiKit.styled(g, font, 90, 132, 70, 20, LessonUiKit.tr("gui.radaraddon.ordinance_tel.disassemble"), "dis".equals(btn), true);
        LessonUiKit.styled(g, font, 166, 132, 68, 20, LessonUiKit.tr("gui.radaraddon.ordinance_tel.fire"), "fire".equals(btn), true);
        LessonUiKit.keycap(g, font, p, NW);
    }

    private static void label(GuiGraphics g, Font font, String key, int y) {
        g.drawString(font, LessonUiKit.tr(key), 14, y, RadarWorkstationUi.MIL_MUTED, false);
    }

    public static float[] at(String id) {
        return switch (id) {
            case "tgt" -> n(128, 48);
            case "apply" -> n(205, 49);
            case "asm" -> n(49, 142);
            case "fire" -> n(200, 142);
            default -> new float[]{-1f, -1f};
        };
    }

    private static float[] n(int x, int y) {
        return new float[]{x / (float) NW, y / (float) NH};
    }
}
