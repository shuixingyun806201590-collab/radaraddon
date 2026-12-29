package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.radionet.RadioMarkSnap;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Local bounds for the function glyph. Clipping in GUI coordinates also works in a scaled menu. */
record RadioNatoGlyph(GuiGraphics graphics, int cx, int cy, byte affiliation, int r, boolean gunship) {
    private int span(int dy) {
        if (gunship) return r - 1;
        return switch (affiliation) {
            case RadioMarkSnap.AFF_FRIEND -> dy < 3 * r / 4 ? r - 1 : -1;
            case RadioMarkSnap.AFF_NEUTRAL -> r - 1;
            case RadioMarkSnap.AFF_UNKNOWN -> Math.min(r / 2 - 1, r - 2 - dy);
            default -> r - 2 - dy;
        };
    }

    void fill(int x0, int y0, int x1, int y1, int color) {
        for (int y = Math.max(y0, cy - r + 1); y < Math.min(y1, cy + r); y++) {
            int half = span(Math.abs(y - cy));
            int left = Math.max(x0, cx - half), right = Math.min(x1, cx + half + 1);
            if (left < right) graphics.fill(left, y, right, y + 1, color);
        }
    }

    void letters(Font font, int y, String text, int color) {
        if (font == null || r < 5) return;
        int dy = Integer.signum(y - cy) * Math.min(Math.abs(y - cy), r / 3);
        int half = Math.max(1, (r - 2 - Math.abs(dy)) / 2);
        int width = Math.max(1, font.width(text));
        float scale = Math.min(1f, 2f * half / Math.max(width + 1, font.lineHeight + 1));
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(cx + .5f - scale * width / 2, cy + dy + .5f - scale * font.lineHeight / 2, 0);
        pose.scale(scale, scale, 1);
        graphics.drawString(font, text, 0, 0, color, false);
        pose.popPose();
    }
}
