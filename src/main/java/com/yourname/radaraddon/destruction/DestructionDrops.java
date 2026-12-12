package com.yourname.radaraddon.destruction;

/**
 * Whether a broken block drops itself as an item. Vanilla explosions drop with chance 1/power; ours used to drop
 * every block, so one bomb spawned thousands of item entities. Ship blocks never drop (they would land in the far
 * shipyard or rain onto the deck), and each blast has a hard cap. Pure, testable without Minecraft.
 */
public final class DestructionDrops {
    public static final int MAX_PER_BLAST = 48;

    private DestructionDrops() {}

    // onRemove and neighbour updates can spill inventories independently of the block loot roll.
    // Scope the veto to the synchronous ship callback, never a radius or a later tick.
    private static final ThreadLocal<Integer> SHIP_DEPTH = new ThreadLocal<>();

    static void enterShip() {
        Integer depth = SHIP_DEPTH.get();
        SHIP_DEPTH.set(depth == null ? 1 : depth + 1);
    }

    static void leaveShip() {
        int depth = SHIP_DEPTH.get();
        if (depth == 1) SHIP_DEPTH.remove();
        else SHIP_DEPTH.set(depth - 1);
    }

    public static boolean suppressShipSpill() { return SHIP_DEPTH.get() != null; }

    public static double chance(double power) {
        if (!(power > 0) || !Double.isFinite(power)) return 0.0;
        return Math.min(1.0, 1.0 / Math.max(1.0, power));
    }

    public static boolean roll(long shipId, double power, int dropsSoFar, double random01) {
        if (shipId != 0L || dropsSoFar >= MAX_PER_BLAST) return false;
        return random01 < chance(power);
    }
}
