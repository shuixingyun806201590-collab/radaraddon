package com.yourname.radaraddon.dhground;

import com.yourname.radaraddon.worldgen.continent.TerraceBlock;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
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
        if (chunk == null || !chunk.isLightCorrect() || !chunk.hasPrimedHeightmap(Heightmap.Types.WORLD_SURFACE)) return null;
        int minY = level.getMinBuildHeight(), maxY = level.getMaxBuildHeight();
        if (minY < Short.MIN_VALUE || maxY > Short.MAX_VALUE || maxY - minY > DhGroundObjectChunk.MAX_HEIGHT) return null;
        LevelChunkSection[] live = chunk.getSections();
        PalettedContainer<BlockState>[] copies = (PalettedContainer<BlockState>[]) new PalettedContainer<?>[live.length];
        for (int i = 0; i < live.length; i++) {
            if (System.nanoTime() >= deadline) return null; // discard everything; never publish an incomplete occupancy copy
            if (!live[i].hasOnlyAir()) copies[i] = live[i].getStates().copy();
        }
        DhGroundObjectLightSnapshot lights = DhGroundObjectLightSnapshot.copy(level, cx, cz, deadline);
        if (lights == null) return null;
        int[] grass = new int[16], foliage = new int[16], water = new int[16];
        byte[] grassKinds = new byte[16], foliageKinds = new byte[16];
        for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) {
            if (System.nanoTime() >= deadline) return null;
            int bx = (cx << 4) + x * 4 + 2, bz = (cz << 4) + z * 4 + 2;
            int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, bx & 15, bz & 15);
            var biome = chunk.getNoiseBiome(bx >> 2, y >> 2, bz >> 2).value();
            int at = x * 4 + z;
            DhGroundObjectBiomeTint tint = DhGroundObjectBiomeTint.capture(biome, bx, bz);
            grass[at] = tint.grass(); foliage[at] = tint.foliage(); water[at] = tint.water();
            grassKinds[at] = (byte) tint.grassKind(); foliageKinds[at] = (byte) tint.foliageKind();
        }
        return System.nanoTime() >= deadline ? null : new DhGroundObjectSnapshot(cx, cz, minY, maxY, copies,
                grass, foliage, water, lights, grassKinds, foliageKinds);
    }

    /** FarMesh has one material per voxel. The water surface covers a submerged
     * terrace, while a dry slice exposes the same material as its full block.
     * Only normalize the palette lookup, never the state in the source column. */
    static BlockState surfaceMaterial(BlockState state) {
        if (state.getBlock() instanceof TerraceBlock slice)
            return (state.getValue(TerraceBlock.WATER) ? Blocks.WATER : slice.material()).defaultBlockState();
        return state;
    }

    /** Called on the server thread. A detached getter prevents custom material lookup from loading neighbours or BEs. */
    public static DhGroundObjectMaterial material(DhGroundObjectSnapshot snapshot, BlockState state) {
        return material(snapshot, state, snapshot);
    }
    static DhGroundObjectMaterial material(DhGroundObjectSnapshot snapshot, BlockState state,
            net.minecraft.world.level.BlockGetter view) {
        if (state.isAir()) return new DhGroundObjectMaterial(0, 0, 0);
        state = surfaceMaterial(state);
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
        MapColor map = state.getMapColor(view, new BlockPos((snapshot.chunkX << 4) + 8, snapshot.minY, (snapshot.chunkZ << 4) + 8));
        int rgb = map.col & 0xffffff, tint = DhGroundObjectMaterial.NONE;
        if (kind == DhGroundObjectChunk.WATER) { rgb = MapColor.WATER.col; tint = DhGroundObjectMaterial.WATER; }
        else if (kind == DhGroundObjectChunk.LAVA) rgb = MapColor.FIRE.col;
        else if (kind == DhGroundObjectChunk.LEAVES && (map == MapColor.PLANT || map == MapColor.GRASS)) {
            if (state.is(Blocks.BIRCH_LEAVES)) { rgb = FoliageColor.getBirchColor(); tint = DhGroundObjectMaterial.FIXED; }
            else if (state.is(Blocks.SPRUCE_LEAVES)) { rgb = FoliageColor.getEvergreenColor(); tint = DhGroundObjectMaterial.FIXED; }
            else tint = DhGroundObjectMaterial.FOLIAGE;
        } else if (state.is(Blocks.GRASS_BLOCK)) tint = DhGroundObjectMaterial.GRASS;
        // Visible custom/glass blocks with MapColor.NONE must not become green or disappear.
        if (map == MapColor.NONE && kind == DhGroundObjectChunk.SOLID) rgb = 0x9a9a9a;
        return new DhGroundObjectMaterial(kind, rgb & 0xffffff, tint, BlockStateParser.serialize(state));
    }

    // Hold at most two detached work areas. Only primitive arrays survive a build,
    // including cancellation and exceptional exits. A nested or concurrent caller
    // never borrows the same arrays, and never waits for a worker.
    private static final java.util.concurrent.atomic.AtomicReferenceArray<Workspace> POOL =
            new java.util.concurrent.atomic.AtomicReferenceArray<>(2);

    private static final class Workspace {
        final int[] cells, sides;
        final short[] materials;
        final boolean[] opaque;
        final int[] colors = new int[DhGroundObjectChunk.MAX_SPANS];
        final short[] bottom = new short[colors.length], top = new short[colors.length], ids = new short[colors.length];
        final byte[] kind = new byte[colors.length], lights = new byte[colors.length * DhGroundObjectChunk.FACE_COUNT];

        Workspace(int size) {
            cells = new int[size];
            sides = new int[size];
            materials = new short[size];
            opaque = new boolean[size];
        }

        static Workspace acquire(int size) {
            for (int i = 0; i < POOL.length(); i++) {
                Workspace area = POOL.get(i);
                if (area == null || area.cells.length < size || !POOL.compareAndSet(i, area, null)) continue;
                // Zero code means air. The compressor never reads material/light
                // for air, but six-neighbour reduction also reads its opacity.
                Arrays.fill(area.cells, 0, size, 0);
                Arrays.fill(area.opaque, 0, size, false);
                return area;
            }
            return new Workspace(size);
        }

        void recycle() {
            if (cells.length > DhGroundObjectChunk.COLUMNS * 512) return;
            for (int i = 0; i < POOL.length(); i++) {
                Workspace prior = POOL.get(i);
                if ((prior == null || prior.cells.length < cells.length) && POOL.compareAndSet(i, prior, this)) break;
            }
        }
    }

    private record Entry(DhGroundObjectMaterial material, int[] tints, boolean opaque, int emission) {}

    /** Worker-only immutable processing. Throws on overflow; the caller keeps its previous complete snapshot. */
    public static DhGroundObjectChunk build(DhGroundObjectSnapshot snapshot, Map<BlockState, DhGroundObjectMaterial> materials, long revision) {
        checkInterrupted();
        Workspace area = Workspace.acquire(Math.multiplyExact(DhGroundObjectChunk.COLUMNS, snapshot.maxY - snapshot.minY));
        try {
            return build(snapshot, materials, revision, area);
        } finally {
            area.recycle();
        }
    }

    private static DhGroundObjectChunk build(DhGroundObjectSnapshot snapshot, Map<BlockState, DhGroundObjectMaterial> materials,
            long revision, Workspace area) {
        int height = snapshot.maxY - snapshot.minY;
        int[] cells = area.cells, sideLight = area.sides;
        short[] materialIds = area.materials;
        boolean[] opaque = area.opaque;
        TreeMap<String, java.util.SortedSet<Integer>> paletteOrder = new TreeMap<>();
        paletteOrder.put("", new java.util.TreeSet<>(List.of(DhGroundObjectMaterial.NONE))); // invisible buried interiors
        for (var entry : materials.entrySet()) if (entry.getValue().kind() != 0) {
            String name = stateName(entry.getKey(), entry.getValue());
            var modes = paletteOrder.computeIfAbsent(name, ignored -> new java.util.TreeSet<>());
            int tint = entry.getValue().tint();
            if (tint == DhGroundObjectMaterial.GRASS || tint == DhGroundObjectMaterial.FOLIAGE)
                for (int x = 0; x < 16; x += 4) for (int z = 0; z < 16; z += 4) modes.add(snapshot.tintKind(tint, x, z));
            else modes.add(tint);
        }
        int paletteSize = paletteOrder.values().stream().mapToInt(java.util.Set::size).sum();
        if (paletteSize > DhGroundObjectChunk.MAX_MATERIALS)
            throw new IllegalArgumentException("Observed material palette exceeds bounded snapshot");
        String[] palette = new String[paletteSize];
        byte[] tints = new byte[palette.length];
        Map<String, int[]> indices = new java.util.HashMap<>();
        int next = 0;
        for (var entry : paletteOrder.entrySet()) {
            int[] byTint = new int[8]; Arrays.fill(byTint, -1);
            for (int tint : entry.getValue()) { palette[next] = entry.getKey(); tints[next] = (byte) tint; byTint[tint] = next++; }
            indices.put(entry.getKey(), byTint);
        }
        // The no-argument properties belong to the immutable state. Contextual
        // face light and tint remain per-cell and still use the detached snapshot.
        Map<BlockState, Entry> entries = new IdentityHashMap<>();
        for (var item : materials.entrySet()) {
            BlockState state = item.getKey();
            DhGroundObjectMaterial m = item.getValue();
            boolean solid = m.kind() == DhGroundObjectChunk.SOLID || m.kind() == DhGroundObjectChunk.LOG;
            int[] byTint = m.kind() == 0 ? null : indices.get(stateName(state, m));
            entries.put(state, new Entry(m, byTint, solid && state.canOcclude(), m.kind() == 0 ? 0 : state.getLightEmission()));
        }
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            checkInterrupted();
            int base = (x * 16 + z) * height;
            for (int y = snapshot.minY; y < snapshot.maxY; y++) {
                BlockState state = snapshot.state(x, y, z);
                if (state.isAir()) continue;
                Entry entry = entries.get(state);
                if (entry == null) throw new IllegalStateException("Missing captured object material");
                DhGroundObjectMaterial m = entry.material();
                if (m.kind() != 0) {
                    int at = base + y - snapshot.minY;
                    cells[at] = (m.kind() << 24) | (snapshot.tint(m.tint(), x, z, m.rgb()) & 0xffffff);
                    materialIds[at] = (short) entry.tints()[snapshot.tintKind(m.tint(), x, z)];
                    int ownBlock = Math.max(snapshot.light(x, y, z) & 15, entry.emission());
                    sideLight[at] = packedFace(snapshot.light(x - 1, y, z), ownBlock)
                            | (packedFace(snapshot.light(x + 1, y, z), ownBlock) << 8)
                            | (packedFace(snapshot.light(x, y, z - 1), ownBlock) << 16)
                            | (packedFace(snapshot.light(x, y, z + 1), ownBlock) << 24);
                    opaque[at] = entry.opaque();
                }
            }
        }
        DhGroundObjectChunk exact = compress(snapshot, area, palette, tints, revision);
        if (exact != null) return exact;
        // Deep ores and mixed strata can exhaust a surface cache despite having no visible faces. Only normalize a cell
        // whose SIX neighbours are occupied solids; preserve every air gap, boundary face, fluid and exposed material.
        // Boundary columns remain exact because adjacent chunks have deliberately not been loaded for this observation.
        for (int x = 1; x < 15; x++) for (int z = 1; z < 15; z++) {
            checkInterrupted();
            int base = (x * 16 + z) * height;
            for (int y = 1; y < height - 1; y++) {
                int at = base + y;
                if ((cells[at] >>> 24) == DhGroundObjectChunk.SOLID && opaque[at]
                        && opaque[at - 1] && opaque[at + 1]
                        && opaque[at - height] && opaque[at + height]
                        && opaque[at - height * 16] && opaque[at + height * 16]) {
                    cells[at] = (DhGroundObjectChunk.SOLID << 24) | 0x777777;
                    materialIds[at] = 0; sideLight[at] = 0;
                }
            }
        }
        DhGroundObjectChunk reduced = compress(snapshot, area, palette, tints, revision);
        if (reduced != null) return reduced;
        // Fallback 1: normalize buried opaque strata on chunk boundary columns (x=0/15, z=0/15) whose in-chunk neighbors are opaque.
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            if (x > 0 && x < 15 && z > 0 && z < 15) continue;
            checkInterrupted();
            int base = (x * 16 + z) * height;
            for (int y = 1; y < height - 1; y++) {
                int at = base + y;
                if ((cells[at] >>> 24) == DhGroundObjectChunk.SOLID && opaque[at]
                        && opaque[at - 1] && opaque[at + 1]
                        && (x == 0 || opaque[at - height * 16]) && (x == 15 || opaque[at + height * 16])
                        && (z == 0 || opaque[at - height]) && (z == 15 || opaque[at + height])) {
                    cells[at] = (DhGroundObjectChunk.SOLID << 24) | 0x777777;
                    materialIds[at] = 0; sideLight[at] = 0;
                }
            }
        }
        DhGroundObjectChunk boundaryReduced = compress(snapshot, area, palette, tints, revision);
        if (boundaryReduced != null) return boundaryReduced;
        // Fallback 2: coalesce vertical side-light gradients on identical adjacent blocks while preserving real light values.
        for (int column = 0; column < DhGroundObjectChunk.COLUMNS; column++) {
            checkInterrupted();
            int base = column * height;
            for (int y = 1; y < height; y++) {
                int at = base + y;
                if (cells[at] != 0 && cells[at] == cells[at - 1] && materialIds[at] == materialIds[at - 1]) {
                    sideLight[at] = sideLight[at - 1];
                }
            }
        }
        DhGroundObjectChunk lightReduced = compress(snapshot, area, palette, tints, revision);
        if (lightReduced == null) throw new IllegalArgumentException("Observed object spans exceed bounded snapshot "
                + spanDemand(cells, materialIds, sideLight, height));
        return lightReduced;
    }

    private static String spanDemand(int[] cells, short[] materials, int[] lights, int height) {
        int total = 0, maximum = 0;
        for (int column = 0; column < DhGroundObjectChunk.COLUMNS; column++) {
            int n = 0, code = 0, material = 0, light = 0;
            for (int y = 0; y < height; y++) {
                int at = column * height + y;
                if (cells[at] != 0 && (cells[at] != code || materials[at] != material || lights[at] != light)) n++;
                code = cells[at]; material = materials[at]; light = lights[at];
            }
            total += n; maximum = Math.max(maximum, n);
        }
        return "(required=" + total + ", maxColumn=" + maximum + ")";
    }

    private static String stateName(BlockState state, DhGroundObjectMaterial material) {
        return material.state().isEmpty() ? BlockStateParser.serialize(state) : material.state();
    }

    /** Null means whole-chunk overflow, never a truncated success. */
    private static DhGroundObjectChunk compress(DhGroundObjectSnapshot snapshot, Workspace area,
            String[] palette, byte[] tints, long revision) {
        int[] cells = area.cells, sideLights = area.sides, colors = area.colors;
        short[] materialIds = area.materials, bottom = area.bottom, top = area.top, ids = area.ids;
        byte[] kind = area.kind, lights = area.lights;
        // offsets belongs to the result. Every other scratch span is copied to n.
        int[] offsets = new int[DhGroundObjectChunk.COLUMNS + 1];
        int n = 0, height = snapshot.maxY - snapshot.minY;
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            checkInterrupted();
            int column = x * 16 + z; offsets[column] = n;
            int runBottom = snapshot.minY, runCode = 0, runMaterial = 0, runSides = 0;
            for (int y = snapshot.minY; y <= snapshot.maxY; y++) {
                int at = column * height + y - snapshot.minY;
                int code = y == snapshot.maxY ? 0 : cells[at];
                int id = code == 0 ? 0 : materialIds[at] & 0xffff;
                int sides = code == 0 ? 0 : sideLights[at];
                if (code == runCode && id == runMaterial && sides == runSides) continue;
                if (runCode != 0) {
                    if (n == colors.length || n - offsets[column] == DhGroundObjectChunk.MAX_COLUMN_SPANS)
                        return null;
                    bottom[n] = (short) runBottom; top[n] = (short) y; colors[n] = runCode & 0xffffff; kind[n] = (byte) (runCode >>> 24);
                    ids[n] = (short) runMaterial;
                    int l = n * DhGroundObjectChunk.FACE_COUNT;
                    lights[l] = (byte) runSides; lights[l + 1] = (byte) (runSides >>> 8);
                    lights[l + 2] = (byte) faceLight(snapshot, x, runBottom, z, 2);
                    lights[l + 3] = (byte) faceLight(snapshot, x, y - 1, z, 3);
                    lights[l + 4] = (byte) (runSides >>> 16); lights[l + 5] = (byte) (runSides >>> 24);
                    n++;
                }
                runCode = code; runBottom = y; runMaterial = id; runSides = sides;
            }
        }
        offsets[DhGroundObjectChunk.COLUMNS] = n;
        return new DhGroundObjectChunk(snapshot.chunkX, snapshot.chunkZ, snapshot.minY, snapshot.maxY, revision, offsets,
                Arrays.copyOf(bottom, n), Arrays.copyOf(top, n), Arrays.copyOf(colors, n), Arrays.copyOf(kind, n),
                palette, tints, Arrays.copyOf(ids, n), Arrays.copyOf(lights, n * DhGroundObjectChunk.FACE_COUNT));
    }

    private static int faceLight(DhGroundObjectSnapshot snapshot, int x, int y, int z, int face) {
        int nx = x + (face == 0 ? -1 : face == 1 ? 1 : 0);
        int ny = y + (face == 2 ? -1 : face == 3 ? 1 : 0);
        int nz = z + (face == 4 ? -1 : face == 5 ? 1 : 0);
        int near = snapshot.light(nx, ny, nz), own = snapshot.light(x, y, z);
        return packedFace(near, Math.max(own & 15, snapshot.state(x, y, z).getLightEmission()));
    }

    private static int packedFace(int neighbor, int ownBlock) { return (neighbor & 0xf0) | Math.max(neighbor & 15, ownBlock); }

    /**
     * Complete DH/API columns, ordered x*16+z. Null columns are unknown and rejected; an empty list is a known empty column.
     * Inputs and registry states are detached. This does not load a Level, request a chunk, or depend on DH classes.
     */
    public static DhGroundObjectChunk fromColumns(int cx, int cz, int minY, int maxY, long revision,
            List<DhGroundObjectColumnData>[] columns, int[] grass, int[] foliage, int[] water, boolean hasSkyLight) {
        return fromColumns(cx, cz, minY, maxY, revision, columns, grass, foliage, water, hasSkyLight, null, null);
    }

    @SuppressWarnings("unchecked")
    public static DhGroundObjectChunk fromColumns(int cx, int cz, int minY, int maxY, long revision,
            List<DhGroundObjectColumnData>[] columns, int[] grass, int[] foliage, int[] water, boolean hasSkyLight,
            byte[] grassKinds, byte[] foliageKinds) {
        if (columns == null || columns.length != 256 || minY < Short.MIN_VALUE || maxY > Short.MAX_VALUE
                || maxY <= minY || maxY - minY > DhGroundObjectChunk.MAX_HEIGHT)
            throw new IllegalArgumentException("Incomplete or invalid imported object columns");
        int height = maxY - minY, minSection = Math.floorDiv(minY, 16);
        PalettedContainer<BlockState>[] sections = (PalettedContainer<BlockState>[]) new PalettedContainer<?>[
                Math.floorDiv(maxY - 1, 16) - minSection + 1];
        byte[] light = new byte[256 * height]; boolean[] supplied = new boolean[light.length];
        int[] heights = new int[256]; Arrays.fill(heights, minY);
        for (int column = 0; column < 256; column++) {
            checkInterrupted();
            List<DhGroundObjectColumnData> input = columns[column];
            if (input == null || input.size() > DhGroundObjectChunk.MAX_COLUMN_SPANS * 8)
                throw new IllegalArgumentException("Unknown or excessive imported column");
            for (DhGroundObjectColumnData run : input) if (run == null)
                throw new IllegalArgumentException("Unknown imported segment");
            List<DhGroundObjectColumnData> sorted = new ArrayList<>(input);
            sorted.sort(Comparator.comparingInt(DhGroundObjectColumnData::bottom));
            int previous = minY, x = column / 16, z = column & 15;
            for (DhGroundObjectColumnData run : sorted) {
                if (run.bottom() < previous || run.top() > maxY)
                    throw new IllegalArgumentException("Overlapping or out-of-world imported column");
                previous = run.top();
                if (!run.state().isAir()) heights[column] = Math.max(heights[column], run.top());
                for (int y = run.bottom(); y < run.top(); y++) {
                    int at = column * height + y - minY;
                    light[at] = (byte) ((run.skyLight() << 4) | run.blockLight()); supplied[at] = true;
                    if (!run.state().isAir()) {
                        int s = Math.floorDiv(y, 16) - minSection;
                        if (sections[s] == null) sections[s] = new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY,
                                Blocks.AIR.defaultBlockState(), PalettedContainer.Strategy.SECTION_STATES);
                        sections[s].set(x, y & 15, z, run.state());
                    }
                }
            }
            if (hasSkyLight) for (int y = heights[column]; y < maxY; y++) {
                int at = column * height + y - minY;
                if (!supplied[at]) light[at] = (byte) 0xf0;
            }
        }
        DhGroundObjectSnapshot snapshot = new DhGroundObjectSnapshot(cx, cz, minY, maxY, sections, grass, foliage, water,
                DhGroundObjectLightSnapshot.fromDense(minY, maxY, hasSkyLight, light, heights), grassKinds, foliageKinds);
        Map<BlockState, DhGroundObjectMaterial> materials = new IdentityHashMap<>();
        for (BlockState state : snapshot.palette()) materials.put(state, material(snapshot, state));
        return build(snapshot, materials, revision);
    }

    private static void checkInterrupted() {
        if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException("Retired observed build");
    }
}
