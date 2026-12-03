package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.block.entity.AirborneMissileTrack;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.client.hmd.AirborneHmdHud;
import com.yourname.radaraddon.client.hmd.HmdSymbology;
import com.yourname.radaraddon.radar.AirborneCaptureState;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * 机载雷达三张图共用的目标符号。顶层类，不挂在 Screen 上。
 */
public final class AirborneScopeMarks {

    public static final int SKIP = 0;
    public static final int FRIEND = 1;
    public static final int BAR = 2;
    public static final int SELECT = 3;
    public static final int SOFT = 4;
    public static final int LOCK = 5;
    public static final int DEGRADED = 6;

    private AirborneScopeMarks() {}

    public static int kind(AirborneRadarTarget t, long primary, List<Long> locked,
                           boolean selected, boolean cue) {
        if (t == null) return SKIP;
        if (t.iffFriend()) return FRIEND;
        if (t.shipId() == 0L) return SKIP; // Suppression snow is not a target.
        if (t.captureState() >= AirborneCaptureState.MEMORY || t.captureState() < 0
                || AirborneContactStyle.degraded(t.trackState(), t.quality(), t.jammed())) return DEGRADED;
        boolean requested = t.shipId() == primary || locked != null && locked.contains(t.shipId());
        if (t.captureState() == AirborneCaptureState.TRACKING && t.shipId() == primary) return LOCK;
        if (t.captureState() == AirborneCaptureState.TRACKING && requested) return SOFT;
        if (selected || cue || requested) return SELECT;
        return BAR;
    }

    /** AR-1：光电头瞄锁定的目标（旧的“吊舱 500 格内强制点亮”已删除）。 */
    public static boolean eo(long eoLockId, AirborneRadarTarget t) {
        return eoLockId != 0L && t != null && t.shipId() == eoLockId;
    }

    public static int kind(AirborneRadarTarget t, long primary, List<Long> locked,
                           boolean selected, boolean cue, boolean eo) {
        return kind(t, primary, locked, selected, cue, eo, true);
    }

    public static int kind(AirborneRadarTarget t, long primary, List<Long> locked,
                           boolean selected, boolean cue, boolean eo, boolean stableDisplay) {
        if (eo && t != null && t.shipId() != 0L) {
            if (t.iffFriend()) return FRIEND;
            return t.shipId() == primary ? LOCK : SOFT;
        }
        int k = kind(t, primary, locked, selected, cue);
        if (!stableDisplay && (k == LOCK || k == SOFT)) return SELECT;
        if (eo && (k == BAR || k == SELECT)) return SOFT;
        return k;
    }

    public static boolean inertialOn(List<AirborneMissileTrack> missiles, long shipId) {
        if (missiles == null || shipId == 0L) return false;
        for (AirborneMissileTrack m : missiles) {
            if (m != null && m.guided() && !m.seekerActive() && m.targetShip() == shipId) return true;
        }
        return false;
    }

    public static Vec3 ownVel(Level level, BlockPos pos) {
        if (level != null && pos != null && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
            if (ship != null) {
                Vec3 v = VS2ReflectionHelper.getShipVelocity(ship);
                if (v != null) return v;
            }
        }
        return Vec3.ZERO;
    }

    public static String rangeText(double meters) {
        return String.format("R %.1f", meters / 1000.0);
    }

    public static String vcText(Vec3 origin, Vec3 ownVel, Vec3 tgtPos, Vec3 tgtVel) {
        int vc = (int) Math.round(AirborneHmdHud.closingMs(
                origin == null ? Vec3.ZERO : origin,
                ownVel == null ? Vec3.ZERO : ownVel,
                tgtPos == null ? Vec3.ZERO : tgtPos,
                tgtVel == null ? Vec3.ZERO : tgtVel));
        return String.format("VC %+d", vc);
    }

    public static void pixel(PixelCanvas c, int px, int py, int kind, int col) {
        if (c == null || kind == SKIP) return;
        int argb = 0xFF000000 | (col & 0x00FFFFFF);
        switch (kind) {
            case FRIEND -> {
                c.hLine(px - 3, px + 3, py, argb);
                c.hLine(px - 1, px + 1, py - 2, argb);
            }
            case SELECT -> {
                c.hLine(px - 3, px + 3, py, argb);
                c.vLine(px - 4, py - 2, py + 2, argb);
                c.vLine(px + 4, py - 2, py + 2, argb);
            }
            case SOFT -> corners(c, px, py, 5, argb);
            case DEGRADED -> {
                corners(c, px, py, 5, argb);
                c.fill(px, py, px + 1, py + 1, argb);
            }
            case LOCK -> box(c, px, py, 5, argb);
            default -> c.hLine(px - 3, px + 3, py, argb);
        }
    }

    public static void pixelIog(PixelCanvas c, int px, int py, int col) {
        int argb = 0xFF000000 | (col & 0x00FFFFFF);
        c.circle(px, py, 7, argb);
        c.hLine(px - 1, px + 1, py - 9, argb);
    }

    public static void pixelLockReadout(PixelCanvas c, int px, int py, String range, String vc, int col) {
        PpiText.drawTiny(c, range, px + 7, py - 8, 0xFF000000 | (col & 0x00FFFFFF));
        PpiText.drawTiny(c, vc, px + 7, py - 2, 0xFF000000 | (col & 0x00FFFFFF));
    }

