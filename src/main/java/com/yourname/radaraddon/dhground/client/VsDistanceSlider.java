package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundConfig;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

final class VsDistanceSlider extends AbstractSliderButton {
    VsDistanceSlider(int x, int y) {
        super(x, y, 220, 20, Component.empty(), (DhGroundConfig.vsLodSwitchDist() - 128) / 896.0);
        updateMessage();
    }

    private int distance() { return 128 + 32 * (int) Math.round(value * 28); }
    @Override protected void updateMessage() {
        int cap=com.yourname.radaraddon.vessel.VesselRange.switchDistance(
                net.minecraft.client.Minecraft.getInstance().options.getEffectiveRenderDistance());
        int selected=distance();
        setMessage(Component.literal("VS 切换距离：" + selected + " 格" + (selected>cap ? "（实际 " + cap + " 格）" : "")));
    }
    @Override protected void applyValue() { DhGroundConfig.setVsSwitch(distance()); }
}
