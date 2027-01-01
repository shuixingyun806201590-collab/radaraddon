package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;

import static com.yourname.radaraddon.worldgen.continent.TerraceProfile.RADIUS;
import static com.yourname.radaraddon.worldgen.continent.TerraceProfile.STRIDE;

/** One pass in the existing springs step. Never load neighbours or write outside the centre. */
final class TerraceSurface implements DensityFunction.FunctionContext {
    private static final ThreadLocal<TerraceSurface> LOCAL = new ThreadLocal<>();
    private final TerraceProfile profile = new TerraceProfile();
    private final int[] heights = profile.heights;
    private final TerraceProfile field = new TerraceProfile(TerraceProfile.FIELD);
    private final TerraceShore fieldShore = new TerraceShore(field.stride, TerraceProfile.RANGE - 1);
    private final ChunkAccess[] parts = new ChunkAccess[9];
    // Water paths need the whole halo. Grid nodes span [-16,32], inclusive.
    private static final int GRID = 13;
    private int sampleX, sampleY, sampleZ;
    @Override public int blockX() { return sampleX; }
    @Override public int blockY() { return sampleY; }
    @Override public int blockZ() { return sampleZ; }
    private final int[] nodeY = new int[2 * GRID * GRID];
    private final double[] nodes = new double[nodeY.length];
    private boolean crossesShore;
    private final double[] water = new double[6];
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    // Reserve the scratch until the site survey has identified protected columns.
    // No chunk references survive release.
    static TerraceSurface prepare(WorldGenRegion region, TerrainWorldSnapshot snapshot, int bx, int bz) {
        ContinentGuide guide = snapshot.guide();
        if (guide.version < ContinentGuide.TERRACES || snapshot.table().distance(bx + 8, bz + 8) > 16
                || guide.coast(bx + 8, bz + 8) < -352) return null;
        boolean meadow = guide.version >= ContinentGuide.FORESTS;
        if (!meadow && WonderLayout.forGuide(guide).at(bx + 8, bz + 8, 16) != null) return null;
        TerraceSurface scratch = LOCAL.get();
        if (scratch == null) scratch = new TerraceSurface();
        else LOCAL.set(null);
        boolean ready = false;
        try {
            int sea = region.getSeaLevel();
            if (!scratch.read(region, bx, bz, sea)) return null;
            scratch.field.measure();
            scratch.refine(region, snapshot, bx, bz, sea);
            if (scratch.hasSubmergedCells(sea)) scratch.profile.measure();
            if (scratch.crossesShore) scratch.waterline(snapshot, bx, bz, sea - 1);
            ready = true;
            return scratch;
        } finally {
            if (!ready) scratch.release();
        }
    }

    void release() {
        java.util.Arrays.fill(parts, null);
        LOCAL.set(this);
    }

    static ChunkAccess readable(ChunkAccess part) {
        return part instanceof ImposterProtoChunk wrapped ? wrapped.getWrapped() : part;
    }

    // The generation map is a better bound than a live map topped by foliage.
    // A waterlogged layer still occupies its original terrain column.
    static int naturalY(ChunkAccess part, Heightmap.Types type, BlockPos.MutableBlockPos pos, int x, int z) {
        int bottom = part.getMinBuildHeight();
        int y = type == null ? part.getMaxBuildHeight() - 1 : part.getHeight(type, x & 15, z & 15);
        for (; y >= bottom; y--) {
            BlockState state = part.getBlockState(pos.set(x, y, z));
            if (state.getBlock() instanceof TerraceBlock || ContinentNaturalSurface.ground(state)) break;
            // Same-height replacements by an earlier parcel, never a roof or raised wall.
            if ((state.is(Blocks.FARMLAND) || state.is(Blocks.MOSSY_COBBLESTONE)
                    || state.is(Blocks.STONE_BRICK_SLAB) && state.getFluidState().isSource())
                    && ContinentNaturalSurface.ground(part.getBlockState(pos.set(x, y - 1, z)))) break;
        }
        return y;
    }

    static Heightmap.Types primed(ChunkAccess part, Heightmap.Types first, Heightmap.Types fallback) {
        return part.hasPrimedHeightmap(first) ? first : part.hasPrimedHeightmap(fallback) ? fallback : null;
    }

