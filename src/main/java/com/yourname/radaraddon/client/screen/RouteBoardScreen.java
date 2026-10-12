package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.economy.EconomyOps;
import com.yourname.radaraddon.economy.EconomySnapshot;
import com.yourname.radaraddon.economy.MarketSeries;
import com.yourname.radaraddon.economy.RouteSuggestion;
import com.yourname.radaraddon.economy.TradeContract;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RouteBoardActionPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * 舰桥行情终端：雷达战术主题 + 沉浸 K 线盘。
 */
public class RouteBoardScreen extends Screen {

    private enum Tab { MARKET, ROUTES, CONTRACTS, HARBORS, ASSETS }

    private EconomySnapshot snap;
    private final BlockPos boardPos;
    private Tab tab = Tab.MARKET;
    private int left, top, W = 520, H = 320;
    private int selectedRoute = -1;
    private int selectedHarbor = -1;
    private int selectedContract = -1;
    private int selectedTicker = 0;
    private int selectedPos = -1;
    private int lotSize = 1;

    private RadarGuiTheme.SelectableButton tabMarket, tabRoutes, tabContracts, tabHarbors, tabAssets;
    private Button btnRefresh, btnRegister, btnScout, btnDelivery, btnComplete, btnWeek, btnUnreg, btnRename;
    private Button btnLong, btnShort, btnClose, btnLotUp, btnLotDown;
    private EditBox renameBox;

    public RouteBoardScreen(EconomySnapshot snapshot, BlockPos boardPos) {
        super(Component.literal("舰桥行情终端"));
        this.snap = snapshot;
        this.boardPos = boardPos == null ? BlockPos.ZERO : boardPos.immutable();
    }

    private RouteBoardActionPacket act(RouteBoardActionPacket.Action action, java.util.UUID targetId,
                                       int intArg, String strArg) {
        return new RouteBoardActionPacket(action, targetId, intArg, strArg, boardPos);
    }

    public void applySnapshot(EconomySnapshot s) {
        this.snap = s;
        if (selectedRoute >= snap.routes.size()) selectedRoute = -1;
        if (selectedHarbor >= snap.harbors.size()) selectedHarbor = -1;
        if (selectedContract >= snap.contracts.size()) selectedContract = -1;
        if (selectedTicker >= snap.tickers.size()) selectedTicker = Math.max(0, snap.tickers.size() - 1);
        if (selectedPos >= snap.positions.size()) selectedPos = -1;
        lotSize = Math.max(1, Math.min(lotSize, Math.max(1, snap.maxLots)));
    }

