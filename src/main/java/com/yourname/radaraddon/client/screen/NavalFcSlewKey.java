package com.yourname.radaraddon.client.screen;

import net.minecraft.network.chat.Component;

/**
 * 射击计算机 CIC/LOS 软键。必须顶层类，禁止挂在 Screen 上。
 */
public final class NavalFcSlewKey extends RadarGuiTheme.DdiSoftKey {
    public NavalFcSlewKey(int x, int y, int w, int h, OnPress onPress) {
        super(x, y, w, h, Component.literal("CIC"), onPress,
                () -> NavalFireComputerScreen.board != null && NavalFireComputerScreen.board.cicSlewShown());
    }

    @Override
    public Component getMessage() {
        boolean cic = NavalFireComputerScreen.board == null || NavalFireComputerScreen.board.cicSlewShown();
        return Component.literal(cic ? "CIC" : "LOS");
    }
}