    /** Use only existing height maps. A layer retains a solid footprint, so
     * converting a cell cannot lower its integer OCEAN_FLOOR entry. */
    private boolean read(WorldGenRegion region, int bx, int bz, int sea) {
        int radius = TerraceProfile.FIELD, stride = field.stride;
        int[] samples = field.heights;
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            ChunkAccess part = region.getChunk((bx >> 4) + dx, (bz >> 4) + dz, ChunkStatus.CARVERS, false);
            if (part == null) return false;
            if (dx == 0 && dz == 0 && part.getStatus().isOrAfter(ChunkStatus.FEATURES)) return false;
            part = readable(part);
            parts[(dz + 1) * 3 + dx + 1] = part;
            Heightmap.Types type = primed(part, Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.OCEAN_FLOOR);
            for (int z = dz * 16; z < dz * 16 + 16; z++) {
                int p = (z + radius) * stride + dx * 16 + radius;
                for (int x = dx * 16; x < dx * 16 + 16; x++) {
                    int y = naturalY(part, type, pos, bx + x, bz + z);
                    samples[p++] = y;
                    min = Math.min(y, min);
                    max = Math.max(y, max);
                }
            }
        }
        if (max >= sea - 4) {
            // Keep the original 30×30 profile for submerged terrain.
            int border = radius - RADIUS;
            for (int row = 0; row < STRIDE; row++)
                System.arraycopy(samples, (row + border) * stride + border, heights, row * STRIDE, STRIDE);
        }
        crossesShore = min < sea - 1 && max >= sea - 1;
        return max >= sea - 4;
    }

    // The transition sampler blends two integer tops and has unit weight inland.
    // Recover the fractional crossing from the seeded 4 x 8 x 4 density lattice
    // at every land column, even when the whole integer window is level.
    private void refine(WorldGenRegion region, TerrainWorldSnapshot snapshot, int bx, int bz, int sea) {
        var router = region.getLevel().getChunkSource().randomState().router();
        if (!(router.finalDensity() instanceof ContinentRegionDensity r)
                || !ContinentRegionDensity.belongsTo(r, snapshot)) return;
        DensityFunction density = r.continent();
        if (density instanceof ContinentField c && c.role() == ContinentField.Role.FINAL) density = c.input();
        java.util.Arrays.fill(nodeY, Integer.MIN_VALUE);
        int pad = crossesShore ? TerraceProfile.RANGE : 1;
        for (int dz = -pad; dz < 16 + pad; dz++) for (int dx = -pad; dx < 16 + pad; dx++) {
            int p = (dz + TerraceProfile.FIELD) * field.stride + dx + TerraceProfile.FIELD;
            int y = field.heights[p];
            if (y < sea - 1 || y >= sea && (dx < -1 || dz < -1 || dx > 16 || dz > 16)) continue;
            field.crossing(p, crossing(snapshot, density, bx, bz, dx, dz, y & ~7));
        }
    }

    private double crossing(TerrainWorldSnapshot snapshot, DensityFunction density, int bx, int bz,
                            int dx, int dz, int y) {
        double solid = plane(snapshot, density, bx, bz, dx, dz, y);
        if (!(solid >= 0)) return Double.NaN;
        double air = plane(snapshot, density, bx, bz, dx, dz, y + 8);
        return air <= 0 ? y + 8 * solid / (solid - air) : Double.NaN;
    }

    private double plane(TerrainWorldSnapshot snapshot, DensityFunction density, int bx, int bz,
                         int dx, int dz, int y) {
        // Chunk bases are multiples of 16, so adjacent tiles use identical world knots.
        int gx = dx & ~3, gz = dz & ~3;
        double sum = 0;
        for (int z = gz; z <= gz + 4; z += 4) for (int x = gx; x <= gx + 4; x += 4) {
            int weight = (4 - Math.abs(x - dx)) * (4 - Math.abs(z - dz));
            if (weight == 0) continue;
            int i = ((y >> 3) & 1) * GRID * GRID + ((z >> 2) + 4) * GRID + (x >> 2) + 4;
            if (nodeY[i] != y) {
                sampleX = bx + x;
                sampleY = y;
                sampleZ = bz + z;
                nodes[i] = snapshot.sampleBound(density, this, DensityFunction::compute);
                nodeY[i] = y;
            }
            sum += weight * nodes[i];
        }
        return sum / 16;
    }

    // At y = sea - 1 a dry block can have air above it even when it is
    // directly beside open sea. Resolve connectivity before cutting any cells.
    private void waterline(TerrainWorldSnapshot snapshot, int bx, int bz, int y) {
        ContinentGuide guide = snapshot.guide();
        TerraceShore shore = fieldShore;
        int[] heights = field.heights;
        int stride = field.stride, radius = TerraceProfile.FIELD;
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
                BlockState waterState = state(x, y, z);
                if (waterState.is(Blocks.WATER) && waterState.getFluidState().isSource()) shore.source(p);
                continue;
            }
            if (p < stride || p >= heights.length - stride || p % stride == 0 || p % stride == stride - 1) continue;
            if (!field.bank(p)) continue;
            if (!eligible(snapshot, x, z) || !naturalFooting(x, y, z)) continue;
            BlockState bank = state(x, y, z);
            if (!(bank.getBlock() instanceof TerraceBlock) && TerracePalette.forMaterial(bank.getBlock()) == null)
                continue;
            if (!state(x, y + 1, z).isAir()) continue;
            if (guide.nearWater(x, z) && guide.water(x, z, water) && water[0] <= 2) continue;
            BlockState support = state(x, y - 1, z);
            if (ContinentNaturalSurface.ground(support) && !(support.getBlock() instanceof TerraceBlock)) shore.bank(p);
        }
        shore.connect();
    }

    private boolean hasSubmergedCells(int sea) {
        for (int h : heights) if (h < sea - 1) return true;
        return false;
    }

    private static boolean eligible(TerrainWorldSnapshot snapshot, int x, int z) {
        return snapshot.table().distance(x, z) <= -16 && snapshot.guide().coast(x, z) >= -320
                && (!snapshot.guide().v9() || !snapshot.guide().trunks().reserved(x,z,1));
    }

    private BlockState state(int x, int y, int z) {
        var centre = parts[4].getPos();
        int index = 4 + ((x >> 4) - centre.x) + 3 * ((z >> 4) - centre.z);
        return parts[index].getBlockState(pos.set(x, y, z));
    }

    // Check both sides of district boundaries regardless of structure references.
    private boolean naturalFooting(int x, int y, int z) {
        if (!ContinentNaturalSurface.ground(state(x, y - 2, z))) return false;
        for (int i = 0; i < 4; i++) {
            int ax = x + (i == 0 ? 1 : i == 1 ? -1 : 0);
            int az = z + (i == 2 ? 1 : i == 3 ? -1 : 0);
            BlockState side = state(ax, y, az);
            if (!side.isAir() && !ContinentNaturalSurface.ground(side) && !side.is(Blocks.WATER)
                    && !side.is(BlockTags.LOGS) && !side.is(BlockTags.LEAVES)
                    && !(side.getBlock() instanceof TerraceBlock) && !TerraceBlock.meadowPlant(side.getBlock()))
                return false;
        }
        return true;
    }

    boolean cut(TerrainWorldSnapshot snapshot, int bx, int bz, int sea, boolean[] claimed) {
        ChunkAccess centre = parts[4];
        ContinentGuide guide = snapshot.guide();
        boolean meadow = guide.version >= ContinentGuide.FORESTS;
        boolean changed = false;
        for (int dz = 0; dz < 16; dz++) for (int dx = 0; dx < 16; dx++) {
            if (claimed != null && claimed[dz * 16 + dx]) continue;
            int p = (dz + RADIUS) * STRIDE + dx + RADIUS;
            int y = heights[p];
            if (y < sea - 4 || y >= centre.getMaxBuildHeight() - 1) continue;
            int x = bx + dx, z = bz + dz;
            boolean wide = y >= sea - 1;
            if (wide) p = (dz + TerraceProfile.FIELD) * field.stride + dx + TerraceProfile.FIELD;
            if (!eligible(snapshot, x, z)) continue;
            if (y == sea - 1 && (!crossesShore || !fieldShore.wet(p))) continue;
            int n = !wide ? profile.layers(p) : y == sea - 1
                    ? field.shoreLayers(p, fieldShore.distance(p)) : field.meadowAt(p);
            // Preserve the continuous beach grade when the analytic bed, not
            // the vanilla octaves, supplied a flat row of identical integer tops.
            if (guide.v9() && y >= sea && y <= sea+5 && guide.coast(x,z) <= 56
                    && CoastArchetype.kind(guide,x,z) == CoastArchetype.BAY) {
                int slices = CoastArchetype.sandLayers(guide,x,z,y);
                if (slices != 0) n = slices;
            }
            if (n == 8) continue;
            BlockState surface = centre.getBlockState(pos.set(x, y, z));
            TerraceBlock layer = TerracePalette.forMaterial(surface.getBlock());
            if (layer == null || !surface.getFluidState().isEmpty()) continue;
            if (y != sea - 1) {
                BlockState above = centre.getBlockState(pos.set(x, y + 1, z));
                if (y < sea ? !above.is(Blocks.WATER) || !above.getFluidState().isSource()
                        : !above.isAir() && !(meadow && TerraceBlock.meadowPlant(above.getBlock()))) continue;
                if (guide.nearWater(x, z) && guide.water(x, z, water) && water[0] <= 2) continue;
                BlockState support = centre.getBlockState(pos.set(x, y - 1, z));
                if (!ContinentNaturalSurface.ground(support) || support.getBlock() instanceof TerraceBlock) continue;
            }
            if (!naturalFooting(x, y, z)) continue;
            centre.setBlockState(pos.set(x, y, z), layer.slice(n, y < sea), false);
            changed = true;
        }
        return changed;
    }
}
