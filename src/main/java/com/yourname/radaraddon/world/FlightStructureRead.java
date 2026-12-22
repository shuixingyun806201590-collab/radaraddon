package com.yourname.radaraddon.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/** Location triggers run again every 20 ticks. A reference may point outside the
 * rider's loaded area even when the column directly under the rider is ready. */
public final class FlightStructureRead {
    private FlightStructureRead() {}

    public static StructureStart find(ServerLevel level, StructureManager manager, BlockPos pos, ResourceKey<Structure> key) {
        Structure structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(key);
        if (structure == null) return StructureStart.INVALID_START;
        FlightReadyChunks ready = (FlightReadyChunks) level.getChunkSource();
        ChunkAccess here = ready.radaraddon$peek(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.STRUCTURE_REFERENCES);
        if (here == null) {
            FlightWorkPressure.deferredStructure();
            return StructureStart.INVALID_START;
        }
        var refs = here.getReferencesForStructure(structure).iterator();
        while (refs.hasNext()) {
            long coord = refs.nextLong();
            ChunkAccess at = ready.radaraddon$peek(ChunkPos.getX(coord), ChunkPos.getZ(coord), ChunkStatus.STRUCTURE_STARTS);
            if (at == null) {
                FlightWorkPressure.deferredStructure();
                continue;
            }
            StructureStart start = at.getStartForStructure(structure);
            if (start != null && start.isValid() && manager.structureHasPieceAt(pos, start)) return start;
        }
        return StructureStart.INVALID_START;
    }
}
