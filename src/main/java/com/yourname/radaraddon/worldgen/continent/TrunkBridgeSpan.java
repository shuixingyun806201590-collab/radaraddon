package com.yourname.radaraddon.worldgen.continent;

/**
 * The same integer geometry is used for block placement, line-of-flight checks and distant meshes.
 * Both end columns belong to the span. deckY is the surface block, not the first air block.
 */
public record TrunkBridgeSpan(int x0, int z0, int x1, int z1, int deckY, int depth, int kind) {
    public static final int H1 = 1, H2 = 2, H3 = 3, R1 = 4, R2 = 5, R3 = 6;
    public static final int TOWER_HEIGHT = 40, BOX_DEPTH = 3, MIN_CABLE_LENGTH = 168; // leave four blocks between the two 40-block fans

    public static final int STAYS = 7;
    public static int stayArm(int i) { return 10 + 5 * i; }
    public static int stayHeight(int i) { return 20 + 3 * i; }
    public static int towerSide(int h) {
        return 6 - (int) Math.round(Math.max(0, h - 7) * 5.0 / (TOWER_HEIGHT - 7));
    }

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
            case H1, R2 -> 6;
            case H2 -> 9;
            case H3, R1 -> 5;
            default -> 4;
        };
    }

    public int deckHalfWidth() {
        return switch (kind) {
            case H1, H2, H3 -> 5;
            case R2 -> 4;
            default -> 3;
        };
    }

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
