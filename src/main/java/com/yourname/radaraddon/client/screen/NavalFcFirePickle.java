package com.yourname.radaraddon.client.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * FIRE 键。必须是独立顶层类：挂在 {@link NavalFireComputerScreen} 上的内部类
 * 会在 Forge {@code ModuleClassLoader} 下变成 {@code ClassNotFoundException}。
 */
public final class NavalFcFirePickle extends RadarGuiTheme.PrimaryButton {
    public NavalFcFirePickle(int x, int y, int w, int h, Component msg, OnPress onPress) {
        super(x, y, w, h, msg, onPress);
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
        boolean hot = false;
        for (var b : NavalFireComputerScreen.board.banks) {
            if (b.green) {
                hot = true;
                break;
            }
        }
        super.renderWidget(g, mx, my, pt);
        if (hot && this.active) {
            float p = NavalFcCicPainter.pulse();
            int a = (int) (0x30 + 0x50 * p);
            RadarGuiTheme.drawCornerBrackets(g, this.getX() - 2, this.getY() - 2,
                    this.getWidth() + 4, this.getHeight() + 4, (a << 24) | 0x003CFF6A, 6);
        }
    }
}
