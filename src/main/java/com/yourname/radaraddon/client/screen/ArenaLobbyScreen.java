package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.arena.ArenaAiCatalog;
import com.yourname.radaraddon.arena.ArenaConfig;
import com.yourname.radaraddon.arena.ArenaSide;
import com.yourname.radaraddon.arena.ArenaSnapshot;
import com.yourname.radaraddon.arena.ArenaState;
import com.yourname.radaraddon.network.ArenaActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.UUID;

/**
 * 对战大厅：席位 / 选船·AI / 底栏。点席位入座，减少顶部按钮堆叠。
 */
public class ArenaLobbyScreen extends Screen {

    private static final int W = 460;
    private static final int H = 292;
    private static final int AI_PAGE = 4;
    private static final int PANEL_Y = 36;
    private static final int PANEL_H = 92;
    private static final int MID_Y = 140;
    private static final int BAR_Y = 268;

    private ArenaSnapshot snap;
    private int left, top;
    private Button btnReady, btnStart, btnSurrender, btnDev;
    private Button btnAiAdd, btnAiBlue, btnAiPrev, btnAiNext, btnPve;
    private String selectedAiKey = "";
    private int aiPage;

    public ArenaLobbyScreen(ArenaSnapshot snapshot) {
        super(Component.literal("Arena Lobby"));
        this.snap = snapshot;
    }

