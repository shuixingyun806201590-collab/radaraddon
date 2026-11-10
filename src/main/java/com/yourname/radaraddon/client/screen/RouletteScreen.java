package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.roulette.RouletteConfig;
import com.yourname.radaraddon.roulette.RouletteItem;
import com.yourname.radaraddon.roulette.RouletteOp;
import com.yourname.radaraddon.roulette.RouletteView;
import com.yourname.radaraddon.roulette.net.RouletteActionPacket;
import com.yourname.radaraddon.roulette.net.RouletteNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * ROULETTE-1「磷光轮盘」：下注页 + 牌桌。左边米露立绘（随事件换表情）和台词，中间双方信号、弹匣、道具，右边战报。
 * 只渲染服务端发来的 {@link RouletteView}；所有判定在服务端。
 */
public class RouletteScreen extends Screen {

    private final Screen parent;
    private final BlockPos hall;
    private RouletteView view = RouletteView.idle(0, "");
    private int bet = 0;
    private long seenSeq = -1;
    private int flash;          // 中弹闪屏剩余 tick
    private boolean flashLive;
    private final List<Button> itemButtons = new ArrayList<>();

    public RouletteScreen(Screen parent, BlockPos hall) {
        super(Component.literal("磷光轮盘"));
        this.parent = parent;
        this.hall = hall == null ? BlockPos.ZERO : hall.immutable();
    }

    private void send(RouletteOp op, int arg) {
        RouletteNetwork.sendToServer(new RouletteActionPacket(op, arg, hall));
    }

    public void apply(RouletteView v) {
        if (v == null) return;
        boolean wasActive = view.active, wasOver = view.over;
        if (v.active && v.seq != seenSeq && v.lastShooter >= 0 && seenSeq >= 0) {
            flash = 12;
            flashLive = v.lastLive;
        }
        seenSeq = v.seq;
        view = v;
        if (wasActive != v.active || wasOver != v.over || itemButtons.size() != v.playerItems.size()) init();
    }

