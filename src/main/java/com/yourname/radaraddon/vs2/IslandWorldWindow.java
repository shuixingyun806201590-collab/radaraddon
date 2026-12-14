package com.yourname.radaraddon.vs2;

import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

final class IslandWorldWindow {
    final int number;
    final Int2LongOpenHashMap owners = new Int2LongOpenHashMap();
    int flushes, frames, maxCount, maxBodies, peakId = -1;
    long preNs, workNs, peakNs;
    Set<Long> peakShips = Set.of();
    List<IslandCost> detail = List.of();

    IslandWorldWindow(int number) { this.number = number; }

    List<Long> ships(IntList bodies) {
        var ids = new ArrayList<Long>(bodies.size());
        for (int i = 0; i < bodies.size(); i++) {
            long id = owners.get(bodies.getInt(i));
            if (id > 0) ids.add(id);
        }
        return List.copyOf(ids);
    }

    void reset() {
        // The next flush can overlap publication of the previous frame. Keep pending bindings.
        frames = maxCount = maxBodies = 0;
        preNs = workNs = peakNs = 0;
        peakId = -1;
        peakShips = Set.of();
        detail = List.of();
    }
}
