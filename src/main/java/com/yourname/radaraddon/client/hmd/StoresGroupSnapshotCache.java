package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.network.AirbornePylonSnap;
import java.util.List;

/**
 * One current client feed snapshot; replaces, never mutates, its pylon list on
 * new S2C packets (SensorFeedCache). This prevents rebuilding and allocating
 * group maps, arrays and labels each rendered frame between radar packets.
 * Only HudStoresBar.render consumes this cache, not arbitrary mutable inputs.
 */
final class StoresGroupSnapshotCache {
    private List<AirbornePylonSnap> source;
    private List<StoresVisuals.Group> grouped = List.of();

    List<StoresVisuals.Group> get(List<AirbornePylonSnap> pylons) {
        if (source != pylons) {
            grouped = StoresVisuals.group(pylons);
            source = pylons;
        }
        return grouped;
    }

    void clear() {
        source = null;
        grouped = List.of();
    }
}
