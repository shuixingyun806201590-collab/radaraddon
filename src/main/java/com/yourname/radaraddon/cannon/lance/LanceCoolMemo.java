package com.yourname.radaraddon.cannon.lance;

/**
 * The cooling a light lance's cannon mount still owes (11-06: disassembling and reassembling the mount skipped it). Kept per mount
 * (dimension + mount position) by LanceServer, server memory only (a restart forgets it). Top-level class (tick path).
 */
final class LanceCoolMemo {
    final long until;
    final int total;
    final double heat;

    LanceCoolMemo(long until, int total, double heat) {
        this.until = until;
        this.total = total;
        this.heat = heat;
    }

    /** Ticks still owed at game time {@code now}. */
    int left(long now) {
        long l = until - now;
        return l <= 0 ? 0 : (int) Math.min(Integer.MAX_VALUE, l);
    }
}
