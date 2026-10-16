package com.yourname.radaraddon.client.rcws;

import java.util.ArrayList;
import java.util.List;

/**
 * Per-station and per-display-mode rules for the RCWS screen (UI-002 section 3, PL-002 R4).
 * Pure: no Minecraft types, so the table and the layout arithmetic are tested directly.
 */
public final class RcwsScreenRules {
    /** Space between rail blocks. */
    public static final int RAIL_GAP = 4;
    /** Rail blocks in drawing order; indexes of {@link #railHeights}. */
    public static final RcwsElement[] RAIL = {
            RcwsElement.AMMO_BLOCK, RcwsElement.MISSILE_BLOCK, RcwsElement.MODE_BLOCK,
            RcwsElement.IFF_BLOCK, RcwsElement.FOV_BLOCK};
    static final int[] RAIL_PREF = {40, 30, 32, 32, 48};
    static final int[] RAIL_MIN = {30, 30, 30, 24, 34};
    /** Key-row line pitch and the space between entries. */
    public static final int KEY_LINE = 12;
    public static final int KEY_GAP = 8;

    private RcwsScreenRules() {}

    /**
     * Whether an element is drawn. The rail is cut by station (MG: ammo + FOV only; pod: no missiles);
     * the compact display also drops secondary feed text. Lock symbols never show on the MG station.
     */
    public static boolean visible(RcwsStationKind kind, RcwsElement element, boolean full) {
        if (kind == null || element == null) return false;
        return switch (element) {
            case AMMO_BLOCK, FOV_BLOCK -> true;
            case MISSILE_BLOCK -> kind.hasMissiles();
            case MODE_BLOCK, IFF_BLOCK, TRACK_BOX, LEAD -> kind.canLock();
            case AZIMUTH_LABELS, PITCH_LABELS, RANGE_MARKS, HULL_TEXT -> full;
        };
    }

    /** Whether the station has this action at all (key row, key handling and click zones). */
    public static boolean has(RcwsStationKind kind, RcwsAction action) {
        if (kind == null || action == null) return false;
        return switch (action) {
            case LOCK, LASER, PROX -> kind.canLock();
            case MISSILE -> kind.hasMissiles();
            default -> true;
        };
    }

    /** Bottom key row. Full lists every key the station has; compact keeps only the display toggle. */
    public static List<RcwsAction> keyRow(RcwsStationKind kind, boolean full) {
        List<RcwsAction> out = new ArrayList<>();
        if (!full) {
            out.add(RcwsAction.DISPLAY);
            return out;
        }
        for (RcwsAction a : RcwsAction.values()) {
            if (has(kind, a)) out.add(a);
        }
        return out;
    }

    /** Label next to the display key: what pressing it switches to. */
    public static String displayLabel(boolean full) {
        return full ? "精简显示" : "完整显示";
    }

    /**
     * Heights of the rail blocks for {@code avail} pixels, in {@link #RAIL} order; 0 for a block the
     * station does not draw (it takes no space). Preferred heights when they fit, otherwise every block
     * shrinks towards its minimum in proportion to its slack; never below the minimum.
     */
    public static int[] railHeights(RcwsStationKind kind, int avail) {
        int[] out = new int[RAIL.length];
        int n = 0;
        int pref = 0;
        int slack = 0;
        for (int i = 0; i < RAIL.length; i++) {
            if (!visible(kind, RAIL[i], true)) continue;
            out[i] = RAIL_PREF[i];
            pref += RAIL_PREF[i];
            slack += RAIL_PREF[i] - RAIL_MIN[i];
            n++;
        }
        int total = pref + RAIL_GAP * Math.max(0, n - 1);
        int deficit = total - avail;
        if (deficit <= 0 || n == 0) return out;
        if (deficit >= slack) {
            for (int i = 0; i < RAIL.length; i++) if (out[i] > 0) out[i] = RAIL_MIN[i];
            return out;
        }
        int taken = 0;
        for (int i = 0; i < RAIL.length; i++) {
            if (out[i] == 0) continue;
            int take = deficit * (RAIL_PREF[i] - RAIL_MIN[i]) / slack;
            out[i] -= take;
            taken += take;
        }
        for (int i = RAIL.length - 1; i >= 0 && taken < deficit; i--) {
            while (out[i] > 0 && out[i] > RAIL_MIN[i] && taken < deficit) {
                out[i]--;
                taken++;
            }
        }
        return out;
    }

    /** Total rail height including gaps, for heights from {@link #railHeights}. */
    public static int railTotal(int[] heights) {
        int sum = 0;
        int n = 0;
        for (int h : heights) {
            if (h <= 0) continue;
            sum += h;
            n++;
        }
        return sum + RAIL_GAP * Math.max(0, n - 1);
    }

    /**
     * Places key-row entries of the given widths left to right and wraps whole entries, never cutting
     * one. Returns {x, line} per entry, x relative to the row start.
     */
    public static int[][] wrapKeys(int[] widths, int maxW) {
        int[][] out = new int[widths.length][2];
        int x = 0;
        int line = 0;
        for (int i = 0; i < widths.length; i++) {
            int w = Math.max(0, widths[i]);
            if (x > 0 && x + w > maxW) {
                x = 0;
                line++;
            }
            out[i][0] = x;
            out[i][1] = line;
            x += w + KEY_GAP;
        }
        return out;
    }

    public static int keyLines(int[][] placed) {
        int lines = 0;
        for (int[] p : placed) lines = Math.max(lines, p[1] + 1);
        return Math.max(1, lines);
    }

    /** Height the key row needs below the feed (lines plus a little padding). */
    public static int keyRowHeight(int lines) {
        return Math.max(1, lines) * KEY_LINE + 4;
    }
}
