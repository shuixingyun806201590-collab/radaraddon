package com.yourname.radaraddon.client.worldmap;

import com.mojang.math.Axis;
import net.minecraft.ChatFormatting;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import com.yourname.radaraddon.client.MiluHoldClient;
import com.yourname.radaraddon.client.RadioStockView;
import com.yourname.radaraddon.client.RadioNatoPick;
import com.yourname.radaraddon.client.RadioNetClient;
import com.yourname.radaraddon.client.RadioWheelChrome;
import com.yourname.radaraddon.network.MiluStrikeFirePacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RadioNetActionPacket;
import com.yourname.radaraddon.network.RadioNetChannel;
import com.yourname.radaraddon.network.RadioNetOpPacket;
import com.yourname.radaraddon.radionet.AirSupportClock;
import com.yourname.radaraddon.radionet.RadioCallSnap;
import com.yourname.radaraddon.radionet.RadioStationSnap;
import com.yourname.radaraddon.radionet.RadioMarkSnap;
import com.yourname.radaraddon.radionet.RadioNatoCatalog;
import com.yourname.radaraddon.radionet.RadioNatoType;
import com.yourname.radaraddon.radionet.RadioNetOps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/**
 * GPS/COP 右键多级兵牌菜单。顶层类，禁止塞进 Screen。
 */
public final class RadioNatoMenu {

    private static final int PANEL = 0xD6101316, LINE = 0x29FFFFFF, WHITE = 0xFFECEFF1;
    private static final int GRAY = 0xFF98A2AA, DIM = 0xFF5C666E, AMBER = 0xFFE8B85A;
    private static final int HOVER = 0x1DFFFFFF, EDGE = 0x84FFFFFF;
    private static final int HEAD = 18, GROUP = 48, TILE = 66;
    // Keep the protocol blueprint index separate from its presentation order.
    private static final int[] AIR_ORDER = {0, 1, 2, 4, 3, 5};
    private static final String[] MODELS = {"JH-17", "NOXES", "NOXES", "RSEJI", "JH-17", "CH-53"};
    private static final String[] ROLES = {"对地 AGM", "FOX2", "JDAM", "直升机", "集束 8×500kg", "运输"};
    private static final int MAX_ROWS = 32;

    private static final int ST_ROOT = 0;
    private static final int ST_AFF = 1;
    private static final int ST_CAT = 2;
    private static final int ST_TYPE = 3;
    private static final int ST_CALL_TO = 4;
    private static final int ST_CALL_MISSION = 5;
    private static final int ST_SUMMON = 6;
    /** RW-3：队友机打击的 12 点钟盘（12 = 北，中心 = 自动）。 */
    private static final int ST_DIAL = 7;
    private static final int DIAL_R = 58, DIAL_AUTO = 16, DIAL_OUT = DIAL_R + 16;

    private static final int K_AFF = 1;
    private static final int K_CAT = 2;
    private static final int K_TYPE = 3;
    private static final int K_CHANGE = 4;
    private static final int K_UNMARK = 5;
    private static final int K_FCR = 6;
    private static final int K_CIC = 7;
    private static final int K_BACK = 8;
    private static final int K_CANCEL = 9;
    private static final int K_MILU = 10;
    /** D7：在地图标记上"呼叫支援"→ 选同网站点 → 选任务。 */
    private static final int K_CALL = 11;
    private static final int K_CALL_TO = 12;
    private static final int K_CALL_MISSION = 13;
    /** PL-014 R6：空地上"召唤队友机"→ 选机型；标记上"队友机打击"；召唤表末尾"解散我的队友机"。 */
    private static final int K_LIFT=24;
    private static final int K_SUMMON = 14;
    private static final int K_SUMMON_TYPE = 15;
    private static final int K_ARMOR_DROP = 19;
    private static final int K_AIRDROP = 18;
    private static final int K_SUPPORT_STRIKE = 16;
    private static final int K_SUPPORT_DISMISS = 17;

