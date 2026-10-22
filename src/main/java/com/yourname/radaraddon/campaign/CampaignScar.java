package com.yourname.radaraddon.campaign;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

/**
 * One node's terrain journal (CampaignScars): the first state each changed block had (prior), and what the campaign itself
 * wrote there (placed: cleared air, stone-brick foundation, component blocks). Top-level type.
 */
final class CampaignScar {
    final int node;
    final Long2IntOpenHashMap prior = new Long2IntOpenHashMap(), placed = new Long2IntOpenHashMap();
    boolean dirty, capped;

    CampaignScar(int node) {
        this.node = node;
        prior.defaultReturnValue(-1);
        placed.defaultReturnValue(-1);
    }
}
