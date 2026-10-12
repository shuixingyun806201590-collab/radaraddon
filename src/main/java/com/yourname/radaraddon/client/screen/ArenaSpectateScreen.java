package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.arena.ArenaMatchHud;
import com.yourname.radaraddon.arena.ArenaState;
import com.yourname.radaraddon.network.ArenaActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.UUID;

/** 观战台：BLUE / RED 双列、TOP 预览、快速 TP */
public class ArenaSpectateScreen extends Screen {

    private static final int W = 440;
    private static final int H = 240;

    private ArenaMatchHud hud;
    private int left, top;

    public ArenaSpectateScreen(ArenaMatchHud hud) {
        super(Component.literal("Arena Spectate"));
        this.hud = hud;
    }

    public void applyHud(ArenaMatchHud hud) {
        this.hud = hud;
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        clearWidgets();
        addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 8, top + H - 24, 72, 16, Component.literal("TP BLUE"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new ArenaActionPacket(ArenaActionPacket.Action.SPECTATE_TP_BLUE, null))));
        addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 86, top + H - 24, 72, 16, Component.literal("TP RED"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new ArenaActionPacket(ArenaActionPacket.Action.SPECTATE_TP_RED, null))));
        addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 164, top + H - 24, 72, 16, Component.literal("TP 中心"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new ArenaActionPacket(ArenaActionPacket.Action.SPECTATE_TP, new UUID(0, 0)))));
        addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 242, top + H - 24, 72, 16, Component.literal("§c退出观战"),
                b -> {
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new ArenaActionPacket(ArenaActionPacket.Action.LEAVE, null));
                    onClose();
                }));
        addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + W - 80, top + H - 24, 72, 16, Component.literal("关闭 (H)"),
                b -> onClose()));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        RadarGuiTheme.drawWindow(g, left, top, W, H);
        g.drawString(font, "观战台 · 点击条目 TP", left + 10, top + 6, RadarGuiTheme.C_ACCENT, false);
        if (hud != null) {
            String time = hud.state == ArenaState.COUNTDOWN
                    ? ("倒计时 " + hud.countdownSec + "s")
                    : String.format("%02d:%02d", hud.matchLeftSec / 60, hud.matchLeftSec % 60);
            g.drawString(font, time, left + W - 70, top + 6, RadarGuiTheme.C_AMBER, false);
            g.drawString(font, "判负<" + hud.loseHpPercent + "%", left + W - 140, top + 6, RadarGuiTheme.C_MUTED, false);
        }

        if (hud == null) {
            super.render(g, mx, my, pt);
            return;
        }

        drawTeamColumn(g, mx, my, true, hud.blue, left + 8);
        drawTeamColumn(g, mx, my, false, hud.red, left + 224);

        g.drawString(font, "坐标实时 · 仅 BLUE / RED", left + 10, top + H - 38, RadarGuiTheme.C_MUTED, false);
        super.render(g, mx, my, pt);
    }

    private void drawTeamColumn(GuiGraphics g, int mx, int my, boolean blue,
                                java.util.List<ArenaMatchHud.FighterCard> list, int x) {
        int color = blue ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_WARN;
        RadarGuiTheme.drawSectionLabel(g, font, blue ? "BLUE" : "RED", x, top + 22, 208);
        RadarGuiTheme.drawInsetPanel(g, x, top + 34, 208, 168);
        g.fill(x + 1, top + 35, x + 4, top + 200, color);

        if (list.isEmpty()) {
            g.drawCenteredString(font, "（空）", x + 104, top + 110, RadarGuiTheme.C_MUTED);
            return;
        }

        int y = top + 40;
        for (int i = 0; i < list.size() && i < 5; i++) {
            ArenaMatchHud.FighterCard c = list.get(i);
            int rowY = y + i * 32;
            boolean hover = mx >= x + 6 && mx <= x + 202 && my >= rowY && my < rowY + 30;
            if (hover) g.fill(x + 6, rowY, x + 202, rowY + 30, 0x33FFFFFF);
            ArenaMatchScreen.paintTop(g, x + 10, rowY + 1, 40, 28, c.previewTop(), color);
            g.drawString(font, trim(c.name(), 10) + (c.dead() ? " §c亡" : ""),
                    x + 56, rowY + 2, color, false);
            g.drawString(font, trim(c.shipName(), 12), x + 56, rowY + 12, RadarGuiTheme.C_TEXT, false);
            float hp = c.hpRatio();
            g.drawString(font, (int) (hp * 100) + "%  " + c.x() + "," + c.z(),
                    x + 56, rowY + 22, RadarGuiTheme.C_MUTED, false);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (hud == null) return super.mouseClicked(mx, my, button);
        if (clickTeam(mx, my, hud.blue, left + 8)) return true;
        if (clickTeam(mx, my, hud.red, left + 224)) return true;
        return super.mouseClicked(mx, my, button);
    }

    private boolean clickTeam(double mx, double my, java.util.List<ArenaMatchHud.FighterCard> list, int x) {
        int y = top + 40;
        for (int i = 0; i < list.size() && i < 5; i++) {
            int rowY = y + i * 32;
            if (mx >= x + 6 && mx <= x + 202 && my >= rowY && my < rowY + 30) {
                RadarAddonNetwork.INSTANCE.sendToServer(
                        new ArenaActionPacket(ArenaActionPacket.Action.SPECTATE_TP, list.get(i).id()));
                return true;
            }
        }
        return false;
    }

    private static String trim(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
