package com.yourname.radaraddon.client;

import com.yourname.radaraddon.airborne.AirborneSketchBoard;
import com.yourname.radaraddon.client.hmd.HmdSymbology;
import com.yourname.radaraddon.client.worldmap.WorldMapView;
import com.yourname.radaraddon.network.AirborneSketchSyncPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** 同船 GPS 图示意笔迹客户端缓存。 */
public final class AirborneSketchClient {

    public static BlockPos fcrPos;
    public static final List<AirborneSketchBoard.Mark> marks = new ArrayList<>();
    public static long updatedAtMs;

    private AirborneSketchClient() {}

    public static void accept(AirborneSketchSyncPacket p) {
        fcrPos = p.fcrPos;
        marks.clear();
        if (p.marks != null) marks.addAll(p.marks);
        updatedAtMs = System.currentTimeMillis();
    }

    public static int argb(byte color) {
        return switch (color) {
            case AirborneSketchBoard.GREEN -> 0xFF3CFF6A;
            case AirborneSketchBoard.BLUE -> 0xFF3D8BFF;
            default -> 0xFFFF4040;
        };
    }

    public static void paint(GuiGraphics g, WorldMapView view, int x, int y, int w, int h,
                             @Nullable AirborneSketchBoard.Mark preview) {
        paint(g, view, x, y, w, h, preview, null);
    }

    public static void paint(GuiGraphics g, WorldMapView view, int x, int y, int w, int h,
                             @Nullable AirborneSketchBoard.Mark preview, @Nullable BlockPos forFcr) {
        if (view == null) return;
        boolean same = forFcr == null || fcrPos == null || forFcr.equals(fcrPos);
        if (same) {
            for (AirborneSketchBoard.Mark m : marks) {
                draw(g, view, x, y, w, h, m);
            }
        }
        if (preview != null) draw(g, view, x, y, w, h, preview);
    }

    private static void draw(GuiGraphics g, WorldMapView view, int x, int y, int w, int h,
                             AirborneSketchBoard.Mark m) {
        if (m == null) return;
        int col = argb(m.color());
        int[] a = view.worldToScreen(m.x0(), m.z0(), x, y, w, h);
        int[] b = view.worldToScreen(m.x1(), m.z1(), x, y, w, h);
        switch (m.type()) {
            case AirborneSketchBoard.ARROW -> HmdSymbology.drawArrow(g, a[0], a[1], b[0], b[1], col);
            case AirborneSketchBoard.CIRCLE -> {
                int r = Math.max(4, (int) Math.round(Math.hypot(b[0] - a[0], b[1] - a[1])));
                HmdSymbology.drawCircle(g, a[0], a[1], r, col, Math.max(6, 360 / Math.max(12, r)));
            }
            case AirborneSketchBoard.CROSS -> HmdSymbology.drawX(g, a[0], a[1], 7, col);
            default -> HmdSymbology.line(g, a[0], a[1], b[0], b[1], col);
        }
    }
}
