package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.DensityFunction;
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
    private final TerraceShore legacyShore = new TerraceShore();
    private final TerraceShore fieldShore = new TerraceShore(field.stride, 2 * TerraceProfile.FIELD);
    // Smoothing plus one downhill probe needs grid nodes at -4, 0, ..., 20.
    private static final int GRID = 7;
    private final int[] nodeY = new int[2 * GRID * GRID];
    private final double[] nodes = new double[nodeY.length];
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
        if (!scratch.read(region, bx, bz, sea, meadow)) return false;
        if (meadow) {
            scratch.field.measure();
            scratch.refine(region, snapshot, bx, bz, sea);
        }
        return scratch.cut(region, centre, guide, bx, bz, sea, meadow, structure);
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
            // Keep the original 30×30 profile for submerged terrain.
            int border = radius - RADIUS;
            for (int row = 0; row < STRIDE; row++)
                System.arraycopy(samples, (row + border) * stride + border, heights, row * STRIDE, STRIDE);
        }
        crossesShore = min < sea - 1 && max >= sea - 1;
        return min < max && max >= sea - 4;
    }

    // The transition sampler blends two integer tops and has unit weight inland.
    // Recover the fractional crossing from the seeded 4 x 8 x 4 density lattice
    // only where the height map does not show the opposite edge of the shelf.
    private void refine(WorldGenRegion region, TerrainWorldSnapshot snapshot, int bx, int bz, int sea) {
        var router = region.getLevel().getChunkSource().randomState().router();
        if (!(router.finalDensity() instanceof ContinentRegionDensity r)
                || !ContinentRegionDensity.belongsTo(r, snapshot)) return;
        DensityFunction density = r.continent();
        if (density instanceof ContinentField c && c.role() == ContinentField.Role.FINAL) density = c.input();
        java.util.Arrays.fill(nodeY, Integer.MIN_VALUE);
        for (int dz = -1; dz <= 16; dz++) for (int dx = -1; dx <= 16; dx++) {
            int p = (dz + TerraceProfile.FIELD) * field.stride + dx + TerraceProfile.FIELD;
            int y = field.heights[p];
            if (y < sea - 1 || !field.oneSided(p)) continue;
            int gy = y & ~7;
            double top = crossing(snapshot, density, bx, bz, dx, dz, gy);
            if (!Double.isFinite(top)) continue;
            int step = field.downhillStep(p);
            double downhill = step == 0 ? top : crossing(snapshot, density, bx, bz,
                    dx + step % field.stride, dz + step / field.stride, gy);
            field.crossing(p, bx + dx, bz + dz, top, downhill);
        }
    }

    private double crossing(TerrainWorldSnapshot snapshot, DensityFunction density, int bx, int bz,
                            int dx, int dz, int y) {
        double solid = plane(snapshot, density, bx, bz, dx, dz, y);
        if (!(solid > 0)) return Double.NaN;
        double air = plane(snapshot, density, bx, bz, dx, dz, y + 8);
        return air <= 0 ? y + 8 * solid / (solid - air) : Double.NaN;
    }

    private double plane(TerrainWorldSnapshot snapshot, DensityFunction density, int bx, int bz,
                         int dx, int dz, int y) {
        int gx = dx & ~3, gz = dz & ~3;
        double sum = 0;
        for (int z = gz; z <= gz + 4; z += 4) for (int x = gx; x <= gx + 4; x += 4) {
            int weight = (4 - Math.abs(x - dx)) * (4 - Math.abs(z - dz));
            if (weight == 0) continue;
            int i = ((y >> 3) & 1) * GRID * GRID + ((z >> 2) + 1) * GRID + (x >> 2) + 1;
            if (nodeY[i] != y) {
                var context = new DensityFunction.SinglePointContext(bx + x, y, bz + z);
                nodes[i] = snapshot.sampleBound(density, context, DensityFunction::compute);
                nodeY[i] = y;
            }
            sum += weight * nodes[i];
        }
        return sum / 16;
    }

    // At y = sea - 1 a dry block can have air above it even when it is
    // directly beside open sea. Resolve connectivity before cutting any cells.
    private void waterline(WorldGenRegion region, ContinentGuide guide, int bx, int bz, int y,
                           TerraceProfile bankProfile, TerraceShore shore) {
        int[] heights = bankProfile.heights;
        int stride = bankProfile.stride, radius = (stride - 16) / 2;
        shore.reset();
        for (int p = 0; p < heights.length; p++) {
            int h = heights[p];
            if (h > y) continue;
            int x = bx + p % stride - radius, z = bz + p / stride - radius;
            if (h < y) {
                // Only source cells that actually touch a bank can contribute.
                if ((p < stride || heights[p - stride] != y)
                        && (p + stride >= heights.length || heights[p + stride] != y)
                        && (p % stride == 0 || heights[p - 1] != y)
                        && ((p + 1) % stride == 0 || heights[p + 1] != y)) continue;
                BlockState waterState = region.getBlockState(pos.set(x, y, z));
                if (waterState.is(Blocks.WATER) && waterState.getFluidState().isSource()) shore.source(p);
                continue;
            }
            if ((bankProfile == field ? field.meadowAt(p, x, z) : profile.layers(p)) == 8) continue;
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
        TerraceShore shore = meadow ? fieldShore : legacyShore;
        if (!meadow || hasSubmergedCells(sea)) profile.measure();
        if (crossesShore) waterline(region, guide, bx, bz, sea - 1, meadow ? field : profile, shore);
        boolean changed = false;
        for (int dz = 0; dz < 16; dz++) for (int dx = 0; dx < 16; dx++) {
            int p = (dz + RADIUS) * STRIDE + dx + RADIUS;
            int y = heights[p];
            if (y < sea - 4 || y >= centre.getMaxBuildHeight() - 1) continue;
            int x = bx + dx, z = bz + dz;
            boolean wide = meadow && y >= sea - 1;
            if (wide) p = (dz + TerraceProfile.FIELD) * field.stride + dx + TerraceProfile.FIELD;
            int n = wide ? field.meadowAt(p, x, z) : profile.layers(p);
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
