package com.yourname.radaraddon.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** ECS soft key on the radar workstation palette; {@code accent} colours the selected / armed state. */
public final class EcsButton extends Button {
    public boolean selected;
    public int accent = EcsUi.PHOS;
    /** Blink the frame (pending confirmations). */
    public boolean urgent;

    public EcsButton(int x, int y, int w, String label, OnPress press) {
        this(x, y, w, 20, label, press);
    }

    public EcsButton(int x, int y, int w, int h, String label, OnPress press) {
        super(x, y, w, h, Component.literal(label), press, DEFAULT_NARRATION);
    }

    public EcsButton accent(int c) {
        accent = c;
        return this;
    }

    public void place(int x, int y, int w) {
        setX(x);
        setY(y);
        setWidth(w);
    }

    @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
        boolean hover = mx >= getX() && mx < getX() + width && my >= getY() && my < getY() + height;
        boolean blink = urgent && (System.currentTimeMillis() / 400L) % 2 == 0;
        int bg = !active ? 0xFF050B08 : selected ? EcsUi.alpha(accent, 0x46) : hover ? 0xFF0C2016 : 0xFF07140D;
        int rim = !active ? 0xFF14261B : selected || blink ? accent : hover ? EcsUi.PHOS : EcsUi.PHOS_DIM;
        int text = !active ? 0xFF3A5444 : selected ? accent : EcsUi.TEXT;
        g.fill(getX(), getY(), getX() + width, getY() + height, bg);
        EcsUi.frame(g, getX(), getY(), width, height, rim);
        if (selected) g.fill(getX() + 1, getY() + height - 2, getX() + width - 1, getY() + height - 1, accent);
        var font = Minecraft.getInstance().font;
        String label = font.plainSubstrByWidth(getMessage().getString(), Math.max(1, width - 6));
        g.drawString(font, label, getX() + (width - font.width(label)) / 2, getY() + (height - 8) / 2, text, false);
    }
}
