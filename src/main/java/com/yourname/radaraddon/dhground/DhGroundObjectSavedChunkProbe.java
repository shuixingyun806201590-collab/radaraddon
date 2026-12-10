package com.yourname.radaraddon.dhground;

import java.util.concurrent.CompletableFuture;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.ChunkScanAccess;

/** Public vanilla asynchronous scanner, collecting only a tiny header. Does not read raw region files or load a chunk. */
final class DhGroundObjectSavedChunkProbe {
    private DhGroundObjectSavedChunkProbe() {}
    static CompletableFuture<Boolean> exists(ChunkScanAccess scanner, ChunkPos pos, DhGroundObjectGenerationPermit permit) {
        CollectFields header = new CollectFields(new FieldSelector(StringTag.TYPE, "Status"),
                new FieldSelector("Level", StringTag.TYPE, "Status"));
        try {
            return scanner.scanChunk(pos, header).whenComplete((ignored, failure) -> permit.release())
                    .thenApply(ignored -> header.getResult() != null);
        } catch (RuntimeException failure) { permit.release(); throw failure; }
        catch (Error fatal) { permit.release(); throw fatal; }
    }
}