    public void applySnapshot(ArenaSnapshot snapshot) {
        this.snap = snapshot;
        if (selectedAiKey.isEmpty() && snap != null && !snap.aiSchematics.isEmpty()) {
            selectedAiKey = snap.aiSchematics.get(0);
        }
        updateButtons();
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        clearWidgets();

        btnReady = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 10, top + BAR_Y, 56, 16, Component.literal("准备"),
                b -> {
                    if (snap != null && snap.selfReady) act(ArenaActionPacket.Action.UNREADY, null);
                    else act(ArenaActionPacket.Action.READY, null);
                }));
        btnStart = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 70, top + BAR_Y, 56, 16, Component.literal("开始"),
                b -> act(ArenaActionPacket.Action.START, null)));
        btnPve = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 130, top + BAR_Y, 44, 16, Component.literal("PVE"),
                b -> act(ArenaActionPacket.Action.TOGGLE_PVE, null)));

        addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 182, top + BAR_Y, 22, 16, Component.literal("-"),
                b -> actVal(ArenaActionPacket.Action.ADJUST_LOSE_HP, -5)));
        addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 248, top + BAR_Y, 22, 16, Component.literal("+"),
                b -> actVal(ArenaActionPacket.Action.ADJUST_LOSE_HP, 5)));

        addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 278, top + BAR_Y, 44, 16, Component.literal("离开"),
                b -> act(ArenaActionPacket.Action.LEAVE, null)));
        addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 326, top + BAR_Y, 44, 16, Component.literal("船坞"),
                b -> {
                    onClose();
                    if (minecraft != null && minecraft.player != null) {
                        minecraft.player.connection.sendCommand("myship");
                    }
                }));

        btnSurrender = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 374, top + BAR_Y, 40, 16, Component.literal("投降"),
                b -> act(ArenaActionPacket.Action.SURRENDER, null)));
        addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + W - 42, top + BAR_Y, 32, 16, Component.literal("×"),
                b -> onClose()));

        btnDev = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + W - 108, top + 8, 62, 14, Component.literal("DEV"),
                b -> act(ArenaActionPacket.Action.DEV_SOLO, null)));

        btnAiAdd = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 246, top + MID_Y + 88, 72, 16, Component.literal("AI→红"),
                b -> addAi(1)));
        btnAiBlue = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 322, top + MID_Y + 88, 52, 16, Component.literal("AI→蓝"),
                b -> addAi(0)));
        btnAiPrev = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 378, top + MID_Y + 88, 20, 16, Component.literal("<"),
                b -> {
                    if (aiPage > 0) aiPage--;
                }));
        btnAiNext = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 402, top + MID_Y + 88, 20, 16, Component.literal(">"),
                b -> {
                    if (aiPage < maxAiPage()) aiPage++;
                }));

        if (snap != null && selectedAiKey.isEmpty() && !snap.aiSchematics.isEmpty()) {
            selectedAiKey = snap.aiSchematics.get(0);
        }
        updateButtons();
    }

    private int maxAiPage() {
        if (snap == null || snap.aiSchematics.isEmpty()) return 0;
        return Math.max(0, (snap.aiSchematics.size() - 1) / AI_PAGE);
    }

    private void addAi(int sideValue) {
        if (selectedAiKey == null || selectedAiKey.isBlank()) return;
        RadarAddonNetwork.INSTANCE.sendToServer(
                new ArenaActionPacket(ArenaActionPacket.Action.ADD_AI_BOT, null, sideValue, selectedAiKey));
    }

    private void updateButtons() {
        if (snap == null) return;
        boolean pve = snap.pveMode;
        boolean open = snap.state == ArenaState.OPEN;

        if (btnReady != null) {
            btnReady.setMessage(Component.literal(snap.selfReady ? "取消" : "准备"));
            btnReady.active = open && (snap.selfSide == ArenaSide.BLUE
                    || (!pve && snap.selfSide == ArenaSide.RED));
        }
        if (btnStart != null) btnStart.active = snap.canStart;
        if (btnSurrender != null) {
            btnSurrender.visible = snap.inMatch;
            btnSurrender.active = snap.inMatch
                    && (snap.selfSide == ArenaSide.BLUE || snap.selfSide == ArenaSide.RED);
        }
        if (btnDev != null) {
            btnDev.visible = snap.canUseDev;
            btnDev.active = snap.canUseDev && open;
        }
        if (btnPve != null) {
            btnPve.active = snap.canTogglePve && open;
            btnPve.setMessage(Component.literal(pve ? "PVE●" : "PVE"));
        }
        boolean aiOk = snap.canAddAiBot && open && selectedAiKey != null && !selectedAiKey.isBlank();
        if (btnAiAdd != null) {
            btnAiAdd.active = aiOk;
            btnAiAdd.setMessage(Component.literal(pve ? "加敌AI" : "AI→红"));
        }
        if (btnAiBlue != null) {
            btnAiBlue.visible = !pve;
            btnAiBlue.active = !pve && aiOk;
        }
        if (btnAiPrev != null) {
            btnAiPrev.setX(pve ? left + 322 : left + 378);
            btnAiPrev.active = aiPage > 0;
        }
        if (btnAiNext != null) {
            btnAiNext.setX(pve ? left + 346 : left + 402);
            btnAiNext.active = aiPage < maxAiPage();
        }
    }

    private void act(ArenaActionPacket.Action a, UUID ship) {
        RadarAddonNetwork.INSTANCE.sendToServer(new ArenaActionPacket(a, ship));
    }

    private void actVal(ArenaActionPacket.Action a, int value) {
        RadarAddonNetwork.INSTANCE.sendToServer(new ArenaActionPacket(a, null, value));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        RadarGuiTheme.drawWindow(g, left, top, W, H);

        boolean pve = snap != null && snap.pveMode;
        g.drawString(font, pve ? "对战大厅  ·  PVE" : "对战大厅",
                left + 10, top + 6, RadarGuiTheme.C_ACCENT, false);
        if (snap != null) {
            g.drawString(font, trim(snap.statusLine, 34),
                    left + 118, top + 6, RadarGuiTheme.C_MUTED, false);
        }

        if (snap == null) {
            super.render(g, mx, my, pt);
            return;
        }

        if (snap.state == ArenaState.COUNTDOWN) {
            g.drawCenteredString(font, "倒计时 " + snap.countdownLeft + "s",
                    left + W / 2, top + 22, RadarGuiTheme.C_AMBER);
        } else if (snap.state == ArenaState.LIVE) {
            int m = snap.matchLeft / 60;
            int s = snap.matchLeft % 60;
            g.drawCenteredString(font, String.format("交战 %02d:%02d", m, s),
                    left + W / 2, top + 22, RadarGuiTheme.C_WARN);
        } else {
            g.drawString(font, "点击上方席位入座", left + 10, top + 22, RadarGuiTheme.C_MUTED, false);
            String seat = switch (snap.selfSide) {
                case BLUE -> "你在 BLUE";
                case RED -> "你在 RED";
                case SPEC -> "你在观战";
                default -> "未入座";
            };
            g.drawString(font, seat, left + 118, top + 22,
                    snap.selfSide == ArenaSide.NONE ? RadarGuiTheme.C_MUTED : RadarGuiTheme.C_GREEN, false);
        }

        int pw = 144;
        int gap = 8;
        drawTeamPanel(g, "BLUE", snap.blue, left + 10, PANEL_Y, pw,
                RadarGuiTheme.C_ACCENT, snap.selfSide == ArenaSide.BLUE);
        drawTeamPanel(g, pve ? "RED · AI" : "RED", snap.red, left + 10 + pw + gap, PANEL_Y, pw,
                RadarGuiTheme.C_WARN, !pve && snap.selfSide == ArenaSide.RED);
        drawTeamPanel(g, "观战", snap.spec, left + 10 + (pw + gap) * 2, PANEL_Y, pw,
                RadarGuiTheme.C_AMBER, snap.selfSide == ArenaSide.SPEC);

        int midLeft = left + 10;
        int midRight = left + 246;
        int midW = 228;

        RadarGuiTheme.drawSectionLabel(g, font, "我的船", midLeft, top + MID_Y, midW - 10);
        RadarGuiTheme.drawInsetPanel(g, midLeft, top + MID_Y + 12, midW - 10, 72);
        drawShipList(g, midLeft + 6, top + MID_Y + 18);

        RadarGuiTheme.drawSectionLabel(g, font, pve ? "敌方 AI" : "AI 舰", midRight, top + MID_Y, midW - 10);
        RadarGuiTheme.drawInsetPanel(g, midRight, top + MID_Y + 12, midW - 10, 72);
        drawAiList(g, midRight + 6, top + MID_Y + 18);

        int lose = Math.max(ArenaConfig.LOSE_HP_MIN, Math.min(ArenaConfig.LOSE_HP_MAX, snap.loseHpPercent));
        g.drawCenteredString(font, lose + "%", left + 226, top + BAR_Y + 4, RadarGuiTheme.C_AMBER);

        updateButtons();
        super.render(g, mx, my, pt);
    }

    private void drawShipList(GuiGraphics g, int x, int y) {
        if (snap.myShips.isEmpty()) {
            g.drawString(font, "保管库无可用船", x, y + 24, RadarGuiTheme.C_MUTED, false);
            return;
        }
        for (int i = 0; i < snap.myShips.size() && i < 4; i++) {
            var sh = snap.myShips.get(i);
            boolean sel = sh.id().equals(snap.selectedShipId);
            int bx = x + (i % 2) * 106;
            int by = y + (i / 2) * 28;
            g.fill(bx, by, bx + 100, by + 24, sel ? 0x4400E5FF : 0x22000000);
            if (sel) RadarGuiTheme.drawBorder(g, bx, by, 100, 24, RadarGuiTheme.C_ACCENT);
            g.drawString(font, trim(sh.name(), 11), bx + 4, by + 4,
                    sel ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_TEXT, false);
            g.drawString(font, sh.blocks() + "块", bx + 4, by + 14, RadarGuiTheme.C_MUTED, false);
        }
    }

    private void drawAiList(GuiGraphics g, int x, int y) {
        List<String> ais = snap.aiSchematics;
        if (ais.isEmpty()) {
            g.drawString(font, "无 AI 示意图", x, y + 24, RadarGuiTheme.C_MUTED, false);
            return;
        }
        int start = aiPage * AI_PAGE;
        for (int i = 0; i < AI_PAGE; i++) {
            int idx = start + i;
            if (idx >= ais.size()) break;
            String key = ais.get(idx);
            boolean sel = key.equals(selectedAiKey);
            int bx = x + (i % 2) * 106;
            int by = y + (i / 2) * 28;
            g.fill(bx, by, bx + 100, by + 24, sel ? 0x44FFAA00 : 0x22000000);
            if (sel) RadarGuiTheme.drawBorder(g, bx, by, 100, 24, RadarGuiTheme.C_AMBER);
            g.drawString(font, trim(ArenaAiCatalog.displayName(key), 11), bx + 4, by + 8,
                    sel ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_TEXT, false);
        }
        g.drawString(font, (aiPage + 1) + "/" + (maxAiPage() + 1),
                x + 180, y + 56, RadarGuiTheme.C_MUTED, false);
    }

    private void drawTeamPanel(GuiGraphics g, String title, List<ArenaSnapshot.SlotView> slots,
                               int x, int y, int w, int accent, boolean selected) {
        RadarGuiTheme.drawSectionLabel(g, font, title, x, top + y, w);
        RadarGuiTheme.drawInsetPanel(g, x, top + y + 12, w, PANEL_H - 12);
        if (selected) {
            RadarGuiTheme.drawBorder(g, x, top + y + 12, w, PANEL_H - 12, accent);
            g.fill(x + 1, top + y + 13, x + 4, top + y + PANEL_H - 1, accent);
        }
        int rowY = top + y + 16;
        for (int i = 0; i < slots.size(); i++) {
            ArenaSnapshot.SlotView sl = slots.get(i);
            int yy = rowY + i * 14;
            if (sl.empty()) {
                g.drawString(font, (i + 1) + "  —", x + 6, yy, RadarGuiTheme.C_MUTED, false);
            } else {
                boolean self = snap.selfId != null && snap.selfId.equals(sl.id());
                String mark = sl.bot() ? "AI" : (sl.ready() ? "●" : "○");
                int col = self ? RadarGuiTheme.C_GREEN : (sl.bot() ? RadarGuiTheme.C_AMBER : accent);
                String line = mark + " " + trim(sl.name(), 7);
                if (!sl.shipName().isEmpty()) line += " · " + trim(sl.shipName(), 5);
                if (sl.dead()) line += " 亡";
                if (self) line += " ★";
                g.drawString(font, line, x + 6, yy, col, false);
            }
        }
    }

    private static String trim(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (snap != null && snap.state == ArenaState.OPEN) {
            int pw = 144;
            int gap = 8;
            if (tryRemoveBotClick(mx, my, snap.blue, left + 10)) return true;
            if (tryRemoveBotClick(mx, my, snap.red, left + 10 + pw + gap)) return true;

            if (hitPanel(mx, my, left + 10, pw)) {
                act(ArenaActionPacket.Action.JOIN_BLUE, null);
                return true;
            }
            if (hitPanel(mx, my, left + 10 + pw + gap, pw)) {
                if (!snap.pveMode) act(ArenaActionPacket.Action.JOIN_RED, null);
                return true;
            }
            if (hitPanel(mx, my, left + 10 + (pw + gap) * 2, pw)) {
                act(ArenaActionPacket.Action.JOIN_SPEC, null);
                return true;
            }

            int sx = left + 16;
            int sy = top + MID_Y + 18;
            for (int i = 0; i < snap.myShips.size() && i < 4; i++) {
                int bx = sx + (i % 2) * 106;
                int by = sy + (i / 2) * 28;
                if (mx >= bx && mx <= bx + 100 && my >= by && my <= by + 24) {
                    act(ArenaActionPacket.Action.SELECT_SHIP, snap.myShips.get(i).id());
                    return true;
                }
            }

            int ax = left + 252;
            int ay = top + MID_Y + 18;
            List<String> ais = snap.aiSchematics;
            int start = aiPage * AI_PAGE;
            for (int i = 0; i < AI_PAGE; i++) {
                int idx = start + i;
                if (idx >= ais.size()) break;
                int bx = ax + (i % 2) * 106;
                int by = ay + (i / 2) * 28;
                if (mx >= bx && mx <= bx + 100 && my >= by && my <= by + 24) {
                    selectedAiKey = ais.get(idx);
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    private boolean hitPanel(double mx, double my, int x, int w) {
        return mx >= x && mx <= x + w && my >= top + PANEL_Y + 12 && my <= top + PANEL_Y + PANEL_H;
    }

    private boolean tryRemoveBotClick(double mx, double my, List<ArenaSnapshot.SlotView> slots, int panelX) {
        if (!snap.canAddAiBot) return false;
        for (int i = 0; i < slots.size(); i++) {
            ArenaSnapshot.SlotView sl = slots.get(i);
            if (sl.empty() || !sl.bot()) continue;
            int yy = top + PANEL_Y + 16 + i * 14;
            if (mx >= panelX + 4 && mx <= panelX + 140 && my >= yy && my <= yy + 13) {
                RadarAddonNetwork.INSTANCE.sendToServer(
                        new ArenaActionPacket(ArenaActionPacket.Action.REMOVE_BOT, sl.id()));
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
