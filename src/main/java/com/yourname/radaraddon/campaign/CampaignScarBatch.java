package com.yourname.radaraddon.campaign;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;

/** Blocks of one chunk waiting to be put back (CampaignScars), applied when the chunk is loaded. Top-level type. */
final class CampaignScarBatch {
    final LongArrayList pos = new LongArrayList();
    final IntArrayList prior = new IntArrayList(), placed = new IntArrayList();

    void add(long p, int priorState, int placedState) {
        pos.add(p);
        prior.add(priorState);
        placed.add(placedState);
    }
}
