package com.yourname.radaraddon.client.eventveh;

import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import com.yourname.radaraddon.eventveh.EventVehAction;
import com.yourname.radaraddon.eventveh.EventVehRules;
import com.yourname.radaraddon.eventveh.net.EventVehActionPacket;
import com.yourname.radaraddon.eventveh.net.EventVehEntryView;
import com.yourname.radaraddon.eventveh.net.EventVehNetwork;
import com.yourname.radaraddon.eventveh.net.EventVehStateView;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * PL-010 活动载具界面（vsphys 同款：drawWindow 底板、SelectableButton 页签、PrimaryButton 主操作、StyledButton 次操作）。
 * admin=true：由 vsphys"活动"页签打开，页签 库 / 绑定 / 区域 / 设置 / 召唤，"返回"回到 vsphys。
 * admin=false：F6 玩家召唤面板，只有召唤页。服务端对每个按钮复核权限。顶层类。
 */
public class EventVehScreen extends Screen {

    private static final int W = 420;
    private static final int H = 268;
    private static final int ROW = 14;
    private static final int PAGE_LIB = 0, PAGE_BIND = 1, PAGE_ZONE = 2, PAGE_SET = 3, PAGE_SUMMON = 4;

    private final Screen parent;
    private final boolean admin;
    private EventVehStateView state;
    private long stateAtMs;
    private int page;
    private UUID selected;
    private int scroll;
    private int left, top;
    private int listX, listY, listW, listH;
    private int refreshTicks;
    private int confirmTicks;
    private String confirmKey = "";

    private EditBox nameBox, playerBox;
    private final List<Button> libButtons = new ArrayList<>();
    private final List<Button> bindButtons = new ArrayList<>();
    private final List<Button> zoneButtons = new ArrayList<>();
    private final List<Button> setButtons = new ArrayList<>();
    private final List<Button> summonButtons = new ArrayList<>();
    private Button btnDelete, btnClearLive;
    private Button btnEnabled, btnNonOp, btnCapture, btnSummon;

    public EventVehScreen(EventVehStateView state, Screen parent, boolean admin) {
        super(Component.literal("活动载具"));
        this.parent = parent;
        this.admin = admin && state != null && state.isOp;
        this.page = this.admin ? PAGE_LIB : PAGE_SUMMON;
        apply(state);
    }

    public boolean isAdmin() {
        return admin;
    }

    public void apply(EventVehStateView next) {
        this.state = next == null ? new EventVehStateView() : next;
        this.stateAtMs = System.currentTimeMillis();
        if (selected == null || find(selected) == null) {
            List<EventVehEntryView> rows = rows();
            selected = rows.isEmpty() ? null : rows.get(0).id;
        }
        if (nameBox != null && !nameBox.isFocused()) {
            EventVehEntryView e = find(selected);
            nameBox.setValue(e == null ? "" : e.name);
        }
        updateWidgets();
    }

    // ------------------------------------------------------------------ 布局

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        clearWidgets();
        libButtons.clear();
        bindButtons.clear();
        zoneButtons.clear();
        setButtons.clear();
        summonButtons.clear();