    @Override
    protected void init() {
        clearWidgets();
        itemButtons.clear();
        int cx = width / 2;
        if (!view.active) {
            for (int i = 0; i < RouletteConfig.BETS.length; i++) {
                final int k = i;
                addRenderableWidget(new RadarGuiTheme.StyledButton(cx - 120 + i * 82, height / 2 + 10, 76, 18,
                        Component.literal(RouletteConfig.BETS[i] + " 券"), b -> bet = k));
            }
            addRenderableWidget(new RadarGuiTheme.PrimaryButton(cx - 60, height / 2 + 38, 120, 20,
                    Component.literal("入座开局"), b -> send(RouletteOp.START, bet)));
            addRenderableWidget(new RadarGuiTheme.StyledButton(cx - 60, height / 2 + 64, 120, 16,
                    Component.literal("返回电台"), b -> onClose()));
        } else {
            int by = height - 46;
            addRenderableWidget(new RadarGuiTheme.PrimaryButton(cx - 150, by, 140, 20,
                    Component.literal("朝米露开枪"), b -> send(RouletteOp.SHOOT_OTHER, 0)));
            addRenderableWidget(new RadarGuiTheme.StyledButton(cx + 10, by, 140, 20,
                    Component.literal("朝自己开枪"), b -> send(RouletteOp.SHOOT_SELF, 0)));
            addRenderableWidget(new RadarGuiTheme.StyledButton(width - 70, height - 24, 60, 16,
                    Component.literal(view.over ? "再来" : "认输"), b -> {
                        if (view.over) {
                            view = RouletteView.idle(view.balance, "");
                            init();
                        } else send(RouletteOp.QUIT, 0);
                    }));
            int ix = cx - Math.min(view.playerItems.size(), 6) * 52 / 2;
            for (int i = 0; i < view.playerItems.size(); i++) {
                final int k = i;
                RouletteItem it = view.playerItems.get(i);
                Button b = addRenderableWidget(new RadarGuiTheme.StyledButton(ix + i * 52, by - 26, 50, 18,
                        Component.literal(it.zh), x -> send(RouletteOp.ITEM, k)));
                b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(it.zh + "：" + it.blurb())));
                itemButtons.add(b);
            }
        }
        if (seenSeq < 0) send(RouletteOp.SYNC, 0);
    }

    @Override
    public void tick() {
        super.tick();
        if (flash > 0) flash--;
        boolean mine = view.active && !view.over && view.turn == 0;
        for (var w : children()) if (w instanceof Button b && view.active && !b.getMessage().getString().equals("认输")
                && !b.getMessage().getString().equals("再来")) b.active = mine;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        g.fillGradient(0, 0, width, height, 0xF0020604, 0xF8061208);
        RadarGuiTheme.drawScanlines(g, 0, 0, width, height);
        // 米露
        int ph = Math.min(height - 40, 360), pw = ph * 3 / 4;
        int px = 8, py = height - ph - 8;
        try {
            RadarGuiTheme.blitBroker(g, view.face == null || view.face.isEmpty() ? "idle" : view.face, px, py, pw, ph, 0.95f);
        } catch (Throwable ignored) {
            g.fill(px, py, px + pw, py + ph, 0xFF152030);
        }
        int bubbleX = px + pw - 20, bubbleW = Math.min(260, width / 3);
        if (view.line != null && !view.line.isEmpty()) {
            g.fill(bubbleX, 40, bubbleX + bubbleW, 76, 0xC0081410);
            g.drawString(font, "米露", bubbleX + 6, 44, RadarGuiTheme.C_AMBER, false);
            g.drawWordWrap(font, Component.literal(view.line), bubbleX + 6, 56, bubbleW - 12, RadarGuiTheme.C_TEXT);
        }
        RadarGuiTheme.drawHudTitle(g, font, width / 2 - 60, 8, "PHOSPHOR ROULETTE", "磷光轮盘");
        int cx = width / 2;
        if (!view.active) {
            g.drawCenteredString(font, "和米露对赌：赢了拿回 " + (int) RouletteConfig.WIN_MULT + " 倍下注，输了下注归她", cx, height / 2 - 40, RadarGuiTheme.C_TEXT);
            g.drawCenteredString(font, "可用 " + view.balance + " 券（货款余额 + 背包支票）  ·  当前下注 " + RouletteConfig.BETS[bet] + " 券",
                    cx, height / 2 - 24, RadarGuiTheme.C_AMBER);
            if (!view.notice.isEmpty()) g.drawCenteredString(font, view.notice, cx, height / 2 - 8, RadarGuiTheme.C_WARN);
            super.render(g, mx, my, pt);
            return;
        }
        // 双方信号
        pips(g, cx, 70, view.hp[1], view.maxHp, "米露", view.overload[1]);
        pips(g, cx, height - 96, view.hp[0], view.maxHp, "你", view.overload[0]);
        // 米露的道具（只显示名字缩写）
        int dx = cx - view.dealerItems.size() * 22 / 2;
        for (int i = 0; i < view.dealerItems.size(); i++) {
            g.fill(dx + i * 22, 88, dx + i * 22 + 20, 102, 0xFF0C1810);
            g.drawCenteredString(font, view.dealerItems.get(i).glyph, dx + i * 22 + 10, 91, RadarGuiTheme.C_MUTED);
        }
        // 弹匣：当前一发在最左
        int n = view.shellsLeft, sw = 18, sx = cx - n * (sw + 4) / 2, sy = height / 2 - 20;
        for (int i = 0; i < n; i++) {
            int known = i == 0 ? view.knownCurrent : -1;
            for (int[] a : view.ahead) if (a[0] == i) known = a[1];
            int col = known == 1 ? 0xFFD8402F : known == 0 ? 0xFF6A7A70 : 0xFF223028;
            int x = sx + i * (sw + 4);
            g.fill(x, sy, x + sw, sy + 34, col);
            g.fill(x + 2, sy + 2, x + sw - 2, sy + 8, 0x40FFFFFF);
            if (i == 0) g.fill(x - 2, sy + 36, x + sw + 2, sy + 38, RadarGuiTheme.C_ACCENT);
            g.drawCenteredString(font, known == 1 ? "实" : known == 0 ? "空" : "?", x + sw / 2, sy + 13, 0xFFFFFFFF);
        }
        g.drawCenteredString(font, "剩余 实 " + view.liveLeft + " · 空 " + view.blankLeft + "   （本匣 " + view.loadLive + " 实 " + view.loadBlank + " 空）",
                cx, sy + 44, RadarGuiTheme.C_TEXT);
        String turn = view.over ? (view.winner == 0 ? "§a你赢了 +" + view.payout + " 券" : "§c米露赢了，下注 " + view.stake + " 券归她")
                : view.turn == 0 ? "§e你的回合" : "§7米露思考中…";
        g.drawCenteredString(font, turn, cx, sy - 18, RadarGuiTheme.C_TEXT);
        g.drawString(font, "下注 " + view.stake + " 券", width - 120, 30, RadarGuiTheme.C_AMBER, false);
        // 战报
        int ly = 46;
        for (String s : view.log) {
            g.drawString(font, s, width - Math.min(240, width / 3), ly, RadarGuiTheme.C_MUTED, false);
            ly += 11;
        }
        if (!view.notice.isEmpty()) g.drawCenteredString(font, view.notice, cx, height - 112, RadarGuiTheme.C_WARN);
        if (flash > 0) {
            int a = flash * 12;
            g.fill(0, 0, width, height, (Math.min(160, a) << 24) | (flashLive ? 0xC01818 : 0x404848));
            if (!flashLive) g.drawCenteredString(font, "咔。", cx, height / 2 - 60, 0xFFE0E0E0);
        }
        super.render(g, mx, my, pt);
    }

    private void pips(GuiGraphics g, int cx, int y, int hp, int max, String who, boolean over) {
        g.drawString(font, who, cx - 70, y + 2, RadarGuiTheme.C_TEXT, false);
        for (int i = 0; i < max; i++) {
            int x = cx - 30 + i * 22;
            g.fill(x, y, x + 18, y + 12, i < hp ? RadarGuiTheme.C_ACCENT : 0xFF1A2A20);
        }
        if (over) g.drawString(font, "过载", cx + 40, y + 2, 0xFFD8402F, false);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
