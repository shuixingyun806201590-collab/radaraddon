package com.yourname.radaraddon.deadlystrike.learn;

import java.util.UUID;

/** Named guidance source. IR does not satisfy an active-radar support check. */
public final class DsLearnGuide {
    public static final String SHOT = "radaraddon_learn_shot";
    public static final String GUIDE = "radaraddon_learn_guide";
    public static final String NONE = "NONE";
    public static final String IR = "IR";
    public static final String ARH = "ARH";
    public static final String GPS = "GPS";
    public static final String PROPORTIONAL = "PROPORTIONAL";
    private DsLearnGuide() {}

    public static boolean known(String source) {
        return NONE.equals(source) || supported(source);
    }

    /** Fighter AAM and the xgetl ground missile. Other seekers stay on their old route. */
    public static boolean supported(String source) {
        return IR.equals(source) || ARH.equals(source) || GPS.equals(source) || PROPORTIONAL.equals(source);
    }

    public static long reserve(DsLearnLease lease, long tick, String source, long target, String provider, long team, double range) {
        if (!supported(source) || !DsLearnContract.safe(provider) || team <= 0L || target < 0L) return 0L;
        return DsLearnTrace.reserve(lease, tick, source, target, provider, team, range);
    }

    public static boolean confirm(long shot, UUID entity) { return DsLearnTrace.confirm(shot, entity); }
    public static void abandon(long shot) { DsLearnTrace.abandon(shot); }
    public static String source(long shot) { return DsLearnTrace.source(shot); }

    public static boolean support(long shot, String source, long target, long team, int generation, long tick) {
        return DsLearnTrace.support(shot, source, target, team, generation, tick);
    }

    public static boolean transfer(long shot, UUID next, long tick) { return DsLearnTrace.transfer(shot, next, tick); }

    public static boolean note(long shot, String victim, double applied, boolean killed, boolean friendly, long tick) {
        return DsLearnTrace.note(shot, victim, applied, killed, friendly, tick);
    }
}