    public static void pixelTriangle(PixelCanvas c, int px, int py, double vx, double vy, int col) {
        int argb = 0xFF000000 | (col & 0x00FFFFFF);
        double len = Math.hypot(vx, vy);
        double ux = len < 1.0e-4 ? 0 : vx / len;
        double uy = len < 1.0e-4 ? -1 : vy / len;
        int tx = px + (int) Math.round(ux * 3);
        int ty = py + (int) Math.round(uy * 3);
        int bx = px - (int) Math.round(ux * 2);
        int by = py - (int) Math.round(uy * 2);
        int lx = bx + (int) Math.round(-uy * 2);
        int ly = by + (int) Math.round(ux * 2);
        int rx = bx - (int) Math.round(-uy * 2);
        int ry = by - (int) Math.round(ux * 2);
        c.line(tx, ty, lx, ly, argb);
        c.line(tx, ty, rx, ry, argb);
        c.line(lx, ly, rx, ry, argb);
    }

    public static void pixelDashed(PixelCanvas c, int x0, int y0, int x1, int y1, int col) {
        int argb = 0xFF000000 | (col & 0x00FFFFFF);
        double dx = x1 - x0;
        double dy = y1 - y0;
        double len = Math.hypot(dx, dy);
        if (len < 1.5) {
            c.line(x0, y0, x1, y1, argb);
            return;
        }
        double ux = dx / len;
        double uy = dy / len;
        for (double t = 0; t < len; t += 5.0) {
            int a = (int) t;
            int b = (int) Math.min(len, t + 3.0);
            c.line(x0 + (int) (ux * a), y0 + (int) (uy * a),
                    x0 + (int) (ux * b), y0 + (int) (uy * b), argb);
        }
    }

    public static void gui(GuiGraphics g, int px, int py, int kind, int col) {
        if (g == null || kind == SKIP) return;
        switch (kind) {
            case FRIEND -> {
                HmdSymbology.hLine(g, px - 6, px + 6, py, col);
                HmdSymbology.hLine(g, px - 3, px + 3, py - 4, col);
            }
            case SELECT -> {
                HmdSymbology.hLine(g, px - 6, px + 6, py, col);
                HmdSymbology.vLine(g, px - 8, py - 5, py + 5, col);
                HmdSymbology.vLine(g, px + 8, py - 5, py + 5, col);
            }
            case SOFT -> HmdSymbology.drawBox(g, px, py, 6, col, true);
            case DEGRADED -> {
                HmdSymbology.drawBox(g, px, py, 7, col, true);
                g.fill(px, py, px + 1, py + 1, col);
            }
            case LOCK -> HmdSymbology.drawBox(g, px, py, 6, col, false);
            default -> HmdSymbology.hLine(g, px - 5, px + 6, py, col);
        }
    }

    public static void guiIog(GuiGraphics g, int px, int py, int col) {
        HmdSymbology.drawHudRing(g, px, py, 9, col);
        HmdSymbology.hLine(g, px - 2, px + 2, py - 12, col);
    }

    public static void guiLockReadout(GuiGraphics g, Font font, int px, int py,
                                      String range, String vc, int col) {
        if (font == null) return;
        HmdSymbology.text(g, font, range, px + 8, py - 10, col);
        HmdSymbology.text(g, font, vc, px + 8, py - 1, col);
    }

    public static void guiTriangle(GuiGraphics g, int px, int py, double vx, double vy, int col) {
        double len = Math.hypot(vx, vy);
        double ux = len < 1.0e-4 ? 0 : vx / len;
        double uy = len < 1.0e-4 ? -1 : vy / len;
        int tx = px + (int) Math.round(ux * 5);
        int ty = py + (int) Math.round(uy * 5);
        int bx = px - (int) Math.round(ux * 3);
        int by = py - (int) Math.round(uy * 3);
        int lx = bx + (int) Math.round(-uy * 3);
        int ly = by + (int) Math.round(ux * 3);
        int rx = bx - (int) Math.round(-uy * 3);
        int ry = by - (int) Math.round(ux * 3);
        HmdSymbology.line(g, tx, ty, lx, ly, col);
        HmdSymbology.line(g, tx, ty, rx, ry, col);
        HmdSymbology.line(g, lx, ly, rx, ry, col);
    }

    private static void box(PixelCanvas c, int px, int py, int h, int col) {
        c.hLine(px - h, px + h, py - h, col);
        c.hLine(px - h, px + h, py + h, col);
        c.vLine(px - h, py - h, py + h, col);
        c.vLine(px + h, py - h, py + h, col);
    }

    private static void corners(PixelCanvas c, int px, int py, int h, int col) {
        int L = 2;
        c.hLine(px - h, px - h + L, py - h, col);
        c.hLine(px + h - L, px + h, py - h, col);
        c.hLine(px - h, px - h + L, py + h, col);
        c.hLine(px + h - L, px + h, py + h, col);
        c.vLine(px - h, py - h, py - h + L, col);
        c.vLine(px + h, py - h, py - h + L, col);
        c.vLine(px - h, py + h - L, py + h, col);
        c.vLine(px + h, py + h - L, py + h, col);
    }
}
