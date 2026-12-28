package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-4A (PL-022 #1 #3 #5 #9 #11): what a soldier calls out, and when. A call rides the soldier's own synced int
 * (SiegeSoldier.DATA_SHOUT = line << 24 | game tick & 0xFFFFFF; vanilla entity data, no packet of this mod's); the client draws
 * the translated line above the head for {@link #SHOW} ticks within {@link #RANGE} blocks (not through walls). Rate: one line a
 * squad per {@link #SQUAD_GAP} ticks; replies (COVERING, IN_POSITION) are never held back; urgent lines (MAN_DOWN, DRONE, ARTY)
 * skip the squad gap but each comes at most once a squad per {@link #URGENT_GAP} ticks. Pure Java, top-level.
 */
public final class SoldierShout {
    /** 0 = no line (the entity data default). */
    public static final int NONE = 0, CONTACT = 1, MOVING = 2, COVERING = 3, RELOAD = 4, SUPPRESS = 5, FLANK = 6, IN_POSITION = 7,
            MAN_DOWN = 8, DRONE = 9, ARTY = 10,
            // reserved for SOLDIER-4B / 4C
            GRENADE = 11, SMOKE = 12, CLEAR = 13, FALL_BACK = 14;
    public static final int COUNT = 15;
    static final String[] KEYS = {"none", "contact", "moving", "covering", "reload", "suppress", "flank", "in_position",
            "man_down", "drone", "arty", "grenade", "smoke", "clear", "fall_back"};
    public static final int SQUAD_GAP = 60, URGENT_GAP = 200, SHOW = 40;
    /** The client clock may lag the server's by up to this many ticks (it is corrected every 20). */
    public static final int LAG = 10;
    public static final double RANGE = 32;
    static final int MASK = 0xFFFFFF;

    private SoldierShout() {}

    public static int encode(int line, long tick) {
        return (clamp(line) << 24) | (int) (tick & MASK);
    }

    public static int line(int code) {
        return clamp(code >>> 24);
    }

    public static int clamp(int line) {
        return line >= 0 && line < COUNT ? line : NONE;
    }

    /** Translation key of a line (lang: radaraddon.soldier.shout.<key>). */
    public static String key(int line) {
        return "radaraddon.soldier.shout." + KEYS[clamp(line)];
    }

    /** Ticks since the call, from the 24-bit stamp (wraps); negative when the client clock lags the stamp. */
    public static int age(int code, long clientTick) {
        int d = (int) ((clientTick - (code & MASK)) & MASK);
        return d > MASK / 2 ? d - (MASK + 1) : d;
    }

    /** Should the line still be drawn at this client tick. */
    public static boolean showing(int code, long clientTick) {
        if (line(code) == NONE) return false;
        int a = age(code, clientTick);
        return a >= -LAG && a < SHOW;
    }

    /** Vocal delivery only. Text, order relay and squad cadence remain authoritative. */
    public static final int VOICE_REPLY = 1, VOICE_MOVE = 2, VOICE_ALARM = 3, VOICE_CHARGE = 4;
    public static int voice(int line) {
        if (clamp(line) == NONE) return 0;
        if (urgent(line) || line == GRENADE) return VOICE_ALARM;
        if (line == CONTACT || line == SUPPRESS || line == FLANK) return VOICE_CHARGE;
        return reply(line) || line == RELOAD ? VOICE_REPLY : VOICE_MOVE;
    }

    public static boolean reply(int line) {
        return line == COVERING || line == IN_POSITION;
    }

    public static boolean urgent(int line) {
        return line == MAN_DOWN || line == DRONE || line == ARTY || line == FALL_BACK;   // SOLDIER-4B1: "fall back"
    }

    /**
     * May the squad call this line now. squadLast: tick of the squad's last ordinary call; urgentLast: per line, tick it was last
     * called (index = line). Does not record; {@link #record} does.
     */
    public static boolean allow(long squadLast, long[] urgentLast, long now, int line) {
        line = clamp(line);
        if (line == NONE) return false;
        if (reply(line)) return true;
        if (urgent(line)) return now - urgentLast[line] >= URGENT_GAP;
        return now - squadLast >= SQUAD_GAP;
    }

    /** Records a call; returns the new squad-last tick (replies and urgent lines do not move it). */
    public static long record(long squadLast, long[] urgentLast, long now, int line) {
        line = clamp(line);
        if (urgent(line)) { urgentLast[line] = now; return squadLast; }
        if (reply(line)) return squadLast;
        return now;
    }

    /**
     * The line a state change calls for (SOLDIER-4A #1 #5 #9): moving up - the flank (odd member) "flanking", the others
     * "moving"; a reload with a squad mate within 8 blocks. NONE otherwise.
     */
    public static int forState(int before, int after, int member, boolean mateWithin8) {
        return forState(before, after, member, mateWithin8, false);
    }

    /** SOLDIER-4B1: smoke - this bound is covered by a squad mate's smoke: the thrower calls SMOKE, the bounder calls nothing. */
    public static int forState(int before, int after, int member, boolean mateWithin8, boolean smoke) {
        if (smoke && after == SoldierBrain.ADVANCE && before != SoldierBrain.ADVANCE && member % 2 == 0) return NONE;
        if (after == SoldierBrain.ADVANCE && before != SoldierBrain.ADVANCE) return member % 2 == 1 ? FLANK : MOVING;
        if (after == SoldierBrain.RELOAD && before != SoldierBrain.RELOAD && mateWithin8) return RELOAD;
        return NONE;
    }

    /** The answer a line gets from the nearest covering squad mate (MOVING -> COVERING), or NONE. */
    public static int answer(int line) {
        return line == MOVING ? COVERING : NONE;
    }

    /** The flanker reached its spot (within 2 blocks): "in position". */
    public static boolean inPosition(int member, double distToSpot) {
        return member % 2 == 1 && distToSpot <= 2;
    }

    /** Index of the nearest distance within range (the squad mate who calls "man down", 24 blocks), or -1. */
    public static int nearestWithin(double[] dist, double range) {
        int best = -1;
        for (int i = 0; i < dist.length; i++) if (dist[i] <= range && (best < 0 || dist[i] < dist[best])) best = i;
        return best;
    }

    public static final double MAN_DOWN_RANGE = 24, RELOAD_MATE = 8;

    public static long[] fresh() {
        long[] u = new long[COUNT];
        java.util.Arrays.fill(u, Long.MIN_VALUE / 2);
        return u;
    }
}
