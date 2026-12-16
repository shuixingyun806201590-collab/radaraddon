package com.yourname.radaraddon.campaign;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;

/** Real server-thread reads only. A far slice holds at most the four chunks touched by its current column/cross-section. */
final class CampaignVillageAccess implements CampaignVillageWorld {
    final ServerLevel level;
    private final CampaignSavedData campaign;
    private final CampaignVillageData data;
    private final CampaignFarLease lease;
    private Set<Long> held = Set.of();
    boolean residentFirst;

    CampaignVillageAccess(ServerLevel level, CampaignSavedData campaign, CampaignVillageData data, UUID owner) {
        this.level = level; this.campaign = campaign; this.data = data;
        lease = owner == null ? null : new CampaignFarLease(owner, true);
    }

    @Override public boolean ready(int minX, int minZ, int maxX, int maxZ) {
        int lowX = minX >> 4, lowZ = minZ >> 4, highX = maxX >> 4, highZ = maxZ >> 4;
        if ((long) (highX - lowX + 1) * (highZ - lowZ + 1) > 4) throw new IllegalArgumentException("village dependency bound");
        if (residentFirst) {
            boolean all = true;
            for (int x = lowX; x <= highX; x++) for (int z = lowZ; z <= highZ; z++)
                all &= CampaignVillages.chunk(level, x * 16, z * 16) != null;
            if (all) {
                if (!held.isEmpty()) release();
                return true;
            }
            // Never fall through to a different preparation backend or start a cold request under pressure.
            if (!CampaignConstruction.enabled(level) || !CampaignConstruction.spareConstruction(level)) {
                release();
                return false;
            }
        }
        Set<Long> next = new HashSet<>();
        for (int x = lowX; x <= highX; x++) for (int z = lowZ; z <= highZ; z++) next.add(ChunkPos.asLong(x, z));
        if (lease != null) for (long chunk : held) if (!next.contains(chunk)) lease.release(chunk);
        held = next;
        boolean ready = true;
        for (long chunk : next) {
            if (lease != null && (!residentFirst || lease.holds(chunk)
                    || CampaignVillages.chunk(level, ChunkPos.getX(chunk) * 16, ChunkPos.getZ(chunk) * 16) == null))
                ready &= lease.prepare(level, chunk);
            ready &= CampaignVillages.chunk(level, ChunkPos.getX(chunk) * 16, ChunkPos.getZ(chunk) * 16) != null;
        }
        return ready;
    }
    void release() { if (lease != null) lease.release(); held = Set.of(); }
    @Override public int surface(int x, int z) { return CampaignVillages.surface(level, x, z); }
    @Override public BlockState state(BlockPos p) { return CampaignVillages.state(level, p); }
    @Override public boolean blockEntity(BlockPos p) { var chunk = CampaignVillages.chunk(level, p.getX(), p.getZ()); return chunk == null || chunk.getBlockEntity(p) != null; }
    @Override public boolean road(int x, int z) { return CampaignRoadQuery.isPlanned(level, x, z) || CampaignRoadQuery.isRoad(level, x, z); }
    @Override public int builtRoad(int x, int z) { return CampaignRoadQuery.builtClass(level, x, z); }
    @Override public boolean forbidden(int x, int z) { return CampaignVillages.forbidden(level, campaign, x, z); }
    @Override public boolean protectedColumn(int x, int z) { return CampaignTerrain.protectedArea(level, x, z); }
    @Override public boolean replaceable(BlockPos p, BlockState state) { return CampaignVillages.replaceable(level, campaign, p, state); }
    @Override public BlockState ownedPath(BlockPos p) { return data.paths.get(p.asLong()); }
    @Override public int maxHeight() { return level.getMaxBuildHeight(); }
}
