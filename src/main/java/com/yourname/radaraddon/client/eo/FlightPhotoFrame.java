package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.client.KeyBindings;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Reuse the existing high-contrast typography and framing primitives for flight photography. */
public final class FlightPhotoFrame {
    private static int tenth = -1;
    private static String zoomText = "";
    private FlightPhotoFrame() {}

    public static void draw(GuiGraphics g, Font font, int left, int top, int side,
                            double zoom, int ink, int accent) {
        int half = side / 2, right = left + side, bottom = top + side;
        int len = Math.max(9, side / 16);
        EoTgpHud.brackets(g, left + half, top + half, half, len, ink);
        g.fill(left, top, left + len + 1, top + 1, accent);
        g.fill(left, top, left + 1, top + len + 1, accent);

        int value = (int) Math.round(zoom * 10);
        if (value != tenth) {
            tenth = value;
            zoomText = value / 10 + "." + value % 10 + "x";
        }
        int y = Math.max(1, top - 12);
        EoTgpHud.text(g, font, "WING   /   R", left, y, ink);
        EoTgpHud.text(g, font, zoomText, right - font.width(zoomText), y, accent);
        int mark = (int)Math.round(4 * Math.log(zoom) / Math.log(2));
        for (int i=0; i<=8; i++) {
            int x = left + i * 5;
            EoTgpHud.vLine(g, x, bottom + 4, bottom + (i % 4 == 0 ? 9 : 6), i <= mark ? accent : ink);
        }
        String back = EoTgpHud.key(KeyBindings.HUD_EO) + "  /  BACK";
        int labelWidth = font.width(back);
        if (side >= 55 + labelWidth && bottom + 14 < g.guiHeight())
            EoTgpHud.text(g, font, back, right - labelWidth, bottom + 4, ink);
    }
}
