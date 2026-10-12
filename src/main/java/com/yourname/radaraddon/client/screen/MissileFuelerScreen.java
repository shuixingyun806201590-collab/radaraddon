package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.menu.MissileFuelerMenu;
import com.yourname.radaraddon.munition.MunitionLoad;
import com.yourname.radaraddon.network.MissileFuelerActionPacket;
import com.yourname.radaraddon.network.MissileFuelerCell;
import com.yourname.radaraddon.network.MissileFuelerSyncPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.ordnance.OrdinanceBuild;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;

import java.util.ArrayList;
import java.util.List;

/**
 * 注油台：顶上仪表、中间 8 个弹位、底下选中那发。滑入滑出用上一拍和这一拍，没有内部类。
 */
public class MissileFuelerScreen extends AbstractContainerScreen<MissileFuelerMenu> {

    public static final int PANEL_W = 400;
    public static final int PANEL_H = 236;
    private static final int SLIDE_MS = 280;
    private static final int BAYS = 8;

    private List<MissileFuelerCell> cells = new ArrayList<>();
    private int energy;
    private int energyCap = 1;
    private int fluid;
    private int fluidCap = 1;
    private String fluidName = "";
    private boolean powered;
    private int rateMilli;
    private int rateCapMilli = 167;
    private int etaTicks = -2;
    private int etaAllTicks = -2;
    private boolean walkLapped;
    private boolean ballistic;
    private int selected;

    private final long[] snapPos = new long[BAYS];
    private final byte[] snapKind = new byte[BAYS];
    private final int[] snapFuel = new int[BAYS];
    private final int[] snapTgt = new int[BAYS];
    private int snapCount;
    private boolean sliding;
    private long slideStart;
    private int leaveFuel;
    private int leaveTgt;
    private byte leaveKind;

    private final float[] bar = new float[BAYS];
    private final long[] barKey = new long[BAYS];

    public MissileFuelerScreen(MissileFuelerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = PANEL_W;
        this.imageHeight = PANEL_H;
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    public void onSync(MissileFuelerSyncPacket pkt) {
        if (pkt == null || !pkt.pos.equals(menu.fuelerPos())) return;
        this.energy = pkt.energy;
        this.energyCap = Math.max(1, pkt.energyCap);
        this.fluid = pkt.fluid;
        this.fluidCap = Math.max(1, pkt.fluidCap);
        this.fluidName = pkt.fluidName != null ? pkt.fluidName : "";
        this.powered = pkt.powered;
        this.rateMilli = pkt.rateMilli;
        this.rateCapMilli = Math.max(1, pkt.rateCapMilli);
        this.etaTicks = pkt.etaTicks;
        this.etaAllTicks = pkt.etaAllTicks;
        this.walkLapped = pkt.walkLapped;
        long keep = 0L;
        if (selected >= 0 && selected < cells.size() && cells.get(selected).pos() != null) {
            keep = cells.get(selected).pos().asLong();
        }
        boolean modeChanged = pkt.ballistic != this.ballistic;
        this.ballistic = pkt.ballistic;
        boolean roll = !modeChanged && snapCount == BAYS && pkt.cells.size() == BAYS
                && pkt.cells.get(0).pos() != null
                && pkt.cells.get(0).pos().asLong() == snapPos[1]
                && pkt.cells.get(0).pos().asLong() != snapPos[0];
        if (modeChanged) {
            sliding = false;
        } else if (roll) {
            sliding = true;
            slideStart = System.currentTimeMillis();
            leaveFuel = snapFuel[0];
            leaveTgt = snapTgt[0];
            leaveKind = snapKind[0];
        }
        this.cells = new ArrayList<>(pkt.cells);
        snapCount = Math.min(BAYS, cells.size());
        for (int i = 0; i < snapCount; i++) {
            MissileFuelerCell c = cells.get(i);
            snapPos[i] = c.pos() == null ? 0L : c.pos().asLong();
            snapKind[i] = c.kind();
            snapFuel[i] = c.fuelPct() & 0xFF;
            snapTgt[i] = c.targetPct() & 0xFF;
        }
        int next = 0;
        for (int i = 0; i < cells.size(); i++) {
            if (cells.get(i).filling()) next = i;
        }
        if (keep != 0L) {
            for (int i = 0; i < cells.size(); i++) {
                if (cells.get(i).pos() != null && cells.get(i).pos().asLong() == keep) {
                    next = i;
                    break;
                }
            }
        }
        selected = cells.isEmpty() ? 0 : Mth.clamp(next, 0, cells.size() - 1);
    }

    @Override
    protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
        int x = leftPos;
        int y = topPos;
        face(g, x, y);
        easeBars();
        drawHeader(g, x, y);
        drawRail(g, x, y);
        drawFooter(g, x, y, mx, my);
    }

