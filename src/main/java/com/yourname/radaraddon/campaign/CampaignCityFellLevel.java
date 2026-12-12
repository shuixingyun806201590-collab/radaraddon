package com.yourname.radaraddon.campaign;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/** CITY-15: {@link CampaignCityFellWorld} on a server level (loaded chunks only; server thread). */
final class CampaignCityFellLevel implements CampaignCityFellWorld {
    private final ServerLevel level;
    private final boolean remote;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private LevelChunk last;
    private int lastX = Integer.MIN_VALUE, lastZ = Integer.MIN_VALUE;

    CampaignCityFellLevel(ServerLevel level) {
        this(level, false);
    }

    CampaignCityFellLevel(ServerLevel level, boolean remote) {
        this.level = level;
        this.remote = remote;
    }

    private LevelChunk chunk(int x, int z) {
        if ((x >> 4) != lastX || (z >> 4) != lastZ || last == null) {
            last = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            lastX = x >> 4; lastZ = z >> 4;
        }
        return last;
    }

    // A fresh adapter is created per write slice. Only the read-only canopy stage uses this cache.
    private java.util.IdentityHashMap<net.minecraft.world.level.chunk.LevelChunkSection, Boolean> canopy;
    @Override public boolean mayHaveCanopy(int x, int y, int z) {
        LevelChunk c = chunk(x, z);
        if (c == null || level.isOutsideBuildHeight(y)) return true;
        var section = c.getSection(c.getSectionIndex(y));
        if (section.hasOnlyAir()) return false;
        if (canopy == null) canopy = new java.util.IdentityHashMap<>();
        return canopy.computeIfAbsent(section, s -> s.maybeHas(b -> !b.isAir()
                && (CampaignCityFelling.leaf(b) || CampaignCityFelling.log(b))));
    }

    @Override public boolean loaded(int x, int z) {
        return chunk(x, z) != null;
    }

    @Override public int top(int x, int z) {
        LevelChunk c = chunk(x, z);
        return c == null ? level.getMinBuildHeight() : c.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
    }

    @Override public BlockState get(int x, int y, int z) {
        LevelChunk c = chunk(x, z);
        return c == null ? Blocks.AIR.defaultBlockState() : c.getBlockState(pos.set(x, y, z));
    }

    @Override public boolean natural(int x, int y, int z) {
        pos.set(x, y, z);
        return !CampaignVillages.owns(level, pos) && !CampaignProtection.locked(level, pos);
    }

    @Override public void clear(int x, int y, int z) {
        // A remote city's explicit canopy sweep already decides the tree blocks to remove. Neighbour updates here
        // could synchronously request a chunk outside its small preparation lease; near-player felling keeps vanilla updates.
        CampaignFarPreparation.setBlock(level, new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), remote ? CampaignCityWork.FLAGS : Block.UPDATE_ALL);
    }
}
