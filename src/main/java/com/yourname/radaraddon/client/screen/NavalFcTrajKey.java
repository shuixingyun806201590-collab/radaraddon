package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.navalfc.NavalFcWeaponIntel;
import net.minecraft.network.chat.Component;

/**
 * 低伸/高抛（炮）或低空/高空（弹道导弹）。必须是独立顶层类，禁止挂在 Screen 上做内部类。
 */
public final class NavalFcTrajKey extends RadarGuiTheme.DdiSoftKey {
    public NavalFcTrajKey(int x, int y, int w, int h, OnPress onPress) {
        super(x, y, w, h, Component.literal("低伸"), onPress,
                () -> NavalFireComputerScreen.board != null && NavalFireComputerScreen.board.highAngle);
    }

    @Override
    public Component getMessage() {
        return Component.literal(NavalFcWeaponIntel.trajLabel(NavalFireComputerScreen.board));
    }
}