    private void drawHeader(GuiGraphics g, int x, int y) {
        lamp(g, x + 20, y + 18, powered);
        g.drawString(font, powered ? "已通电" : "未通电", x + 32, y + 14,
                powered ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_MUTED, false);
        boolean fast = rateCapMilli >= 300;
        badge(g, x + 12, y + 34, fast ? "2x" : "1x", fast && powered);
        int mx = x + 38;
        int my = y + 36;
        int mw = 72;
        g.fill(mx, my, mx + mw, my + 4, 0xFF0A100C);
        int filled = Mth.clamp(rateMilli * mw / Math.max(1, rateCapMilli), 0, mw);
        if (filled > 0) {
            g.fill(mx, my, mx + filled, my + 4, RadarWorkstationUi.MIL_PHOS);
        }
        for (int t = 0; t <= 2; t++) {
            int tx = mx + mw * t / 2;
            g.fill(tx, my + 4, tx + 1, my + 7, RadarWorkstationUi.MIL_PHOS_DIM);
        }
        g.drawString(font, rateLabel(), mx + mw + 4, my - 2, RadarWorkstationUi.MIL_PHOS, false);

        tank(g, x + 168, y + 8, 20, 44);
        g.drawString(font, fluidLabel(), x + 196, y + 16, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, fluid + " mB", x + 196, y + 30,
                fluid > 0 ? RadarWorkstationUi.MIL_TEXT : RadarWorkstationUi.MIL_AMBER, false);

        int vcol = etaTicks == -1 ? RadarWorkstationUi.MIL_AMBER : RadarWorkstationUi.MIL_PHOS;
        plate(g, x + 250, y + 8, 140, 20, "本发", onePlate(), vcol);
        int acol = etaAllTicks < 0 ? RadarWorkstationUi.MIL_AMBER : RadarWorkstationUi.MIL_PHOS;
        plate(g, x + 250, y + 32, 140, 20, "全部", allPlate(), acol);
    }

    private void drawRail(GuiGraphics g, int x, int y) {
        int w = slotW();
        int gh = glyphH();
        int x0 = x + slotX();
        int y0 = y + slotY();
        int pipeY = y0 - 8;
        boolean live = false;
        int head = x0 + 12;
        for (int i = 0; i < cells.size(); i++) {
            if (!cells.get(i).filling()) continue;
            live = true;
            head = bayX(i, x0, w, 0) + (w - 4) / 2;
        }
        railFlow(g, x0 + 6, x0 + BAYS * w - 8, pipeY, head, live);

        int sweep = -1;
        if (cells.isEmpty() && !walkLapped) {
            sweep = (int) ((System.currentTimeMillis() / 160L) % BAYS);
        }
        for (int i = 0; i < BAYS; i++) {
            int bx = x0 + i * w;
            well(g, bx, y0, w - 4, gh, i == sweep);
            if (!sliding && i >= cells.size()) {
                missile(g, bx + 2, y0 + 2, w - 8, gh - 14, 0, 0, 0.22f, false);
            }
        }

        float slide = slideNow();
        g.enableScissor(x + 2, pipeY - 2, x + imageWidth - 2, y0 + gh + 2);
        if (sliding && slide < 1f) {
            int lx = x0 - Math.round(slide * w);
            paintBay(g, lx, y0, w - 4, gh, leaveFuel, leaveTgt, leaveKind, false, false, 1f - slide);
        }
        for (int i = 0; i < cells.size() && i < BAYS; i++) {
            MissileFuelerCell c = cells.get(i);
            int cx = bayX(i, x0, w, slide);
            int fuel = Math.round(i < bar.length ? bar[i] : (c.fuelPct() & 0xFF));
            paintBay(g, cx, y0, w - 4, gh, fuel, c.targetPct() & 0xFF, c.kind(),
                    c.filling(), i == selected, 1f);
            if (c.filling()) {
                hose(g, cx + (w - 4) / 2, pipeY, y0 + 6);
            }
        }
        g.disableScissor();

        if (ballistic) {
            drawBody(g, x, y);
        }
        if (cells.isEmpty()) {
            String s = walkLapped ? "没有未到线的弹" : "逐格寻找";
            int tw = font.width(s);
            int tx = x + imageWidth / 2;
            int ty = y0 + gh / 2 - 4;
            g.fill(tx - tw / 2 - 6, ty - 2, tx + tw / 2 + 6, ty + 11, 0xE0060C09);
            g.drawCenteredString(font, s, tx, ty, RadarWorkstationUi.MIL_AMBER);
        }
    }

