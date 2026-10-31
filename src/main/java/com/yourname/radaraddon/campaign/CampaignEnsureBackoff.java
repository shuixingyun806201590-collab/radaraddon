package com.yourname.radaraddon.campaign;

/** CampaignVehicles.ensure retry state for one node: next game tick to try, and the delay that led to it. Top-level class. */
record CampaignEnsureBackoff(long next, long delay) {
    /** State after a failed attempt at {@code now}: the first wait is {@code min}, then it doubles up to {@code max}. */
    static CampaignEnsureBackoff after(CampaignEnsureBackoff prev, long now, long min, long max) {
        long wait = prev == null ? min : Math.min(max, prev.delay * 2);
        return new CampaignEnsureBackoff(now + wait, wait);
    }
}
