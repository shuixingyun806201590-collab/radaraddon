package com.yourname.radaraddon.limb;

/** Opt-in per-thread timing. One summary every 40 simulation ticks, no world references. */
public final class LimbToolTrace {
    public static final boolean ON=Boolean.getBoolean("radaraddon.limbTrace");
    private static final ThreadLocal<LimbToolTrace> TIMES=ThreadLocal.withInitial(LimbToolTrace::new);
    private long tick, total, peak, sample, worstAt;
    private int ticks, arms, maxArms;

    static void record(long now,long elapsed,boolean client) {
        LimbToolTrace c=TIMES.get();
        if(c.tick!=now) {
            if (c.sample>c.peak) { c.peak=c.sample; c.worstAt=c.tick; }
            c.maxArms=Math.max(c.maxArms,c.arms);
            if (c.arms>0 && ++c.ticks>=40) {
                com.mojang.logging.LogUtils.getLogger().info("[limb-time] client={} armsMax={} avgUs={} maxUs={} worstT={}",
                        client,c.maxArms,c.total/40000,c.peak/1000,c.worstAt);
                c.total=c.peak=c.maxArms=c.ticks=0;
            }
            c.tick=now; c.sample=0; c.arms=0;
        }
        c.arms++;
        c.sample+=elapsed;
        c.total+=elapsed;
    }
}