    private void paintBay(GuiGraphics g, int x, int y, int w, int h, int fuel, int tgt, byte kind,
                           boolean active, boolean sel, float fade) {
        if (fade < 0.08f) return;
        if (active) {
            stroke(g, x, y, w, h, RadarWorkstationUi.MIL_AMBER);
        } else if (sel) {
            stroke(g, x, y, w, h, RadarWorkstationUi.MIL_PHOS);
        }
        missile(g, x + 2, y + 2, w - 4, h - 14, fuel, tgt, fade, active);
        if (!active && tgt > 0 && fuel >= tgt) {
            g.fill(x + w - 8, y + 4, x + w - 5, y + 7, RadarWorkstationUi.MIL_PHOS);
        }
        if (fade > 0.45f) {
            int col = active ? RadarWorkstationUi.MIL_AMBER : RadarWorkstationUi.MIL_PHOS;
            g.drawCenteredString(font, fuel + "%", x + w / 2, y + h - 11, col);
        }
    }

    private void drawBody(GuiGraphics g, int x, int y) {
        MissileFuelerCell c = selectedCell();
        int fuel = 0;
        int tgt = 100;
        if (c != null) {
            int idx = cells.indexOf(c);
            fuel = idx >= 0 && idx < bar.length ? Math.round(bar[idx]) : (c.fuelPct() & 0xFF);
            tgt = c.targetPct() & 0xFF;
        }
        missile(g, x + 16, y + 68, 48, 108, fuel, tgt, 1f, c != null && c.filling());
        if (c != null && c.filling()) {
            hose(g, x + 40, y + 60, y + 70);
        }
        int tx = x + 74;
        int ty = y + 78;
        g.drawString(font, "油量", tx, ty, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, fuel + "%", tx, ty + 12, RadarWorkstationUi.MIL_PHOS, false);
        g.drawString(font, "目标", tx, ty + 28, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, tgt + "%", tx, ty + 40, RadarWorkstationUi.MIL_AMBER, false);
        int env = (int) Math.round(Math.max(0, fuel) * 50.0 * OrdinanceBuild.RANGE_PER_FUEL);
        g.drawString(font, "包线", tx, ty + 56, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, env + " m", tx, ty + 68, RadarWorkstationUi.MIL_TEXT, false);
    }

    private void drawFooter(GuiGraphics g, int x, int y, int mx, int my) {
        int by = y + imageHeight - 36;
        MissileFuelerCell c = selectedCell();
        if (ballistic) {
            g.drawString(font, c == null ? emptyStatus() : cellName(c.kind()), x + 12, by,
                    RadarWorkstationUi.MIL_TEXT, false);
            g.drawString(font, statusLine(), x + 12, by + 12, RadarWorkstationUi.MIL_AMBER, false);
        } else if (c == null) {
            g.drawString(font, emptyStatus(), x + 12, by + 4, RadarWorkstationUi.MIL_AMBER, false);
        } else {
            int idx = Math.max(0, cells.indexOf(c));
            int fuel = idx < bar.length ? Math.round(bar[idx]) : (c.fuelPct() & 0xFF);
            int tgt = c.targetPct() & 0xFF;
            g.drawString(font, trim(cellName(c.kind()), 150), x + 12, by, RadarWorkstationUi.MIL_TEXT, false);
            g.drawString(font, "油量 " + fuel + "%  目标 " + tgt + "%  射程 "
                            + MunitionLoad.rangeOfFuelPct(c.kind(), fuel) + "/"
                            + MunitionLoad.rangeOfFuelPct(c.kind(), tgt),
                    x + 12, by + 12, RadarWorkstationUi.MIL_PHOS, false);
        }
        int bx = x + imageWidth - 168;
        int buttonY = y + imageHeight - 22;
        boolean on = c != null && c.pos() != null;
        drawBtn(g, bx, buttonY, 36, 14, "-10", mx, my, on);
        drawBtn(g, bx + 40, buttonY, 36, 14, "+10", mx, my, on);
        drawBtn(g, bx + 80, buttonY, 72, 14, "全部同调", mx, my, on);
    }

