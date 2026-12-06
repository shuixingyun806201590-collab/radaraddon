package com.yourname.radaraddon.vs2;

import org.valkyrienskies.core.apigame.world.chunks.TerrainUpdate;

/** Creates an independent, worker-owned builder. Never submits terrain to a world. */
@FunctionalInterface
public interface VsAheadBuilderFactory {
    TerrainUpdate.Builder create(int x, int y, int z);
}
