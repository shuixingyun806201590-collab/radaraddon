package com.yourname.radaraddon.client;

import java.util.LinkedHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

/** Client-thread text only. Screen positions and collision placement remain live. */
public record MapLabel(String text, int width, FormattedCharSequence plain) {
    private static final LinkedHashMap<String, MapLabel> LABELS = new LinkedHashMap<>(128, .75f, true);
    private static Font lastFont;
    private static boolean bidi;

    public static void clear() {
        LABELS.clear();
        lastFont = null;
    }

    public static MapLabel measure(Font font, String raw) {
        boolean rtl = font.isBidirectional();
        if (lastFont != font || rtl != bidi) {
            clear();
            lastFont = font;
            bidi = rtl;
        }
        MapLabel label = LABELS.get(raw);
        if (label != null) return label;
        String text = raw.indexOf('§') < 0 ? raw : ChatFormatting.stripFormatting(raw);
        label = new MapLabel(text, font.width(text), rtl || text.indexOf('§') >= 0
                ? null : FormattedCharSequence.forward(text, Style.EMPTY));
        if (raw.length() <= 256) {
            if (LABELS.size() >= 512) LABELS.remove(LABELS.keySet().iterator().next());
            LABELS.put(raw, label);
        }
        return label;
    }

    public void draw(GuiGraphics g, Font font, int x, int y, int color) {
        if (plain != null) g.drawString(font, plain, x, y, color, false);
        else g.drawString(font, text, x, y, color, false);
    }

    public static void drawShip(GuiGraphics g, Font font, String slug, int x, int y, int color,
                                int left, int top, int w, int h) {
        // Styled names retain the original formatting, shaping and scissor.
        if (slug.indexOf('§') >= 0) {
            g.drawString(font, slug, x, y, color, false);
            return;
        }
        if (x > left + w + 16 || y > top + h + 16 || y + font.lineHeight + 16 < top) return;
        var label = measure(font, slug);
        if (x + label.width + 16 >= left) label.draw(g, font, x, y, color);
    }
}
