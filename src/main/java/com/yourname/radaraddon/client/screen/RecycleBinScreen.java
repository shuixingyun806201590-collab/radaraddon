package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.blueprint.BlueprintSchematicNotes;
import com.yourname.radaraddon.client.ShipYardPreviewClient;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RecycleBinActionPacket;
import com.yourname.radaraddon.shipyard.RecycleBinSnapshot;
import com.yourname.radaraddon.shipyard.ShipYardSnapshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * 无人认领船回收站专用界面（方块 /vsphys 调度入口）。
 */
public class RecycleBinScreen extends Screen {

    private static final SimpleDateFormat TIME_FMT = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT);
    static {
        TIME_FMT.setTimeZone(TimeZone.getDefault());
    }

    private static String formatTime(long ms) {
        synchronized (TIME_FMT) {
            return TIME_FMT.format(new Date(ms));
        }
    }

    private int W = 480;
    private int H = 300;

    private RecycleBinSnapshot snap;
    private int left, top;
    private int listScroll;
    private int selected = -1;
    private int deleteConfirmTicks;
    private java.util.UUID deleteConfirmId = null;
    private Button btnDeploy, btnDelete, btnRefresh, btnClaim;
    private Button btnTabShips, btnTabItems, btnTabAudit;

    private enum Tab { SHIPS, ITEMS, AUDIT }
    private Tab tab = Tab.SHIPS;
    private int auditScroll;

    private int previewPanelX, previewPanelY, previewPanelW, previewPanelH;
    private boolean previewPanelHit;
    private java.util.UUID previewSelectionId = null;
    private BlueprintSchematicPainter.ViewState previewState = new BlueprintSchematicPainter.ViewState();
    private boolean previewDragging;
    private double previewDragLastX, previewDragLastY;

    public RecycleBinScreen(RecycleBinSnapshot snapshot) {
        super(Component.literal("Ship Recycle Bin"));
        this.snap = snapshot;
    }

    public void applySnapshot(RecycleBinSnapshot snapshot) {
        this.snap = snapshot;
        if (selected >= snap.entries.size()) selected = Math.max(-1, snap.entries.size() - 1);
        updateButtons();
    }

    public void onPreviewLoaded(java.util.UUID id) {
        if (id != null && id.equals(previewSelectionId)) {
            previewSelectionId = null;
            if (selected >= 0 && snap != null && selected < snap.entries.size()) {
                loadPreviewState(snap.entries.get(selected).id());
            }
        }
    }

    private ShipYardPreviewClient.Pack pack(ShipYardSnapshot.UnclaimedMeta u, boolean load) {
        if (u == null) {
            return new ShipYardPreviewClient.Pack(new byte[0], new byte[0], new byte[0], new byte[0],
                    new byte[0], new byte[0], new byte[0], new byte[0], new byte[0]);
        }
        if (load) {
            return ShipYardPreviewClient.resolve(u.id(), u.previewTop(), u.previewSide(), u.previewEnd(), u.previewBack(),
                    u.topElev(), u.sideElev(), u.topLayer(), u.sideLayer(), u.notes());
        }
        return ShipYardPreviewClient.peek(u.id(), u.previewTop(), u.previewSide(), u.previewEnd(), u.previewBack(),
                u.topElev(), u.sideElev(), u.topLayer(), u.sideLayer(), u.notes());
    }

    private void setTab(Tab t) {
        this.tab = t;
        listScroll = 0;
        auditScroll = 0;
        selected = -1;
        updateButtons();
    }

    @Override
    protected void init() {
        int[] fit = RadarGuiTheme.fitWindow(width, height, 0.92f, 440, 280);
        W = fit[0];
        H = fit[1];
        left = (width - W) / 2;
        top = (height - H) / 2;
        clearWidgets();

        btnTabShips = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 8, top + 20, 72, 14, Component.literal("无人认领"),
                b -> setTab(Tab.SHIPS)));
        btnTabItems = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 84, top + 20, 72, 14, Component.literal("掉落物"),
                b -> setTab(Tab.ITEMS)));
        btnTabAudit = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 160, top + 20, 72, 14, Component.literal("操作记录"),
                b -> setTab(Tab.AUDIT)));

        btnDeploy = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 8, top + H - 24, 56, 16, Component.literal("放出"),
                b -> {
                    if (selected < 0 || selected >= snap.entries.size()) return;
                    act(RecycleBinActionPacket.Action.DEPLOY, snap.entries.get(selected).id());
                }));
        btnDelete = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 70, top + H - 24, 56, 16, Component.literal("删除"),
                b -> onDelete()));
        btnClaim = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 8, top + H - 24, 72, 16, Component.literal("取出掉落"),
                b -> {
                    if (tab != Tab.ITEMS || selected < 0 || snap == null || selected >= snap.sweepItems.size()) return;
                    act(RecycleBinActionPacket.Action.CLAIM_ITEM, snap.sweepItems.get(selected).id);
                }));

        btnRefresh = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + W - 140, top + H - 24, 56, 16, Component.literal("刷新"),
                b -> act(RecycleBinActionPacket.Action.REFRESH, null)));
        addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + W - 72, top + H - 24, 64, 16, Component.literal("关闭"),
                b -> onClose()));

        updateButtons();
    }

    private void updateButtons() {
        boolean ships = tab == Tab.SHIPS;
        boolean items = tab == Tab.ITEMS;
        boolean manage = snap != null && snap.canManage;
        boolean has = selected >= 0 && snap != null && selected < snap.entries.size();
        boolean hasItem = selected >= 0 && snap != null && selected < snap.sweepItems.size();
        if (btnTabShips != null) {
            btnTabShips.setMessage(Component.literal(tab == Tab.SHIPS ? "§e无人认领" : "无人认领"));
        }
        if (btnTabItems != null) {
            int n = snap == null ? 0 : snap.sweepItems.size();
            btnTabItems.setMessage(Component.literal(
                    tab == Tab.ITEMS ? "§e掉落物(" + n + ")" : "掉落物(" + n + ")"));
        }
        if (btnTabAudit != null) {
            int n = snap == null ? 0 : snap.audit.size();
            btnTabAudit.setMessage(Component.literal(
                    tab == Tab.AUDIT ? "§e操作记录(" + n + ")" : "操作记录(" + n + ")"));
        }
        if (btnDeploy != null) {
            btnDeploy.visible = ships && manage;
            btnDeploy.active = ships && manage && has;
        }
        if (btnDelete != null) {
            btnDelete.visible = ships && manage;
            btnDelete.active = ships && manage && has;
            if (ships && manage && has && deleteConfirmTicks > 0
                    && deleteConfirmId != null
                    && deleteConfirmId.equals(snap.entries.get(selected).id())) {
                btnDelete.setMessage(Component.literal("§c确认?"));
            } else if (btnDelete != null) {
                btnDelete.setMessage(Component.literal("删除"));
            }
        }
        if (btnClaim != null) {
            btnClaim.visible = items;
            btnClaim.active = items && hasItem;
        }
    }

    private void onDelete() {
        if (selected < 0 || selected >= snap.entries.size()) return;
        var id = snap.entries.get(selected).id();
        if (deleteConfirmTicks > 0 && id.equals(deleteConfirmId)) {
            deleteConfirmTicks = 0;
            deleteConfirmId = null;
            act(RecycleBinActionPacket.Action.DELETE, id);
        } else {
            deleteConfirmTicks = 60;
            deleteConfirmId = id;
            updateButtons();
        }
    }

    private void act(RecycleBinActionPacket.Action a, java.util.UUID id) {
        // #region agent log
        if (a == RecycleBinActionPacket.Action.DEPLOY) {
            com.yourname.radaraddon.shipyard.MyshipPhysDebugLog.log(
                    "E",
                    "RecycleBinScreen.act",
                    "client deploy click",
                    "{\"id\":\"" + id + "\"}");
        }
        // #endregion
        RadarAddonNetwork.INSTANCE.sendToServer(new RecycleBinActionPacket(a, id));
    }

    @Override
    public void tick() {
        super.tick();
        if (deleteConfirmTicks > 0) {
            deleteConfirmTicks--;
            if (deleteConfirmTicks == 0) updateButtons();
        }
    }

    private int listPanelH() {
        return Math.max(80, H - 162);
    }

    private int listPanelY() {
        return top + 50;
    }

    private int detailPanelY() {
        return listPanelY() + listPanelH() + 6;
    }

    private int detailPanelH() {
        return Math.max(48, H - 24 - (detailPanelY() - top) - 8);
    }

    private void renderAudit(GuiGraphics g, int mx, int my) {
        RadarGuiTheme.drawSectionLabel(g, font, "公开操作记录 · 保留 7 天 · 全员可见",
                left + 8, top + 36, W - 16);
        int ax = left + 8;
        int ay = top + 50;
        int aw = W - 16;
        int ah = Math.max(100, H - 80);
        RadarGuiTheme.drawInsetPanel(g, ax, ay, aw, ah);
        if (snap == null || snap.audit.isEmpty()) {
            RadarGuiTheme.drawEmptyPlaceholder(g, font, ax + 4, ay + 8, aw - 8, ah - 16, "暂无操作记录");
            return;
        }
        int rowH = 22;
        int visible = Math.max(1, (ah - 8) / rowH);
        auditScroll = Mth.clamp(auditScroll, 0, Math.max(0, snap.audit.size() - visible));
        for (int i = 0; i < visible; i++) {
            int idx = auditScroll + i;
            if (idx >= snap.audit.size()) break;
            var e = snap.audit.get(idx);
            int rowY = ay + 4 + i * rowH;
            boolean hover = mx >= ax + 2 && mx <= ax + aw - 8 && my >= rowY && my < rowY + rowH;
            RadarGuiTheme.drawListRow(g, ax + 2, rowY - 1, aw - 10, rowH, false, hover, RadarGuiTheme.C_ACCENT);
            String line1 = trim(e.actorName, 12) + "  " + e.actionLabel() + "  " + trim(e.shipName, 16);
            String line2 = formatTime(e.atMs) + "  " + shortPos(e.posLabel());
            g.drawString(font, line1, ax + 6, rowY + 1, RadarGuiTheme.C_TEXT, false);
            g.drawString(font, trim(line2, 56), ax + 6, rowY + 11, RadarGuiTheme.C_MUTED, false);
        }
        RadarGuiTheme.drawScrollbar(g, ax + aw - 6, ay + 4, ah - 8,
                auditScroll, snap.audit.size(), visible);
    }

    private void renderSweepItems(GuiGraphics g, int mx, int my) {
        RadarGuiTheme.drawSectionLabel(g, font, "清扫掉落 · 全员可取 · 10 分钟后消失",
                left + 8, top + 36, W - 16);
        int ax = left + 8;
        int ay = top + 50;
        int aw = W - 16;
        int ah = Math.max(100, H - 80);
        RadarGuiTheme.drawInsetPanel(g, ax, ay, aw, ah);
        if (snap == null || snap.sweepItems.isEmpty()) {
            RadarGuiTheme.drawEmptyPlaceholder(g, font, ax + 4, ay + 8, aw - 8, ah - 16, "暂无清扫掉落物");
            return;
        }
        int rowH = 16;
        int visible = Math.max(1, (ah - 8) / rowH);
        listScroll = Mth.clamp(listScroll, 0, Math.max(0, snap.sweepItems.size() - visible));
        long now = System.currentTimeMillis();
        for (int i = 0; i < visible; i++) {
            int idx = listScroll + i;
            if (idx >= snap.sweepItems.size()) break;
            var e = snap.sweepItems.get(idx);
            int rowY = ay + 4 + i * rowH;
            boolean hover = mx >= ax + 2 && mx <= ax + aw - 8 && my >= rowY && my < rowY + rowH;
            boolean sel = idx == selected;
            RadarGuiTheme.drawListRow(g, ax + 2, rowY - 1, aw - 10, rowH, sel, hover, RadarGuiTheme.C_AMBER);
            long leftMs = Math.max(0, e.expiresAtMs - now);
            String ttl = (leftMs / 60000) + "分" + ((leftMs / 1000) % 60) + "秒";
            g.drawString(font, trim(e.name, 28) + "  ×" + e.count + "  剩余" + ttl,
                    ax + 6, rowY + 3, RadarGuiTheme.C_TEXT, false);
        }
        RadarGuiTheme.drawScrollbar(g, ax + aw - 6, ay + 4, ah - 8,
                listScroll, snap.sweepItems.size(), visible);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        if (previewState != null && previewState.expanded
                && selected >= 0 && snap != null && selected < snap.entries.size()) {
            var u = snap.entries.get(selected);
            var p = pack(u, true);
            BlueprintSchematicPainter.paintExpanded(g, font, this.width, this.height,
                    p.top(), p.side(), p.front(), p.back(),
                    p.topElev(), p.sideElev(), p.topLayer(), p.sideLayer(),
                    previewState,
                    new BlueprintSchematicPainter.PreviewInfo(
                            u.blocks(), u.sizeX(), u.sizeY(), u.sizeZ(), u.analysis()));
            return;
        }

        renderBackground(g);
        RadarGuiTheme.drawWindow(g, left, top, W, H);

        int chipX = left + 8;
        chipX += RadarGuiTheme.drawChip(g, font, "回收站", chipX, top + 4, RadarGuiTheme.C_AMBER) + 4;
        chipX += RadarGuiTheme.drawChip(g, font,
                "条目 " + (snap == null ? 0 : snap.total), chipX, top + 4, RadarGuiTheme.C_ACCENT) + 4;
        chipX += RadarGuiTheme.drawChip(g, font,
                "掉落 " + (snap == null ? 0 : snap.sweepItems.size()), chipX, top + 4, RadarGuiTheme.C_AMBER) + 4;
        g.drawString(font, "RECLAIM", left + W - 8 - font.width("RECLAIM"), top + 6,
                RadarGuiTheme.C_MUTED, false);

        if (tab == Tab.AUDIT) {
            renderAudit(g, mx, my);
            super.render(g, mx, my, pt);
            return;
        }
        if (tab == Tab.ITEMS) {
            renderSweepItems(g, mx, my);
            super.render(g, mx, my, pt);
            return;
        }

        RadarGuiTheme.drawSectionLabel(g, font, "无人认领船 · 保留 14 天 · 点选查看详情",
                left + 8, top + 36, W - 16);

        int listX = left + 8;
        int listY = top + 50;
        int listW = Math.min(220, W / 2 - 12);
        int listH = Math.max(80, H - 162);
        RadarGuiTheme.drawInsetPanel(g, listX, listY, listW, listH);

        int rowH = 28;
        if (snap == null || snap.entries.isEmpty()) {
            RadarGuiTheme.drawEmptyPlaceholder(g, font, listX + 4, listY + 8, listW - 8, listH - 16, "回收站为空");
        } else {
            int visible = Math.max(1, (listH - 8) / rowH);
            listScroll = Mth.clamp(listScroll, 0, Math.max(0, snap.entries.size() - visible));
            long now = System.currentTimeMillis();
            for (int i = 0; i < visible; i++) {
                int idx = listScroll + i;
                if (idx >= snap.entries.size()) break;
                ShipYardSnapshot.UnclaimedMeta u = snap.entries.get(idx);
                int rowY = listY + 4 + i * rowH;
                boolean hover = mx >= listX + 2 && mx <= listX + listW - 8 && my >= rowY && my < rowY + rowH;
                boolean sel = idx == selected;
                RadarGuiTheme.drawListRow(g, listX + 2, rowY - 1, listW - 10, rowH, sel, hover, RadarGuiTheme.C_AMBER);
                BlueprintSchematicPainter.paintMiniIcon(g, listX + 6, rowY + 2, 16, 16, pack(u, false).top());
                long leftD = Math.max(0, (u.expiresAt() - now) / 86400000L);
                g.drawString(font, trim(u.name(), 14), listX + 26, rowY + 2, RadarGuiTheme.C_TEXT, false);
                g.drawString(font, u.blocks() + "块 · 剩" + leftD + "天",
                        listX + 26, rowY + 12, RadarGuiTheme.C_MUTED, false);
                String posShort = shortPos(u.lastPos());
                if (!posShort.isEmpty() && !"-".equals(posShort)) {
                    g.drawString(font, trim(posShort, 22),
                            listX + 26, rowY + 21, RadarGuiTheme.C_ACCENT_DIM, false);
                }
            }
            RadarGuiTheme.drawScrollbar(g, listX + listW - 6, listY + 4, listH - 8,
                    listScroll, snap.entries.size(), visible);
        }

        int px = listX + listW + 8;
        int py = listY;
        int pw = left + W - 8 - px;
        int ph = listH;
        if (selected >= 0 && snap != null && selected < snap.entries.size()) {
            ShipYardSnapshot.UnclaimedMeta u = snap.entries.get(selected);
            loadPreviewState(u.id());
            var p = pack(u, true);
            paintPreviewPair(g, px, py, pw, ph, p.top(), p.side(), p.front(), p.back(),
                    p.topElev(), p.sideElev(), p.topLayer(), p.sideLayer(),
                    u.blocks(), u.sizeX(), u.sizeY(), u.sizeZ(), u.analysis());
        } else {
            clearPreviewPanel();
            RadarGuiTheme.drawInsetPanel(g, px, py, pw, ph);
            g.drawCenteredString(font, "选中条目查看预览", px + pw / 2, py + ph / 2, RadarGuiTheme.C_MUTED);
        }

        // 底部详情：多行排版，避免长文本被遮挡
        int dx = left + 8;
        int dy = detailPanelY();
        int dw = W - 16;
        int dh = detailPanelH();
        RadarGuiTheme.drawInsetPanel(g, dx, dy, dw, dh);
        if (selected >= 0 && snap != null && selected < snap.entries.size()) {
            ShipYardSnapshot.UnclaimedMeta u = snap.entries.get(selected);
            int lineY = dy + 4;
            int maxW = dw - 10;
            lineY = drawWrapped(g, "船名  " + nullSafe(u.name()) + "  ·  " + u.blocks() + " 块",
                    dx + 5, lineY, maxW, RadarGuiTheme.C_TEXT);
            if (u.analysis() != null && !u.analysis().isEmpty()) {
                lineY = drawWrapped(g, "配置  " + BlueprintSchematicPainter.splitCompact(u.analysis()),
                        dx + 5, lineY, maxW, RadarGuiTheme.C_ACCENT);
            }
            lineY = drawWrapped(g, "最后坐标  " + nullSafe(u.lastPos()),
                    dx + 5, lineY, maxW, RadarGuiTheme.C_ACCENT);
            lineY = drawWrapped(g, "前主  " + nullSafe(u.former()) + "    近邻  " + nullSafe(u.nearest()),
                    dx + 5, lineY, maxW, RadarGuiTheme.C_MUTED);
            lineY = drawWrapped(g, "回收  " + formatTime(u.reclaimedAt())
                            + "    过期  " + formatTime(u.expiresAt()),
                    dx + 5, lineY, maxW, RadarGuiTheme.C_MUTED);
            drawWrapped(g, "原因  " + nullSafe(u.reason()),
                    dx + 5, lineY, maxW, RadarGuiTheme.C_AMBER);
        } else {
            g.drawCenteredString(font, "选择左侧条目查看坐标与详情",
                    dx + dw / 2, dy + dh / 2 - 4, RadarGuiTheme.C_MUTED);
        }

        super.render(g, mx, my, pt);
    }

    private int drawWrapped(GuiGraphics g, String text, int x, int y, int maxW, int color) {
        List<FormattedCharSequence> lines = font.split(Component.literal(text == null ? "" : text), maxW);
        int yy = y;
        int maxLines = 3;
        for (int i = 0; i < lines.size() && i < maxLines; i++) {
            g.drawString(font, lines.get(i), x, yy, color, false);
            yy += 10;
        }
        return yy + 2;
    }

    private static String nullSafe(String s) {
        return s == null || s.isEmpty() ? "-" : s;
    }

    /** 列表行用短坐标：去掉维度前缀里的 minecraft: */
    private static String shortPos(String lastPos) {
        if (lastPos == null || lastPos.isEmpty() || "-".equals(lastPos)) return "-";
        return lastPos.replace("minecraft:", "");
    }

    private void loadPreviewState(java.util.UUID newId) {
        if (newId == null) {
            previewSelectionId = null;
            previewState = new BlueprintSchematicPainter.ViewState();
            return;
        }
        if (!newId.equals(previewSelectionId)) {
            previewSelectionId = newId;
            previewState = BlueprintSchematicPainter.stateFor(newId);
            previewState.notesEditable = false;
            previewState.notesEditing = false;
            previewState.notesOn = true;
            previewState.notesShipId = newId;
            byte[] raw = new byte[0];
            if (snap != null && selected >= 0 && selected < snap.entries.size()) {
                var u = snap.entries.get(selected);
                var p = pack(u, false);
                byte[] n = p.notes();
                if (n == null || n.length == 0) n = u.notes();
                if (n != null) raw = n;
            }
            previewState.notes = BlueprintSchematicNotes.fromCompressedBytes(raw);
            previewState.notesDirty = false;
            previewState.draft = null;
        }
    }

    private void setPreviewPanel(int x, int y, int w, int h) {
        previewPanelX = x;
        previewPanelY = y;
        previewPanelW = w;
        previewPanelH = h;
        previewPanelHit = true;
    }

    private void clearPreviewPanel() {
        previewPanelHit = false;
        previewDragging = false;
    }

    private void paintPreviewPair(GuiGraphics g, int px, int py, int pw, int ph,
                                    byte[] top, byte[] side, byte[] front, byte[] back,
                                    byte[] topElev, byte[] sideElev, byte[] topLayer, byte[] sideLayer,
                                    int blocks, int sx, int sy, int sz, String analysis) {
        setPreviewPanel(px, py, pw, ph);
        BlueprintSchematicPainter.paintPair(g, font, px, py, pw, ph, top, side, front, back,
                topElev, sideElev, topLayer, sideLayer, previewState,
                new BlueprintSchematicPainter.PreviewInfo(blocks, sx, sy, sz, analysis));
    }

    private boolean handlePreviewClick(double mx, double my, int button) {
        if (previewState != null && previewState.expanded) {
            int margin = 14;
            int px = margin;
            int py = margin;
            int pw = this.width - margin * 2;
            if (button == 0 && BlueprintSchematicPainter.hitExpandButton(mx, my, px, py, pw)) {
                previewState.expanded = false;
                return true;
            }
            if (button == 0 && BlueprintSchematicPainter.hitNotesToggle(mx, my, previewState)) {
                BlueprintSchematicPainter.toggleNotes(previewState);
                return true;
            }
            if (button == 0 && BlueprintSchematicPainter.hitLegendToggle(mx, my, this.width, this.height)) {
                BlueprintSchematicPainter.toggleFuncOverlay(previewState);
                return true;
            }
            if (button == 2) {
                BlueprintSchematicPainter.cycleLayer(previewState);
                return true;
            }
            if (button == 0) {
                previewState.rotate = (previewState.rotate + 1) & 3;
                return true;
            }
            previewState.expanded = false;
            return true;
        }
        if (!previewPanelHit) return false;
        if (mx < previewPanelX || mx >= previewPanelX + previewPanelW
                || my < previewPanelY || my >= previewPanelY + previewPanelH) {
            return false;
        }
        if (button == 0 && BlueprintSchematicPainter.hitExpandButton(mx, my, previewPanelX, previewPanelY, previewPanelW)) {
            previewState.expanded = true;
            return true;
        }
        if (button == 0 && BlueprintSchematicPainter.hitOverlayChip(mx, my,
                previewPanelX, previewPanelY, previewPanelW, previewState)) {
            BlueprintSchematicPainter.toggleFuncOverlay(previewState);
            return true;
        }
        if (button == 2) {
            BlueprintSchematicPainter.cycleLayer(previewState);
            return true;
        }
        if (button == 1) {
            previewState.enlarge = (previewState.enlarge + 1) % 3;
            return true;
        }
        if (button == 0) {
            int gap = 4;
            int topH = previewState.enlarge == 1 ? previewPanelH
                    : previewState.enlarge == 2 ? 0
                    : (previewPanelH - gap) / 2;
            if (topH > 0 && selected >= 0 && selected < snap.entries.size()) {
                var u = snap.entries.get(selected);
                var p = pack(u, true);
                int elev = BlueprintSchematicPainter.pickTopElev(mx, my,
                        previewPanelX, previewPanelY, previewPanelW, topH,
                        p.top(), p.topElev(), previewState.rotate, previewState);
                if (elev >= 0) {
                    previewState.highlightElev = elev;
                    previewDragging = true;
                    previewDragLastX = mx;
                    previewDragLastY = my;
                    return true;
                }
            }
            previewState.rotate = (previewState.rotate + 1) & 3;
            previewState.highlightElev = -1;
            return true;
        }
        return false;
    }

    private static String trim(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, Math.max(0, max - 1)) + "…";
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == 256 && previewState != null && previewState.expanded) {
            previewState.expanded = false;
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (handlePreviewClick(mx, my, button)) return true;
        if (tab == Tab.SHIPS && snap != null && !snap.entries.isEmpty()) {
            int listX = left + 8;
            int listY = listPanelY();
            int listW = Math.min(220, W / 2 - 12);
            int listH = listPanelH();
            int rowH = 28;
            int visible = Math.max(1, (listH - 8) / rowH);
            for (int i = 0; i < visible; i++) {
                int idx = listScroll + i;
                if (idx >= snap.entries.size()) break;
                int rowY = listY + 4 + i * rowH;
                if (mx >= listX + 2 && mx <= listX + listW - 8 && my >= rowY && my < rowY + rowH) {
                    selected = idx;
                    deleteConfirmTicks = 0;
                    deleteConfirmId = null;
                    updateButtons();
                    return true;
                }
            }
        }
        if (tab == Tab.ITEMS && snap != null && !snap.sweepItems.isEmpty()) {
            int listX = left + 8;
            int listY = top + 50;
            int listW = W - 16;
            int listH = Math.max(100, H - 80);
            int rowH = 16;
            int visible = Math.max(1, (listH - 8) / rowH);
            for (int i = 0; i < visible; i++) {
                int idx = listScroll + i;
                if (idx >= snap.sweepItems.size()) break;
                int rowY = listY + 4 + i * rowH;
                if (mx >= listX + 2 && mx <= listX + listW - 8 && my >= rowY && my < rowY + rowH) {
                    selected = idx;
                    updateButtons();
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        previewDragging = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (previewPanelHit && button == 0 && previewState != null && previewState.zoom > 1.01f) {
            float scale = 1f / Math.max(1, previewPanelW);
            previewState.panX += (float) (dx * scale);
            previewState.panY += (float) (dy * scale);
            previewState.clampPan();
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (tab == Tab.AUDIT) {
            if (snap != null && !snap.audit.isEmpty()) {
                int ah = Math.max(100, H - 80);
                int visible = Math.max(1, (ah - 8) / 22);
                int max = Math.max(0, snap.audit.size() - visible);
                int step = (int) Math.signum(delta);
                if (step == 0) step = delta > 0 ? 1 : -1;
                auditScroll = Mth.clamp(auditScroll - step, 0, max);
                return true;
            }
            return super.mouseScrolled(mx, my, delta);
        }
        if (tab == Tab.ITEMS) {
            if (snap != null && !snap.sweepItems.isEmpty()) {
                int ah = Math.max(100, H - 80);
                int visible = Math.max(1, (ah - 8) / 16);
                int max = Math.max(0, snap.sweepItems.size() - visible);
                int step = (int) Math.signum(delta);
                if (step == 0) step = delta > 0 ? 1 : -1;
                listScroll = Mth.clamp(listScroll - step, 0, max);
                return true;
            }
            return super.mouseScrolled(mx, my, delta);
        }
        if (snap == null) return super.mouseScrolled(mx, my, delta);
        if (previewPanelHit && mx >= previewPanelX && mx < previewPanelX + previewPanelW
                && my >= previewPanelY && my < previewPanelY + previewPanelH) {
            float step = delta > 0 ? 0.15f : -0.15f;
            previewState.zoom = Mth.clamp(previewState.zoom + step, 1f, 4f);
            previewState.clampPan();
            return true;
        }
        int listH = listPanelH();
        int visible = Math.max(1, (listH - 8) / 28);
        int max = Math.max(0, snap.entries.size() - visible);
        int step = (int) Math.signum(delta);
        if (step == 0) step = delta > 0 ? 1 : -1;
        listScroll = Mth.clamp(listScroll - step, 0, max);
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
