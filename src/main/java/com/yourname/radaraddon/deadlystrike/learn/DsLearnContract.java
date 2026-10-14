package com.yourname.radaraddon.deadlystrike.learn;

/** One logical shot: identity stays on this record across a reload or a new entity body. */
public final class DsLearnContract {
    public final long shot;
    public final long target;
    public final String provider;
    public final long team;
    public final int generation;
    public final String source;
    public final double range;
    public final long tick;

    public DsLearnContract(long shot, long target, String provider, long team, int generation,
            String source, double range, long tick) {
        this.shot = shot;
        this.target = Math.max(0L, target);
        this.provider = safe(provider) ? provider : "unknown";
        this.team = Math.max(0L, team);
        this.generation = generation;
        this.source = DsLearnGuide.known(source) ? source : DsLearnGuide.NONE;
        this.range = DsLearnRange.encode(range);
        this.tick = tick;
    }

    public static boolean safe(String provider) {
        if (provider == null || provider.isEmpty() || provider.length() > 32) return false;
        for (int i = 0; i < provider.length(); i++) {
            char c = provider.charAt(i);
            if ((c < 'a' || c > 'z') && c != '-') return false;
        }
        return true;
    }
}
