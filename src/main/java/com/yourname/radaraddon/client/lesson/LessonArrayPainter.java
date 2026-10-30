package com.yourname.radaraddon.client.lesson;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 思索固定相控阵「阵面设置」：310×234 跟 {@code ArrayScreen} 同一套——底色 0xee17212a、居中标题、两列 8 个输入框
 * （爱国者多 2 个），复制数值 / 粘贴数值 / 重置 / 状态键，三行说明（限值、ANT 绑定、消息），底部 完成 / 取消。字样走语言文件。
 * vals：patriot(1)、core(1 = 核心，状态键可按)、on(1 = 已启用/已展开)、yaw、pitch、w、h、msg(语言键)、focus(字段序号)。
 * 必须顶层类。
 */
public final class LessonArrayPainter {

    public static final int NW = 310;
    public static final int NH = 234;

    private static final String[] KEYS = {"yaw", "pitch", "roll", "x", "y", "z", "width", "height", "head_yaw", "head_pitch"};

    private LessonArrayPainter() {}

    public static boolean uses(LessonPlayer p) {
        return p != null && "array".equals(p.gui);
    }

    public static void paintNative(GuiGraphics g, Font font, LessonPlayer p) {
        boolean patriot = p.on("patriot");
        boolean core = p.on("core");
        g.fill(0, 0, NW, NH, 0xEE17212A);
        g.drawCenteredString(font, LessonUiKit.tr("array.radaraddon.title"), NW / 2, 10, 0xFFE5E7D8);
        String[] vals = {p.val("yaw", "0.000"), p.val("pitch", "0.000"), "0.000", "0.0000", "0.0000", "0.0000",
                p.val("w", "1.0000"), p.val("h", "1.0000"), "0.000", "15.000"};
        int focus = p.num("focus", -1);
        int n = patriot ? 10 : 8;
        for (int i = 0; i < n; i++) {
            int col = i % 2;
            int row = i / 2;
            g.drawString(font, LessonUiKit.tr("array.radaraddon." + KEYS[i]), 8 + col * 150, 37 + row * 20, 0xFFC5CCCB, false);
            LessonUiKit.edit(g, font, 80 + col * 150, 32 + row * 20, 65, 18, vals[i], i == focus);
        }
        LessonUiKit.vanilla(g, font, 8, 141, 68, 20, LessonUiKit.tr("array.radaraddon.copy"), false);
        LessonUiKit.vanilla(g, font, 82, 141, 68, 20, LessonUiKit.tr("array.radaraddon.paste"), false);
        LessonUiKit.vanilla(g, font, 156, 141, 68, 20, LessonUiKit.tr("array.radaraddon.reset"), false);
        String state = "array.radaraddon." + (patriot ? (p.on("on") ? "deployed" : "folded") : (p.on("on") ? "enabled" : "disabled"));
        if (core) {
            LessonUiKit.vanilla(g, font, 230, 141, 72, 20, LessonUiKit.tr(state), false);
        } else {
            g.fill(230, 141, 302, 161, 0xFF2A2A2A);
            g.drawCenteredString(font, LessonUiKit.tr(state), 266, 147, 0xFFA0A0A0);
        }
        g.drawString(font, LessonUiKit.tr("array.radaraddon.limits"), 8, 168, 0xFF9BAEB4, false);
        g.drawString(font, LessonUiKit.tr("array.radaraddon.bind_hint"), 8, 181, 0xFF9BAEB4, false);
        String msg = p.val("msg", "");
        if (!msg.isEmpty()) g.drawString(font, LessonUiKit.tr(msg), 8, 194, 0xFFFFBD86, false);
        LessonUiKit.vanilla(g, font, 8, 207, 142, 20, LessonUiKit.tr("gui.cancel"), false);
        LessonUiKit.vanilla(g, font, 158, 207, 144, 20, LessonUiKit.tr("gui.done"), false);
    }

    public static float[] at(String id) {
        return switch (id) {
            case "yaw" -> n(112, 41);
            case "w" -> n(112, 101);
            case "copy" -> n(42, 151);
            case "paste" -> n(116, 151);
            case "state" -> n(266, 151);
            case "done" -> n(230, 217);
            default -> new float[]{-1f, -1f};
        };
    }

    private static float[] n(int x, int y) {
        return new float[]{x / (float) NW, y / (float) NH};
    }
}
