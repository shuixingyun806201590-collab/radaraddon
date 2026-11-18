package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-3 (user 11-09 "关于ai和玩家对枪 我希望能参考CS2的玩家的对枪思路 比如大拉和Peak"): a soldier's gunfight habits, after
 * how CS2 players duel (research note, docs/ai/reference/soldier-ai-research.md):
 * <ul>
 * <li>Holding an angle (架点): after losing a target, a soldier in cover keeps its weapon up on the spot it was last seen for
 * {@link #ANGLE_MAX} ticks - a pre-aimed soldier answers faster ({@link #REACT_PREAIM} vs {@link #REACT} ticks).</li>
 * <li>Peeks: a shoulder peek (小拉 / 晃身, {@link #SHOULDER_OFF} blocks out, a short look, back) to bait or get information; a
 * wide swing (大拉, {@link #WIDE_OFF} blocks out and {@link #WIDE_FORWARD} forward) to catch a player holding a tight angle off
 * his crosshair. A player who stood still when last seen is probably holding an angle: swing wide more often.</li>
 * <li>Counter-strafe (急停): no round while still moving - a soldier fires once it has stood still {@link #STOP_TICKS} ticks.</li>
 * <li>Trade (补枪): when a squad mate falls, a soldier near him swings wide at the killer's spot at once.</li>
 * </ul>
 * Pure Java, top-level.
 */
public final class SoldierDuel {
    public static final int NONE = 0, SHOULDER = 1, WIDE = 2;
    /** Ticks from seeing a target to the first round: pre-aimed (weapon up on the angle) / not. */
    public static final int REACT_PREAIM = 4, REACT = 8;
    /** Ticks standing still before a round (counter-strafe). */
    public static final int STOP_TICKS = 2;
    /** Holding an angle at most this long; a peek window after losing a target; one peek's longest run; rest between peeks. */
    public static final int ANGLE_MAX = 60, PEEK_WINDOW = 240, PEEK_RUN = 40, PEEK_REST = 80;
    /** A shoulder peek looks out this long before going back. */
    public static final int SHOULDER_LOOK = 6;
    public static final double SHOULDER_OFF = 1.3, WIDE_OFF = 4.0, WIDE_FORWARD = 1.5;
    /** Last seen standing within this many blocks of where it was seen before: holding an angle. */
    public static final double STILL = 1.5;

    private SoldierDuel() {}

    /** The peek to make: none without a known spot; a trade always swings wide; from cover, a holder is swung wide more often. */
    public static int choose(boolean inCover, boolean known, boolean trade, boolean targetHolding, double r) {
        return choose(inCover, known, trade, targetHolding, NONE, r);
    }

    /**
     * As above, with the last peek: CS2 players bait a shot with a shoulder / jiggle peek and then swing wide while the holder is
     * off balance, and default to the jiggle when they lack information, swinging wide when they know where the holder sits
     * (community peeking guides, research note). So: right after a shoulder peek, wide; a holder seen standing still (we know
     * where he is): mostly wide; otherwise mostly a shoulder peek.
     */
    public static int choose(boolean inCover, boolean known, boolean trade, boolean targetHolding, int lastPeek, double r) {
        if (!known) return NONE;
        if (trade) return WIDE;
        if (!inCover) return NONE;
        if (lastPeek == SHOULDER) return WIDE;
        if (targetHolding) return r < 0.7 ? WIDE : SHOULDER;
        return r < 0.7 ? SHOULDER : WIDE;
    }

    /** Where to step for a peek from (px, pz) at a threat at (tx, tz): to the side (side = +1 / -1), and forward for a wide swing. */
    public static double[] peekPoint(double px, double pz, double tx, double tz, int type, int side) {
        double dx = tx - px, dz = tz - pz, d = Math.max(1e-6, Math.hypot(dx, dz));
        double ux = dx / d, uz = dz / d;
        double off = type == WIDE ? WIDE_OFF : SHOULDER_OFF, fwd = type == WIDE ? WIDE_FORWARD : 0;
        return new double[]{px - uz * side * off + ux * fwd, pz + ux * side * off + uz * fwd};
    }

    /** Ticks before the first round at a target just seen. */
    public static int react(boolean preAimed) {
        return preAimed ? REACT_PREAIM : REACT;
    }

    /** A round may go: the soldier has stood still long enough (counter-strafe). */
    public static boolean mayFire(int stoppedTicks) {
        return stoppedTicks >= STOP_TICKS;
    }

    /** SOLDIER-4B3: a stand-off (both sides behind a corner): the target lost under 10 s ago, its last spot within 8 blocks, no sight for 5 s. */
    public static boolean standoff(int lostTicks, double distToLastSeen, int noSightTicks) {
        return lostTicks < 200 && distToLastSeen <= 8 && noSightTicks >= 100;
    }
}
