package com.yourname.radaraddon.observer.record;

import java.util.Map;

/** Immutable visual data only: no block entity NBT, inventory, or executable world state. */
public record ReplayRecordCell(int x, int y, int z, String state, Map<String, String> materials) {
    public ReplayRecordCell { materials = Map.copyOf(materials); }

    public long cost() {
        long result = 80 + ReplayRecordSegment.text(state) + (materials.isEmpty() ? 0 : 80);
        for (var part : materials.entrySet())
            result += 96 + ReplayRecordSegment.text(part.getKey()) + ReplayRecordSegment.text(part.getValue());
        return result;
    }
}
