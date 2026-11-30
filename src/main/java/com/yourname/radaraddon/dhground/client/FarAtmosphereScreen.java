package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Independent, persisted visual switches. Distances and world simulation remain unchanged. */
public final class FarAtmosphereScreen extends Screen {
    private final Screen parent;
    public FarAtmosphereScreen(Screen parent) {
        super(Component.literal("远景与天气"));
        this.parent = parent;
    }
    private static Component meshLabel() {
        return Component.literal("超远距离网格：" + (DhGroundConfig.mesh() ? "开启" : "关闭"));
    }
    private static Component cloudLabel() {
        return Component.literal("动态云层：" + (DhGroundConfig.cloudsEnabled() ? "开启" : "关闭"));
    }
    @Override protected void init() {
        int x = width / 2 - 110, y = height / 2 - 36;
        addRenderableWidget(Button.builder(meshLabel(), b -> {
            DhGroundConfig.setMesh(!DhGroundConfig.mesh());
            if (!DhGroundConfig.mesh()) DhGroundMesh.forget();
            b.setMessage(meshLabel());
        }).bounds(x, y, 220, 20).build());
        addRenderableWidget(Button.builder(cloudLabel(), b -> {
            DhGroundConfig.setClouds(!DhGroundConfig.cloudsEnabled());
            b.setMessage(cloudLabel());
        }).bounds(x, y + 26, 220, 20).build());
        addRenderableWidget(Button.builder(Component.literal("完成"), b -> onClose())
                .bounds(x, y + 78, 220, 20).build());
    }
    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        g.drawCenteredString(font, title, width / 2, height / 2 - 68, 0xffffff);
        g.drawCenteredString(font, "开关立即生效，并记住你的选择。", width / 2, height / 2 + 20, 0xb8c5d1);
        super.render(g, mouseX, mouseY, partial);
    }
    @Override public void onClose() { if (minecraft != null) minecraft.setScreen(parent); }
}
