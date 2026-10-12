package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.client.RadioNatoPick;
import com.yourname.radaraddon.client.RadioNetClient;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RadioNetActionPacket;
import com.yourname.radaraddon.radionet.RadioMarkSnap;
import com.yourname.radaraddon.radionet.RadioNatoCatalog;
import com.yourname.radaraddon.radionet.RadioNatoType;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * COP / GPS 兵牌选择面板。顶层类，禁止塞进 Screen。
 */
public final class RadioNatoPalette {

    public static final int W = 152;
    private static final int ROW = 12;
    private static final int AFF_H = 16;
    private static final int CAT_H = 14;

    private static int x;
    private static int y;
    private static int h;
    private static int listTop;
    private static int listMax;
    private static int listScroll;
    private static boolean layoutOk;
    private static final int[] affX0 = new int[4];
    private static final int[] affX1 = new int[4];
    private static int affY0;
    private static int affY1;
    private static final int[] catX0 = new int[24];
    private static final int[] catX1 = new int[24];
    private static final int[] catY0 = new int[24];
    private static final int[] catY1 = new int[24];
    private static final byte[] catVal = new byte[24];
    private static int catN;

    private RadioNatoPalette() {}

    public static void layout(int px, int py, int ph) {
        x = px;
        y = py;
        h = Math.max(80, ph);
        listTop = y + AFF_H + CAT_H * 5 + 10;
        listMax = Math.max(3, (y + h - 8 - listTop) / ROW);
        layoutOk = true;
    }

    public static boolean hit(double mx, double my) {
        return layoutOk && mx >= x && mx <= x + W && my >= y && my <= y + h;
    }

    public static void draw(GuiGraphics g, Font font, int mx, int my) {
        if (!layoutOk || g == null || font == null) return;
        g.fill(x, y, x + W, y + h, 0xEE050810);
        g.fill(x, y, x + 3, y + h, RadarWorkstationUi.MIL_AMBER);
        g.drawString(font, "兵牌 " + RadioNatoPick.label(), x + 6, y + 2, RadarWorkstationUi.MIL_PHOS, false);
        drawAff(g, font, mx, my);
        drawCats(g, font, mx, my);
        RadioNatoSymbology.drawSymbol(g, font, x + W - 18, y + 28,
                RadioNatoPick.aff, RadioNatoPick.fn, "", null, 10);
        List<RadioNatoType> types = RadioNatoCatalog.ofCat(RadioNatoPick.cat);
        int start = Math.max(0, Math.min(listScroll, Math.max(0, types.size() - listMax)));
        listScroll = start;
        for (int i = 0; i < listMax; i++) {
            int idx = start + i;
            if (idx >= types.size()) break;
            RadioNatoType t = types.get(idx);
            int ly = listTop + i * ROW;
            boolean hi = (t.fn & 0xFF) == (RadioNatoPick.fn & 0xFF);
            boolean hover = mx >= x && mx <= x + W && my >= ly && my < ly + ROW;
            if (hover) g.fill(x + 3, ly, x + W, ly + ROW, 0x66C87818);
            int col = hi ? RadarWorkstationUi.MIL_AMBER
                    : (hover ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_TEXT);
            RadioNatoSymbology.drawSymbol(g, font, x + 12, ly + 6, RadioNatoPick.aff, t.fn, "", null, 5);
            String zh = t.zh;
            if (font.width(zh) > W - 28) zh = font.plainSubstrByWidth(zh, W - 32) + "…";
            g.drawString(font, zh, x + 22, ly + 2, col, false);
        }
        g.drawString(font, "左键选类型 · 地图右键落点", x + 6, y + h - 11,
                RadarWorkstationUi.MIL_MUTED, false);
    }

    private static void drawAff(GuiGraphics g, Font font, int mx, int my) {
        String[] labs = {"敌", "友", "中", "未知"};
        byte[] vals = {
                RadioMarkSnap.AFF_HOSTILE, RadioMarkSnap.AFF_FRIEND,
                RadioMarkSnap.AFF_NEUTRAL, RadioMarkSnap.AFF_UNKNOWN
        };
        int px = x + 6;
        int py = y + AFF_H;
        affY0 = py;
        affY1 = py + 12;
        for (int i = 0; i < labs.length; i++) {
            int tw = font.width(labs[i]) + 8;
            affX0[i] = px;
            affX1[i] = px + tw;
            boolean on = RadioNatoPick.aff == vals[i];
            boolean hover = mx >= px && mx <= px + tw && my >= py && my <= py + 12;
            g.fill(px, py, px + tw, py + 12, on ? 0xCC204060 : (hover ? 0x88201810 : 0x66101810));
            g.drawString(font, labs[i], px + 4, py + 2,
                    RadioNatoSymbology.color(vals[i]), false);
            px += tw + 4;
        }
    }

