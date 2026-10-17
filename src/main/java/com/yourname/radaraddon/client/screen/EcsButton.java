package com.yourname.radaraddon.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** ECS-only styling; other instrument screens retain their theme. */
public final class EcsButton extends Button {
    public boolean selected;
    public EcsButton(int x, int y, int w, String label, OnPress press) {
        super(x, y, w, 20, Component.literal(label), press, DEFAULT_NARRATION);
    }
    @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
        int bg = !active ? 0xFF111923 : selected ? 0xFF164A53 : isHoveredOrFocused() ? 0xFF28404D : 0xFF192A36;
        int text = !active ? 0xFF657583 : selected ? 0xFF98F4DC : 0xFFD9E8EE;
        g.fill(getX(), getY(), getX() + width, getY() + height, bg);
        g.fill(getX(), getY() + height - 1, getX() + width, getY() + height, selected ? 0xFF63DCC6 : 0xFF38505E);
        var font = Minecraft.getInstance().font;
        String label = font.plainSubstrByWidth(getMessage().getString(), Math.max(1, width - 8));
        g.drawString(font, label, getX() + (width - font.width(label)) / 2, getY() + 6, text, false);
    }
}
