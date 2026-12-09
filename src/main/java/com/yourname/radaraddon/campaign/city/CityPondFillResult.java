package com.yourname.radaraddon.campaign.city;

/** One budgeted fill-only slice; no water is introduced while lava remains. */
public record CityPondFillResult(CityPondStatus status, int writes, int next, boolean done) {}
