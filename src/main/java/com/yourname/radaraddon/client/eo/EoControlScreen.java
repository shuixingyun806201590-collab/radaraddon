package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.client.KeyBindings;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.eo.net.EoAction;
import net.minecraft.client.gui.GuiGraphics;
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
    private boolean lmur;
    private UUID source;
    private String message = "配置只作用于下一发；已飞行弹药不改变导引头。";

    public EoControlScreen() { super(Component.literal("光电控制")); }
    @Override public boolean isPauseScreen() { return false; }

    @Override protected void init() {
        var state = EoClientSession.state();
        head = state == null ? 0 : Math.max(0, Math.min(4, state.seekerMode));
        var slots = LaserPodClientController.getRackSlots();
        int selected = LaserPodClientController.getSelectedRack();
        lmur = slots != null && selected >= 0 && selected < slots.size()
                && com.yourname.radaraddon.LaserPodRackScan.isLmurKind(slots.get(selected).kind());
        if (lmur && head != 3) head = 1;
        source = state == null ? null : state.selectedSource;
        int x = left(), y = top();
        // SENSOR
        addRenderableWidget(new EoPanelButton(x, y + 32, 150, 18, stabLabel(), false,
                LaserPodClientController::isStabEnabled, b -> { LaserPodClientController.toggleStab(); b.setMessage(stabLabel()); }));
        addRenderableWidget(new EoPanelButton(x + 160, y + 32, 150, 18, Component.literal("视线归中"), false, null,
                b -> { LaserPodClientController.recenter(); message = "视线已归中"; }));
        addRenderableWidget(new EoPanelButton(x, y + 54, 70, 18, Component.literal("灵敏度 −"), false, null, b -> sensitivity(-0.1f)));
        addRenderableWidget(new EoPanelButton(x + 240, y + 54, 70, 18, Component.literal("灵敏度 +"), false, null, b -> sensitivity(0.1f)));
        // NEXT ROUND
        addRenderableWidget(new EoPanelButton(x, y + 94, 310, 18, headLabel(), false, null,
                b -> { head = lmur ? (head == 1 ? 3 : 1) : (head + 1) % HEADS.length; b.setMessage(headLabel()); }));
        code = field(x + 62, y + 118, 78, 4, Integer.toString(state == null ? 1688 : state.laserCode), "激光编码");
        group = field(x + 232, y + 118, 78, 8, Integer.toString(state == null ? 0 : state.group), "协同组");
        addRenderableWidget(new EoPanelButton(x, y + 142, 310, 18, sourceLabel(), false, null, b -> {
            var current = EoClientSession.state(); List<UUID> available = current == null ? List.of() : current.sources;
            int index = source == null ? -1 : available.indexOf(source);
            source = index + 1 < available.size() ? available.get(index + 1) : null;
            b.setMessage(sourceLabel());
        }));
        addRenderableWidget(new EoPanelButton(x, y + 166, 100, 18, Component.literal("应用配置"), true, null, b -> apply()));
        addRenderableWidget(new EoPanelButton(x + 210, y + 166, 100, 18, Component.literal("装定GPS"), false,
                () -> { var s = EoClientSession.state(); return s != null && s.gps != null; }, b -> {
            if (!EoClientSession.ready()) { message = "光电连接中"; return; }
            LaserPodClientController.sendCurrentAim(); EoClientSession.action(EoAction.DESIGNATE_GPS);
            message = "已请求装定GPS：跟踪中取跟踪点，否则取准星地面点";
        }));
        addRenderableWidget(new EoPanelButton(x + 105, y + 166, 100, 18, Component.literal("导引头截获"), false, null, b -> {
            if (!EoClientSession.ready()) { message = "光电连接中"; return; }
            LaserPodClientController.sendCurrentAim(); EoClientSession.action(EoAction.ACQUIRE_WEAPON);
            message = "已请求导引头截获；以武器状态确认为准";
        }));
        // FOOTER
        addRenderableWidget(new EoPanelButton(x, y + 226, 180, 18, Component.literal("在途导弹 / 人在回路"), false, null,
                b -> minecraft.setScreen(new EoMissileScreen())));
        addRenderableWidget(new EoPanelButton(x + 190, y + 226, 120, 18, Component.literal("返回瞄准"), false, null, b -> onClose()));
    }
    private int left() { return width / 2 - 155; }
    private int top() { return Math.max(20, height / 2 - 128); }
    /** Frameless edit box placed inside a frame drawn by {@link #render}. */
    private EditBox field(int x, int y, int w, int max, String value, String name) {
        EditBox box = new EditBox(font, x + 5, y + 5, w - 10, 10, Component.literal(name));
        box.setBordered(false); box.setMaxLength(max); box.setTextColor(EoPanelButton.LEGEND); box.setValue(value);
        addRenderableWidget(box);
        return box;
    }
    private void sensitivity(float change) {
        LaserPodClientController.setSlewSensitivity(LaserPodClientController.getSlewSensitivity() + change);
        message = String.format(java.util.Locale.ROOT, "灵敏度 %.2f", LaserPodClientController.getSlewSensitivity());
    }
    private Component stabLabel() { return Component.literal("区域稳像：" + (LaserPodClientController.isStabEnabled() ? "开" : "关")); }
    private Component headLabel() { return Component.literal("下一发导引头：" + HEADS[head]
            + (lmur ? (head == 1 ? " · LOBL" : " · LOAL DL") : "")); }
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
        renderBackground(g);
        int x = left(), y = top();
        // Display bezel: dark glass, thin frame, title strip.
        g.fill(x - 10, y - 10, x + 320, y + 254, 0xEE070D10);
        EoPanelButton.frame(g, x - 10, y - 10, x + 320, y + 254, EoPanelButton.FRAME);
        g.fill(x - 10, y - 10, x + 320, y + 12, 0xFF0F1C21);
        g.drawString(font, "EO CONTROL", x, y - 3, EoPanelButton.LEGEND, false);
        g.drawString(font, title, x + 70, y - 3, EoPanelButton.LEGEND_OFF, false);
        String mode = modeLine();
        g.drawString(font, mode, x + 310 - font.width(mode), y - 3, EoPanelButton.LIT, false);
        section(g, x, y + 20, "SENSOR  传感器");
        String sens = String.format(java.util.Locale.ROOT, "SENS  %.2f", LaserPodClientController.getSlewSensitivity());
        g.drawString(font, sens, x + 155 - font.width(sens) / 2, y + 59, EoPanelButton.LEGEND, false);
        section(g, x, y + 82, "NEXT ROUND  下一发");
        g.drawString(font, "激光编码", x, y + 123, EoPanelButton.LEGEND_OFF, false);
        g.drawString(font, "协同组", x + 180, y + 123, EoPanelButton.LEGEND_OFF, false);
        boxFrame(g, x + 62, y + 118, 78, code.isFocused());
        boxFrame(g, x + 232, y + 118, 78, group.isFocused());
        g.drawWordWrap(font, Component.literal(message), x, y + 192, 310, 0xFFB2DCCD);
        g.fill(x, y + 216, x + 310, y + 217, 0x803F5A5C);
        super.render(g, mx, my, partial);
    }
    private void section(GuiGraphics g, int x, int y, String name) {
        g.drawString(font, name, x, y, EoPanelButton.LEGEND_OFF, false);
        int w = font.width(name) + 6;
        g.fill(x + w, y + 4, x + 310, y + 5, 0x803F5A5C);
    }
    private void boxFrame(GuiGraphics g, int x, int y, int w, boolean focused) {
        g.fill(x, y, x + w, y + 18, 0xF0050A0C);
        EoPanelButton.frame(g, x, y, x + w, y + 18, focused ? EoPanelButton.FRAME_HOVER : EoPanelButton.FRAME);
    }
    /** "IR WHT · PT" style summary of the live pod state in the title strip. */
    private String modeLine() {
        var s = EoClientSession.state();
        String channel = EoTgpText.channel(LaserPodClientController.isFlirMode(),
                com.yourname.radaraddon.client.LaserPodFlirEffects.isBlackHot());
        if (s == null) return channel;
        boolean point = s.target != null && s.target.kind() == com.yourname.radaraddon.eo.OpticalTargetKind.WORLD_POINT;
        return channel + "  ·  " + EoTgpText.track(s.trackState, point);
    }
}
