package com.yourname.radaraddon.campaign.client;

/** One HUD warning: 3 s identify animation, then 5 s triangle (extended while DET keeps refreshing). */
public final class CampaignThreatAlert {
    public final int code;
    public final long startMs, armMs;
    public long endMs;

    public CampaignThreatAlert(int code, long now) {
        this.code = code;
        this.startMs = now;
        this.armMs = now + CampaignThreatHud.IDENTIFY_MS;
        this.endMs = armMs + CampaignThreatHud.ARMED_MS;
    }

    public boolean leaving(long now) { return now >= endMs - CampaignThreatHud.FADE_MS; }
}
