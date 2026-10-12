package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.arena.ArenaMatchHud;
import com.yourname.radaraddon.arena.ArenaSide;
import com.yourname.radaraddon.arena.ArenaState;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.network.ArenaActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 战斗员赛中面板：船况 TOP、情报、投降 */
public class ArenaMatchScreen extends Screen {

    private static final int W = 340;
    private static final int H = 210;

    private ArenaMatchHud hud;
    private int left, top;
    private int surrenderConfirmTicks;

    public ArenaMatchScreen(ArenaMatchHud hud) {
        super(Component.literal("Arena Match"));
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
                left + 12, top + H - 28, 88, 18,
                Component.literal(surrenderConfirmTicks > 0 ? "§c确认投降?" : "投降"),
                b -> {
                    if (surrenderConfirmTicks <= 0) {
                        surrenderConfirmTicks = 60;
                        b.setMessage(Component.literal("§c确认投降?"));
                    } else {
                        RadarAddonNetwork.INSTANCE.sendToServer(
                                new ArenaActionPacket(ArenaActionPacket.Action.SURRENDER, null));
                        onClose();
                    }
                }));
        addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + W - 100, top + H - 28, 88, 18, Component.literal("关闭 (H)"),
                b -> onClose()));
    }

    @Override
    public void tick() {
        super.tick();
        if (surrenderConfirmTicks > 0) {
            surrenderConfirmTicks--;
            if (surrenderConfirmTicks == 0) init();
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        RadarGuiTheme.drawWindow(g, left, top, W, H);

        boolean blue = hud != null && hud.selfSide == ArenaSide.BLUE;
        int teamCol = blue ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_WARN;
        String team = hud == null ? "?" : (blue ? "BLUE" : hud.selfSide == ArenaSide.RED ? "RED" : "SPEC");

        g.drawString(font, hud != null && hud.devMatch ? "赛中面板 · DEV" : "赛中面板",
                left + 10, top + 6, RadarGuiTheme.C_ACCENT, false);
        // 阵营徽章
        g.fill(left + 118, top + 4, left + 118 + font.width(team) + 10, top + 15, 0x66000000);
        g.fill(left + 118, top + 4, left + 120, top + 15, teamCol);
        g.drawString(font, team, left + 123, top + 6, teamCol, false);

        if (hud == null) {
            super.render(g, mx, my, pt);
            return;
        }

        String time = hud.state == ArenaState.COUNTDOWN
                ? ("倒计时 " + hud.countdownSec + "s")
                : String.format("%02d:%02d", hud.matchLeftSec / 60, hud.matchLeftSec % 60);
        g.drawString(font, time, left + W - 72, top + 6, RadarGuiTheme.C_AMBER, false);

        String shipLabel = team + " · TOP";
        RadarGuiTheme.drawSectionLabel(g, font, shipLabel, left + 8, top + 22, 156);
        paintTop(g, left + 8, top + 34, 156, 74, hud.selfPreview, teamCol);

        RadarGuiTheme.drawSectionLabel(g, font, "船体完整度", left + 172, top + 22, 160);
        RadarGuiTheme.drawInsetPanel(g, left + 172, top + 34, 160, 74);
        g.drawString(font, trim(hud.selfShipName, 16), left + 178, top + 40, RadarGuiTheme.C_TEXT, false);

        float hp = hud.selfHpRatio();
        float loseLine = Math.max(0.10f, Math.min(0.50f, hud.loseHpPercent / 100f));
        int barX = left + 178, barY = top + 56, barW = 148;
        g.fill(barX, barY, barX + barW, barY + 10, 0xFF1A2228);
        // 判负区淡红底
        int loseW = (int) (barW * loseLine);
        g.fill(barX, barY, barX + loseW, barY + 10, 0x44FF3333);
        int fill = (int) (barW * Math.min(1f, Math.max(0f, hp)));
        boolean danger = hp < loseLine;
        int barCol = danger ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_GREEN;
        if (danger) {
            float pulse = (float) (0.55 + 0.45 * Math.sin(System.currentTimeMillis() / 180.0));
            int a = (int) (0x80 + 0x7F * pulse) << 24;
            barCol = a | (RadarGuiTheme.C_WARN & 0x00FFFFFF);
        }
        if (fill > 0) g.fill(barX, barY, barX + fill, barY + 10, barCol);
        int mark = barX + loseW;
        g.fill(mark, barY - 2, mark + 1, barY + 12, RadarGuiTheme.C_AMBER);
        g.drawString(font, hud.selfBlocks + " / " + hud.selfInitial + "  ·  " + (int) (hp * 100) + "%",
                left + 178, top + 70, RadarGuiTheme.C_MUTED, false);
        g.drawString(font, "判负线 " + hud.loseHpPercent + "% · 低于即负",
                left + 178, top + 84, 0x88FFAA33, false);

        String enemyTeam = blue ? "RED" : "BLUE";
        RadarGuiTheme.drawSectionLabel(g, font, enemyTeam + " · 情报", left + 8, top + 116, W - 16);
        RadarGuiTheme.drawInsetPanel(g, left + 8, top + 128, W - 16, 44);
        int enemyCol = blue ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_ACCENT;
        if (hud.hasEnemyIntel) {
            g.drawString(font, "模糊坐标  X=" + hud.enemyIntelX + "  Z=" + hud.enemyIntelZ,
                    left + 14, top + 134, enemyCol, false);
            g.drawString(font, "方位 " + hud.enemyBearingDeg + "° · 约" + hud.enemyDistApprox + "格 · "
                            + hud.intelRefreshInSec + "s后刷新",
                    left + 14, top + 150, RadarGuiTheme.C_MUTED, false);
        } else {
            g.drawString(font, hud.enemySummary.isEmpty() ? "等待情报刷新" : hud.enemySummary,
                    left + 14, top + 144, RadarGuiTheme.C_MUTED, false);
        }

        super.render(g, mx, my, pt);
    }

    static void paintTop(GuiGraphics g, int px, int py, int pw, int ph, byte[] bits) {
        paintTop(g, px, py, pw, ph, bits, 0xFF3CA818);
    }

    static void paintTop(GuiGraphics g, int px, int py, int pw, int ph, byte[] bits, int accent) {
        g.fill(px, py, px + pw, py + ph, 0xE0061018);
        RadarGuiTheme.drawBorder(g, px, py, pw, ph, RadarGuiTheme.C_BORDER);
        g.fill(px + 1, py + 1, px + 3, py + ph - 1, accent);
        int gw = AircraftBlueprint.PREVIEW_W;
        int gh = AircraftBlueprint.PREVIEW_H;
        if (bits == null || bits.length < AircraftBlueprint.PREVIEW_BYTES) {
            g.drawCenteredString(MinecraftFont(), "无预览", px + pw / 2, py + ph / 2 - 4, RadarGuiTheme.C_MUTED);
            return;
        }
        int pad = 3;
        int drawW = pw - pad * 2;
        int drawH = ph - pad * 2 - 6;
        float mapAspect = (float) gw / (float) gh;
        float panelAspect = (float) drawW / (float) Math.max(1, drawH);
        int dw, dh;
        if (mapAspect >= panelAspect) {
            dw = drawW;
            dh = Math.max(4, Math.round(dw / mapAspect));
        } else {
            dh = drawH;
            dw = Math.max(4, Math.round(dh * mapAspect));
        }
        int ox = px + (pw - dw) / 2;
        int oy = py + pad + (drawH - dh) / 2;
        for (int c = 0; c < gw; c++) {
            for (int r = 0; r < gh; r++) {
                if (!AircraftBlueprint.getBit(bits, c, r, gw)) continue;
                int x0 = ox + c * dw / gw;
                int x1 = ox + (c + 1) * dw / gw;
                int y0 = oy + r * dh / gh;
                int y1 = oy + (r + 1) * dh / gh;
                if (x1 <= x0) x1 = x0 + 1;
                if (y1 <= y0) y1 = y0 + 1;
                g.fill(x0, y0, x1, y1, 0xFF3CA818);
            }
        }
        g.drawString(MinecraftFont(), "TOP", px + 3, py + ph - 9, 0x8800E5FF, false);
    }

    private static net.minecraft.client.gui.Font MinecraftFont() {
        return net.minecraft.client.Minecraft.getInstance().font;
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
