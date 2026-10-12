package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import net.minecraft.client.gui.GuiGraphics;

/** 假鼠标箭头 + 点击涟漪。坐标走真机 GUI 归一化。必须顶层类。 */
public final class LessonCursorPainter {

    private LessonCursorPainter() {}

    public static void paint(GuiGraphics g, LessonCursor cur) {
        if (cur == null || !cur.visible) return;
        int mx = LessonConsolePainter.screenX(cur.x);
        int my = LessonConsolePainter.screenY(cur.y);
        if (cur.clickTicks > 0) {
            int life = 22 - cur.clickTicks;
            int rad = 4 + life * 2;
            int a = Math.max(0x18, 0x90 - life * 6);
            RadarGuiTheme.drawCircle(g, mx, my, rad, (a << 24) | 0x3CFF6A);
            RadarGuiTheme.drawCircle(g, mx, my, rad + 3, ((a / 2) << 24) | 0xE8A830);
        }
        drawPointer(g, mx, my, cur.clickTicks > 11);
    }

    private static void drawPointer(GuiGraphics g, int x, int y, boolean down) {
        int ox = down ? 1 : 0;
        int oy = down ? 1 : 0;
        int px = x + ox;
        int py = y + oy;
        int body = down ? 0xFFE8F8EE : 0xFFF4FFF8;
        int edge = 0xFF06100A;
        for (int i = 0; i <= 11; i++) {
            int w = i < 8 ? i / 2 + 1 : 12 - i;
            g.fill(px, py + i, px + w + 2, py + i + 1, edge);
            if (w > 0) g.fill(px + 1, py + i, px + w + 1, py + i + 1, body);
        }
        g.fill(px + 1, py + 8, px + 4, py + 14, edge);
        g.fill(px + 2, py + 8, px + 3, py + 13, body);
        g.fill(px, py, px + 2, py + 2, 0xFF3CFF6A);
    }
}