        if (admin) {
            tab(left + 8, "库", PAGE_LIB);
            tab(left + 42, "绑定", PAGE_BIND);
            tab(left + 76, "区域", PAGE_ZONE);
            tab(left + 110, "设置", PAGE_SET);
            tab(left + 144, "召唤", PAGE_SUMMON);
        }
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + W - 140, top + 24, 64, 16, Component.literal("刷新"),
                b -> send(EventVehAction.REQUEST_STATE, null, 0L, 0, "")));
        addRenderableWidget(new RadarGuiTheme.StyledButton(left + W - 72, top + 24, 64, 16,
                Component.literal(parent != null ? "返回" : "关闭"), b -> onClose()));

        listX = left + 8;
        listY = top + 58;
        listW = 250;
        listH = H - 58 - 30;
        int rx = left + 266, rw = W - 274;

        // 库
        nameBox = new EditBox(font, rx, top + 74, rw, 16, Component.literal("名字"));
        nameBox.setMaxLength(EventVehRules.MAX_NAME);
        addRenderableWidget(nameBox);
        libButtons.add(addRenderableWidget(new RadarGuiTheme.PrimaryButton(rx, top + 94, rw, 16, Component.literal("改名"),
                b -> { if (selected != null) send(EventVehAction.RENAME, selected, 0L, 0, nameBox.getValue()); })));
        btnDelete = addRenderableWidget(new RadarGuiTheme.StyledButton(rx, top + 114, rw, 16, Component.literal("删除"),
                b -> { if (selected != null && confirm("del" + selected)) send(EventVehAction.DELETE, selected, 0L, 0, ""); }));
        libButtons.add(btnDelete);

        // 绑定
        playerBox = new EditBox(font, rx, top + 74, rw, 16, Component.literal("玩家名"));
        playerBox.setMaxLength(EventVehRules.MAX_PLAYER_NAME);
        addRenderableWidget(playerBox);
        bindButtons.add(addRenderableWidget(new RadarGuiTheme.PrimaryButton(rx, top + 94, rw / 2 - 2, 16, Component.literal("绑定"),
                b -> { if (selected != null) send(EventVehAction.BIND, selected, 0L, 0, playerBox.getValue()); })));
        bindButtons.add(addRenderableWidget(new RadarGuiTheme.StyledButton(rx + rw / 2 + 2, top + 94, rw / 2 - 2, 16, Component.literal("解绑"),
                b -> { if (selected != null) send(EventVehAction.UNBIND, selected, 0L, 0, playerBox.getValue()); })));

        // 区域
        int zx = left + W - 8 - 168;
        for (int i = 0; i < EventVehRules.FIXED_ZONES; i++) {
            final int slot = i;
            int y = top + 76 + i * 46;
            zoneButtons.add(addRenderableWidget(new RadarGuiTheme.PrimaryButton(zx, y, 110, 16, Component.literal("设为我所在区块"),
                    b -> send(EventVehAction.SET_ZONE_HERE, null, 0L, slot, ""))));
            zoneButtons.add(addRenderableWidget(new RadarGuiTheme.StyledButton(zx + 114, y, 54, 16, Component.literal("清除"),
                    b -> send(EventVehAction.CLEAR_ZONE, null, 0L, slot, ""))));
        }
        int ay = top + 76 + 2 * 46;
        zoneButtons.add(addRenderableWidget(new RadarGuiTheme.PrimaryButton(zx, ay, 110, 16, Component.literal("设为准星目标"),
                b -> {
                    long id = EventVehTarget.pickNow();
                    if (id <= 0L) toast("§7准星没有对准 VS 船（关闭界面对准后再开）");
                    else send(EventVehAction.SET_ANCHOR, null, id, 0, "");
                })));
        zoneButtons.add(addRenderableWidget(new RadarGuiTheme.StyledButton(zx + 114, ay, 54, 16, Component.literal("清除"),
                b -> send(EventVehAction.CLEAR_ANCHOR, null, 0L, 0, ""))));

        // 设置
        int sx = left + 16, sw = 186, sy = top + 62;
        btnEnabled = toggle(sx, sy, sw, () -> send(EventVehAction.SET_ENABLED, null, 0L, state.enabled ? 0 : 1, ""));
        btnNonOp = toggle(sx + sw + 16, sy, sw, () -> send(EventVehAction.SET_NON_OP, null, 0L, state.nonOpAllowed ? 0 : 1, ""));
        btnCapture = toggle(sx, sy + 22, sw, () -> send(EventVehAction.SET_CAPTURE_MODE, null, 0L, state.captureMode ? 0 : 1, ""));
        int cy = sy + 52;
        int[] steps = {-60, -10, -1, 1, 10, 60};
        for (int i = 0; i < steps.length; i++) {
            final int d = steps[i];
            int bx = sx + 96 + i * 40 + (i >= 3 ? 52 : 0);
            setButtons.add(addRenderableWidget(new RadarGuiTheme.StyledButton(bx, cy, 36, 16,
                    Component.literal((d > 0 ? "+" : "") + d),
                    b -> send(EventVehAction.SET_COOLDOWN, null, 0L, EventVehRules.clampCooldown(state.cooldownSec + d), ""))));
        }
        int ly = cy + 22;
        int[] lsteps = {-500, -100, -10, 10, 100, 500};
        for (int i = 0; i < lsteps.length; i++) {
            final int d = lsteps[i];
            int bx = sx + 96 + i * 40 + (i >= 3 ? 52 : 0);
            setButtons.add(addRenderableWidget(new RadarGuiTheme.StyledButton(bx, ly, 36, 16,
                    Component.literal((d > 0 ? "+" : "") + d),
                    b -> send(EventVehAction.SET_LEASH, null, 0L, EventVehRules.clampLeash(state.leashBlocks + d), ""))));
        }
        btnClearLive = addRenderableWidget(new RadarGuiTheme.StyledButton(sx, sy + 104, sw, 16, Component.literal("清除全部在场活动载具"),
                b -> { if (confirm("clearlive")) send(EventVehAction.CLEAR_ALL_LIVE, null, 0L, 0, ""); }));
        setButtons.add(btnClearLive);

        // 召唤
        btnSummon = addRenderableWidget(new RadarGuiTheme.PrimaryButton(rx, top + H - 74, rw, 18, Component.literal("召唤到面前"),
                b -> { if (selected != null) send(EventVehAction.SUMMON, selected, 0L, 0, ""); }));
        summonButtons.add(btnSummon);
        summonButtons.add(addRenderableWidget(new RadarGuiTheme.StyledButton(rx, top + H - 52, rw, 16, Component.literal("收回在场载具"),
                b -> send(EventVehAction.RECALL, null, 0L, 0, ""))));

        apply(state);
    }

    private void tab(int x, String label, int p) {
        addRenderableWidget(new RadarGuiTheme.SelectableButton(x, top + 24, 32, 16, Component.literal(label),
                b -> { page = p; scroll = 0; updateWidgets(); }, () -> page == p));
    }

    private Button toggle(int x, int y, int w, Runnable r) {
        Button b = addRenderableWidget(new RadarGuiTheme.StyledButton(x, y, w, 18, Component.literal(""), btn -> r.run()));
        setButtons.add(b);
        return b;
    }

    private void updateWidgets() {
        if (nameBox == null) return;
        show(libButtons, page == PAGE_LIB);
        nameBox.visible = page == PAGE_LIB;
        show(bindButtons, page == PAGE_BIND);
        playerBox.visible = page == PAGE_BIND;
        show(zoneButtons, page == PAGE_ZONE);
        show(setButtons, page == PAGE_SET);
        show(summonButtons, page == PAGE_SUMMON);
        btnEnabled.setMessage(Component.literal("活动总开关：" + onOff(state.enabled)));
        btnNonOp.setMessage(Component.literal("非 OP 可用：" + onOff(state.nonOpAllowed)));
        btnCapture.setMessage(Component.literal("OP 采集模式（准星框+键）：" + onOff(state.captureMode)));
        btnDelete.setMessage(Component.literal(confirmKey.startsWith("del") && confirmTicks > 0 ? "再点一次确认删除" : "删除"));
        btnClearLive.setMessage(Component.literal("clearlive".equals(confirmKey) && confirmTicks > 0 ? "再点一次确认清除" : "清除全部在场活动载具"));
        long cd = cooldownLeft();
        btnSummon.active = selected != null && state.canUse && state.inZone && state.backend.isEmpty() && (cd <= 0L || state.isOp);
        btnSummon.setMessage(Component.literal(cd > 0L && !state.isOp ? ("冷却 " + ((cd + 999) / 1000) + " 秒") : "召唤到面前"));
    }

    private static void show(List<Button> list, boolean on) {
        for (Button b : list) b.visible = on;
    }

    private static String onOff(boolean v) {
        return v ? "开" : "关";
    }

    // ------------------------------------------------------------------ 渲染

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        RadarGuiTheme.drawWindow(g, left, top, W, H);
        RadarGuiTheme.drawTitle(g, font, admin ? "活动载具 · 管理" : "活动载具 · 召唤", left, top, W);
        int chipX = left + 8;
        chipX += RadarGuiTheme.drawChip(g, font, state.enabled ? "活动 开" : "活动 关", chipX, top + 4,
                state.enabled ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_MUTED) + 4;
        if (state.isOp) chipX += RadarGuiTheme.drawChip(g, font, "OP", chipX, top + 4, RadarGuiTheme.C_AMBER) + 4;
        if (!state.backend.isEmpty()) chipX += RadarGuiTheme.drawChip(g, font, "VMod 缺失", chipX, top + 4, RadarGuiTheme.C_WARN) + 4;
        String brand = "EVENT";
        g.drawString(font, brand, left + W - 8 - font.width(brand), top + 6, RadarGuiTheme.C_MUTED, false);

        switch (page) {
            case PAGE_LIB -> { renderList(g, mx, my); renderLibSide(g); }
            case PAGE_BIND -> { renderList(g, mx, my); renderBindSide(g); }
            case PAGE_ZONE -> renderZones(g);
            case PAGE_SET -> renderSettings(g);
            default -> { renderList(g, mx, my); renderSummonSide(g); }
        }
        super.render(g, mx, my, pt);
    }

    private void renderList(GuiGraphics g, int mx, int my) {
        List<EventVehEntryView> rows = rows();
        String label = page == PAGE_SUMMON ? (state.isOp && admin ? "全部载具（OP 可召唤任一辆）" : "我的活动载具") : "活动库 " + rows.size() + "/" + EventVehRules.MAX_ENTRIES;
        RadarGuiTheme.drawSectionLabel(g, font, label, listX, top + 44, listW);
        RadarGuiTheme.drawInsetPanel(g, listX, listY, listW, listH);
        if (rows.isEmpty()) {
            String t = page == PAGE_SUMMON ? "没有绑定给你的载具" : "库为空：OP 准星对船按 [" + EventVehKeys.CAPTURE.getTranslatedKeyMessage().getString() + "]";
            g.drawString(font, t, listX + 8, listY + 10, RadarGuiTheme.C_MUTED, false);
            return;
        }
        int visible = listH / ROW;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - visible)));
        for (int i = 0; i < visible && scroll + i < rows.size(); i++) {
            EventVehEntryView e = rows.get(scroll + i);
            int y = listY + 2 + i * ROW;
            boolean sel = e.id.equals(selected);
            boolean hover = mx >= listX && mx < listX + listW - 6 && my >= y && my < y + ROW;
            RadarGuiTheme.drawListRow(g, listX + 1, y, listW - 8, ROW, sel, hover,
                    e.live ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_ACCENT_DIM);
            String name = font.plainSubstrByWidth(e.name, 120);
            g.drawString(font, name, listX + 8, y + 3, sel ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_TEXT, false);
            String meta = e.ships + "船 " + e.sizeX + "×" + e.sizeY + "×" + e.sizeZ
                    + (state.isOp && page != PAGE_SUMMON ? " ·" + e.bound.size() + "人" : "") + (e.live ? " ·在场" : "");
            g.drawString(font, meta, listX + listW - 10 - font.width(meta), y + 3, RadarGuiTheme.C_MUTED, false);
        }
        RadarGuiTheme.drawScrollbar(g, listX + listW - 5, listY + 2, listH - 4, scroll, rows.size(), visible);
    }

    private void renderLibSide(GuiGraphics g) {
        int rx = left + 266, rw = W - 274;
        RadarGuiTheme.drawSectionLabel(g, font, "选中载具", rx, top + 44, rw);
        EventVehEntryView e = find(selected);
        g.drawString(font, e == null ? "未选择" : font.plainSubstrByWidth(e.name, rw), rx, top + 62, RadarGuiTheme.C_TEXT, false);
        int y = top + 138;
        for (String line : new String[]{
                "保存：OP 准星对船，按 [" + EventVehKeys.CAPTURE.getTranslatedKeyMessage().getString() + "]",
                "采集模式：" + onOff(state.captureMode) + "（设置页可改）",
                "VMod 服务器蓝图(.vschem)", "存服务器，不发客户端。"}) {
            g.drawString(font, line, rx, y, RadarGuiTheme.C_MUTED, false);
            y += 11;
        }
    }

    private void renderBindSide(GuiGraphics g) {
        int rx = left + 266, rw = W - 274;
        RadarGuiTheme.drawSectionLabel(g, font, "绑定玩家", rx, top + 44, rw);
        EventVehEntryView e = find(selected);
        g.drawString(font, e == null ? "未选择载具" : font.plainSubstrByWidth(e.name, rw), rx, top + 62, RadarGuiTheme.C_TEXT, false);
        int y = top + 116;
        g.drawString(font, "已绑定（" + (e == null ? 0 : e.bound.size()) + "/" + EventVehRules.MAX_BINDS + "）：", rx, y, RadarGuiTheme.C_MUTED, false);
        y += 12;
        if (e != null) {
            for (String p : e.bound) {
                if (y > top + H - 30) { g.drawString(font, "…", rx, y, RadarGuiTheme.C_MUTED, false); break; }
                g.drawString(font, p, rx + 4, y, RadarGuiTheme.C_ACCENT, false);
                y += 10;
            }
        }
        g.drawString(font, "一人可绑多辆，同时只能有一辆在场", left + 8, top + H - 22, RadarGuiTheme.C_MUTED, false);
    }

    private void renderZones(GuiGraphics g) {
        int x = left + 8, w = W - 16;
        for (int i = 0; i < EventVehRules.FIXED_ZONES; i++) {
            int y = top + 58 + i * 46;
            RadarGuiTheme.drawSectionLabel(g, font, "固定区 " + (i + 1) + "（以区块为中心 5×5 区块）", x, y, w);
            g.drawString(font, state.zoneText[i], x + 8, y + 22, state.zoneSet[i] ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_MUTED, false);
        }
        int ay = top + 58 + 2 * 46;
        RadarGuiTheme.drawSectionLabel(g, font, "锚定 VS 实体（随船移动，5×5 区块及其上方）", x, ay, w);
        g.drawString(font, font.plainSubstrByWidth(state.anchorText, 220), x + 8, ay + 22,
                state.anchorShipId > 0L ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_MUTED, false);
        g.drawString(font, "你现在：" + state.hint, x, top + H - 34, state.inZone ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_AMBER, false);
        g.drawString(font, "玩家在任一区内才能召唤；锚定按钮用当前准星方向选船。", x, top + H - 22, RadarGuiTheme.C_MUTED, false);
    }

    private void renderSettings(GuiGraphics g) {
        int x = left + 8, w = W - 16;
        RadarGuiTheme.drawSectionLabel(g, font, "活动开关（存服务器，重启保留）", x, top + 44, w);
        int cy = top + 62 + 52;
        int vx = left + 16 + 96 + 3 * 40 + 24;
        g.drawString(font, "复活冷却", left + 16, cy + 4, RadarGuiTheme.C_TEXT, false);
        g.drawCenteredString(font, state.cooldownSec + " 秒", vx, cy + 4, RadarGuiTheme.C_ACCENT);
        g.drawString(font, "超距判定", left + 16, cy + 26, RadarGuiTheme.C_TEXT, false);
        g.drawCenteredString(font, state.leashBlocks + " 格", vx, cy + 26, RadarGuiTheme.C_ACCENT);
        int y = top + 62 + 128;
        for (String line : new String[]{
                "玩家离开自己的活动载具超过「超距判定」格数（或换维度）= 阵亡：载具回收，",
                "开始复活冷却，冷却后到召唤区再召唤。离线不判，上线再判。",
                state.backend.isEmpty() ? "蓝图：VMod 服务器蓝图（.vschem，含容器/弹药）。" : "§c" + state.backend}) {
            g.drawString(font, line, x, y, RadarGuiTheme.C_MUTED, false);
            y += 11;
        }
    }

    private void renderSummonSide(GuiGraphics g) {
        int rx = left + 266, rw = W - 274;
        RadarGuiTheme.drawSectionLabel(g, font, "状态", rx, top + 44, rw);
        int y = top + 62;
        int c = state.inZone ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_AMBER;
        g.drawString(font, font.plainSubstrByWidth(state.hint, rw), rx, y, c, false);
        y += 12;
        long cd = cooldownLeft();
        g.drawString(font, cd > 0L ? "冷却 " + ((cd + 999) / 1000) + " 秒" : "冷却 就绪", rx, y,
                cd > 0L ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_GREEN, false);
        y += 12;
        EventVehEntryView live = find(state.liveEntry);
        g.drawString(font, state.liveShipId > 0L ? "在场：" + font.plainSubstrByWidth(live == null ? "#" + state.liveShipId : live.name, rw - 30)
                : "在场：无", rx, y, RadarGuiTheme.C_TEXT, false);
        y += 12;
        if (!state.canUse) g.drawString(font, state.enabled ? "活动暂只对 OP 开放" : "活动未开启", rx, y, RadarGuiTheme.C_WARN, false);
        g.drawString(font, "载具出现在你面前，空间", rx, top + H - 111, RadarGuiTheme.C_MUTED, false);
        g.drawString(font, "不够会拒绝。离车超过", rx, top + H - 100, RadarGuiTheme.C_MUTED, false);
        g.drawString(font, state.leashBlocks + " 格即回收并冷却。", rx, top + H - 89, RadarGuiTheme.C_MUTED, false);
    }

    // ------------------------------------------------------------------ 输入

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (page != PAGE_ZONE && page != PAGE_SET && mx >= listX && mx < listX + listW - 6 && my >= listY + 2 && my < listY + listH) {
            int i = scroll + (int) ((my - listY - 2) / ROW);
            List<EventVehEntryView> rows = rows();
            if (i >= 0 && i < rows.size()) {
                selected = rows.get(i).id;
                if (nameBox != null) nameBox.setValue(rows.get(i).name);
                updateWidgets();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
            scroll = Math.max(0, scroll - (int) Math.signum(delta));
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (nameBox != null && nameBox.isFocused() && key != 256) return nameBox.keyPressed(key, scan, modifiers) || true;
        if (playerBox != null && playerBox.isFocused() && key != 256) return playerBox.keyPressed(key, scan, modifiers) || true;
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void tick() {
        super.tick();
        if (nameBox != null) nameBox.tick();
        if (playerBox != null) playerBox.tick();
        if (confirmTicks > 0 && --confirmTicks == 0) confirmKey = "";
        // 召唤/区域页每 2 s 刷新一次区内状态
        if ((page == PAGE_SUMMON || page == PAGE_ZONE) && ++refreshTicks >= 40) {
            refreshTicks = 0;
            send(EventVehAction.REQUEST_STATE, null, 0L, 0, "");
        }
        updateWidgets();
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ 工具

    private List<EventVehEntryView> rows() {
        if (page != PAGE_SUMMON || (state.isOp && admin)) return state.entries;
        List<EventVehEntryView> mine = new ArrayList<>();
        for (EventVehEntryView e : state.entries) if (e.mine) mine.add(e);
        return mine;
    }

    private EventVehEntryView find(UUID id) {
        if (id == null) return null;
        for (EventVehEntryView e : state.entries) if (e.id.equals(id)) return e;
        return null;
    }

    private long cooldownLeft() {
        return Math.max(0L, state.cooldownLeftMs - (System.currentTimeMillis() - stateAtMs));
    }

    /** 危险操作二次确认：3 秒内同一按钮点两次。 */
    private boolean confirm(String key) {
        if (key.equals(confirmKey) && confirmTicks > 0) {
            confirmKey = "";
            confirmTicks = 0;
            return true;
        }
        confirmKey = key;
        confirmTicks = 60;
        updateWidgets();
        return false;
    }

    private void toast(String msg) {
        if (minecraft != null && minecraft.player != null) minecraft.player.displayClientMessage(Component.literal(msg), true);
    }

    private static void send(EventVehAction a, UUID entry, long ship, int arg, String text) {
        EventVehNetwork.sendToServer(new EventVehActionPacket(a, entry, ship, arg, text));
    }
}
