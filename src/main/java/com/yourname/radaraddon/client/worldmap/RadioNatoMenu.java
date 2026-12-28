package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.client.GuiShaderSafeMesh;
import com.yourname.radaraddon.client.MiluHoldClient;
import com.yourname.radaraddon.client.RadioStockView;
import com.yourname.radaraddon.client.RadioNatoPick;
import com.yourname.radaraddon.client.RadioNetClient;
import com.yourname.radaraddon.client.RadioWheelChrome;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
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

    private static final int W = 196;
    private static final int ROW = 16;
    private static final int HEAD = 16;
    private static final int PAD = 4;
    private static final int MAX_VIS = 14;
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
    private static final int DIAL_R = 58, DIAL_AUTO = 14, DIAL_OUT = DIAL_R + 16;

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
    /** 右键点下的位置（标记在屏幕上的位置），钟盘以它为中心。 */
    private static int clickX, clickY, dialX, dialY;
    private static int visH;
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
            int hour = AirSupportClock.hourAt(mx, my, dialX, dialY, DIAL_AUTO, DIAL_OUT);
            if (button == 1 || hour == AirSupportClock.OUTSIDE) {
                goRoot();
                return true;
            }
            if (markCode > 0) RadioNetChannel.sendToServer(RadioNetOpPacket.supportStrike(radio, markCode, hour));
            close();
            return true;
        }
        int h = HEAD + visH + PAD;
        boolean inside = mx >= x && my >= y && mx <= x + W && my <= y + h;
        if (!inside) {
            close();
            return true;
        }
        int row = (int) ((my - y - HEAD) / ROW);
        if (row < 0 || row >= visibleCount()) return true;
        int idx = scroll + row;
        if (idx < 0 || idx >= rowN) return true;
        activate(rowKind[idx], rowArg[idx], rowFn[idx]);
        return true;
    }

    public static boolean scroll(double mx, double my, double delta) {
        if (!open) return false;
        if (stage == ST_DIAL) return true;
        int h = HEAD + visH + PAD;
        if (mx < x || my < y || mx > x + W || my > y + h) return false;
        int max = Math.max(0, rowN - MAX_VIS);
        scroll = (int) Math.max(0, Math.min(max, scroll - delta));
        return true;
    }

    public static void frame(GuiGraphics g, Font font, int left, int top, int width, int height, String caption) {
        g.fill(left,top,left+width,top+height,0xff091310);
        g.renderOutline(left,top,width,height,0xff30453d);
        g.fill(left,top,left+2,top+height,0xff79f49f);
        g.drawString(font,font.plainSubstrByWidth(caption,width-12),left+8,top+4,0xff79f49f,false);
    }

    public static void draw(GuiGraphics g, Font font, int mouseX, int mouseY) {
        if (!open || g == null || font == null) return;
        if (stage == ST_DIAL) {
            drawDial(g, font, mouseX, mouseY);
            return;
        }
        int vis = visibleCount();
        visH = vis * ROW;
        int h = HEAD + visH + PAD;
        clamp(Minecraft.getInstance());
        frame(g,font,x,y,W,h,title);
        for (int i = 0; i < vis; i++) {
            int idx = scroll + i;
            int ry = y + HEAD + i * ROW;
            boolean hi = mouseX >= x && mouseX <= x + W && mouseY >= ry && mouseY < ry + ROW;
            if (hi) g.fill(x + 3, ry, x + W, ry + ROW, 0x88C87818);
            int kind = rowKind[idx];
            int col = (kind == K_CANCEL || kind == K_BACK)
                    ? RadarWorkstationUi.MIL_MUTED
                    : (hi ? RadarWorkstationUi.MIL_AMBER : RadarWorkstationUi.MIL_TEXT);
            if (kind == K_UNMARK) col = hi ? 0xFFFF8060 : 0xFFE07050;
            if (kind == K_MILU) col = hi ? 0xFFFFD060 : 0xFFE8C14A;
            int tx = x + 8;
            if (kind == K_AFF || kind == K_TYPE) {
                byte aff = kind == K_AFF ? (byte) rowArg[idx] : RadioNatoPick.aff;
                byte fn = kind == K_TYPE ? rowFn[idx] : RadioNatoPick.fn;
                RadioNatoSymbology.drawSymbol(g, font, x + 14, ry + 8, aff, fn, "", null, 7);
                tx = x + 26;
            }
            String label = switch (kind) {
                case K_SUMMON_TYPE -> RadioStockView.flightLabel(rowArg[idx]);
                case K_AIRDROP -> "伞兵空投 · 可用步兵 " + RadioStockView.infantry() + " 班";
                case K_ARMOR_DROP -> RadioStockView.armorLabel();
                case K_MILU -> "开始打击 · " + RadioStockView.quote();
                default -> rowText[idx];
            };
            g.drawString(font, font.plainSubstrByWidth(label, W - (tx - x) - 6), tx, ry + 4, col, false);
        }
    }

    private static void arm(int px, int py, double hx, double hy, double hz, BlockPos station,
                             int code, boolean own) {
        open = true;
        x = px;
        y = py;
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
        clamp(Minecraft.getInstance());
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
        if (markCode > 0 && RadioNetClient.iff() > 0) add("队友机打击…（选进入方向）", K_SUPPORT_STRIKE, 0);
        add("送机载火控", K_FCR, 0);
        add("送射击计算机", K_CIC, 0);
        add("取消", K_CANCEL, 0);
        finishRows();
    }

    private static void goAff() {
        stage = ST_AFF;
        title = patching ? "更改 · 敌友" : "放置 · 敌友";
        clearRows();
        if (MiluHoldClient.holding() && !patching) add("开始打击", K_MILU, 0);
        if (!patching && markCode <= 0 && RadioNetClient.iff() > 0) add("召唤队友机…", K_SUMMON, 0);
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
        title = "航空支援 · 基地可用库存";
        clearRows();
        List<String> labels = com.yourname.radaraddon.radionet.AirSupportCatalog.LABELS;
        for (int i = 0; i < labels.size(); i++) add(labels.get(i), K_SUMMON_TYPE, i);
        add("伞兵空投", K_AIRDROP, 0);
        add("N90M 空投", K_ARMOR_DROP, 0);
        add("CH-53 · 在我附近降落",K_LIFT,0);
        add("CH-53 · 在此降落",K_LIFT,1);
        add("CH-53 · 交还区域指挥",K_LIFT,4);
        add("解散我的队友机", K_SUPPORT_DISMISS, 0);
        add("返回", K_BACK, 0);
        finishRows();
    }

    /** RW-3：钟盘以标记在屏幕上的位置为中心（贴边时往里挪，保证整盘可见）。 */
    private static void goDial() {
        stage = ST_DIAL;
        title = "队友机打击 " + String.format("%02d", markCode) + " · 选进入方向";
        Minecraft mc = Minecraft.getInstance();
        int sw = mc.getWindow().getGuiScaledWidth(), sh = mc.getWindow().getGuiScaledHeight(), m = DIAL_OUT + 16;
        dialX = Math.max(m, Math.min(sw - m, clickX));
        dialY = Math.max(m, Math.min(sh - m, clickY));
    }

    /** 12 点钟盘：12 在上（北）；悬停的钟点画出"指针"——从那一侧指向标记的进入航线；中心"自动"。 */
    private static void drawDial(GuiGraphics g, Font font, int mx, int my) {
        int cx = dialX, cy = dialY;
        int hover = AirSupportClock.hourAt(mx, my, cx, cy, DIAL_AUTO, DIAL_OUT);
        RadioWheelChrome.annulus(g, cx, cy, 0, DIAL_OUT, 0xC0101418);
        RadioWheelChrome.ring(g, cx, cy, DIAL_R, 1.4f, 0xCCE8C14A);
        RadioWheelChrome.ring(g, cx, cy, DIAL_AUTO, 1.2f, hover == AirSupportClock.AUTO ? 0xFFFFFFFF : 0x88FFFFFF);
        for (int h = 1; h <= 12; h++) {
            RadioWheelChrome.spoke(g, cx, cy, DIAL_R - (h % 3 == 0 ? 8 : 4), DIAL_R, AirSupportClock.screenAngle(h), 0xAAFFFFFF);
        }
        if (hover >= 1) {
            double a = AirSupportClock.screenAngle(hover);
            RadioWheelChrome.wedge(g, cx, cy, DIAL_AUTO + 2, DIAL_OUT, a - Math.PI / 12, a + Math.PI / 12, 0x55C87818);
            RadioWheelChrome.spoke(g, cx, cy, DIAL_AUTO + 3, DIAL_R + 12, a, 0xFFFF6040);
            float px = cx + (float) Math.cos(a) * (DIAL_AUTO + 4), py = cy + (float) Math.sin(a) * (DIAL_AUTO + 4);
            RadioWheelChrome.spoke(g, px, py, 0, 9, a + 0.45, 0xFFFF6040);
            RadioWheelChrome.spoke(g, px, py, 0, 9, a - 0.45, 0xFFFF6040);
        }
        GuiShaderSafeMesh.restoreAfterGuiMesh();
        g.flush();
        for (int h = 1; h <= 12; h++) {
            double a = AirSupportClock.screenAngle(h);
            int lx = cx + (int) Math.round(Math.cos(a) * (DIAL_R - 16)), ly = cy + (int) Math.round(Math.sin(a) * (DIAL_R - 16));
            int col = h == hover ? RadarWorkstationUi.MIL_AMBER : (h == 12 ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_TEXT);
            g.drawCenteredString(font, h == 12 ? "12北" : String.valueOf(h), lx, ly - 4, col);
        }
        g.drawCenteredString(font, "自动", cx, cy - 4, hover == AirSupportClock.AUTO ? 0xFFFFFFFF : RadarWorkstationUi.MIL_MUTED);
        g.drawCenteredString(font, title, cx, cy - DIAL_OUT - 12, RadarWorkstationUi.MIL_PHOS);
        String hint = hover >= 1 ? "从 " + AirSupportClock.hourZh(hover) + " 进入 · 左键确定"
                : hover == AirSupportClock.AUTO ? "自动选方向 · 左键确定" : "右键 / 点盘外 = 返回";
        g.drawCenteredString(font, hint, cx, cy + DIAL_OUT + 4, hover == AirSupportClock.OUTSIDE ? RadarWorkstationUi.MIL_MUTED : RadarWorkstationUi.MIL_AMBER);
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

    private static void finishRows() {
        visH = visibleCount() * ROW;
        clamp(Minecraft.getInstance());
    }

    private static int visibleCount() {
        return Math.min(MAX_VIS, Math.max(1, rowN));
    }

    private static void clamp(Minecraft mc) {
        if (mc == null) return;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int h = HEAD + visibleCount() * ROW + PAD;
        if (x + W > sw - 4) x = Math.max(4, sw - W - 4);
        if (y + h > sh - 4) y = Math.max(4, sh - h - 4);
        if (x < 4) x = 4;
        if (y < 4) y = 4;
    }
}
