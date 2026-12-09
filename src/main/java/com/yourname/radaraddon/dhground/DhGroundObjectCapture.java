package com.yourname.radaraddon.dhground;

import java.util.Arrays;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/** One bounded same-tick occupancy copy, followed by detached processing. Never requests a chunk. */
public final class DhGroundObjectCapture {
    private DhGroundObjectCapture() {}

    @SuppressWarnings("unchecked")
    public static DhGroundObjectSnapshot copy(ServerLevel level, int cx, int cz, long deadline) {
        if (!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || !level.getServer().isSameThread() || System.nanoTime() >= deadline
                || com.yourname.radaraddon.vs2.VS2ReflectionHelper.isShipyardClaimChunk(level, cx, cz)) return null;
        LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
        if (chunk == null) return null;
        int minY = level.getMinBuildHeight(), maxY = level.getMaxBuildHeight();
        if (minY < Short.MIN_VALUE || maxY > Short.MAX_VALUE || maxY - minY > DhGroundObjectChunk.MAX_HEIGHT) return null;
        LevelChunkSection[] live = chunk.getSections();
        PalettedContainer<BlockState>[] copies = (PalettedContainer<BlockState>[]) new PalettedContainer<?>[live.length];
        for (int i = 0; i < live.length; i++) {
            if (System.nanoTime() >= deadline) return null; // discard everything; never publish an incomplete occupancy copy
            if (!live[i].hasOnlyAir()) copies[i] = live[i].getStates().copy();
        }
        int[] grass = new int[16], foliage = new int[16], water = new int[16];
        for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) {
            if (System.nanoTime() >= deadline) return null;
            int bx = (cx << 4) + x * 4 + 2, bz = (cz << 4) + z * 4 + 2;
            int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, bx & 15, bz & 15);
            var biome = chunk.getNoiseBiome(bx >> 2, y >> 2, bz >> 2).value();
            int at = x * 4 + z;
            grass[at] = biome.getGrassColor(bx, bz); foliage[at] = biome.getFoliageColor(); water[at] = biome.getWaterColor();
            // Dedicated servers do not load the client grass/foliage colour-map textures. Keep explicit biome overrides,
            // otherwise use real map/foliage defaults instead of serializing an uninitialised table's black (zero).
            if (grass[at] == 0) grass[at] = biome.getSpecialEffects().getGrassColorOverride().orElse(MapColor.GRASS.col);
            if (foliage[at] == 0) foliage[at] = biome.getSpecialEffects().getFoliageColorOverride().orElse(FoliageColor.getDefaultColor());
        }
        return System.nanoTime() >= deadline ? null : new DhGroundObjectSnapshot(cx, cz, minY, maxY, copies, grass, foliage, water);
    }

    /** Called on the server thread. A detached getter prevents custom material lookup from loading neighbours or BEs. */
    public static DhGroundObjectMaterial material(DhGroundObjectSnapshot snapshot, BlockState state) {
        if (state.isAir()) return new DhGroundObjectMaterial(0, 0, 0);
        int kind;
        // Waterlogged stairs/fences are still structures. Only a fluid-rendered cell or aquatic replaceable plant is liquid.
        boolean fluid = !state.getFluidState().isEmpty() && (state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock
                || (!state.blocksMotion() && state.canBeReplaced()));
        if (fluid && state.getFluidState().is(FluidTags.WATER)) kind = DhGroundObjectChunk.WATER;
        else if (fluid && state.getFluidState().is(FluidTags.LAVA)) kind = DhGroundObjectChunk.LAVA;
        else if (state.is(BlockTags.LEAVES)) kind = DhGroundObjectChunk.LEAVES;
        else if (state.is(BlockTags.LOGS)) kind = DhGroundObjectChunk.LOG;
        else if (state.getRenderShape() == RenderShape.INVISIBLE || !state.blocksMotion()) return new DhGroundObjectMaterial(0, 0, 0);
        else kind = DhGroundObjectChunk.SOLID;
        MapColor map = state.getMapColor(snapshot, new BlockPos((snapshot.chunkX << 4) + 8, snapshot.minY, (snapshot.chunkZ << 4) + 8));
        int rgb = map.col & 0xffffff, tint = DhGroundObjectMaterial.NONE;
        if (kind == DhGroundObjectChunk.WATER) { rgb = MapColor.WATER.col; tint = DhGroundObjectMaterial.WATER; }
        else if (kind == DhGroundObjectChunk.LAVA) rgb = MapColor.FIRE.col;
        else if (kind == DhGroundObjectChunk.LEAVES && (map == MapColor.PLANT || map == MapColor.GRASS)) {
            if (state.is(Blocks.BIRCH_LEAVES)) rgb = FoliageColor.getBirchColor();
            else if (state.is(Blocks.SPRUCE_LEAVES)) rgb = FoliageColor.getEvergreenColor();
            else tint = DhGroundObjectMaterial.FOLIAGE;
        } else if (state.is(Blocks.GRASS_BLOCK)) tint = DhGroundObjectMaterial.GRASS;
        // Visible custom/glass blocks with MapColor.NONE must not become green or disappear.
        if (map == MapColor.NONE && kind == DhGroundObjectChunk.SOLID) rgb = 0x9a9a9a;
        return new DhGroundObjectMaterial(kind, rgb & 0xffffff, tint);
    }

    /** Worker-only immutable processing. Throws on overflow; the caller keeps its previous complete snapshot. */
    public static DhGroundObjectChunk build(DhGroundObjectSnapshot snapshot, Map<BlockState, DhGroundObjectMaterial> materials, long revision) {
        int height = snapshot.maxY - snapshot.minY;
        int[] cells = new int[DhGroundObjectChunk.COLUMNS * height];
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            checkInterrupted();
            int base = (x * 16 + z) * height;
            for (int y = snapshot.minY; y < snapshot.maxY; y++) {
                BlockState state = snapshot.state(x, y, z);
                if (state.isAir()) continue;
                DhGroundObjectMaterial m = materials.get(state);
                if (m == null) throw new IllegalStateException("Missing captured object material");
                if (m.kind() != 0) cells[base + y - snapshot.minY] = (m.kind() << 24) | (snapshot.tint(m.tint(), x, z, m.rgb()) & 0xffffff);
            }
        }
        DhGroundObjectChunk exact = compress(snapshot, cells, revision);
        if (exact != null) return exact;
        // Deep ores and mixed strata can exhaust a surface cache despite having no visible faces. Only normalize a cell
        // whose SIX neighbours are occupied solids; preserve every air gap, boundary face, fluid and exposed material.
        // Boundary columns remain exact because adjacent chunks have deliberately not been loaded for this observation.
        for (int x = 1; x < 15; x++) for (int z = 1; z < 15; z++) {
            checkInterrupted();
            int base = (x * 16 + z) * height;
            for (int y = 1; y < height - 1; y++) {
                int at = base + y;
                if ((cells[at] >>> 24) == DhGroundObjectChunk.SOLID
                        && solid(cells[at - 1]) && solid(cells[at + 1])
                        && solid(cells[at - height]) && solid(cells[at + height])
                        && solid(cells[at - height * 16]) && solid(cells[at + height * 16]))
                    cells[at] = (DhGroundObjectChunk.SOLID << 24) | 0x777777;
            }
        }
        DhGroundObjectChunk reduced = compress(snapshot, cells, revision);
        if (reduced == null) throw new IllegalArgumentException("Observed object spans exceed bounded snapshot");
        return reduced;
    }

    private static boolean solid(int code) {
        int kind = code >>> 24;
        return kind >= DhGroundObjectChunk.SOLID && kind <= DhGroundObjectChunk.LOG;
    }

    /** Null means whole-chunk overflow, never a truncated success. */
    private static DhGroundObjectChunk compress(DhGroundObjectSnapshot snapshot, int[] cells, long revision) {
        int[] offsets = new int[DhGroundObjectChunk.COLUMNS + 1], colors = new int[DhGroundObjectChunk.MAX_SPANS];
        short[] bottom = new short[colors.length], top = new short[colors.length]; byte[] kind = new byte[colors.length];
        int n = 0, height = snapshot.maxY - snapshot.minY;
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            checkInterrupted();
            int column = x * 16 + z; offsets[column] = n;
            int runBottom = snapshot.minY, runCode = 0;
            for (int y = snapshot.minY; y <= snapshot.maxY; y++) {
                int code = y == snapshot.maxY ? 0 : cells[column * height + y - snapshot.minY];
                if (code == runCode) continue;
                if (runCode != 0) {
                    if (n == colors.length || n - offsets[column] == DhGroundObjectChunk.MAX_COLUMN_SPANS)
                        return null;
                    bottom[n] = (short) runBottom; top[n] = (short) y; colors[n] = runCode & 0xffffff; kind[n] = (byte) (runCode >>> 24); n++;
                }
                runCode = code; runBottom = y;
            }
        }
        offsets[DhGroundObjectChunk.COLUMNS] = n;
        return new DhGroundObjectChunk(snapshot.chunkX, snapshot.chunkZ, snapshot.minY, snapshot.maxY, revision, offsets,
                Arrays.copyOf(bottom, n), Arrays.copyOf(top, n), Arrays.copyOf(colors, n), Arrays.copyOf(kind, n));
    }

    private static void checkInterrupted() {
        if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException("Retired observed build");
    }
}
