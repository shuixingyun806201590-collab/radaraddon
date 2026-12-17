package com.yourname.radaraddon.dhground.client;

/** Render-thread policy for the base surface only. Never authorizes chunk generation,
 * object imports, texture detail, or other clients of the system memory guard. */
final class DhGroundBaseBudget {
    private boolean compact;
    private long recoverAt, nextAsk, nextBuild;

    boolean compact() { return compact; }

    boolean update(long now, boolean critical) {
        boolean old = compact;
        if (critical) {
            compact = true;
            recoverAt = 0;
        } else if (compact) {
            // A transient release of the guard must not repeatedly expand/rebuild every tier.
            if (recoverAt == 0) recoverAt = now + 15_000_000_000L;
            if (now - recoverAt >= 0) compact = false;
        }
        return old != compact;
    }

    int cells(int configured) { return compact ? Math.min(12, configured) : configured; }
    int firstTier(int normal) { return compact ? Math.max(2, normal) : normal; }
    int reach(int configured) { return compact ? Math.min(8192, configured) : configured; }

    int requests(long now, int pending, boolean slow) {
        if (nextAsk != 0 && now - nextAsk < 0) return 0;
        return Math.max(0, Math.min(slow ? 1 : 2, 6 - pending));
    }
    void sent(long now, boolean slow) { nextAsk = now + (slow ? 250_000_000L : 100_000_000L); }
    boolean buildDue(long now) { return nextBuild == 0 || now - nextBuild >= 0; }
    void built(long now) { nextBuild = now + 80_000_000L; }
    void clear() { compact = false; recoverAt = nextAsk = nextBuild = 0; }
}
