package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.radionet.RadioMarkSnap;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;

/**
 * GPS/COP 右键菜单入口。实际画/点走 {@link RadioNatoMenu}。
 * 顶层类，禁止塞进 Screen。
 */
public final class RadioCopHandoff {

    private RadioCopHandoff() {}

    public static void openAt(int px, int py, RadioMarkSnap mark, BlockPos station) {
        RadioNatoMenu.openMark(px, py, mark, station);
    }

    public static boolean isOpen() {
        return RadioNatoMenu.isOpen();
    }

    public static void close() {
        RadioNatoMenu.close();
    }

    public static boolean click(double mx, double my, int button) {
        return RadioNatoMenu.click(mx, my, button);
    }

    public static void draw(GuiGraphics g, Font font, int mouseX, int mouseY) {
        RadioNatoMenu.draw(g, font, mouseX, mouseY);
    }
}
