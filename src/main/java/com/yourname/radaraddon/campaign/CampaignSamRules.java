package com.yourname.radaraddon.campaign;

/** Server game ticks, blocks, and velocities in blocks/second. */
final class CampaignSamRules {
    static final int SAMPLE = 10, HOLD = 20;
    static final double TERMINAL = 1200;
    private CampaignSamRules() {}

    static double burn(CampaignConfig cfg, boolean tor) {
        return tor ? cfg.get("tor_range") * cfg.get("tor_burn_ratio")
                   : cfg.get("threat_pac") * cfg.get("pac_burn_ratio");
    }

    static boolean canGoActive(boolean tor, boolean mse, double distanceSqr) {
        return !tor && mse && distanceSqr < TERMINAL * TERMINAL;
    }

    static boolean coast(long now, long measured, long window) {
        return measured >= 0 && now >= measured && now - measured < window;
    }

    // Coasting steers the round, but cannot reset the original 200-tick fire gate.
    static int lostTicks(int previous, long now, long measured) {
        if (measured < 0 || measured > now) return CampaignPacCycle.nextUnguidedTicks(previous,false);
        return (int)Math.min(CampaignPacCycle.UNGUIDED_RELEASE_TICKS, now - measured);
    }

    static boolean crossing(double speed, double radial) {
        return speed >= 24 && Math.abs(radial) <= speed * .13;
    }

    // Probability of an interrupted observation, NOT probability of evading or destroying a missile.
    // One trial per receiver dwell, regardless of how many decoys are in the gate.
    static double interruption(CampaignConfig cfg, boolean tor, boolean active, boolean notch,
                               boolean chaff, boolean low, double interference) {
        double base = chaff ? cfg.get("sam_chaff_base") : 0;
        double combo = cfg.get("sam_combo_mult");
        double p = notch ? .13 + base * combo : base;
        // The core owns S/(N+J). One temporal interruption roll, with higher ambiguity in clutter.
        p += (tor ? .16 : .06) * interference;
        if (low) p += Math.min(.65, .016 * combo) * interference;
        return Math.min(.82, active ? p * .7 : p);
    }

    static double roll(long seed, long receiver, long contact, long now) {
        long k = seed ^ Long.rotateLeft(receiver, 23) ^ contact ^ (now / SAMPLE * 0x9e3779b97f4a7c15L);
        k = (k ^ (k >>> 30)) * 0xbf58476d1ce4e5b9L;
        k = (k ^ (k >>> 27)) * 0x94d049bb133111ebL;
        return ((k ^ (k >>> 31)) >>> 11) * 0x1.0p-53;
    }
}
