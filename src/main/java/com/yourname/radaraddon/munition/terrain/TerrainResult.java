package com.yourname.radaraddon.munition.terrain;

import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/** APPROXIMATE + NONE may authorize far flight to knownEnd, never damage or detonation. */
public record TerrainResult(TerrainConfidence confidence, @Nullable WorldShipRayHit hit,
                            Vec3 knownEnd, List<ChunkPos> requiredChunks, TerrainWaitReason waitReason,
                            @Nullable Vec3 fluidEntry, boolean endInFluid) {
    public TerrainResult(TerrainConfidence confidence, @Nullable WorldShipRayHit hit,
                         Vec3 knownEnd, List<ChunkPos> requiredChunks) {
        this(confidence, hit, knownEnd, requiredChunks,
                confidence == TerrainConfidence.EXACT ? TerrainWaitReason.NONE : TerrainWaitReason.NO_DATA, null, false);
    }
    public TerrainResult {
        requiredChunks = List.copyOf(requiredChunks);
    }

    public boolean exact() { return confidence == TerrainConfidence.EXACT; }
    public boolean hasHit() { return hit != null && !hit.miss(); }
}
