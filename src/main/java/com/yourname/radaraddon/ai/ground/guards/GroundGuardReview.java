package com.yourname.radaraddon.ai.ground.guards;

/** Per-core, bounded memory. Do not bounce back and forth between two obstructed contacts. */
final class GroundGuardReview {
    private final String[] rejected = new String[8];
    private final long[] retry = new long[8];
    private final long[] interrupt = new long[8];
    private int cursor;
    // Wait through a brief puff of smoke, but never authorise a shot from memory.
    static final int CONTACT_MEMORY = 60;
    private long blocked = Long.MIN_VALUE, aim = Long.MIN_VALUE;

    private double bestError = Double.NaN;
    void resetAim() { blocked = aim = Long.MIN_VALUE; bestError = Double.NaN; }

    // A half-turn of the largest turret takes longer than the old 190-tick timeout.
    // Credit only new angular progress on this contact. Oscillation and a jam still time out.
    void traversing(long now, double error) {
        if (!Double.isFinite(error) || error < 0 || error > 180) return;
        if (Double.isNaN(bestError)) bestError = error;
        else if (bestError - error >= 3) {
            bestError = error;
            aim = now;
        }
    }

    boolean skip(String key, long now) {
        return skip(key, now, false);
    }

    boolean skip(String key, long now, boolean trackingHull) {
        for (int i = 0; i < rejected.length; i++)
            if (now < (trackingHull ? interrupt[i] : retry[i]) && key.equals(rejected[i])) return true;
        return false;
    }

    boolean failed(String key, long now, boolean obstructed, int reload) {
        return failed(key, now, obstructed, reload, false);
    }

    boolean failed(String key, long now, boolean obstructed, int reload, boolean armor) {
        if (aim == Long.MIN_VALUE) aim = now;
        if (!obstructed) blocked = Long.MIN_VALUE;
        else if (blocked == Long.MIN_VALUE) blocked = now;
        if ((blocked == Long.MIN_VALUE || now - blocked < 16) && now - aim < reload + 80) return false;
        rejected[cursor] = key;
        // A new hull needs time to traverse. A rejected close hull may displace
        // infantry sooner, but cannot keep interrupting a viable armor contact.
        interrupt[cursor] = now + 80;
        retry[cursor] = now + (armor ? 25 : 80);
        cursor = (cursor + 1) % rejected.length;
        resetAim();
        return true;
    }

    static boolean upgrade(int next, int current, double nextSq, double currentSq) {
        return next > current || next == current && nextSq < currentSq * 0.49;
    }
}
