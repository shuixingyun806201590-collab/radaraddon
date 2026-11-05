package com.yourname.radaraddon.campaign;

/** Offline stand-in for the game's CampaignCityWork: only what CampaignCityFelling reads (the plan's blocks grouped by chunk). */
final class CampaignCityWork {
    int[] ox, oy, oz;
    final java.util.Map<Long, int[]> byChunk = new java.util.HashMap<>();
}
