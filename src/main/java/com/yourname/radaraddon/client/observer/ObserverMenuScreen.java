package com.yourname.radaraddon.client.observer;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Explicit entry explains the temporary spectator session and return behaviour before activation. */
public final class ObserverMenuScreen extends Screen {
    private final Screen parent;
    public ObserverMenuScreen(Screen parent) { super(Component.literal("战地摄影机")); this.parent = parent; }
    @Override protected void init() {
        int x = width / 2 - 110, y = height / 2 - 10;
        addRenderableWidget(Button.builder(Component.literal("进入实时观战"), b -> ObserverController.start()).bounds(x, y, 220, 20).build());
        addRenderableWidget(Button.builder(Component.literal("本地战斗录像"), b -> minecraft.setScreen(new ReplayLibraryScreen(this))).bounds(x, y + 26, 220, 20).build());
        addRenderableWidget(Button.builder(Component.literal("返回"), b -> onClose()).bounds(x, y + 52, 220, 20).build());
    }
    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        int y = height / 2 - 88;
        g.drawCenteredString(font, "战地摄影机", width / 2, y, 0x9DDCFF);
        g.drawCenteredString(font, "飞机与舰船 · 8 种机位 · 本地录像", width / 2, y + 20, 0xD0DAE6);
        g.drawCenteredString(font, "管理员或旁观者可用。观战中临时进入旁观模式。", width / 2, y + 39, 0xAEBAC8);
        g.drawCenteredString(font, "退出后返回原位置和模式；请先离开驾驶座。", width / 2, y + 53, 0xAEBAC8);
        super.render(g, mx, my, pt);
    }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