    private static boolean open;
    private static int stage;
    private static int x;
    private static int y;
    /** Menu anchor stays fixed. Target and clock positions follow the projected mark. */
    private static int clickX, clickY, dialX, dialY;
    private static int targetX, targetY, barX, barY, selectedHour;
    private static String loadout = "";
    private static final int BAR_W = 222;
    private static final int[] CUTS = {44, 80, 120, 158, BAR_W - 2};
    private static final String[] CLOCK = {"N", "1", "2", "E", "4", "5", "S", "7", "8", "W", "10", "11"};
    private static final String[] BUTTONS = {"集束", "JDAM", "AUTO", "确认打击"};
    private static final Rect2i[] cells = new Rect2i[MAX_ROWS];
    private static int screenW, screenH, panelW, panelH, scrollMax;
    private static float scale;
    private static final Component[] counts = new Component[6];
    private static final String[] drops = new String[2];
    private static String airCount, dropCount;
    private static int stockRevision;
    private static double wx;
    private static double wy;
    private static double wz;
    private static BlockPos radio = BlockPos.ZERO;
    private static int markCode = -1;
    private static boolean mine;
    private static boolean patching;
    private static int scroll;
    private static String title = "";
    private static final String[] rowText = new String[MAX_ROWS];
    private static final int[] rowKind = new int[MAX_ROWS];
    private static final int[] rowArg = new int[MAX_ROWS];
    private static final byte[] rowFn = new byte[MAX_ROWS];
    private static int rowN;
    private static final BlockPos[] callTargets = new BlockPos[MAX_ROWS];
    private static BlockPos callTo = BlockPos.ZERO;

    private RadioNatoMenu() {}

    public static void openPlace(int px, int py, Vec3 hit, BlockPos station) {
        if (hit == null) return;
        arm(px, py, hit.x, hit.y, hit.z, station, -1, false);
        patching = false;
        goAff();
    }

