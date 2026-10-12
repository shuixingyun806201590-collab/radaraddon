package com.yourname.radaraddon.client;

import com.yourname.radaraddon.arena.ArenaMatchHud;
import com.yourname.radaraddon.arena.ArenaState;
import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** 赛中 HUD 客户端缓存 + 角落/actionbar 提示 */
public final class ArenaMatchClient {

    private static ArenaMatchHud lastHud;
    private static long lastActionbarMs;

    private ArenaMatchClient() {}

    public static void applyHud(ArenaMatchHud hud) {
        lastHud = hud;
    }

    public static ArenaMatchHud getHud() {
        return lastHud;
    }

    public static void clear() {
        lastHud = null;
    }

    public static void renderOverlay(GuiGraphics g, float pt) {
        ArenaMatchHud h = lastHud;
        if (h == null) return;
        if (h.state != ArenaState.COUNTDOWN && h.state != ArenaState.LIVE) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        if (mc.screen != null) return;

        int sw = mc.getWindow().getGuiScaledWidth();
        if (h.state == ArenaState.COUNTDOWN && h.countdownSec > 0) {
            String t = String.valueOf(h.countdownSec);
            g.pose().pushPose();
            float scale = 4f;
            g.pose().scale(scale, scale, 1f);
            g.drawCenteredString(mc.font, t,
                    (int) (sw / 2f / scale),
                    (int) (40 / scale),
                    RadarGuiTheme.C_AMBER);
            g.pose().popPose();
            g.drawCenteredString(mc.font, "对战即将开始", sw / 2, 90, RadarGuiTheme.C_TEXT);
        }

        int panelW = 138;
        int x = sw - panelW - 6;
        int y = 6;
        int panelH = h.spectatorView ? 28 : 42;
        g.fill(x - 2, y - 2, sw - 4, y + panelH, 0xAA000810);
        RadarGuiTheme.drawBorder(g, x - 2, y - 2, panelW + 4, panelH + 2, 0x6600AACC);

        String time = h.state == ArenaState.COUNTDOWN
                ? ("倒计时 " + h.countdownSec + "s")
                : String.format("%02d:%02d", h.matchLeftSec / 60, h.matchLeftSec % 60);
        g.drawString(mc.font, time, x, y, RadarGuiTheme.C_ACCENT, false);

        if (!h.spectatorView) {
            float hp = h.selfHpRatio();
            float lose = Math.max(0.10f, Math.min(0.50f, h.loseHpPercent / 100f));
            int barW = panelW - 4;
            int barY = y + 12;
            g.fill(x, barY, x + barW, barY + 7, 0xFF1A2228);
            g.fill(x, barY, x + (int) (barW * lose), barY + 7, 0x44FF3333);
            int fill = (int) (barW * Math.min(1f, hp));
            int col = hp < lose ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_GREEN;
            if (fill > 0) g.fill(x, barY, x + fill, barY + 7, col);
            g.fill(x + (int) (barW * lose), barY - 1, x + (int) (barW * lose) + 1, barY + 8, RadarGuiTheme.C_AMBER);
            g.drawString(mc.font, (int) (hp * 100) + "% ·<" + h.loseHpPercent + "%"
                            + (h.devMatch ? " DEV" : ""),
                    x, y + 22, RadarGuiTheme.C_MUTED, false);
        } else {
            g.drawString(mc.font, "SPEC · H 面板", x, y + 14, RadarGuiTheme.C_AMBER, false);
        }

        long now = System.currentTimeMillis();
        if (now - lastActionbarMs > 1500 && mc.player != null && h.state == ArenaState.LIVE) {
            lastActionbarMs = now;
            if (!h.spectatorView) {
                String intel = h.hasEnemyIntel
                        ? ("敌约 " + h.enemyIntelX + "," + h.enemyIntelZ)
                        : ("情报 " + h.intelRefreshInSec + "s");
                mc.player.displayClientMessage(Component.literal("§b[对战] §f" + time
                        + " §7| §a" + (int) (h.selfHpRatio() * 100) + "% §7| §e" + intel), true);
            }
        }
    }
}
