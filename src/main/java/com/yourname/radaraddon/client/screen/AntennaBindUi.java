package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.network.AntennaBindPacket;
import com.yourname.radaraddon.network.AntennaCallsignBindPacket;
import com.yourname.radaraddon.network.AntennaDirectoryPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import com.yourname.radaraddon.network.AntennaDirectoryRow;

/**
 * 搜索 / 火控 ANT 页共用 CRT 列表。
 */
public final class AntennaBindUi {

    public static final int ROW_H = 22;

    public enum Action { ROW, SHARE, EXCL, CLR }

    public record Hit(int row, Action action) {}

    private AntennaBindUi() {}

    public static void draw(GuiGraphics g, Font font, int x, int y, int w, int h,
                            List<AntennaDirectoryRow> rows, int selected, boolean lost,
                            byte bindResult, boolean remoteRf) {
        g.fill(x - 2, y - 14, x + w, y - 2, 0xFF06140C);
        g.drawString(font, "ID", x + 2, y - 12, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, "RNG", x + 42, y - 12, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, "SHIP", x + 78, y - 12, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(font, "DRV", x + 128, y - 12, RadarWorkstationUi.MIL_MUTED, false);
        String ack = AntennaDirectoryPacket.resultLabel(bindResult);
        if (remoteRf) {
            g.drawString(font, "RF ORIGIN REMOTE", x + w - 108, y - 12, RadarWorkstationUi.MIL_AMBER, false);
        } else if (!ack.isEmpty()) {
            int col = bindResult == AntennaDirectoryPacket.RESULT_OK
                    ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_WARN;
            g.drawString(font, ack, x + w - font.width(ack) - 4, y - 12, col, false);
        } else if (lost) {
            g.drawString(font, "LOST", x + w - 36, y - 12, RadarWorkstationUi.MIL_WARN, false);
        } else {
            g.drawString(font, "DISH", x + w - 28, y - 12, RadarWorkstationUi.MIL_MUTED, false);
        }
        g.fill(x - 2, y - 2, x + w, y + h + 2, 0xFF040A06);
        g.fill(x - 2, y - 2, x + w, y - 1, RadarWorkstationUi.MIL_PHOS_DIM);
        if (rows == null || rows.isEmpty()) {
            g.drawCenteredString(font, "NO DISH ≤96m", x + w / 2, y + h / 2 - 10, RadarWorkstationUi.MIL_MUTED);
            g.drawCenteredString(font, "输入编号远程绑 ≤10km", x + w / 2, y + h / 2 + 4, RadarWorkstationUi.MIL_MUTED);
            return;
        }
        int rowsFit = Math.max(1, h / ROW_H);
        for (int i = 0; i < rowsFit && i < rows.size(); i++) {
            AntennaDirectoryRow r = rows.get(i);
            int ry = y + i * ROW_H;
            boolean sel = i == selected || r.mine();
            if (sel) {
                g.fill(x - 1, ry, x + w - 1, ry + ROW_H - 1, 0x3322AA44);
            }
            int lamp = r.myExcl() ? RadarWorkstationUi.MIL_AMBER
                    : (r.share() || r.mine() ? RadarWorkstationUi.MIL_PHOS
                    : (r.otherExcl() ? RadarWorkstationUi.MIL_WARN : RadarWorkstationUi.MIL_MUTED));
            if (lost && r.mine()) lamp = RadarWorkstationUi.MIL_WARN;
            g.fill(x + 1, ry + 6, x + 5, ry + 14, lamp);
            int col = r.mine() ? RadarWorkstationUi.MIL_PHOS
                    : (r.otherExcl() ? RadarWorkstationUi.MIL_MUTED : RadarWorkstationUi.MIL_TEXT);
            g.drawString(font, pad(r.callsign(), 6), x + 8, ry + 2, col, false);
            g.drawString(font, String.format("%.0f", r.distM()), x + 42, ry + 2, col, false);
            g.drawString(font, pad(r.shipLabel(), 8), x + 78, ry + 2, RadarWorkstationUi.MIL_MUTED, false);
            g.drawString(font, r.driveLabel(), x + 128, ry + 2, col, false);
            g.drawString(font, pad(r.occupant(), 10), x + 8, ry + 12, RadarWorkstationUi.MIL_MUTED, false);

            int bx = x + w - 92;
            drawChip(g, font, bx, ry + 4, 28, 12, "SHR", r.share() || (r.mine() && !r.myExcl()), r.canBind());
            drawChip(g, font, bx + 30, ry + 4, 28, 12, "EXC", r.myExcl(), r.canBind() || r.mine());
            drawChip(g, font, bx + 60, ry + 4, 24, 12, "CLR", false, r.mine());
        }
    }

    public static @Nullable Hit hit(double mx, double my, int x, int y, int w, int n) {
        if (mx < x || mx > x + w || my < y) return null;
        int row = (int) ((my - y) / ROW_H);
        if (row < 0 || row >= n) return null;
        int ry = y + row * ROW_H;
        if (my > ry + ROW_H) return null;
        int bx = x + w - 92;
        if (mx >= bx && mx < bx + 28 && my >= ry + 4 && my < ry + 16) return new Hit(row, Action.SHARE);
        if (mx >= bx + 30 && mx < bx + 58 && my >= ry + 4 && my < ry + 16) return new Hit(row, Action.EXCL);
        if (mx >= bx + 60 && mx < bx + 84 && my >= ry + 4 && my < ry + 16) return new Hit(row, Action.CLR);
        return new Hit(row, Action.ROW);
    }

    public static void send(BlockPos console, AntennaDirectoryRow row, Action action) {
        if (console == null || row == null || action == Action.ROW) return;
        byte mode = switch (action) {
            case SHARE -> AntennaBindPacket.SHARE;
            case EXCL -> AntennaBindPacket.EXCL;
            default -> AntennaBindPacket.UNBIND;
        };
        RadarAddonNetwork.INSTANCE.sendToServer(new AntennaBindPacket(console, row.pos(), mode));
    }

    public static void sendCallsign(BlockPos console, String callsign, byte mode) {
        if (console == null || callsign == null || callsign.isBlank()) return;
        RadarAddonNetwork.INSTANCE.sendToServer(new AntennaCallsignBindPacket(console, callsign.trim(), mode));
    }

    private static void drawChip(GuiGraphics g, Font font, int x, int y, int w, int h,
                                 String lab, boolean on, boolean enabled) {
        int bg = on ? 0x553CFF6A : 0x22061A10;
        int fg = !enabled ? RadarWorkstationUi.MIL_MUTED
                : (on ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_TEXT);
        g.fill(x, y, x + w, y + h, bg);
        g.fill(x, y, x + w, y + 1, enabled ? RadarWorkstationUi.MIL_PHOS_DIM : 0x22000000);
        g.drawCenteredString(font, lab, x + w / 2, y + 2, fg);
    }

    private static String pad(String s, int n) {
        if (s == null) s = "";
        if (s.length() > n) return s.substring(0, n);
        return s;
    }
}
