package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;

import static com.yourname.radaraddon.worldgen.continent.TerraceProfile.RADIUS;
import static com.yourname.radaraddon.worldgen.continent.TerraceProfile.STRIDE;

/** One pass in the existing springs step. Never load neighbours or write outside the centre. */
final class TerraceSurface {
    private static final ThreadLocal<TerraceSurface> LOCAL = ThreadLocal.withInitial(TerraceSurface::new);
    private final TerraceProfile profile = new TerraceProfile();
    private final int[] heights = profile.heights;
    private final TerraceProfile field = new TerraceProfile(TerraceProfile.FIELD);
    private final TerraceShore shore = new TerraceShore();
    private boolean crossesShore;
    private final double[] water = new double[6];
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    static boolean place(WorldGenLevel level, BlockPos origin, TerrainWorldSnapshot snapshot) {
        if (!(level instanceof WorldGenRegion region) || !snapshot.isCurrent()) return false;
        int bx = origin.getX() & ~15, bz = origin.getZ() & ~15;
        if (region.getCenter().getMinBlockX() != bx || region.getCenter().getMinBlockZ() != bz) return false;
        ContinentGuide guide = snapshot.guide();
        if (guide == null || guide.version < ContinentGuide.TERRACES
                || snapshot.table().distance(bx + 8, bz + 8) > -16
                || guide.coast(bx + 8, bz + 8) < -320) return false;
        boolean meadow = guide.version >= ContinentGuide.FORESTS;
        if (!meadow && WonderLayout.forGuide(guide).at(bx + 8, bz + 8, 16) != null) return false;
        ChunkAccess centre = region.getChunk(bx >> 4, bz >> 4, ChunkStatus.CARVERS, false);
        if (centre == null || centre.getStatus().isOrAfter(ChunkStatus.FEATURES)) return false;
        boolean structure = false;
        for (var ref : centre.getAllReferences().entrySet()) {
            if (!ref.getValue().isEmpty() && ref.getKey().step() == GenerationStep.Decoration.SURFACE_STRUCTURES) {
                if (!meadow) return false;
                structure = true;
                break;
            }
        }
        TerraceSurface scratch = LOCAL.get();
        int sea = level.getSeaLevel();
        return scratch.read(region, bx, bz, sea, meadow)
                && scratch.cut(region, centre, guide, bx, bz, sea, meadow, structure);
    }

