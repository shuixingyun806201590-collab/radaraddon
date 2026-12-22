package com.yourname.radaraddon.campaign;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntHeapPriorityQueue;
import net.minecraft.core.BlockPos;
import java.util.BitSet;
import it.unimi.dsi.fastutil.longs.LongArrayList;

/** Blocks of one chunk waiting to be put back (CampaignScars), applied when the chunk is loaded. Top-level type. */
final class CampaignScarBatch {
    final LongArrayList pos = new LongArrayList();
    final IntArrayList prior = new IntArrayList(), placed = new IntArrayList();

    // Heap indices keep the three journal columns together. Insertion order breaks
    // ties, including repeated edits at one position. No boxed sort on the tick.
    private final BitSet consumed = new BitSet();
    private final IntHeapPriorityQueue pending = new IntHeapPriorityQueue((a,b) -> {
        int dy = Integer.compare(BlockPos.getY(pos.getLong(a)), BlockPos.getY(pos.getLong(b)));
        return dy != 0 ? dy : Integer.compare(a,b);
    });

    int remaining() { return pending.size(); }
    boolean outstanding(int i) { return !consumed.get(i); }
    int take() {
        int index = pending.dequeueInt();
        consumed.set(index);
        return index;
    }

    void add(long p, int priorState, int placedState) {
        pos.add(p);
        prior.add(priorState);
        placed.add(placedState);
        pending.enqueue(pos.size() - 1);
    }
}
