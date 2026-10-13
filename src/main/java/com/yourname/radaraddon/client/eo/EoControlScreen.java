package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.client.KeyBindings;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.eo.net.EoAction;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.List;
import java.util.UUID;

/** Configures a pod without losing its camera, zoom or optical track. */
public final class EoControlScreen extends EoPanelScreen {
    private static final String[] HEADS = {"可见光", "红外", "半主动激光", "电视遥控", "GPS"};
    private EditBox code, group;
    private int head;
    private UUID source;
    private String message = "配置只作用于下一发；已飞行弹药不改变导引头。";

    public EoControlScreen() { super(Component.literal("光电控制")); }
    @Override public boolean isPauseScreen() { return false; }

    @Override protected void init() {
        var state = EoClientSession.state();
        head = state == null ? 0 : Math.max(0, Math.min(4, state.seekerMode));
        source = state == null ? null : state.selectedSource;
        int x = width / 2 - 155, y = Math.max(20, height / 2 - 126);
        addRenderableWidget(Button.builder(stabLabel(), b -> {
            LaserPodClientController.toggleStab(); b.setMessage(stabLabel());
        }).bounds(x, y + 25, 150, 20).build());
        addRenderableWidget(Button.builder(Component.literal("视线归中"), b -> {
            LaserPodClientController.recenter(); message = "视线已归中";
        }).bounds(x + 160, y + 25, 150, 20).build());
        addRenderableWidget(Button.builder(Component.literal("灵敏度 −"), b -> sensitivity(-0.1f)).bounds(x, y + 50, 150, 20).build());
        addRenderableWidget(Button.builder(Component.literal("灵敏度 +"), b -> sensitivity(0.1f)).bounds(x + 160, y + 50, 150, 20).build());
        addRenderableWidget(Button.builder(headLabel(), b -> { head = (head + 1) % HEADS.length; b.setMessage(headLabel()); })
                .bounds(x, y + 80, 310, 20).build());
        code = new EditBox(font, x + 72, y + 108, 75, 20, Component.literal("激光编码"));
        code.setMaxLength(4); code.setValue(Integer.toString(state == null ? 1688 : state.laserCode)); addRenderableWidget(code);
        group = new EditBox(font, x + 238, y + 108, 72, 20, Component.literal("协同组"));
        group.setMaxLength(8); group.setValue(Integer.toString(state == null ? 0 : state.group)); addRenderableWidget(group);
        addRenderableWidget(Button.builder(sourceLabel(), b -> {
            var current = EoClientSession.state(); List<UUID> available = current == null ? List.of() : current.sources;
            int index = source == null ? -1 : available.indexOf(source);
            source = index + 1 < available.size() ? available.get(index + 1) : null;
            b.setMessage(sourceLabel());
        }).bounds(x, y + 135, 310, 20).build());
        addRenderableWidget(Button.builder(Component.literal("应用下一发配置"), b -> apply()).bounds(x, y + 160, 150, 20).build());
        addRenderableWidget(Button.builder(Component.literal("导引头截获目标"), b -> {
            if (!EoClientSession.ready()) { message = "光电连接中"; return; }
            LaserPodClientController.sendCurrentAim(); EoClientSession.action(EoAction.ACQUIRE_WEAPON);
            message = "已请求导引头截获；以武器状态确认为准";
        }).bounds(x + 160, y + 160, 150, 20).build());
        addRenderableWidget(Button.builder(Component.literal("在途导弹 / 人在回路"), b -> minecraft.setScreen(new EoMissileScreen()))
                .bounds(x, y + 218, 180, 20).build());
        addRenderableWidget(Button.builder(Component.literal("返回瞄准"), b -> onClose()).bounds(x + 190, y + 218, 120, 20).build());
    }
    private void sensitivity(float change) {
        LaserPodClientController.setSlewSensitivity(LaserPodClientController.getSlewSensitivity() + change);
        message = String.format(java.util.Locale.ROOT, "灵敏度 %.2f", LaserPodClientController.getSlewSensitivity());
    }
    private Component stabLabel() { return Component.literal("区域稳像：" + (LaserPodClientController.isStabEnabled() ? "开" : "关")); }
    private Component headLabel() { return Component.literal("下一发导引头：" + HEADS[head]); }
    private Component sourceLabel() { return Component.literal("照射源：" + (source == null
            ? (LaserPodClientController.isRackView() ? "请选择外部光源" : "本设备") : source.toString().substring(0, 8))); }
    private void apply() {
        if (!EoClientSession.ready()) { message = "光电连接中"; return; }
        try {
            int c = Integer.parseInt(code.getValue()), g = Integer.parseInt(group.getValue());
            if (c < 1 || c > 9999 || g < 0 || g > 9999) { message = "编码范围 1–9999，协同组范围 0–9999"; return; }
            EoClientSession.configure(head, c, g, source); message = "配置已发送；以服务器确认为准";
        } catch (NumberFormatException ex) { message = "请输入有效数字"; }
    }
    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (KeyBindings.HUD_EO.matches(key, scan)) { onClose(); LaserPodClientController.exit(); return true; }
        if (EoKeys.PANEL.matches(key, scan) && !code.isFocused() && !group.isFocused()) { onClose(); return true; }
        return super.keyPressed(key, scan, modifiers);
    }
    @Override public void onClose() {
        LaserPodClientController.resumeAfterControlPanel();
        if (minecraft != null) { minecraft.setScreen(null); minecraft.mouseHandler.grabMouse(); }
    }
    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g); int x = width / 2 - 155, y = Math.max(20, height / 2 - 126);
        g.fill(x - 10, y - 10, x + 320, y + 246, 0xDD0C1720);
        g.drawString(font, title, x, y + 3, 0xFFE3ECEC, false);
        g.drawString(font, "激光编码", x, y + 114, 0xFFE3ECEC, false);
        g.drawString(font, "协同组", x + 175, y + 114, 0xFFE3ECEC, false);
        g.drawWordWrap(font, Component.literal(message), x, y + 187, 310, 0xFFB2DCCD);
        super.render(g, mx, my, partial);
    }
}
