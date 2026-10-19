package com.yourname.radaraddon.campaign;

/** Per-player HUD warning state on the server. Top-level: held by an event-driven tick. */
public final class CampaignThreatMemory {
    /** Last game tick the player was inside each zone code (index = CampaignThreats code). */
    public final long[] lastInside = new long[CampaignThreats.CODES];
    /** Last game tick a campaign sensor actually detected the player (CampaignIntel.enemySees). */
    public long detectedAt = Long.MIN_VALUE / 2;

    public CampaignThreatMemory() {
        java.util.Arrays.fill(lastInside, Long.MIN_VALUE / 2);
    }
}
