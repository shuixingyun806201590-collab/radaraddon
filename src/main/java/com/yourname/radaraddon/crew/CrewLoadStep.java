package com.yourname.radaraddon.crew;

/**
 * CREW-P3 (card 3.1, review 8.2 H5, code review r1 M2 / L2): one load of a real item from the vehicle into the breech - the
 * port's whole sequence, pure, over {@link CrewLoadOps} (the game's {@code CrewAmmoPort} and the GV bench run this same code):
 * <ol>
 * <li>the bore must be where this item goes in ({@link CrewAmmoRules#needs});</li>
 * <li>the kind by what is aboard ({@link CrewAmmoRules#pick}: no cartridge aboard, no shot taken; no HE, nothing);</li>
 * <li>CBC's dry run on a peeked copy (nothing taken while it would refuse);</li>
 * <li>one item taken, a copy kept, pushed through the breech;</li>
 * <li>loaded only if the bore moved accordingly ({@link CrewAmmoRules#accepted}) - else our round goes back (the one CBC handed
 * back if it is ours, else the copy) and anything else it handed back stays aboard too;</li>
 * <li>loaded: whatever CBC handed back (the spent cartridge) stays aboard.</li>
 * </ol>
 * After a refusal the next try waits {@link #RETRY_TICKS}. Nothing is ever made up or eaten. Top-level.
 */
public final class CrewLoadStep<T> {
    public static final long RETRY_TICKS = 5;
    public static final int LOADED = 0, WAIT = 1, BORE_ELSEWHERE = 2, NONE_ABOARD = 3, DRY_RUN_REFUSED = 4, TAKE_FAILED = 5, NOT_TAKEN = 6;

    private long retryAt = Long.MIN_VALUE;
    /** Kind of the last shot pushed in (CrewAmmoRules.AP / HE), -1 = none yet. */
    public int lastShotKind = -1;
    /** Kind tried by the last call that got as far as picking one (-1 = none). */
    public int lastKind = -1;
    /** Code review r2 H2: the shot now in the breech was pushed in by this crew (from the vehicle's rounds). */
    private boolean ownShot;

    /**
     * A round just left the barrel: was its shot the crew's own? False = it was in the breech when the crew took the gun (the
     * AI's, from its virtual magazine: the caller charges that magazine). Reset either way.
     */
    public boolean takeOwnShot() {
        boolean own = ownShot;
        ownShot = false;
        return own;
    }

    public int load(CrewLoadOps<T> ops, boolean cartridge, boolean he, long now) {
        if (now < retryAt) return WAIT;
        int before = ops.bore();
        if (before != CrewAmmoRules.needs(cartridge)) return BORE_ELSEWHERE;
        int[] n = ops.counts();
        int kind = CrewAmmoRules.pick(cartridge, he, n[0], n[1], n[2]);
        lastKind = kind;
        if (kind == CrewAmmoRules.NONE) return retry(now, NONE_ABOARD);
        T probe = ops.peek(kind);
        if (probe == null || ops.empty(probe) || ops.insert(probe, true) == probe) return retry(now, DRY_RUN_REFUSED);
        T item = ops.take(kind);
        if (item == null || ops.empty(item)) return retry(now, TAKE_FAILED);
        T copy = ops.copy(item);                                    // CBC may shrink the stack it is handed
        T back = ops.insert(item, false);
        int after = ops.bore();
        boolean other = back != null && back != item && !ops.empty(back);
        if (!CrewAmmoRules.accepted(before, after, cartridge)) {
            if (other && ops.sameKind(back, copy)) {
                ops.keep(back);                                     // CBC handed our round back
            } else {
                ops.keep(copy);
                if (other) ops.keep(back);                          // review r1 L2: a spent cartridge pushed out stays aboard
            }
            return retry(now, NOT_TAKEN);
        }
        if (other) ops.keep(back);                                  // the spent cartridge (real) stays aboard
        if (kind != CrewAmmoRules.CARTRIDGE) {
            lastShotKind = kind;
            ownShot = true;
        }
        return LOADED;
    }

    private int retry(long now, int result) {
        retryAt = now + RETRY_TICKS;
        return result;
    }
}