    /** Use only existing height maps. A layer retains a solid footprint, so
     * converting a cell cannot lower its integer OCEAN_FLOOR entry. */
    private boolean read(WorldGenRegion region, int bx, int bz, int sea, boolean meadow) {
        int radius = meadow ? TerraceProfile.FIELD : RADIUS;
        int stride = meadow ? field.stride : STRIDE;
        int[] samples = meadow ? field.heights : heights;
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            ChunkAccess part = region.getChunk((bx >> 4) + dx, (bz >> 4) + dz, ChunkStatus.CARVERS, false);
            if (part == null) return false;
            Heightmap.Types type = Heightmap.Types.OCEAN_FLOOR_WG;
            if (!part.hasPrimedHeightmap(type)) {
                type = Heightmap.Types.OCEAN_FLOOR;
                if (!part.hasPrimedHeightmap(type)) return false;
            }
            int x0 = Math.max(-radius, dx * 16), x1 = Math.min(16 + radius, dx * 16 + 16);
            int z0 = Math.max(-radius, dz * 16), z1 = Math.min(16 + radius, dz * 16 + 16);
            for (int z = z0; z < z1; z++) {
                int p = (z + radius) * stride + x0 + radius;
                for (int x = x0; x < x1; x++) {
                    int y = part.getHeight(type, x & 15, z & 15);
                    samples[p++] = y;
                    min = Math.min(y, min);
                    max = Math.max(y, max);
                }
            }
        }
        if (meadow && min < max && max >= sea - 4) {
            // Use exactly the original 30×30 domain for the source-connected shore.
            int border = radius - RADIUS;
            for (int row = 0; row < STRIDE; row++)
                System.arraycopy(samples, (row + border) * stride + border, heights, row * STRIDE, STRIDE);
        }
        crossesShore = min < sea - 1 && max >= sea - 1;
        return min < max && max >= sea - 4;
    }

    // At y = sea - 1 a dry block can have air above it even when it is
    // directly beside open sea. Resolve connectivity before cutting any cells.
    private void waterline(WorldGenRegion region, ContinentGuide guide, int bx, int bz, int y) {
        shore.reset();
        for (int p = 0; p < heights.length; p++) {
            int h = heights[p];
            if (h > y) continue;
            int x = bx + p % STRIDE - RADIUS, z = bz + p / STRIDE - RADIUS;
            if (h < y) {
                // Only source cells that actually touch a bank can contribute.
                if ((p < STRIDE || heights[p - STRIDE] != y)
                        && (p + STRIDE >= heights.length || heights[p + STRIDE] != y)
                        && (p % STRIDE == 0 || heights[p - 1] != y)
                        && ((p + 1) % STRIDE == 0 || heights[p + 1] != y)) continue;
                BlockState waterState = region.getBlockState(pos.set(x, y, z));
                if (waterState.is(Blocks.WATER) && waterState.getFluidState().isSource()) shore.source(p);
                continue;
            }
            if (profile.layers(p) == 8) continue;
            BlockState bank = region.getBlockState(pos.set(x, y, z));
            if (!(bank.getBlock() instanceof TerraceBlock) && TerracePalette.forMaterial(bank.getBlock()) == null)
                continue;
            if (!region.getBlockState(pos.set(x, y + 1, z)).isAir()) continue;
            if (guide.nearWater(x, z) && guide.water(x, z, water) && water[0] <= 2) continue;
            BlockState support = region.getBlockState(pos.set(x, y - 1, z));
            if (ContinentNaturalSurface.ground(support) && !(support.getBlock() instanceof TerraceBlock)) shore.bank(p);
        }
        shore.connect();
    }

    private boolean hasSubmergedCells(int sea) {
        for (int h : heights) if (h < sea - 1) return true;
        return false;
    }

    // Structure references often span entire villages. Reject foundations, roof slabs
    // and the immediate rim of constructed floors, not the meadows between houses.
    private boolean naturalFooting(WorldGenRegion region, int x, int y, int z) {
        if (!ContinentNaturalSurface.ground(region.getBlockState(pos.set(x, y - 2, z)))) return false;
        for (int i = 0; i < 4; i++) {
            int ax = x + (i == 0 ? 1 : i == 1 ? -1 : 0);
            int az = z + (i == 2 ? 1 : i == 3 ? -1 : 0);
            BlockState side = region.getBlockState(pos.set(ax, y, az));
            if (!side.isAir() && !ContinentNaturalSurface.ground(side) && !side.is(Blocks.WATER)
                    && !(side.getBlock() instanceof TerraceBlock) && !TerraceBlock.meadowPlant(side.getBlock()))
                return false;
        }
        return true;
    }

    private boolean cut(WorldGenRegion region, ChunkAccess centre, ContinentGuide guide, int bx, int bz, int sea,
                        boolean meadow, boolean structure) {
        if (meadow) field.measure();
        if (!meadow || crossesShore || hasSubmergedCells(sea)) profile.measure();
        if (crossesShore) waterline(region, guide, bx, bz, sea - 1);
        boolean changed = false;
        for (int dz = 0; dz < 16; dz++) for (int dx = 0; dx < 16; dx++) {
            int p = (dz + RADIUS) * STRIDE + dx + RADIUS;
            int y = heights[p];
            if (y < sea - 4 || y >= centre.getMaxBuildHeight() - 1) continue;
            int x = bx + dx, z = bz + dz;
            int n = meadow && y >= sea
                    ? field.meadowAt((dz + TerraceProfile.FIELD) * field.stride + dx + TerraceProfile.FIELD, x, z)
                    : profile.layers(p);
            if (n == 8) continue;
            BlockState surface = centre.getBlockState(pos.set(x, y, z));
            TerraceBlock layer = TerracePalette.forMaterial(surface.getBlock());
            if (layer == null || !surface.getFluidState().isEmpty()) continue;
            if (y == sea - 1) {
                if (!crossesShore || !shore.wet(p)) continue;
            } else {
                BlockState above = centre.getBlockState(pos.set(x, y + 1, z));
                if (y < sea ? !above.is(Blocks.WATER) || !above.getFluidState().isSource()
                        : !above.isAir() && !(meadow && TerraceBlock.meadowPlant(above.getBlock()))) continue;
                if (guide.nearWater(x, z) && guide.water(x, z, water) && water[0] <= 2) continue;
                BlockState support = centre.getBlockState(pos.set(x, y - 1, z));
                if (!ContinentNaturalSurface.ground(support) || support.getBlock() instanceof TerraceBlock) continue;
            }
            if (structure && !naturalFooting(region, x, y, z)) continue;
            centre.setBlockState(pos.set(x, y, z), layer.slice(n, y < sea), false);
            changed = true;
        }
        return changed;
    }
}