    @Override
    protected void init() {
        int[] wh = RadarGuiTheme.fitWindow(width, height, 0.94f, 500, 300);
        W = wh[0];
        H = wh[1];
        left = (width - W) / 2;
        top = (height - H) / 2;
        clearWidgets();

        int tx = left + 10;
        int ty = top + RadarGuiTheme.HEADER_H + 4;
        tabMarket = addRenderableWidget(new RadarGuiTheme.SelectableButton(
                tx, ty, 52, 16, Component.literal("股市"), b -> setTab(Tab.MARKET), () -> tab == Tab.MARKET));
        tx += 56;
        tabRoutes = addRenderableWidget(new RadarGuiTheme.SelectableButton(
                tx, ty, 52, 16, Component.literal("航线"), b -> setTab(Tab.ROUTES), () -> tab == Tab.ROUTES));
        tx += 56;
        tabContracts = addRenderableWidget(new RadarGuiTheme.SelectableButton(
                tx, ty, 52, 16, Component.literal("合同"), b -> setTab(Tab.CONTRACTS), () -> tab == Tab.CONTRACTS));
        tx += 56;
        tabHarbors = addRenderableWidget(new RadarGuiTheme.SelectableButton(
                tx, ty, 52, 16, Component.literal("港湾"), b -> setTab(Tab.HARBORS), () -> tab == Tab.HARBORS));
        tx += 56;
        tabAssets = addRenderableWidget(new RadarGuiTheme.SelectableButton(
                tx, ty, 52, 16, Component.literal("资产"), b -> setTab(Tab.ASSETS), () -> tab == Tab.ASSETS));

        btnRefresh = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + W - 68, ty, 56, 16, Component.literal("刷新"),
                b -> RadarAddonNetwork.sendToServer(RouteBoardActionPacket.refresh(boardPos))));

        renameBox = new EditBox(font, left + 12, top + H - 44, 130, 16, Component.literal("名称"));
        renameBox.setMaxLength(24);
        renameBox.setVisible(false);
        addRenderableWidget(renameBox);

        rebuildActions();
    }

    private void setTab(Tab t) {
        tab = t;
        rebuildActions();
    }

    private void rebuildActions() {
        removeIfPresent(btnScout);
        removeIfPresent(btnDelivery);
        removeIfPresent(btnComplete);
        removeIfPresent(btnWeek);
        removeIfPresent(btnRegister);
        removeIfPresent(btnUnreg);
        removeIfPresent(btnRename);
        removeIfPresent(btnLong);
        removeIfPresent(btnShort);
        removeIfPresent(btnClose);
        removeIfPresent(btnLotUp);
        removeIfPresent(btnLotDown);

        int y = top + H - 26;
        btnRegister = addRenderableWidget(new RadarGuiTheme.StyledButton(left + 10, y, 72, 16,
                Component.literal("登记港湾"), b -> RadarAddonNetwork.sendToServer(
                        act(RouteBoardActionPacket.Action.REGISTER_HARBOR, null, 0, ""))));
        btnScout = addRenderableWidget(new RadarGuiTheme.StyledButton(left + 86, y, 48, 16,
                Component.literal("接侦察"), b -> {
                    if (selectedRoute >= 0 && selectedRoute < snap.routes.size()) {
                        RouteSuggestion r = snap.routes.get(selectedRoute);
                        RadarAddonNetwork.sendToServer(act(
                                RouteBoardActionPacket.Action.ACCEPT_SCOUT, null, selectedRoute,
                                EconomyOps.routeKey(r)));
                    }
                }));
        btnDelivery = addRenderableWidget(new RadarGuiTheme.StyledButton(left + 138, y, 48, 16,
                Component.literal("接交货"), b -> {
                    if (selectedRoute >= 0 && selectedRoute < snap.routes.size()) {
                        RouteSuggestion r = snap.routes.get(selectedRoute);
                        RadarAddonNetwork.sendToServer(act(
                                RouteBoardActionPacket.Action.ACCEPT_DELIVERY, null, selectedRoute,
                                EconomyOps.routeKey(r)));
                    }
                }));
        btnComplete = addRenderableWidget(new RadarGuiTheme.StyledButton(left + 190, y, 56, 16,
                Component.literal("完成合同"), b -> {
                    if (selectedContract >= 0 && selectedContract < snap.contracts.size()) {
                        RadarAddonNetwork.sendToServer(act(
                                RouteBoardActionPacket.Action.COMPLETE_CONTRACT,
                                snap.contracts.get(selectedContract).id, 0, ""));
                    }
                }));
        btnWeek = addRenderableWidget(new RadarGuiTheme.StyledButton(left + 250, y, 48, 16,
                Component.literal("领周常"), b -> RadarAddonNetwork.sendToServer(
                        act(RouteBoardActionPacket.Action.CLAIM_WEEK, null, 0, ""))));
        btnUnreg = addRenderableWidget(new RadarGuiTheme.StyledButton(left + 302, y, 56, 16,
                Component.literal("移除港湾"), b -> {
                    if (selectedHarbor >= 0 && selectedHarbor < snap.harbors.size()) {
                        RadarAddonNetwork.sendToServer(act(
                                RouteBoardActionPacket.Action.UNREGISTER_HARBOR,
                                snap.harbors.get(selectedHarbor).id(), 0, ""));
                    }
                }));

        btnLotDown = addRenderableWidget(new RadarGuiTheme.StyledButton(left + 12, y, 18, 16,
                Component.literal("−"), b -> lotSize = Math.max(1, lotSize - 1)));
        btnLotUp = addRenderableWidget(new RadarGuiTheme.StyledButton(left + 34, y, 18, 16,
                Component.literal("+"), b -> lotSize = Math.min(Math.max(1, snap.maxLots), lotSize + 1)));
        btnLong = addRenderableWidget(new RadarGuiTheme.PrimaryButton(left + 58, y, 48, 16,
                Component.literal("做多"), b -> openSide(true)));
        btnShort = addRenderableWidget(new RadarGuiTheme.StyledButton(left + 110, y, 48, 16,
                Component.literal("§c做空"), b -> openSide(false)));
        btnClose = addRenderableWidget(new RadarGuiTheme.StyledButton(left + 162, y, 40, 16,
                Component.literal("平仓"), b -> {
                    if (selectedPos >= 0 && selectedPos < snap.positions.size()) {
                        RadarAddonNetwork.sendToServer(act(
                                RouteBoardActionPacket.Action.CLOSE_POSITION,
                                snap.positions.get(selectedPos).id(), 0, ""));
                    }
                }));

        btnRename = addRenderableWidget(new RadarGuiTheme.StyledButton(left + 148, top + H - 44, 40, 16,
                Component.literal("改名"), b -> {
                    if (selectedHarbor >= 0 && selectedHarbor < snap.harbors.size()) {
                        RadarAddonNetwork.sendToServer(act(
                                RouteBoardActionPacket.Action.RENAME_HARBOR,
                                snap.harbors.get(selectedHarbor).id(), 0, renameBox.getValue()));
                    }
                }));

        boolean market = tab == Tab.MARKET;
        boolean routes = tab == Tab.ROUTES;
        boolean contracts = tab == Tab.CONTRACTS;
        boolean harbors = tab == Tab.HARBORS;
        btnRegister.visible = harbors || routes;
        btnScout.visible = routes;
        btnDelivery.visible = routes;
        btnComplete.visible = contracts;
        btnWeek.visible = !market;
        btnUnreg.visible = harbors;
        btnRename.visible = harbors;
        btnLong.visible = market;
        btnShort.visible = market;
        btnClose.visible = market;
        btnLotUp.visible = market;
        btnLotDown.visible = market;
        renameBox.setVisible(harbors);
    }

    private void removeIfPresent(Button b) {
        if (b != null) removeWidget(b);
    }

    private void openSide(boolean isLong) {
        if (selectedTicker < 0 || selectedTicker >= snap.tickers.size()) return;
        var t = snap.tickers.get(selectedTicker);
        RadarAddonNetwork.sendToServer(act(
                isLong ? RouteBoardActionPacket.Action.OPEN_LONG : RouteBoardActionPacket.Action.OPEN_SHORT,
                null, lotSize, t.itemId()));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        RadarGuiTheme.drawWindow(g, left, top, W, H, true);
        RadarGuiTheme.drawTitle(g, font, "§b舰桥行情终端  §8·  TRADE BRIDGE", left, top, W);

        // 顶栏状态芯片
        int chipY = top + 6;
        int cx = left + 12;
        cx += RadarGuiTheme.drawChip(g, font, snap.taovOk ? "TAOV LINK" : "NO TAOV", cx, chipY,
                snap.taovOk ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_WARN) + 4;
        cx += RadarGuiTheme.drawChip(g, font, "REP " + snap.tradeRep, cx, chipY, RadarGuiTheme.C_ACCENT) + 4;
        cx += RadarGuiTheme.drawChip(g, font, "券 " + snap.chequePoints, cx, chipY, RadarGuiTheme.C_AMBER) + 4;
        RadarGuiTheme.drawChip(g, font, "日盈 " + snap.dayNetProfit + "/" + snap.dailyProfitCap, cx, chipY,
                snap.dayNetProfit >= snap.dailyProfitCap ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_MUTED);

        int contentTop = top + RadarGuiTheme.HEADER_H + 24;
        int contentBot = top + H - 32;
        switch (tab) {
            case MARKET -> renderMarket(g, contentTop, contentBot, mx, my);
            case ROUTES -> renderRoutes(g, contentTop, contentBot);
            case CONTRACTS -> renderContracts(g, contentTop, contentBot);
            case HARBORS -> renderHarbors(g, contentTop, contentBot);
            case ASSETS -> renderAssets(g, contentTop, contentBot);
        }

        if (tab == Tab.MARKET) {
            g.drawString(font, "手数 §e" + lotSize + "§7/" + snap.maxLots + "  §8虚拟仓 · 不碰真货 · 盈亏有日帽",
                    left + 210, top + H - 22, RadarGuiTheme.C_MUTED, false);
        } else {
            g.drawString(font, "周常 交货" + snap.weekDeliveries + "/3  侦察" + snap.weekScout + "/2  货种"
                            + snap.weekKinds + "/2" + (snap.weekRewardClaimed ? " §a已领" : ""),
                    left + 12, top + H - 40, RadarGuiTheme.C_MUTED, false);
        }
        super.render(g, mx, my, pt);
    }

    private void renderMarket(GuiGraphics g, int contentTop, int contentBot, int mx, int my) {
        int listW = 128;
        RadarGuiTheme.drawInsetPanel(g, left + 10, contentTop, listW, contentBot - contentTop);
        RadarGuiTheme.drawSectionLabel(g, font, "品种", left + 12, contentTop + 2, listW - 4);

        if (snap.tickers.isEmpty()) {
            RadarGuiTheme.drawEmptyPlaceholder(g, font, left + 14, contentTop + 18, listW - 12, 60, "等待开盘");
        } else {
            for (int i = 0; i < snap.tickers.size(); i++) {
                var t = snap.tickers.get(i);
                int y = contentTop + 18 + i * 20;
                boolean hover = mx >= left + 12 && mx <= left + 8 + listW && my >= y && my < y + 19;
                RadarGuiTheme.drawListRow(g, left + 12, y, listW - 8, 19, i == selectedTicker, hover,
                        t.change() >= 0 ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_WARN);
                String ch = t.change() >= 0 ? "§a+" + t.change() : "§c" + t.change();
                g.drawString(font, t.name(), left + 18, y + 2, RadarGuiTheme.C_TEXT, false);
                g.drawString(font, "§f" + t.price() + " " + ch, left + 18, y + 10, RadarGuiTheme.C_MUTED, false);
            }
        }

        int chartL = left + 14 + listW;
        int chartW = left + W - 12 - chartL;
        int chartH = Math.min(140, (contentBot - contentTop) - 88);
        RadarGuiTheme.drawInsetPanel(g, chartL, contentTop, chartW, chartH);
        RadarGuiTheme.drawSectionLabel(g, font, "PRICE TAPE", chartL + 2, contentTop + 2, chartW - 4);

        if (selectedTicker >= 0 && selectedTicker < snap.tickers.size()) {
            var t = snap.tickers.get(selectedTicker);
            drawEpicChart(g, t, chartL + 6, contentTop + 16, chartW - 12, chartH - 22);
            int infoY = contentTop + chartH + 4;
            String arrow = t.change() >= 0 ? "§a▲" : "§c▼";
            g.drawString(font, "§b" + t.name() + "  §f" + t.price() + " " + arrow + Math.abs(t.change())
                            + "  §7多仓压 " + t.oiLong() + "  空仓压 " + t.oiShort(),
                    chartL + 4, infoY, RadarGuiTheme.C_TEXT, false);

            int posPanelY = infoY + 14;
            int posH = contentBot - posPanelY;
            RadarGuiTheme.drawInsetPanel(g, chartL, posPanelY, chartW, posH);
            RadarGuiTheme.drawSectionLabel(g, font, "持仓", chartL + 2, posPanelY + 2, chartW - 4);
            if (snap.positions.isEmpty()) {
                g.drawString(font, "§8无仓位 — 选品种，调手数，做多或做空", chartL + 8, posPanelY + 18, RadarGuiTheme.C_MUTED, false);
            } else {
                int py = posPanelY + 16;
                for (int i = 0; i < snap.positions.size(); i++) {
                    var p = snap.positions.get(i);
                    boolean hover = mx >= chartL + 4 && mx <= chartL + chartW - 4 && my >= py && my < py + 14;
                    RadarGuiTheme.drawListRow(g, chartL + 4, py, chartW - 8, 14, i == selectedPos, hover,
                            p.isLong() ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_WARN);
                    String side = p.isLong() ? "§aLONG" : "§cSHORT";
                    String u = p.unrealized() >= 0 ? "§a+" + p.unrealized() : "§c" + p.unrealized();
                    g.drawString(font, side + " §f" + p.name() + " ×" + p.lots()
                                    + "  §7" + p.entry() + "→" + p.mark() + "  " + u,
                            chartL + 10, py + 3, RadarGuiTheme.C_TEXT, false);
                    py += 15;
                }
            }
        }
    }

    /** 轻量 K 线：避免逐像素折线/扫描带（旧版每帧数千次 fill）。 */
    private void drawEpicChart(GuiGraphics g, MarketSeries.TickerView t, int x, int y, int w, int h) {
        int[] hist = t.history();
        g.fill(x, y, x + w, y + h, 0xFF040C14);
        RadarGuiTheme.drawBorder(g, x - 1, y - 1, w + 2, h + 2, 0x5500E8FF);

        if (hist == null || hist.length < 2) {
            RadarGuiTheme.drawEmptyPlaceholder(g, font, x + 4, y + 4, w - 8, h - 8, "采样中");
            return;
        }

        int min = hist[0], max = hist[0];
        for (int v : hist) {
            min = Math.min(min, v);
            max = Math.max(max, v);
        }
        int pad = Math.max(2, (max - min) / 8);
        min -= pad;
        max += pad;
        if (max <= min) max = min + 1;

        for (int i = 1; i < 4; i++) {
            int gy = y + (h * i) / 4;
            g.fill(x, gy, x + w, gy + 1, RadarGuiTheme.C_GRID);
            g.drawString(font, "§8" + (max - ((max - min) * i) / 4), x + 2, gy - 4, RadarGuiTheme.C_MUTED, false);
        }

        int n = hist.length;
        int span = Math.max(1, n - 1);
        int candleW = Math.max(2, Math.min(5, (w / n) - 1));

        // 稀疏面积：每隔一点一根柱，成本约 1/2
        for (int i = 0; i < n; i += 2) {
            int px = x + (i * (w - 1)) / span;
            int py = yTo(hist[i], min, max, y, h);
            g.fill(px, py, px + Math.max(2, candleW), y + h, 0x183DFF9A);
        }

        for (int i = 1; i < n; i++) {
            int open = hist[i - 1];
            int close = hist[i];
            int hi = Math.max(open, close) + Math.max(1, Math.abs(close - open) / 3);
            int lo = Math.min(open, close) - Math.max(1, Math.abs(close - open) / 3);
            int cx = x + (i * (w - 1)) / span;
            int yHi = yTo(hi, min, max, y, h);
            int yLo = yTo(lo, min, max, y, h);
            int yO = yTo(open, min, max, y, h);
            int yC = yTo(close, min, max, y, h);
            int col = close >= open ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_WARN;
            g.fill(cx, yHi, cx + 1, yLo + 1, (0xAA << 24) | (col & 0xFFFFFF));
            int topB = Math.min(yO, yC);
            int botB = Math.max(yO, yC);
            if (botB - topB < 2) botB = topB + 2;
            g.fill(cx - candleW / 2, topB, cx + candleW / 2 + 1, botB, col);
        }

        // 收盘折线：每段最多 2 次 fill（水平+垂直），无发光多层
        int prevX = x;
        int prevY = yTo(hist[0], min, max, y, h);
        for (int i = 1; i < n; i++) {
            int px = x + (i * (w - 1)) / span;
            int py = yTo(hist[i], min, max, y, h);
            int col = hist[i] >= hist[i - 1] ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_AMBER;
            drawOrthoLine(g, prevX, prevY, px, py, col);
            prevX = px;
            prevY = py;
        }

        int lastY = yTo(t.price(), min, max, y, h);
        for (int dx = 0; dx < w; dx += 8) {
            g.fill(x + dx, lastY, x + dx + 4, lastY + 1, 0x9900E8FF);
        }
        String tag = String.valueOf(t.price());
        int tw = font.width(tag);
        int tagX = x + w - tw - 8;
        g.fill(tagX - 2, lastY - 6, x + w - 2, lastY + 8, 0xEE041018);
        RadarGuiTheme.drawBorder(g, tagX - 2, lastY - 6, tw + 8, 14, 0x8800E8FF);
        g.drawString(font, "§b" + tag, tagX, lastY - 4, RadarGuiTheme.C_ACCENT, false);
        g.fill(prevX - 2, prevY - 2, prevX + 3, prevY + 3, RadarGuiTheme.C_ACCENT);
    }

    private static int yTo(int price, int min, int max, int y, int h) {
        return y + h - 1 - ((price - min) * (h - 1)) / Math.max(1, max - min);
    }

    /** 正交折线近似，避免 Bresenham 逐像素 fill。 */
    private static void drawOrthoLine(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        if (x0 == x1 && y0 == y1) {
            g.fill(x0, y0, x0 + 1, y0 + 1, color);
            return;
        }
        int midX = (x0 + x1) / 2;
        g.fill(Math.min(x0, midX), y0, Math.max(x0, midX) + 1, y0 + 1, color);
        g.fill(midX, Math.min(y0, y1), midX + 1, Math.max(y0, y1) + 1, color);
        g.fill(Math.min(midX, x1), y1, Math.max(midX, x1) + 1, y1 + 1, color);
    }

    private void renderRoutes(GuiGraphics g, int contentTop, int contentBot) {
        RadarGuiTheme.drawInsetPanel(g, left + 10, contentTop, W - 20, contentBot - contentTop);
        RadarGuiTheme.drawSectionLabel(g, font, "热门航线", left + 12, contentTop + 2, W - 24);
        if (snap.harbors.size() < 2) {
            RadarGuiTheme.drawEmptyPlaceholder(g, font, left + 20, contentTop + 30, W - 40, 80, "登记两座港湾");
            return;
        }
        if (snap.routes.isEmpty()) {
            g.drawString(font, "暂无价差航线", left + 20, contentTop + 24, RadarGuiTheme.C_MUTED, false);
            return;
        }
        for (int i = 0; i < snap.routes.size(); i++) {
            RouteSuggestion r = snap.routes.get(i);
            int y = contentTop + 18 + i * 28;
            RadarGuiTheme.drawListRow(g, left + 14, y, W - 28, 26, i == selectedRoute, false, RadarGuiTheme.C_AMBER);
            g.drawString(font, "§e" + r.itemName + " §7档" + r.tier
                            + (r.volatileRoute ? " §c高波动" : "") + (r.stale ? " §c过期?" : "")
                            + "  §a价差 +" + r.spread,
                    left + 20, y + 4, RadarGuiTheme.C_TEXT, false);
            g.drawString(font, "§7买 " + r.buyName + "≈" + r.buyPrice + " → 卖 " + r.sellName + "≈" + r.sellPrice,
                    left + 20, y + 14, RadarGuiTheme.C_MUTED, false);
        }
    }

    private void renderContracts(GuiGraphics g, int contentTop, int contentBot) {
        RadarGuiTheme.drawInsetPanel(g, left + 10, contentTop, W - 20, contentBot - contentTop);
        RadarGuiTheme.drawSectionLabel(g, font, "合同", left + 12, contentTop + 2, W - 24);
        if (snap.contracts.isEmpty()) {
            RadarGuiTheme.drawEmptyPlaceholder(g, font, left + 20, contentTop + 30, W - 40, 80, "无进行中合同");
            return;
        }
        for (int i = 0; i < snap.contracts.size(); i++) {
            TradeContract c = snap.contracts.get(i);
            int y = contentTop + 18 + i * 20;
            RadarGuiTheme.drawListRow(g, left + 14, y, W - 28, 18, i == selectedContract, false, RadarGuiTheme.C_ACCENT);
            String kind = c.kind == TradeContract.Kind.SCOUT ? "侦察" : "交货";
            g.drawString(font, "§b" + kind + " §f" + com.yourname.radaraddon.economy.CommodityIds.displayName(c.itemId)
                            + "  奖" + c.bonusCheque + (c.completed ? " §a可领" : " §e进行中"),
                    left + 20, y + 5, RadarGuiTheme.C_TEXT, false);
        }
    }

    private void renderHarbors(GuiGraphics g, int contentTop, int contentBot) {
        RadarGuiTheme.drawInsetPanel(g, left + 10, contentTop, W - 20, contentBot - contentTop - 20);
        RadarGuiTheme.drawSectionLabel(g, font, "已登记港湾", left + 12, contentTop + 2, W - 24);
        if (snap.harbors.isEmpty()) {
            RadarGuiTheme.drawEmptyPlaceholder(g, font, left + 20, contentTop + 30, W - 40, 80, "靠近港湾登记");
            return;
        }
        for (int i = 0; i < snap.harbors.size(); i++) {
            var h = snap.harbors.get(i);
            int y = contentTop + 18 + i * 16;
            RadarGuiTheme.drawListRow(g, left + 14, y, W - 28, 15, i == selectedHarbor, false, RadarGuiTheme.C_ACCENT);
            g.drawString(font, h.name() + (h.mine() ? " §a·我的" : "")
                            + "  §7" + h.x() + ", " + h.y() + ", " + h.z(),
                    left + 20, y + 3, RadarGuiTheme.C_TEXT, false);
        }
    }

    private void renderAssets(GuiGraphics g, int contentTop, int contentBot) {
        RadarGuiTheme.drawInsetPanel(g, left + 10, contentTop, W - 20, contentBot - contentTop);
        RadarGuiTheme.drawSectionLabel(g, font, "资产摘要", left + 12, contentTop + 2, W - 24);
        g.drawString(font, "绿宝石券  §e" + snap.chequePoints, left + 20, contentTop + 22, RadarGuiTheme.C_TEXT, false);
        g.drawString(font, "船坞待提取  §e" + snap.pendingShipYard, left + 20, contentTop + 36, RadarGuiTheme.C_TEXT, false);
        g.drawString(font, "§7背包真货（与虚拟仓分离）", left + 20, contentTop + 54, RadarGuiTheme.C_MUTED, false);
        int y = contentTop + 68;
        if (snap.stocks.isEmpty()) {
            g.drawString(font, "§8（无）", left + 24, y, RadarGuiTheme.C_MUTED, false);
        } else {
            for (var line : snap.stocks) {
                g.drawString(font, line.name() + " §7×" + line.count(), left + 24, y, RadarGuiTheme.C_TEXT, false);
                y += 12;
            }
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int contentTop = top + RadarGuiTheme.HEADER_H + 24;
        int contentBot = top + H - 32;
        if (tab == Tab.MARKET) {
            int listW = 128;
            for (int i = 0; i < snap.tickers.size(); i++) {
                int y = contentTop + 18 + i * 20;
                if (mx >= left + 12 && mx <= left + 8 + listW && my >= y && my < y + 19) {
                    selectedTicker = i;
                    return true;
                }
            }
            int chartL = left + 14 + listW;
            int chartW = left + W - 12 - chartL;
            int chartH = Math.min(140, (contentBot - contentTop) - 88);
            int infoY = contentTop + chartH + 4;
            int posPanelY = infoY + 14;
            int py = posPanelY + 16;
            for (int i = 0; i < snap.positions.size(); i++) {
                if (mx >= chartL + 4 && mx <= chartL + chartW - 4 && my >= py && my < py + 14) {
                    selectedPos = i;
                    return true;
                }
                py += 15;
            }
        } else if (tab == Tab.ROUTES) {
            for (int i = 0; i < snap.routes.size(); i++) {
                int y = contentTop + 18 + i * 28;
                if (mx >= left + 14 && mx <= left + W - 14 && my >= y && my < y + 26) {
                    selectedRoute = i;
                    return true;
                }
            }
        } else if (tab == Tab.CONTRACTS) {
            for (int i = 0; i < snap.contracts.size(); i++) {
                int y = contentTop + 18 + i * 20;
                if (mx >= left + 14 && mx <= left + W - 14 && my >= y && my < y + 18) {
                    selectedContract = i;
                    return true;
                }
            }
        } else if (tab == Tab.HARBORS) {
            for (int i = 0; i < snap.harbors.size(); i++) {
                int y = contentTop + 18 + i * 16;
                if (mx >= left + 14 && mx <= left + W - 14 && my >= y && my < y + 15) {
                    selectedHarbor = i;
                    renameBox.setValue(snap.harbors.get(i).name());
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
