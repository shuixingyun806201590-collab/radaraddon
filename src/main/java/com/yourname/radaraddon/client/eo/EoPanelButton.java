package com.yourname.radaraddon.client.eo;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * Display-style key for the pod panels: dark face, thin frame, white legend; a lit bar marks an engaged mode and
 * the primary action has an amber frame. Top-level because Screen widgets are on the render path.
 */
public final class EoPanelButton extends AbstractButton {
    static final int FACE = 0xF00C161A, FACE_HOVER = 0xF0162830;
    static final int FRAME = 0xFF3F5A5C, FRAME_HOVER = 0xFFDDE8E8, PRIMARY = 0xFFFFC14D;
    static final int LEGEND = 0xFFE8F0F0, LEGEND_OFF = 0xFF7C8C8C, LIT = 0xFF8CF0C0;

    private final Consumer<EoPanelButton> action;
    private final boolean primary;
    private final BooleanSupplier lit;

    public EoPanelButton(int x, int y, int w, int h, Component legend, boolean primary,
                         BooleanSupplier lit, Consumer<EoPanelButton> action) {
        super(x, y, w, h, legend);
        this.action = action;
        this.primary = primary;
        this.lit = lit;
    }

    @Override public void onPress() { action.accept(this); }

    @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
        boolean hot = active && isHoveredOrFocused();
        int x0 = getX(), y0 = getY(), x1 = x0 + width, y1 = y0 + height;
        g.fill(x0, y0, x1, y1, hot ? FACE_HOVER : FACE);
        frame(g, x0, y0, x1, y1, hot ? FRAME_HOVER : primary ? PRIMARY : FRAME);
        if (lit != null && lit.getAsBoolean()) g.fill(x0 + 2, y0 + 3, x0 + 4, y1 - 3, LIT);
        var font = Minecraft.getInstance().font;
        int color = active ? LEGEND : LEGEND_OFF;
        g.drawString(font, getMessage(), x0 + (width - font.width(getMessage())) / 2, y0 + (height - 8) / 2, color, false);
    }

    static void frame(GuiGraphics g, int x0, int y0, int x1, int y1, int c) {
        g.fill(x0, y0, x1, y0 + 1, c);
        g.fill(x0, y1 - 1, x1, y1, c);
        g.fill(x0, y0, x0 + 1, y1, c);
        g.fill(x1 - 1, y0, x1, y1, c);
    }

    @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
}
