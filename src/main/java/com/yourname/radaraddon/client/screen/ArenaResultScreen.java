package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.arena.ArenaMatchResult;
import com.yourname.radaraddon.arena.ArenaSide;
import com.yourname.radaraddon.network.ArenaActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 战后结算 */
public class ArenaResultScreen extends Screen {

    private static final int W = 360;
    private static final int H = 220;

    private final ArenaMatchResult result;
    private int left, top;

    public ArenaResultScreen(ArenaMatchResult result) {
        super(Component.literal("Arena Result"));
        this.result = result;
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        clearWidgets();
        addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 12, top + H - 28, 100, 18, Component.literal("再开大厅"),
                b -> {
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new ArenaActionPacket(ArenaActionPacket.Action.OPEN, null));
                }));
        addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + W - 112, top + H - 28, 100, 18, Component.literal("关闭"),
                b -> onClose()));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        RadarGuiTheme.drawWindow(g, left, top, W, H);
        g.drawString(font, "战后结算", left + 10, top + 6, RadarGuiTheme.C_ACCENT, false);

        if (result == null) {
            super.render(g, mx, my, pt);
            return;
        }

        String headline;
        int col;
        if (result.abort) {
            headline = "对战中止";
            col = RadarGuiTheme.C_AMBER;
        } else if (result.draw || result.winner == ArenaSide.NONE) {
            headline = "平局";
            col = RadarGuiTheme.C_AMBER;
        } else {
            headline = result.winner.name() + " 获胜";
            col = result.winner == ArenaSide.BLUE ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_WARN;
        }
        g.drawCenteredString(font, headline, left + W / 2, top + 28, col);
        g.drawCenteredString(font, trim(result.reason, 40), left + W / 2, top + 44, RadarGuiTheme.C_MUTED);

        int m = result.durationSec / 60;
        int s = result.durationSec % 60;
        g.drawString(font, String.format("时长 %02d:%02d · 判负线 %d%%", m, s, result.loseHpPercent),
                left + 12, top + 60, RadarGuiTheme.C_MUTED, false);

        RadarGuiTheme.drawSectionLabel(g, font, "BLUE", left + 8, top + 76, 168);
        RadarGuiTheme.drawInsetPanel(g, left + 8, top + 88, 168, 90);
        drawLines(g, result.blue, left + 14, top + 94, RadarGuiTheme.C_ACCENT);

        RadarGuiTheme.drawSectionLabel(g, font, "RED", left + 184, top + 76, 168);
        RadarGuiTheme.drawInsetPanel(g, left + 184, top + 88, 168, 90);
        drawLines(g, result.red, left + 190, top + 94, RadarGuiTheme.C_WARN);

        super.render(g, mx, my, pt);
    }

    private void drawLines(GuiGraphics g, java.util.List<ArenaMatchResult.Line> lines, int x, int y, int accent) {
        if (lines.isEmpty()) {
            g.drawString(font, "（空）", x, y + 30, RadarGuiTheme.C_MUTED, false);
            return;
        }
        for (int i = 0; i < lines.size() && i < 5; i++) {
            ArenaMatchResult.Line l = lines.get(i);
            int yy = y + i * 16;
            String mark = l.dead() ? "§c亡" : (l.hpPercent() + "%");
            g.drawString(font, trim(l.name(), 8) + " " + trim(l.shipName(), 6) + " " + mark,
                    x, yy, accent, false);
        }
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
