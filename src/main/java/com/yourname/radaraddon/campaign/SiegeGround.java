package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityHeights;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.siege.SiegeTerrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/** One server-thread layout pass. Never loads a chunk or keeps a level across passes. */
final class SiegeGround implements SiegeTerrain {
    private static final int SIZE = OperationGeometry.SIZE;
    private static final int INVALID = Integer.MIN_VALUE;
    private final ServerLevel level;
    private final CityPlan plan;
    private final CityHeights survey;
    private final int cx, cz, radius, extent, entryY;
    private final byte[] tiles;
    private final BlockPos.MutableBlockPos pos;
    private long lastChunk = Long.MIN_VALUE;
    private LevelChunk chunk;

    SiegeGround(ServerLevel level, CampaignCityData cd, int slot, CityPlan plan) {
        this.level = level;
        this.plan = plan;
        survey = cd.heights[slot];
        cx = cd.x[slot];
        cz = cd.z[slot];
        radius = cd.radius[slot];
        entryY = cd.ey[slot];
        var chart = cd.charts[slot];
        extent = chart == null ? 0 : chart.getInt("extent");
        tiles = chart == null ? null : chart.getByteArray("tile");
        pos = level == null ? null : new BlockPos.MutableBlockPos();
    }

    private int tile(int x, int z) {
        int dx = x - cx + extent, dz = z - cz + extent;
        if (tiles == null || tiles.length != SIZE * SIZE || dx < 0 || dz < 0
                || dx >= 2 * extent || dz >= 2 * extent) return -1;
        return tiles[(dz * SIZE / (2 * extent)) * SIZE + dx * SIZE / (2 * extent)];
    }

    @Override public int height(int x, int z) {
        int type = tile(x, z);
        if (type == 1) return INVALID;
        // CityHeights clamps out-of-range reads to its border. Do not extend a dry coast into the sea.
        boolean known = survey != null && x >= survey.x0 && z >= survey.z0
                && x < survey.x0 + survey.size && z < survey.z0 + survey.size;
        if (known && (survey.wet(x, z) || survey.blocked(x, z))) return INVALID;
        Long cell = plan == null ? null : CityPlan.cell(x, z);
        if (plan != null && (plan.haven.contains(cell) || plan.portWater.contains(cell)
                || plan.harbour.contains(cell) || plan.bridge.contains(cell) || plan.dock.contains(cell)
                || plan.pier.contains(cell) || plan.navalPier.contains(cell) || plan.breakwater.contains(cell)
                || plan.moorings.contains(cell) || plan.slipway.contains(cell))) return INVALID;

        if (level != null) {
            long key = ChunkPos.asLong(x >> 4, z >> 4);
            if (lastChunk != key) {
                chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                lastChunk = key;
            }
            if (chunk != null) return liveHeight(x, z);
        }

        Integer street = plan == null ? null : plan.street.get(cell);
        if (street != null) return street;
        if (known) return survey.ground(x, z);

        // In a chart-only save, 6 can overpaint water, 5 includes piers, and the outer margin is blank.
        if (type == 3 || type == 4 || type == 7 || (type == 0
                && surveyedPixel(x - cx) && surveyedPixel(z - cz))) return entryY;
        return INVALID;
    }

    private boolean surveyedPixel(int offset) {
        int pixel = (offset + extent) * SIZE / (2 * extent);
        int sampled = pixel * (2 * extent) / SIZE - extent;
        return Math.abs(offset) < radius && Math.abs(sampled) < radius;
    }

    private int liveHeight(int x, int z) {
        int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15);
        if (top < level.getMinBuildHeight() || top + 2 >= level.getMaxBuildHeight()) return INVALID;
        var floor = chunk.getBlockState(pos.set(x, top, z));
        if (!floor.getFluidState().isEmpty() || !floor.isFaceSturdy(chunk, pos, Direction.UP)
                || floor.is(Blocks.MAGMA_BLOCK) || floor.is(Blocks.CACTUS)) return INVALID;
        for (int dy = 1; dy <= 2; dy++) {
            var space = chunk.getBlockState(pos.set(x, top + dy, z));
            if (!space.getFluidState().isEmpty() || !space.getCollisionShape(chunk, pos).isEmpty()
                    || space.is(Blocks.FIRE) || space.is(Blocks.SOUL_FIRE)) return INVALID;
        }
        return top;
    }

    @Override public int priority(int x, int z) {
        Long cell = plan == null ? null : CityPlan.cell(x, z);
        if (plan != null) {
            if (plan.lots.contains(cell) || plan.monument.contains(cell) || plan.quayWall.contains(cell)
                    || plan.fort.contains(cell) || plan.rail.contains(cell)) return -1;
            if (plan.quay.contains(cell)) return 2;
            if (plan.street.containsKey(cell)) return plan.streetKind.getOrDefault(cell, 0) == 2 ? 4 : 3;
        }
        return switch (tile(x, z)) {
            case 1, 4, 7 -> -1;
            case 3 -> 3;
            case 5 -> 2;
            default -> plan != null && plan.footprint.contains(cell) ? 1 : 0;
        };
    }
}
