package com.yourname.radaraddon.client.observer.replay;

import java.util.Map;

/** State and a bounded visual-material whitelist; never an inventory or full block-entity snapshot. */
public record ReplayBlock(int x, int y, int z, String state, Map<String, String> materials) {
    public ReplayBlock { materials = materials == null || materials.isEmpty() ? Map.of() : Map.copyOf(materials); }
    public ReplayBlock(int x, int y, int z, String state) { this(x, y, z, state, Map.of()); }
}
