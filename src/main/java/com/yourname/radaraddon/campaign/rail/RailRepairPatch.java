package com.yourname.radaraddon.campaign.rail;

/** Exact state left by a later line and the desired union of the frozen track axes. */
public record RailRepairPatch(long key, String after, String shape, boolean turn) {}