    private static void drawCats(GuiGraphics g, Font font, int mx, int my) {
        byte[] cats = RadioNatoCatalog.cats();
        int px = x + 6;
        int py = y + AFF_H + 14;
        int rowW = W - 12;
        catN = 0;
        for (byte cat : cats) {
            String lab = RadioNatoCatalog.catZh(cat);
            int tw = font.width(lab) + 6;
            if (px + tw > x + rowW) {
                px = x + 6;
                py += CAT_H;
            }
            if (catN < catVal.length) {
                catX0[catN] = px;
                catX1[catN] = px + tw;
                catY0[catN] = py;
                catY1[catN] = py + 11;
                catVal[catN] = cat;
                catN++;
            }
            boolean on = RadioNatoPick.cat == cat;
            boolean hover = mx >= px && mx <= px + tw && my >= py && my <= py + 11;
            g.fill(px, py, px + tw, py + 11, on ? 0xAA306018 : (hover ? 0x66306018 : 0x44081010));
            g.drawString(font, lab, px + 3, py + 2,
                    on ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_MUTED, false);
            px += tw + 3;
        }
    }

    public static boolean click(double mx, double my, int button) {
        if (!hit(mx, my) || button != 0) return false;
        if (clickAff(mx, my)) return true;
        if (clickCat(mx, my)) return true;
        List<RadioNatoType> types = RadioNatoCatalog.ofCat(RadioNatoPick.cat);
        int start = Math.max(0, Math.min(listScroll, Math.max(0, types.size() - listMax)));
        for (int i = 0; i < listMax; i++) {
            int idx = start + i;
            if (idx >= types.size()) break;
            int ly = listTop + i * ROW;
            if (my >= ly && my < ly + ROW) {
                RadioNatoType t = types.get(idx);
                RadioNatoPick.fn = t.fn;
                RadioNatoPick.cat = t.cat;
                return true;
            }
        }
        return true;
    }

    public static boolean scroll(double mx, double my, double delta) {
        if (!hit(mx, my)) return false;
        listScroll = (int) Math.max(0, listScroll - delta);
        return true;
    }

    private static boolean clickAff(double mx, double my) {
        byte[] vals = {
                RadioMarkSnap.AFF_HOSTILE, RadioMarkSnap.AFF_FRIEND,
                RadioMarkSnap.AFF_NEUTRAL, RadioMarkSnap.AFF_UNKNOWN
        };
        if (my < affY0 || my > affY1) return false;
        for (int i = 0; i < vals.length; i++) {
            if (mx >= affX0[i] && mx <= affX1[i]) {
                RadioNatoPick.aff = vals[i];
                return true;
            }
        }
        return false;
    }

    private static boolean clickCat(double mx, double my) {
        for (int i = 0; i < catN; i++) {
            if (mx >= catX0[i] && mx <= catX1[i] && my >= catY0[i] && my <= catY1[i]) {
                RadioNatoPick.cat = catVal[i];
                listScroll = 0;
                List<RadioNatoType> types = RadioNatoCatalog.ofCat(catVal[i]);
                if (!types.isEmpty()) RadioNatoPick.fn = types.get(0).fn;
                return true;
            }
        }
        return false;
    }

    public static void place(BlockPos radio, Vec3 hit) {
        if (hit == null) return;
        BlockPos st = radio;
        if (st == null || BlockPos.ZERO.equals(st)) {
            st = RadioNetClient.radio;
        }
        if (st == null) st = BlockPos.ZERO;
        RadarAddonNetwork.sendToServer(RadioNetActionPacket.markAt(
                st, hit.x, hit.y, hit.z, RadioNatoPick.meta(RadioMarkSnap.SRC_WALKIE)));
    }
}
