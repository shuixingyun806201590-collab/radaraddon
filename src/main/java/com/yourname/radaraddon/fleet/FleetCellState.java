package com.yourname.radaraddon.fleet;

/**
 * Per-launcher cell picture sent with an FCR weapon row / airborne pylon (FCR-W1): which cells hold a round, which one
 * is in its launch sequence and how far, and how many rounds from this launcher the FCR still tracks in flight.
 * Top-level, no Minecraft types (network fields need top-level classes; the javac stub test compiles it alone).
 */
public final class FleetCellState {
    public static final FleetCellState NONE = new FleetCellState(0, 0, -1, -1, 0);
    public static final int MAX_CELLS = 16;

    /** 0 = not a fleet launcher. */
    public final int cells;
    public final int mask;
    /** Cell in its launch sequence, -1 none. */
    public final int pendingCell;
    /** Launch sequence 0..100 (hatch / ejection until the round leaves), -1 none. */
    public final int launchPct;
    public final int inFlight;

    public FleetCellState(int cells, int mask, int pendingCell, int launchPct, int inFlight) {
        this.cells = Math.max(0, Math.min(MAX_CELLS, cells));
        this.mask = this.cells == 0 ? 0 : mask & ((1 << this.cells) - 1);
        this.pendingCell = pendingCell >= 0 && pendingCell < this.cells ? pendingCell : -1;
        this.launchPct = this.pendingCell < 0 ? -1 : Math.max(0, Math.min(100, launchPct));
        this.inFlight = Math.max(0, Math.min(127, inFlight));
    }

    /** Launch progress of a sequence that has {@code remaining} of {@code openTicks} ticks left. */
    public static int launchPct(int openTicks, int remaining) {
        if (openTicks <= 0) return 100;
        int done = openTicks - Math.max(0, Math.min(openTicks, remaining));
        return done * 100 / openTicks;
    }

    public boolean present() {
        return cells > 0;
    }

    public int loaded() {
        return Integer.bitCount(mask);
    }

    public boolean cellLoaded(int i) {
        return i >= 0 && i < cells && (mask & (1 << i)) != 0;
    }

    public boolean launching() {
        return pendingCell >= 0;
    }
}
