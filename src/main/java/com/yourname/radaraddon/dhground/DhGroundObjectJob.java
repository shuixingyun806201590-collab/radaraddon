package com.yourname.radaraddon.dhground;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Future;
import net.minecraft.world.level.block.state.BlockState;

/** A bounded job owns only detached section data, never a Chunk/Level/server reference. */
final class DhGroundObjectJob {
    final DhGroundObjectEntry entry;
    final long generation;
    final DhGroundObjectSnapshot snapshot;
    Future<List<BlockState>> paletteFuture;
    Future<DhGroundObjectChunk> buildFuture;
    List<BlockState> palette;
    final Map<BlockState, DhGroundObjectMaterial> materials = new IdentityHashMap<>();
    int nextMaterial;
    DhGroundObjectJob(DhGroundObjectEntry entry, DhGroundObjectSnapshot snapshot) {
        this.entry = entry; this.generation = entry.generation; this.snapshot = snapshot;
    }
    void cancel() {
        if (paletteFuture != null) paletteFuture.cancel(true);
        if (buildFuture != null) buildFuture.cancel(true);
    }
}
