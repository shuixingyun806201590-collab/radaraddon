package com.yourname.radaraddon.observer.record;

import java.util.List;

/** Frozen shipyard origin makes appearance independent of a later changed hull bounding box. */
public record ReplayRecordAppearance(int minX, int minY, int minZ, double sizeX, double sizeY, double sizeZ,
                                     List<ReplayRecordCell> cells, boolean complete, String note, long cost) {
    public ReplayRecordAppearance { cells = List.copyOf(cells); }
}