    private void easeBars() {
        for (int i = 0; i < cells.size() && i < bar.length; i++) {
            MissileFuelerCell c = cells.get(i);
            long key = c.pos() == null ? 0L : c.pos().asLong();
            float goal = c.fuelPct() & 0xFF;
            if (barKey[i] != key) {
                bar[i] = goal;
                barKey[i] = key;
            } else {
                bar[i] += (goal - bar[i]) * 0.22f;
                if (Math.abs(goal - bar[i]) < 0.4f) bar[i] = goal;
            }
        }
    }

    private float slideNow() {
        if (!sliding) return 0f;
        float u = (System.currentTimeMillis() - slideStart) / (float) SLIDE_MS;
        if (u >= 1f) {
            sliding = false;
            return 0f;
        }
        return u;
    }

    private static int bayX(int i, int x0, int w, float slide) {
        if (slide > 0f) {
            return Math.round(x0 + (i + 1) * w - slide * w);
        }
        return x0 + i * w;
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {}

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        super.render(g, mx, my, pt);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int x0 = leftPos + slotX();
        int y0 = topPos + slotY();
        int w = slotW();
        int h = glyphH();
        if (mx >= x0 && mx < x0 + w * BAYS && my >= y0 && my < y0 + h) {
            int i = (int) ((mx - x0) / w);
            if (i >= 0 && i < cells.size()) {
                selected = i;
                return true;
            }
        }
        MissileFuelerCell c = selectedCell();
        if (c != null && c.pos() != null) {
            int buttonY = topPos + imageHeight - 22;
            int bx = leftPos + imageWidth - 168;
            int tgt = c.targetPct() & 0xFF;
            if (hit(bx, buttonY, 36, 14, mx, my)) {
                send(0, c.pos(), tgt - 10);
                return true;
            }
            if (hit(bx + 40, buttonY, 36, 14, mx, my)) {
                send(0, c.pos(), tgt + 10);
                return true;
            }
            if (hit(bx + 80, buttonY, 72, 14, mx, my)) {
                send(1, c.pos(), tgt);
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    private MissileFuelerCell selectedCell() {
        if (cells.isEmpty()) return null;
        int i = Mth.clamp(selected, 0, cells.size() - 1);
        return cells.get(i);
    }

    private int slotW() {
        return ballistic ? 32 : 48;
    }

    private int glyphH() {
        return ballistic ? 108 : 92;
    }

    private int slotX() {
        return ballistic ? 144 : 8;
    }

    private int slotY() {
        return 70;
    }

    private void send(int op, net.minecraft.core.BlockPos cell, int pct) {
        RadarAddonNetwork.INSTANCE.sendToServer(
                new MissileFuelerActionPacket(menu.fuelerPos(), op, cell, pct));
    }

    private String rateLabel() {
        if (fluid <= 0 || etaTicks == -1) return "停";
        if (rateMilli <= 0) return "—";
        return (rateMilli * 100 / Math.max(1, rateCapMilli)) + "%";
    }

    private String onePlate() {
        if (etaTicks == -1) return "停住";
        if (etaTicks < 0 || cells.isEmpty()) return "—";
        return clock(etaTicks);
    }

    private String allPlate() {
        if (cells.isEmpty()) return walkLapped ? "没有" : "寻找";
        if (etaAllTicks < 0) return "停住";
        if (etaAllTicks == 0) return "已到线";
        return (walkLapped ? "" : "约 ") + clock(etaAllTicks);
    }

    private static String clock(int ticks) {
        int sec = (Math.max(0, ticks) + 19) / 20;
        if (sec < 60) return sec + "秒";
        int min = sec / 60;
        int rem = sec % 60;
        if (rem == 0) return min + "分";
        return min + "分" + rem + "秒";
    }

    private String emptyStatus() {
        if (fluid <= 0) return "无燃油：桶右键或管道/邻罐";
        return walkLapped ? "没有未到线的弹" : "逐格寻找";
    }

    private String statusLine() {
        if (cells.isEmpty()) return emptyStatus();
        if (fluid <= 0) return "无燃油：桶右键或管道/邻罐";
        boolean filling = false;
        boolean need = false;
        for (MissileFuelerCell c : cells) {
            if (c.filling()) filling = true;
            if ((c.fuelPct() & 0xFF) < (c.targetPct() & 0xFF)) need = true;
        }
        if (filling) return "加注中";
        if (!need) return "已到线";
        return "等待加注";
    }

    private String fluidLabel() {
        if (fluidName.contains("gasoline")) return "汽油";
        if (fluidName.contains("diesel")) return "柴油";
        return "燃油";
    }

    private static String cellName(byte kind) {
        if ((kind & 0xFF) == 35) return "油箱";
        String s = LaserPodRackScan.zhName(kind, 0);
        return s == null || s.isEmpty() ? "武器" : s;
    }

    private void face(GuiGraphics g, int x, int y) {
        int w = imageWidth;
        int h = imageHeight;
        g.fill(x, y, x + w, y + h, 0xFF0C100E);
        int dim = RadarWorkstationUi.MIL_PHOS_DIM;
        g.fill(x, y, x + w, y + 1, dim);
        g.fill(x, y + h - 1, x + w, y + h, dim);
        g.fill(x, y, x + 1, y + h, dim);
        g.fill(x + w - 1, y, x + w, y + h, dim);
        g.fill(x + 6, y + 6, x + w - 6, y + 58, 0xFF121816);
        g.fill(x + 6, y + 62, x + w - 6, y + 186, 0xFF070A08);
        corner(g, x + 7, y + 7, 1);
        corner(g, x + w - 7, y + 7, 2);
        corner(g, x + 7, y + h - 7, 3);
        corner(g, x + w - 7, y + h - 7, 4);
    }

    private static void corner(GuiGraphics g, int x, int y, int which) {
        int c = RadarWorkstationUi.MIL_PHOS;
        int n = 8;
        if (which == 1) {
            g.fill(x, y, x + n, y + 1, c);
            g.fill(x, y, x + 1, y + n, c);
        } else if (which == 2) {
            g.fill(x - n, y, x, y + 1, c);
            g.fill(x - 1, y, x, y + n, c);
        } else if (which == 3) {
            g.fill(x, y, x + n, y + 1, c);
            g.fill(x, y - n, x + 1, y, c);
        } else {
            g.fill(x - n, y, x, y + 1, c);
            g.fill(x - 1, y - n, x, y, c);
        }
    }

    private static void stroke(GuiGraphics g, int x, int y, int w, int h, int c) {
        g.fill(x, y, x + w, y + 1, c);
        g.fill(x, y + h - 1, x + w, y + h, c);
        g.fill(x, y, x + 1, y + h, c);
        g.fill(x + w - 1, y, x + w, y + h, c);
    }

    private static void lamp(GuiGraphics g, int cx, int cy, boolean on) {
        g.fill(cx - 7, cy - 7, cx + 7, cy + 7, 0xFF0A100C);
        stroke(g, cx - 7, cy - 7, 14, 14, on ? RadarWorkstationUi.MIL_PHOS_DIM : 0xFF3A3028);
        int core = on ? RadarWorkstationUi.MIL_PHOS : 0xFF2A221C;
        g.fill(cx - 3, cy - 3, cx + 3, cy + 3, core);
        if (on) g.fill(cx - 1, cy - 1, cx + 1, cy + 1, 0xFFE8FFE8);
    }

    private void badge(GuiGraphics g, int x, int y, String lab, boolean on) {
        g.fill(x, y, x + 22, y + 12, on ? 0xFF143018 : 0xFF141816);
        g.fill(x, y, x + 22, y + 1, on ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_MUTED);
        g.drawCenteredString(font, lab, x + 11, y + 2,
                on ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_MUTED);
    }

    private void tank(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + 3, 0xFFC4A24A);
        g.fill(x, y + 3, x + w, y + h, 0xFF101410);
        stroke(g, x, y + 3, w, h - 3, 0xFF3A4038);
        float f = fluidCap <= 0 ? 0f : Mth.clamp(fluid / (float) fluidCap, 0f, 1f);
        int innerTop = y + 5;
        int innerBot = y + h - 2;
        int innerH = Math.max(1, innerBot - innerTop);
        int fh = Math.round(innerH * f);
        if (fh > 0) {
            int col = fluidName.contains("gasoline") ? 0xFFC4922A : 0xFF8A6420;
            int top = innerBot - fh;
            g.fill(x + 2, top, x + w - 2, innerBot, col);
            g.fill(x + 2, top, x + w - 2, top + 1, 0xFFE4C56A);
            if (rateMilli > 0 && fh > 6) {
                long ms = System.currentTimeMillis();
                for (int i = 0; i < 2; i++) {
                    int bob = (int) ((ms / 80L + i * 17L) % Math.max(4, fh - 2));
                    int by = innerBot - 3 - bob;
                    int bx = x + 5 + i * 7;
                    if (by > top + 1) g.fill(bx, by, bx + 2, by + 2, 0x66E4C56A);
                }
            }
        }
        for (int i = 1; i <= 3; i++) {
            int ty = innerTop + innerH * i / 4;
            g.fill(x + w, ty, x + w + 3, ty + 1, 0xFF3A4038);
        }
    }

    private void plate(GuiGraphics g, int x, int y, int w, int h, String k, String v, int vcol) {
        g.fill(x, y, x + w, y + h, 0xFF071210);
        g.fill(x, y, x + 2, y + h, vcol);
        g.fill(x + 2, y, x + w, y + 1, RadarWorkstationUi.MIL_PHOS_DIM);
        g.fill(x, y + h - 1, x + w, y + h, RadarWorkstationUi.MIL_PHOS_DIM);
        g.fill(x + w - 1, y, x + w, y + h, RadarWorkstationUi.MIL_PHOS_DIM);
        g.drawString(font, k, x + 8, y + 6, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, v, x + 36, y + 6, vcol, false);
    }

    private static void railFlow(GuiGraphics g, int x0, int x1, int y, int head, boolean live) {
        g.fill(x0, y, x1, y + 5, 0xFF070A08);
        g.fill(x0, y + 2, x1, y + 3, live ? 0xFF8A6420 : 0xFF1A2820);
        if (!live || x1 <= x0) return;
        int span = x1 - x0;
        int stop = Mth.clamp(head, x0, x1);
        long ms = System.currentTimeMillis();
        int step = Math.max(12, span / 6);
        for (int i = 0; i < 6; i++) {
            int shift = (int) ((ms / 28L + (long) i * step) % span);
            int bx = x0 + shift;
            if (bx > stop) continue;
            g.fill(bx, y + 1, bx + 2, y + 4, i % 2 == 0 ? 0xFFE4C56A : 0xFFC4A24A);
        }
    }

    private static void hose(GuiGraphics g, int hx, int top, int nose) {
        if (nose <= top + 4) return;
        g.fill(hx, top + 3, hx + 1, nose, 0xFF3A4038);
        g.fill(hx - 2, top, hx + 3, top + 3, 0xFFC4A24A);
        int span = Math.max(6, nose - top - 5);
        int drop = (int) ((System.currentTimeMillis() / 42L) % span);
        int dy = top + 4 + drop;
        if (dy < nose - 1) {
            g.fill(hx, dy, hx + 1, dy + 2, 0xFFE4C56A);
        }
    }

    private static void missile(GuiGraphics g, int x, int y, int w, int h, int fuel, int tgt,
                                float fade, boolean live) {
        if (fade < 0.05f || w < 8 || h < 16) return;
        int a = Mth.clamp(Math.round(fade * 255f), 18, 255);
        int frame = (a << 24) | 0x2A4034;
        int glass = (a << 24) | 0x0C1210;
        int noseH = Math.max(4, h / 5);
        int bodyX = x + 4;
        int bodyW = Math.max(6, w - 8);
        int bodyY = y + noseH;
        int bodyH = Math.max(6, h - noseH - 5);
        nose(g, bodyX, y + 1, bodyW, noseH, frame);
        g.fill(bodyX, bodyY, bodyX + bodyW, bodyY + bodyH, glass);
        g.fill(bodyX, bodyY, bodyX + 1, bodyY + bodyH, frame);
        g.fill(bodyX + bodyW - 1, bodyY, bodyX + bodyW, bodyY + bodyH, frame);
        g.fill(bodyX, bodyY + bodyH - 1, bodyX + bodyW, bodyY + bodyH, frame);
        int band = bodyY + bodyH / 2 - 1;
        g.fill(bodyX, band, bodyX + bodyW, band + 2, (a << 24) | 0xB83A3A);
        int pct = Mth.clamp(fuel, 0, 100);
        int fillH = Math.round(bodyH * (pct / 100f));
        if (fillH > 0) {
            int top = bodyY + bodyH - fillH;
            g.fill(bodyX + 1, top, bodyX + bodyW - 1, bodyY + bodyH - 1, (a << 24) | 0x8A6420);
            int wob = live ? (int) ((System.currentTimeMillis() / 180L) % 3L) - 1 : 0;
            int left = Mth.clamp(top + wob, bodyY, bodyY + bodyH - 2);
            int right = Mth.clamp(top - wob, bodyY, bodyY + bodyH - 2);
            int mid = bodyX + bodyW / 2;
            g.fill(bodyX + 1, left, mid, left + 1, (a << 24) | 0xE4C56A);
            g.fill(mid, right, bodyX + bodyW - 1, right + 1, (a << 24) | 0xE4C56A);
        }
        g.fill(bodyX - 2, bodyY + bodyH - 3, bodyX, bodyY + bodyH + 1, frame);
        g.fill(bodyX + bodyW, bodyY + bodyH - 3, bodyX + bodyW + 2, bodyY + bodyH + 1, frame);
        if (tgt > 0) {
            int mark = bodyY + bodyH - Math.round(bodyH * (Mth.clamp(tgt, 0, 100) / 100f));
            mark = Mth.clamp(mark, bodyY, bodyY + bodyH - 1);
            g.fill(bodyX - 5, mark, bodyX - 2, mark + 1, (a << 24) | 0xE8A830);
        }
    }

    private static void nose(GuiGraphics g, int x, int y, int w, int h, int col) {
        for (int row = 0; row < h; row++) {
            int span = Math.max(1, (row + 1) * w / h);
            int left = x + (w - span) / 2;
            g.fill(left, y + row, left + span, y + row + 1, col);
        }
    }

    private static void well(GuiGraphics g, int x, int y, int w, int h, boolean hot) {
        if (!hot) return;
        g.fill(x, y, x + w, y + h, 0xFF102018);
        stroke(g, x, y, w, h, RadarWorkstationUi.MIL_PHOS);
    }

    private static boolean hit(int x, int y, int w, int h, double mx, double my) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private void drawBtn(GuiGraphics g, int x, int y, int w, int h, String lab, int mx, int my, boolean enabled) {
        boolean hov = enabled && hit(x, y, w, h, mx, my);
        int edge = !enabled ? 0xFF2A2820 : (hov ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_PHOS_DIM);
        g.fill(x, y, x + w, y + h, hov ? 0xFF143018 : 0xFF0C1410);
        stroke(g, x, y, w, h, edge);
        g.drawCenteredString(font, lab, x + w / 2, y + 3,
                enabled ? RadarWorkstationUi.MIL_TEXT : RadarWorkstationUi.MIL_MUTED);
    }

    private String trim(String s, int px) {
        if (s == null) return "";
        if (font.width(s) <= px) return s;
        while (s.length() > 1 && font.width(s + "…") > px) s = s.substring(0, s.length() - 1);
        return s + "…";
    }
}