    public static void openMark(int px, int py, RadioMarkSnap mark, BlockPos station) {
        if (mark == null) return;
        UUID self = null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) self = mc.player.getUUID();
        boolean own = self != null && mark.owner != null && self.equals(mark.owner);
        arm(px, py, mark.x, mark.y, mark.z, station, mark.code, own);
        patching = false;
        RadioNatoPick.aff = mark.affiliation;
        RadioNatoPick.fn = mark.function;
        RadioNatoType t = RadioNatoCatalog.byFn(mark.function);
        if (t != null) RadioNatoPick.cat = t.cat;
        goRoot();
    }

    public static boolean isOpen() {
        return open;
    }

    public static void close() {
        open = false;
        rowN = 0;
    }

    public static boolean click(double mx, double my, int button) {
        if (!open) return false;
        if (button != 0 && button != 1) return true;
        if (stage == ST_DIAL) {
            clickDial(mx, my, button);
            return true;
        }
        if (!inside(mx, my)) {
            close();
            return true;
        }
        int i = hit(mx, my);
        if (i >= 0 && !empty(i) && (button == 0 || rowKind[i] != K_SUPPORT_DISMISS))
            activate(rowKind[i], rowArg[i], rowFn[i]);
        return true;
    }

    private static boolean inside(double mx, double my) {
        return mx >= x && my >= y && mx < x + panelW * scale && my < y + panelH * scale;
    }

    private static int hit(double mx, double my) {
        int u = (int)Math.floor((mx - x) / scale), v = (int)Math.floor((my - y) / scale);
        for (int i = 0; i < rowN; i++) {
            if (cells[i] != null && cells[i].contains(u, v)) return i;
        }
        return -1;
    }

    public static boolean scroll(double mx, double my, double delta) {
        if (!open) return false;
        if (stage == ST_DIAL) return true;
        if (!inside(mx, my)) return false;
        if (scrollMax > 0) {
            scroll = Math.max(0, Math.min(scrollMax, scroll - (int)Math.signum(delta)));
            finishRows();
        }
        return true;
    }

    public static void frame(GuiGraphics g, Font font, int left, int top, int width, int height, String caption) {
        g.fill(left, top, left + width, top + height, PANEL);
        g.renderOutline(left, top, width, height, LINE);
        g.drawString(font, font.plainSubstrByWidth(caption, width - 12), left + 7, top + 4, WHITE, false);
    }

    private static void center(GuiGraphics g, Font f, String text, int x, int y, int color) {
        g.drawString(f, text, x - f.width(text) / 2, y - 4, color, false);
    }

    public static void draw(GuiGraphics g, Font font, int mouseX, int mouseY) {
        if (!open || g == null || font == null) return;
        if (stage == ST_DIAL) {
            positionDial();
            drawDial(g, font, mouseX, mouseY);
            return;
        }
        var window = Minecraft.getInstance().getWindow();
        if (screenW != window.getGuiScaledWidth() || screenH != window.getGuiScaledHeight()) finishRows();
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        frame(g, font, 0, 0, panelW, panelH, title);
        g.fill(1, HEAD - 1, panelW - 1, HEAD, LINE);
        if (stage == ST_SUMMON) {
            if (stockRevision != RadioStockView.revision()) syncStock();
            group(g, font, "AIR", airCount, HEAD, 68);
            group(g, font, "DROP", dropCount, HEAD + 68, 36);
            group(g, font, "CMD", "CH-53", HEAD + 104, 32);
            g.fill(1, HEAD + 67, panelW - 1, HEAD + 68, LINE);
            g.fill(1, HEAD + 103, panelW - 1, HEAD + 104, LINE);
        }
        int hover = hit(mouseX, mouseY);
        for (int i = 0; i < rowN; i++) {
            if (cells[i] != null) drawCell(g, font, i, hover == i);
        }
        g.pose().popPose();
    }

    private static void group(GuiGraphics g, Font f, String title, String count, int y, int h) {
        center(g, f, title, GROUP / 2, y + h / 2 - 6, WHITE);
        center(g, f, count, GROUP / 2, y + h / 2 + 6, GRAY);
    }

    private static void syncStock() {
        stockRevision = RadioStockView.revision();
        for (int i = 0; i < counts.length; i++) {
            String count = stock(i);
            var label = Component.literal(count);
            if (!empty(i) && !"–".equals(count)) label.withStyle(ChatFormatting.BOLD);
            counts[i] = label;
        }
        drops[0] = RadioStockView.infantry() + " 班";
        drops[1] = "N90M ×" + RadioStockView.armor() + " / IL-76 ×" + RadioStockView.transport();
        airCount = available(0, 6);
        dropCount = available(6, 8);
    }

    private static String stock(int i) {
        return switch (rowKind[i]) {
            case K_SUMMON_TYPE -> RadioStockView.aircraft(rowArg[i]);
            case K_AIRDROP -> RadioStockView.infantry();
            case K_ARMOR_DROP -> RadioStockView.armor();
            default -> "";
        };
    }

    private static boolean empty(int i) {
        return "0".equals(stock(i)) || rowKind[i] == K_ARMOR_DROP && "0".equals(RadioStockView.transport());
    }

    private static String available(int from, int end) {
        int n = 0;
        for (int i = from; i < end; i++) {
            if ("–".equals(stock(i))) return "– / " + (end - from);
            if (!empty(i)) n++;
        }
        return n + " / " + (end - from);
    }

    private static void drawCell(GuiGraphics g, Font f, int i, boolean hover) {
        Rect2i box = cells[i];
        int l = box.getX(), t = box.getY(), w = box.getWidth(), h = box.getHeight();
        int cx = l + w / 2, cy = t + h / 2, kind = rowKind[i], arg = rowArg[i];
        boolean disabled = empty(i), dismiss = kind == K_SUPPORT_DISMISS;
        int ink = disabled ? DIM : WHITE, sub = disabled ? DIM : GRAY;
        if ((stage == ST_SUMMON && kind != K_BACK) || (kind == K_CAT && (i & 1) == 1)
                || (kind == K_AFF && arg != RadioMarkSnap.AFF_HOSTILE))
            g.fill(l, t, l + 1, t + h, LINE);
        if (kind == K_CAT && i >= 2) g.fill(l, t, l + w, t + 1, LINE);
        if (kind == K_SUMMON || kind == K_MILU) g.fill(l, t + h - 1, l + w, t + h, LINE);
        if (!disabled && (hover || kind == K_TYPE && rowFn[i] == RadioNatoPick.fn && patching)) {
            g.fill(l, t, l + w, t + h, HOVER);
            g.renderOutline(l, t, w, h, dismiss ? 0xB3E05252 : EDGE);
        }
        switch (kind) {
            case K_SUMMON_TYPE -> {
                g.drawString(f, counts[i], l + 5, t + 4, ink, false);
                // Radio dispatch consumes a roster slot. There is no additional voucher debit.
                g.drawString(f, "0券", l + w - 5 - f.width("0券"), t + 4, disabled ? DIM : AMBER, false);
                RadioWheelChrome.aircraft(g, cx, t + 27, arg, ink);
                center(g, f, rowText[i], cx, t + 47, ink);
                center(g, f, ROLES[arg], cx, t + 59, sub);
            }
            case K_AIRDROP, K_ARMOR_DROP -> {
                center(g, f, rowText[i], cx, cy - 6, ink);
                center(g, f, drops[kind == K_AIRDROP ? 0 : 1], cx, cy + 6, disabled ? DIM : AMBER);
            }
            case K_LIFT, K_SUPPORT_DISMISS -> center(g, f, rowText[i], cx, cy, dismiss && !hover ? GRAY : WHITE);
            case K_AFF -> {
                RadioNatoSymbology.drawFrame(g, cx, t + 17, (byte)arg, 11);
                center(g, f, rowText[i], cx, t + 39, WHITE);
            }
            case K_TYPE -> {
                RadioNatoSymbology.drawSymbol(g, f, l + 15, cy, RadioNatoPick.aff, rowFn[i], "", "", 9);
                g.drawString(f, f.plainSubstrByWidth(rowText[i], w - 77), l + 32, cy - 4, WHITE, false);
                String code = RadioMarkSnap.shortCode(rowFn[i]);
                for (int j = 0; j < code.length(); j++)
                    center(g, f, code.substring(j, j + 1), l + w - 4 - (code.length() - j) * 7, cy, GRAY);
            }
            default -> {
                String text = kind == K_MILU ? "开始打击 · " + RadioStockView.quote() : rowText[i];
                int color = kind == K_CANCEL || kind == K_BACK ? GRAY : WHITE;
                g.drawString(f, f.plainSubstrByWidth(text, w - 12), l + 6, cy - 4, color, false);
                if (kind == K_SUMMON) g.drawString(f, "AIR >", l + w - f.width("AIR >") - 7, cy - 4, GRAY, false);
            }
        }
    }

    private static void arm(int px, int py, double hx, double hy, double hz, BlockPos station,
                             int code, boolean own) {
        open = true;
        targetX = px;
        targetY = py;
        clickX = px;
        clickY = py;
        wx = hx;
        wy = hy;
        wz = hz;
        markCode = code;
        mine = own;
        scroll = 0;
        if (station != null && !BlockPos.ZERO.equals(station)) {
            radio = station.immutable();
        } else {
            radio = RadioNetClient.radio == null ? BlockPos.ZERO : RadioNetClient.radio.immutable();
        }
    }

    private static void goRoot() {
        stage = ST_ROOT;
        title = markCode > 0 ? ("标记 " + String.format("%02d", markCode)) : "兵牌";
        clearRows();
        if (MiluHoldClient.holding()) add("开始打击", K_MILU, 0);
        if (mine) {
            add("更改标识", K_CHANGE, 0);
            add("删除标识", K_UNMARK, 0);
        }
        if (markCode > 0 && RadioNetClient.iff() > 0 && !otherStations().isEmpty()) add("呼叫支援…", K_CALL, 0);
        if (markCode > 0 && RadioNetClient.iff() > 0) add("队友机打击…", K_SUPPORT_STRIKE, 0);
        add("送机载火控", K_FCR, 0);
        add("送射击计算机", K_CIC, 0);
        add("取消", K_CANCEL, 0);
        finishRows();
    }

    private static void goAff() {
        stage = ST_AFF;
        title = patching ? "更改 · 敌友" : "放置 · 敌友";
        clearRows();
        if (!patching && markCode <= 0 && RadioNetClient.iff() > 0) add("召唤队友机 / 空投…", K_SUMMON, 0);
        if (MiluHoldClient.holding() && !patching) add("开始打击", K_MILU, 0);
        add("敌军", K_AFF, RadioMarkSnap.AFF_HOSTILE);
        add("友军", K_AFF, RadioMarkSnap.AFF_FRIEND);
        add("中立", K_AFF, RadioMarkSnap.AFF_NEUTRAL);
        add("未知", K_AFF, RadioMarkSnap.AFF_UNKNOWN);
        add("返回", K_BACK, 0);
        finishRows();
    }

    private static void goCat() {
        stage = ST_CAT;
        title = RadioNatoPick.affZh() + " · 大类";
        clearRows();
        for (byte cat : RadioNatoCatalog.cats()) {
            add(RadioNatoCatalog.catZh(cat), K_CAT, cat);
        }
        add("返回", K_BACK, 0);
        finishRows();
    }

    private static void goType() {
        stage = ST_TYPE;
        title = RadioNatoPick.affZh() + " · " + RadioNatoCatalog.catZh(RadioNatoPick.cat);
        clearRows();
        List<RadioNatoType> types = RadioNatoCatalog.ofCat(RadioNatoPick.cat);
        for (RadioNatoType t : types) {
            if (rowN >= MAX_ROWS - 1) break;
            addType(t.zh, t.fn);
        }
        add("返回", K_BACK, 0);
        finishRows();
    }

    private static List<RadioStationSnap> otherStations() {
        List<RadioStationSnap> out = new java.util.ArrayList<>();
        for (RadioStationSnap s : RadioNetClient.stations) {
            if (s == null || s.pos == null || s.pos.equals(radio)) continue;
            if (RadioNetClient.self != null && s.pos.equals(RadioNetClient.self.pos)) continue;
            out.add(s);
        }
        return out;
    }

    private static void goCallTo() {
        stage = ST_CALL_TO;
        title = "呼叫 " + String.format("%02d", markCode) + " · 发给";
        clearRows();
        for (RadioStationSnap s : otherStations()) {
            if (rowN >= MAX_ROWS - 1) break;
            callTargets[rowN] = s.pos;
            add(s.label(), K_CALL_TO, rowN);
        }
        add("返回", K_BACK, 0);
        finishRows();
    }

    private static void goCallMission() {
        stage = ST_CALL_MISSION;
        title = "呼叫 " + String.format("%02d", markCode) + " · 任务";
        clearRows();
        add("火力支援", K_CALL_MISSION, RadioCallSnap.FIRE);
        add("空中支援", K_CALL_MISSION, RadioCallSnap.AIR);
        add("发现敌方", K_CALL_MISSION, RadioCallSnap.SPOT);
        add("返回", K_BACK, 0);
        finishRows();
    }

    private static void goSummon() {
        stage = ST_SUMMON;
        title = "航空支援";
        clearRows();
        for (int id : AIR_ORDER) add(MODELS[id], K_SUMMON_TYPE, id);
        add("伞兵空投", K_AIRDROP, 0);
        add("重装空投", K_ARMOR_DROP, 0);
        add("附近降落", K_LIFT, 0);
        add("在此降落", K_LIFT, 1);
        add("交还区域指挥", K_LIFT, 4);
        add("解散我的队友机", K_SUPPORT_DISMISS, 0);
        syncStock();
        add("返回", K_BACK, 0);
        finishRows();
    }

    static void projectTarget(int code, int px, int py) {
        if (open && markCode > 0 && markCode == code) {
            targetX = px;
            targetY = py;
        }
    }

    private static void goDial() {
        stage = ST_DIAL;
        selectedHour = AirSupportClock.AUTO;
        loadout = "";
        positionDial();
    }

    private static void positionDial() {
        var window = Minecraft.getInstance().getWindow();
        int sw = window.getGuiScaledWidth(), sh = window.getGuiScaledHeight();
        int margin = DIAL_OUT + 3;
        dialX = Math.max(margin, Math.min(sw - margin, targetX));
        dialY = Math.max(margin, Math.min(sh - margin - 29, targetY));
        barX = Math.max(3, Math.min(sw - BAR_W - 3, dialX - BAR_W / 2));
        barY = dialY + DIAL_OUT + 4;
    }

    private static int toolbar(double mx, double my) {
        if (my < barY + 2 || my >= barY + 22) return -1;
        for (int i = 0; i < BUTTONS.length; i++)
            if (mx >= barX + CUTS[i] && mx < barX + CUTS[i + 1]) return i;
        return -1;
    }

    private static void clickDial(double mx, double my, int button) {
        if (button == 1) {
            goRoot();
            return;
        }
        switch (toolbar(mx, my)) {
            case 0 -> loadout = AirSupportClock.CLUSTER.equals(loadout) ? "" : AirSupportClock.CLUSTER;
            case 1 -> loadout = AirSupportClock.JDAM.equals(loadout) ? "" : AirSupportClock.JDAM;
            case 2 -> selectedHour = AirSupportClock.AUTO;
            case 3 -> {
                if (markCode > 0) RadioNetChannel.sendToServer(
                        RadioNetOpPacket.supportStrike(radio, markCode, selectedHour, loadout));
                close();
            }
            default -> {
                if (mx >= barX && mx < barX + BAR_W && my >= barY && my < barY + 24) return;
                int hour = AirSupportClock.hourAt(mx, my, dialX, dialY, DIAL_AUTO, DIAL_OUT);
                if (hour == AirSupportClock.OUTSIDE) goRoot();
                else selectedHour = hour;
            }
        }
    }

    private static void drawDial(GuiGraphics g, Font f, int mx, int my) {
        int hover = AirSupportClock.hourAt(mx, my, dialX, dialY, DIAL_AUTO, DIAL_OUT);
        int hour = hover == AirSupportClock.OUTSIDE ? selectedHour : hover;
        RadioWheelChrome.annulus(g, dialX, dialY, 0, DIAL_OUT, PANEL);
        RadioWheelChrome.ring(g, dialX, dialY, DIAL_R, 1, EDGE);
        for (int i = 1; i <= 12; i++) {
            double angle = AirSupportClock.screenAngle(i);
            var pose = g.pose();
            pose.pushPose();
            pose.translate(dialX, dialY, 0);
            pose.mulPose(Axis.ZP.rotation((float)angle));
            g.fill(DIAL_R - (i % 3 == 0 ? 8 : 5), 0, DIAL_R, 1, i == hour ? AMBER : WHITE);
            pose.popPose();
        }
        if (hour > 0) drawRun(g, hour);
        RadioWheelChrome.annulus(g, dialX, dialY, 0, DIAL_AUTO, hover == 0 ? HOVER : 0x80101316);
        RadioWheelChrome.ring(g, dialX, dialY, DIAL_AUTO, 1, hour == 0 ? AMBER : EDGE);
        g.flush();
        center(g, f, "AUTO", dialX, dialY, hour == 0 ? AMBER : WHITE);
        for (int i = 1; i <= 12; i++) {
            double angle = AirSupportClock.screenAngle(i);
            int dx = (int)Math.round(Math.cos(angle) * (DIAL_R + 9));
            int dy = (int)Math.round(Math.sin(angle) * (DIAL_R + 9));
            String label = CLOCK[i % 12];
            center(g, f, label, dialX + dx, dialY + dy, i == hour ? AMBER : i % 3 == 0 ? WHITE : GRAY);
        }
        g.fill(barX, barY, barX + BAR_W, barY + 24, PANEL);
        g.renderOutline(barX, barY, BAR_W, 24, LINE);
        center(g, f, hour > 0 ? AirSupportClock.bearing(hour) + "°" : "AUTO", barX + 22, barY + 12, AMBER);
        int hot = toolbar(mx, my);
        for (int i = 0; i < BUTTONS.length; i++) {
            int l = barX + CUTS[i], w = CUTS[i + 1] - CUTS[i];
            boolean active = i == 0 && AirSupportClock.CLUSTER.equals(loadout)
                    || i == 1 && AirSupportClock.JDAM.equals(loadout) || i == 2 && selectedHour == 0;
            if (i == hot || active) g.fill(l, barY + 2, l + w, barY + 22, HOVER);
            g.renderOutline(l, barY + 2, w, 20, i == 3 ? AMBER : i == hot || active ? EDGE : LINE);
            center(g, f, BUTTONS[i], l + w / 2, barY + 12, active || i == 3 ? AMBER : WHITE);
        }
    }

    private static void drawRun(GuiGraphics g, int hour) {
        var pose = g.pose();
        pose.pushPose();
        // The clock may move in from the edge. The ground track stays on the actual mark.
        pose.translate(targetX, targetY, 0);
        pose.mulPose(Axis.ZP.rotation((float)AirSupportClock.screenAngle(hour)));
        if (AirSupportClock.JDAM.equals(loadout)) {
            RadioWheelChrome.annulus(g, 0, 0, 0, 25, 0x47E05252);
            RadioWheelChrome.ring(g, 0, 0, 25, 1, 0xB3E05252);
        } else if (AirSupportClock.CLUSTER.equals(loadout)) {
            g.fill(-37, -8, 37, 8, 0x47E05252);
            g.renderOutline(-37, -8, 74, 16, 0xB3E05252);
        }
        for (int d = 22; d < 118; d += 8) {
            if (d < 58 || d > 76) {
                g.fill(d, 0, d + 4, 1, AMBER);
                g.fill(-d - 4, 0, -d, 1, 0x80FFFFFF);
            }
        }
        for (int i = 0; i < 6; i++) g.fill(19 + i, -i, 20 + i, i + 1, AMBER);
        pose.translate(46, 0, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(-90));
        pose.scale(.72f, .72f, 1);
        RadioWheelChrome.aircraft(g, 0, 0, 0, WHITE);
        pose.popPose();
    }

    private static void activate(int kind, int arg, byte fn) {
        switch (kind) {
            case K_SUMMON -> goSummon();
            case K_LIFT -> {
                RadioNetChannel.sendToServer(RadioNetOpPacket.lift(arg,wx,wz));
                close();
            }
            case K_SUMMON_TYPE -> {
                RadioNetChannel.sendToServer(RadioNetOpPacket.summon(radio, arg, wx, wy, wz));
                close();
            }
            case K_AIRDROP, K_ARMOR_DROP -> {
                RadioNetChannel.sendToServer(RadioNetOpPacket.airdrop(radio,
                        kind == K_ARMOR_DROP ? 0 : com.yourname.radaraddon.radionet.AirdropCatalog.SEATS, wx, wy, wz));
                close();
            }
            case K_SUPPORT_STRIKE -> {
                if (markCode > 0) goDial();
                else close();
            }
            case K_SUPPORT_DISMISS -> {
                RadioNetChannel.sendToServer(RadioNetOpPacket.supportDismiss());
                close();
            }
            case K_CALL -> goCallTo();
            case K_CALL_TO -> {
                callTo = arg >= 0 && arg < MAX_ROWS && callTargets[arg] != null ? callTargets[arg] : BlockPos.ZERO;
                goCallMission();
            }
            case K_CALL_MISSION -> {
                if (!BlockPos.ZERO.equals(callTo) && markCode > 0) {
                    RadioNetChannel.sendToServer(RadioNetOpPacket.callMarks(radio, callTo, arg, new int[]{markCode}));
                }
                close();
            }
            case K_CHANGE -> {
                patching = true;
                goAff();
            }
            case K_UNMARK -> {
                RadarAddonNetwork.sendToServer(RadioNetActionPacket.unmark(radio, markCode));
                close();
            }
            case K_FCR -> {
                RadarAddonNetwork.sendToServer(RadioNetActionPacket.handoff(radio, RadioNetOps.DEST_FCR, wx, wy, wz));
                close();
            }
            case K_CIC -> {
                RadarAddonNetwork.sendToServer(RadioNetActionPacket.handoff(radio, RadioNetOps.DEST_CIC, wx, wy, wz));
                close();
            }
            case K_MILU -> {
                RadarAddonNetwork.sendToServer(MiluStrikeFirePacket.fire(radio, wx, wy, wz));
                close();
            }
            case K_CANCEL -> close();
            case K_BACK -> {
                if (stage == ST_TYPE) goCat();
                else if (stage == ST_CAT) goAff();
                else if (stage == ST_CALL_MISSION) goCallTo();
                else if (stage == ST_SUMMON) goAff();
                else if (stage == ST_CALL_TO) goRoot();
                else if (stage == ST_AFF && markCode > 0) goRoot();
                else close();
            }
            case K_AFF -> {
                RadioNatoPick.aff = (byte) arg;
                goCat();
            }
            case K_CAT -> {
                RadioNatoPick.cat = (byte) arg;
                List<RadioNatoType> types = RadioNatoCatalog.ofCat((byte) arg);
                if (!types.isEmpty()) RadioNatoPick.fn = types.get(0).fn;
                goType();
            }
            case K_TYPE -> {
                RadioNatoPick.fn = fn;
                RadioNatoPick.cat = RadioNatoCatalog.byFn(fn) == null
                        ? RadioNatoPick.cat : RadioNatoCatalog.byFn(fn).cat;
                int meta = RadioNatoPick.meta(RadioMarkSnap.SRC_WALKIE);
                if (patching && markCode > 0) {
                    RadarAddonNetwork.sendToServer(RadioNetActionPacket.patch(radio, markCode, meta));
                } else {
                    RadioNatoPalette.place(radio, new Vec3(wx, wy, wz));
                }
                close();
            }
            default -> close();
        }
    }

    private static void clearRows() {
        rowN = 0;
        scroll = 0;
    }

    private static void add(String text, int kind, int arg) {
        if (rowN >= MAX_ROWS) return;
        rowText[rowN] = text;
        rowKind[rowN] = kind;
        rowArg[rowN] = arg;
        rowFn[rowN] = 0;
        rowN++;
    }

    private static void addType(String text, byte fn) {
        if (rowN >= MAX_ROWS) return;
        rowText[rowN] = text;
        rowKind[rowN] = K_TYPE;
        rowArg[rowN] = fn & 0xFF;
        rowFn[rowN] = fn;
        rowN++;
    }

    // Cell bounds are in panel space. Render, hover and click all use the same rectangles.
    private static void finishRows() {
        var window = Minecraft.getInstance().getWindow();
        screenW = window.getGuiScaledWidth();
        screenH = window.getGuiScaledHeight();
        java.util.Arrays.fill(cells, null);
        scrollMax = 0;
        panelW = 202;
        int n = rowN - 1;
        switch (stage) {
            case ST_AFF -> {
                panelW = 226;
                int top = HEAD + (n - 4) * 20;
                for (int i = 0; i < n - 4; i++) cells[i] = new Rect2i(1, HEAD + 20 * i, 224, 20);
                for (int j = 0; j < 4; j++) cells[n - 4 + j] = new Rect2i(1 + 56 * j, top, 56, 48);
                panelH = top + 49;
            }
            case ST_CAT -> {
                for (int i = 0; i < n; i++) cells[i] = new Rect2i(1 + (i % 2) * 100, HEAD + i / 2 * 18, 100, 18);
                panelH = HEAD + (n + 1) / 2 * 18 + 1;
            }
            case ST_SUMMON -> {
                panelW = GROUP + 6 * TILE + 1;
                for (int i = 0; i < 6; i++) cells[i] = new Rect2i(GROUP + TILE * i, HEAD, TILE, 67);
                for (int j = 0; j < 2; j++) cells[6 + j] = new Rect2i(GROUP + 3 * TILE * j, HEAD + 68, 3 * TILE, 35);
                for (int j = 0; j < 3; j++) cells[8 + j] = new Rect2i(GROUP + 84 * j, HEAD + 104, 84, 32);
                cells[11] = new Rect2i(panelW - 109, HEAD + 104, 108, 32);
                panelH = HEAD + 137;
            }
            default -> {
                int h = stage == ST_TYPE ? 23 : 18;
                int count = stage == ST_TYPE ? n : rowN;
                int visible = Math.min(count, Math.max(1, (screenH - HEAD - 10) / h));
                scrollMax = count - visible;
                scroll = Math.min(scroll, scrollMax);
                for (int i = 0; i < visible; i++) cells[i + scroll] = new Rect2i(1, HEAD + i * h, panelW - 2, h);
                panelH = HEAD + visible * h + 1;
            }
        }
        if (stage == ST_AFF || stage == ST_CAT || stage == ST_TYPE || stage == ST_SUMMON)
            cells[n] = new Rect2i(panelW - 38, 1, 37, HEAD - 2);
        scale = Math.min(1f, Math.min((screenW - 8f) / panelW, (screenH - 8f) / panelH));
        x = Math.max(4, Math.min(clickX, screenW - 4 - (int)Math.ceil(panelW * scale)));
        y = Math.max(4, Math.min(clickY, screenH - 4 - (int)Math.ceil(panelH * scale)));
    }
}
