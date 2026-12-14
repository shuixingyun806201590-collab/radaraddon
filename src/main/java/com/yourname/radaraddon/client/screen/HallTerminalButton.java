package com.yourname.radaraddon.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

final class HallTerminalButton extends Button {
    // Seven-pixel console pictograms, one mask per row.
    private static final int[][] ICONS = {
        {127,65,93,65,127,16,32}, {28,8,8,62,34,119,119},
        {64,73,91,127,85,127,127}, {126,67,91,67,91,67,126},
        {28,119,65,93,65,93,127}, {8,62,73,107,73,62,8},
        {28,42,73,127,73,42,28}, {29,35,71,0,113,98,92}
    };
    private final int index;
    private final String caption;
    boolean alert;

    HallTerminalButton(int x, int y, int w, int h, int index, String title, String caption, OnPress press) {
        super(x, y, w, h, Component.literal(title), press, DEFAULT_NARRATION);
        this.index = index;
        this.caption = caption;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        var font = Minecraft.getInstance().font;
        boolean hot = isHoveredOrFocused();
        int ink = hot ? 0xff052117 : alert ? 0xffffd580 : 0xff78ffc1;
        g.fillGradient(x, y, x+w, y+h, hot ? 0xff88ffbf : 0xff10352a, hot ? 0xff40d994 : 0xff071f1c);
        g.fill(x, y, x+2, y+h, ink);
        int s = h >= 30 && w >= 120 ? 2 : 1;
        for (int row=0; row<7; row++) for (int col=0; col<7; col++) {
            if ((ICONS[index][row] & (64 >> col)) == 0) continue;
            int px=x+8+col*s, py=y+(h-7*s)/2+row*s;
            g.fill(px,py,px+s,py+s,ink);
        }
        int tx = x+15+7*s;
        boolean sub = h >= 28 && font.width(caption) < x+w-tx-8;
        int ty = y+(h-(sub ? 21 : 9))/2;
        g.drawString(font,getMessage(),tx,ty,hot ? ink : 0xffe2fff0,false);
        if (sub) g.drawString(font,caption,tx,ty+12,hot ? 0xff185737 : 0xff80b9a1,false);
        if (alert) g.fill(x+w-10,y+h/2-2,x+w-6,y+h/2+2,ink);
        else if (w >= 114) g.drawString(font,"0"+(index+1),x+w-18,ty,hot ? ink : 0xff6caa91,false);
    }
}
