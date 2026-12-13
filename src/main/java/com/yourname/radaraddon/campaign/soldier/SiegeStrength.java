package com.yourname.radaraddon.campaign.soldier;

/** Campaign ticks. Freeze the deficit at muster time so new losses wait until the next wave. */
public final class SiegeStrength {
    public static final int SQUAD = 5, POST = 3 * SQUAD;
    public static final long INTERVAL = 5 * 60 * 20L;
    private long next = Long.MIN_VALUE;
    private int queued;
    private int lastLimit;

    public static int enemyLimit(int ours, int enemy) {
        return enemy <= 1 ? 0 : POST * Math.min(Math.max(1,ours),enemy);
    }

    public int due(long now, int alive) { return due(now,alive,POST); }

    public int due(long now, int alive, int limit) {
        int vacancies = Math.max(0, limit - Math.max(0,alive));
        if (now >= next || limit > lastLimit) {
            next = now + INTERVAL;
            queued = vacancies;
        }
        lastLimit = limit;
        queued = Math.min(queued,vacancies);
        return Math.min(SQUAD,queued);
    }

    public void joined() { if (queued > 0) queued--; }
    public void suspend() { queued = 0; next = Long.MIN_VALUE; }
}
