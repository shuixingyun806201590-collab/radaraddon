package com.yourname.radaraddon.worldgen.continent;

/**
 * The same integer geometry is used for block placement, line-of-flight checks and distant meshes.
 * Both end columns belong to the span. deckY is the surface block, not the first air block.
 */
public record TrunkBridgeSpan(int x0, int z0, int x1, int z1, int deckY, int depth, int kind) {
    public static final int H1 = 1, H2 = 2, H3 = 3, R1 = 4, R2 = 5, R3 = 6;
    public static final int TOWER_HEIGHT = 40, BOX_DEPTH = 3, MIN_CABLE_LENGTH = 168; // leave four blocks between the two 40-block fans

    // Offsets are measured to block centres. The first obstacle lies outside the travel envelope.
    public static final int ROAD_EDGE = 8, RAIL_EDGE = 5;
    public static final int STAYS = 7, STAY_SIDE = ROAD_EDGE + 1, STAY_RISE = 2;
    public static final int TOWER_TOE = STAY_SIDE + 3, LEG_BASE = STAY_SIDE - 2, LEG_KNEE = 7;
    public static int stayArm(int i) { return 10 + 5 * i; }
    public static int stayHeight(int i) { return 20 + 3 * i; }
    public static int towerSide(int h) {
        return STAY_SIDE - (int) Math.round(Math.max(0, h - LEG_KNEE) * (STAY_SIDE - 1.0) / (TOWER_HEIGHT - LEG_KNEE));
    }

    public static int legCentre(int h) { return towerSide(h) + 1; }
    /** The catalogue knows representative depth only. Keep both distant pier meshes coincident. */
    public int proxyFootY() { return Math.max(-64, deckY - Math.max(6, depth) - 3); }

    /** sea also covers a broad navigable channel. Deep dry cuts have priority over length alone. */
    public static int classify(boolean rail, int length, int depth, boolean sea) {
        if (rail) {
            if (!sea && depth >= 24 && length >= 60 && length <= 140) return R3;
            return (sea && length >= 90) || length > 120 ? R2 : R1;
        }
        if (sea && length >= MIN_CABLE_LENGTH) return H2;
        return !sea && depth >= 24 && length >= 48 && length <= 120 ? H3 : H1;
    }

    /** Project the same anchor onto its block column in generation and rendering. */
    public int blockX(int along, int lateral) {
        double dx = x1-x0, dz = z1-z0;
        return x0 + (int)Math.round((along*dx - lateral*dz) / Math.max(1,Math.hypot(dx,dz)));
    }

    public int blockZ(int along, int lateral) {
        double dx = x1-x0, dz = z1-z0;
        return z0 + (int)Math.round((along*dz + lateral*dx) / Math.max(1,Math.hypot(dx,dz)));
    }

    public boolean diagonal() { return x0 != x1 && z0 != z1; }

    public boolean rail() { return kind >= R1; }
    public int length() { return (int) Math.round(Math.hypot((double) x1 - x0, (double) z1 - z0)); }

    /** Includes the toe of the cutwater, so chunk clamping never cuts off its point. */
    public int halfWidth() {
        return switch (kind) {
            case H1 -> ROAD_EDGE + 1;
            case H2 -> TOWER_TOE;
            case R1, R2 -> RAIL_EDGE + 1;
            default -> deckHalfWidth();
        };
    }

    public int deckHalfWidth() { return deckHalfWidth(diagonal()); }

    /** A curved campaign track is unrolled onto the x axis. Its original heading selects chord thickness. */
    public int deckHalfWidth(boolean oblique) {
        if (!rail()) return ROAD_EDGE;
        return RAIL_EDGE + ((kind == R1 || kind == R2) && oblique ? 1 : 0);
    }

    public int archSide() { return deckHalfWidth() - 2; }

    public int topY() {
        return deckY + switch (kind) {
            case H2 -> TOWER_HEIGHT;
            case R1, R2 -> 7;
            case R3 -> 8;
            default -> 2;
        };
    }

    /** End bays absorb the remainder. Never squeeze adjacent piers to fit a short last bay. */
    public int pierPitch() {
        return switch (kind) {
            case H1 -> 28;
            case R1 -> 20;
            case R2 -> 42;
            case H2 -> length() - 2 * (length() / 4);
            default -> 0;
        };
    }

    public int pierCount() {
        if (kind == H2) return 2;
        int pitch = pierPitch();
        if (pitch == 0) return 0;
        int max = kind == R1 ? 22 : kind == R2 ? 48 : 32;
        return length() <= max ? 0 : 1 + (length() - max - 1) / pitch;
    }

    public int pierAlong(int zeroBasedIndex) {
        int pitch = pierPitch();
        return (length() - (pierCount() - 1) * pitch) / 2 + zeroBasedIndex * pitch;
    }

    public int nearestPier(int along) {
        int count = pierCount();
        if (count == 0) return -10_000;
        int index = Math.floorDiv(along - pierAlong(0) + pierPitch() / 2, pierPitch());
        return pierAlong(Math.max(0, Math.min(index, count - 1)));
    }

    /** Upper chord of the two independent canyon ribs. Springings stay above the valley floor. */
    public int archY(int along) {
        int len = Math.max(1, length());
        double u = (2.0 * along - len) / len;
        double rise = Math.max(1, Math.min(depth - 9, len * .31));
        return deckY - (kind == R3 ? 5 : 3) - (int) Math.round(rise * u * u);
    }
}
