package com.yourname.radaraddon.campaign;

/** Per-player HUD warning state on the server. Top-level: held by an event-driven tick. */
public final class CampaignThreatMemory {
    /** Last game tick the player was inside each zone code (index = CampaignThreats code). */
    public final long[] lastInside = new long[CampaignThreats.CODES];
    /** Last game tick a campaign sensor actually detected the player (CampaignIntel.enemySees). */
    public long detectedAt = Long.MIN_VALUE / 2;
    /** Last game tick a node fire-control radar held a lock on this player's vehicle. */
    public long lockedAt = Long.MIN_VALUE / 2;
    /** Last mask sent to the HUD and when (for /campaign debug). */
    public int lastMask;
    public long lastSentAt = Long.MIN_VALUE / 2;

    public CampaignThreatMemory() {
        java.util.Arrays.fill(lastInside, Long.MIN_VALUE / 2);
    }
}
