package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.ai.ship.ShipMode;
import com.yourname.radaraddon.ai.ship.ShipOrder;
import com.yourname.radaraddon.ai.ship.ShipRoe;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 思索舰船 AI 核心：300×214 跟 {@code ShipCoreScreen} 同一套——左栏船况（语言文件同键），右栏命令 / 交战规则（{@link ShipOrder} /
 * {@link ShipRoe} / {@link ShipMode} 的 label）、巡逻半径 −/+、X/Z 与 →、巡逻中心 = 当前位置、AI 开关、打无IFF，左下「认领为我的核心」。
 * vals：flown(0-6)、order、roe、radius、on、unset、owner(1=已认领)、tgt(1=有目标)。必须顶层类。
 */
public final class LessonShipCorePainter {

    public static final int NW = 300;
    public static final int NH = 214;

    private static final int LEFT = 10;
    private static final int RIGHT = 150;

    private LessonShipCorePainter() {}

    public static boolean uses(LessonPlayer p) {
        return p != null && "ship_core".equals(p.gui);
    }

    public static void paintNative(GuiGraphics g, Font font, LessonPlayer p) {
        RadarWorkstationUi.drawMilFrame(g, 0, 0, NW, NH);
        g.drawCenteredString(font, LessonUiKit.tr("block.radaraddon.ship_ai_core"), NW / 2, 6, RadarWorkstationUi.MIL_PHOS);
        int flown = Math.max(0, Math.min(6, p.num("flown", 6)));
        int x = LEFT;
        int y = 22;
        g.drawString(font, LessonUiKit.tr("gui.radaraddon.ship_ai_core.flown" + flown), x, y,
                flown == 1 ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_AMBER, false);
        y += 14;
        boolean live = flown == 1;
        String none = LessonUiKit.tr("gui.radaraddon.ship_ai_core.none");
        line(g, font, x, y, "gui.radaraddon.ship_ai_core.course", live ? "090° / 6.0 m/s" : "-");
        y += 12;
        line(g, font, x, y, "gui.radaraddon.ship_ai_core.mode", live ? (p.on("tgt") ? ShipMode.CLOSE.label : ShipMode.PATROL.label) : "-");
        y += 12;
        line(g, font, x, y, "gui.radaraddon.ship_ai_core.target",
                p.on("tgt") ? LessonUiKit.tr("gui.radaraddon.ship_ai_core.t_ship") + " 820 m" : none);
        y += 12;
        line(g, font, x, y, "gui.radaraddon.ship_ai_core.air", none);
        y += 12;
        line(g, font, x, y, "gui.radaraddon.ship_ai_core.guns", "2 / 2 / " + (p.on("tgt") ? 2 : 0) + " (0)");
        y += 12;
        line(g, font, x, y, "gui.radaraddon.ship_ai_core.missiles", "4 / 4");
        y += 12;
        line(g, font, x, y, "gui.radaraddon.ship_ai_core.iff", p.on("owner") ? "1234" : none);
        y += 24;
        line(g, font, x, y, "gui.radaraddon.ship_ai_core.centre", p.on("centre") ? "120, -340" : "-");
        y += 12;
        line(g, font, x, y, "gui.radaraddon.ship_ai_core.goal", "-");

        boolean edit = p.on("owner");
        int rx = RIGHT;
        g.drawString(font, LessonUiKit.tr("gui.radaraddon.ship_ai_core.order"), rx, 20, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, LessonUiKit.tr("gui.radaraddon.ship_ai_core.roe"), rx, 66, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, LessonUiKit.tr("gui.radaraddon.ship_ai_core.radius"), rx, 107, RadarWorkstationUi.MIL_MUTED, false);
        g.drawCenteredString(font, p.num("radius", 400) + " m", rx + 98, 107, RadarWorkstationUi.MIL_TEXT);
        g.drawString(font, "X", rx + 4, 130, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, "Z", rx + 62, 130, RadarWorkstationUi.MIL_MUTED, false);
        int order = p.num("order", 0);
        int by = 30;
        for (int i = 0; i < ShipOrder.values().length; i++) {
            LessonUiKit.styled(g, font, rx + (i % 2) * 70, by + (i / 2) * 20, 66, 18, ShipOrder.values()[i].label,
                    false, edit && i != order);
        }
        by += 46;
        int roe = p.num("roe", 0);
        for (int i = 0; i < ShipRoe.values().length; i++) {
            LessonUiKit.styled(g, font, rx + i * 46, by, 44, 18, ShipRoe.values()[i].label, false, edit && i != roe);
        }
        by += 26;
        LessonUiKit.styled(g, font, rx + 60, by, 18, 18, "-", false, edit);
        LessonUiKit.styled(g, font, rx + 118, by, 18, 18, "+", false, edit);
        by += 24;
        LessonUiKit.edit(g, font, rx + 14, by, 44, 16, "0", false);
        LessonUiKit.edit(g, font, rx + 72, by, 44, 16, "0", false);
        LessonUiKit.primary(g, font, rx + 120, by - 1, 20, 18, "→");
        by += 24;
        LessonUiKit.styled(g, font, rx, by, 138, 18, LessonUiKit.tr("gui.radaraddon.ship_ai_core.centre_here"), false, edit);
        by += 22;
        LessonUiKit.styled(g, font, rx, by, 66, 18,
                LessonUiKit.tr(p.on("on") ? "gui.radaraddon.ship_ai_core.on" : "gui.radaraddon.ship_ai_core.off"), false, edit);
        LessonUiKit.styled(g, font, rx + 72, by, 66, 18,
                LessonUiKit.tr(p.on("unset") ? "gui.radaraddon.ship_ai_core.unset_on" : "gui.radaraddon.ship_ai_core.unset_off"),
                false, edit);
        if (!p.on("owner")) {
            LessonUiKit.styled(g, font, LEFT, NH - 26, 120, 18, LessonUiKit.tr("gui.radaraddon.ship_ai_core.claim"), false, true);
        }
    }

    private static void line(GuiGraphics g, Font font, int x, int y, String key, String value) {
        g.drawString(font, LessonUiKit.tr(key), x, y, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, value, x + 58, y, RadarWorkstationUi.MIL_TEXT, false);
    }

    public static float[] at(String id) {
        return switch (id) {
            case "claim" -> n(LEFT + 60, NH - 17);
            case "patrol" -> n(RIGHT + 33, 39);
            case "follow" -> n(RIGHT + 70 + 33, 39);
            case "goto" -> n(RIGHT + 33, 59);
            case "hold" -> n(RIGHT + 70 + 33, 59);
            case "roe0" -> n(RIGHT + 22, 85);
            case "roe1" -> n(RIGHT + 46 + 22, 85);
            case "plus" -> n(RIGHT + 127, 111);
            case "arrow" -> n(RIGHT + 130, 134);
            case "centre" -> n(RIGHT + 69, 159);
            case "on" -> n(RIGHT + 33, 181);
            default -> new float[]{-1f, -1f};
        };
    }

    private static float[] n(int x, int y) {
        return new float[]{x / (float) NW, y / (float) NH};
    }
}
