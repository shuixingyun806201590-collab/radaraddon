package com.yourname.radaraddon.siren.client;

import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

final class DiveSirenSlider extends AbstractSliderButton {
    private final int min, range;
    private final Component label;
    private final String unit;
    private final IntConsumer change;
    private String readout;

    DiveSirenSlider(int x, int y, String key, String unit, int min, int max, int start, IntConsumer change) {
        super(x, y, 282, 19, Component.empty(), (start - min) / (double)(max - min));
        this.label = DiveSirenScreen.label(key);
        this.min = min;
        this.range = max - min;
        this.unit = unit;
        this.change = change;
        updateMessage();
    }

    private int amount() { return min + (int)Math.round(value * range); }

    @Override protected void updateMessage() {
        readout = amount() + unit;
        setMessage(label.copy().append(" " + readout));
    }

    @Override protected void applyValue() { change.accept(amount()); }

    @Override public void renderWidget(GuiGraphics g, int mx, int my, float partial) {
        var font = Minecraft.getInstance().font;
        int x = getX(), y = getY(), end = x + getWidth();
        int thumb = x + 4 + (int)Math.round((getWidth() - 8) * value);
        int accent = isHoveredOrFocused() ? 0xfff7cc8d : 0xff8bdfc8;
        g.drawString(font, label, x, y + 1, 0xffe3eae8, false);
        g.drawString(font, readout, end - font.width(readout), y + 1, accent, false);
        g.fill(x, y + 14, end, y + 16, 0xff3b5058);
        g.fill(x, y + 14, thumb, y + 16, accent);
        g.fill(thumb - 3, y + 12, thumb + 3, y + 18, accent);
    }
}
