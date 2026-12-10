package com.yourname.radaraddon.dhground;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.lang.management.ManagementFactory;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.DataLayer;

/** Bounded compression under real MC terrain palettes + explicit deterministic light gradients; not a propagation engine. */
public final class LitTerrainChecks {
    private static int assertions;
    private static Object retained;

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        BuiltInRegistries.BLOCK.bindTags(Map.of(BlockTags.LEAVES, List.of(Blocks.OAK_LEAVES.builtInRegistryHolder()),
                BlockTags.LOGS, List.of(Blocks.OAK_LOG.builtInRegistryHolder())));
        for (double oreDensity : new double[]{.012, .055}) {
            DhGroundObjectSnapshot snapshot = terrain(oreDensity);
            Map<BlockState, DhGroundObjectMaterial> materials = new IdentityHashMap<>();
            for (BlockState state : snapshot.palette()) materials.put(state, DhGroundObjectCapture.material(snapshot, state));
            long start = System.nanoTime(); DhGroundObjectChunk chunk = DhGroundObjectCapture.build(snapshot, materials, 1);
            long cold = System.nanoTime() - start;
            check(chunk.size() <= DhGroundObjectChunk.MAX_SPANS, "complete lit terrain fits bounded span budget");
            check(span(chunk, 5, 5, 73) < 0 && span(chunk, 4, 8, -20) < 0, "house and deep cavern air survive light splitting");
            int roof = span(chunk, 5, 5, 80), ground = span(chunk, 5, 5, 68), open = span(chunk, 0, 0, 68);
            check(chunk.material(roof).equals("minecraft:red_terracotta"), "roof material retained with underground ore pressure");
            check(chunk.light(roof, DhGroundObjectChunk.UP) == 0xf0, "lit terrain roof sees exterior sky");
            check((chunk.light(ground, DhGroundObjectChunk.UP) >> 4) == 3
                    && (chunk.light(open, DhGroundObjectChunk.UP) >> 4) == 15, "house interior and exterior retain exposure contrast");
            int lowWall = span(chunk, 3, 5, 70), highWall = span(chunk, 3, 5, 77);
            check(lowWall != highWall && chunk.light(lowWall, DhGroundObjectChunk.EAST) != chunk.light(highWall, DhGroundObjectChunk.EAST),
                    "wall splits where neighboring lamp light changes vertically");
            check(chunk.sameContent(DhGroundObjectCodec.decode(DhGroundObjectCodec.encode(chunk))), "full lit terrain survives codec round trip");
            for (int i = 0; i < 12; i++) retained = DhGroundObjectCapture.build(snapshot, materials, 1);
            long[] times = new long[16];
            for (int i = 0; i < times.length; i++) {
                start = System.nanoTime(); retained = DhGroundObjectCapture.build(snapshot, materials, 1); times[i] = System.nanoTime() - start;
            }
            Arrays.sort(times);
            System.out.printf("LIT_TERRAIN oreDensity=%.3f height=384 spans=%d palette=%d body=%d coldMs=%.3f medianMs=%.3f p95Ms=%.3f%n",
                    oreDensity, chunk.size(), chunk.materialCount(), DhGroundObjectCodec.encodedSize(chunk),
                    cold / 1e6, times[8] / 1e6, times[15] / 1e6);
        }
        lightCopyCost(26, false);
        lightCopyCost(26, true);
        lightCopyCost(258, true);
        System.out.println("LIT_TERRAIN_CHECKS_PASS assertions=" + assertions);
    }

    private static void lightCopyCost(int sections, boolean allMixed) {
        DataLayer[][] original = new DataLayer[5][sections * 2];
        for (int column = 0; column < 5; column++) for (int layer = 0; layer < sections * 2; layer++) {
            DataLayer value = new DataLayer(layer < sections ? 15 : 0);
            if (allMixed || layer % sections < 3) value.set(3, 7, 9, 8);
            original[column][layer] = value;
        }
        for (int i = 0; i < 30; i++) retained = copyLight(original);
        var bean = ManagementFactory.getThreadMXBean();
        com.sun.management.ThreadMXBean allocation = bean instanceof com.sun.management.ThreadMXBean a && a.isThreadAllocatedMemorySupported() ? a : null;
        if (allocation != null && !allocation.isThreadAllocatedMemoryEnabled()) allocation.setThreadAllocatedMemoryEnabled(true);
        long before = allocation == null ? 0 : allocation.getThreadAllocatedBytes(Thread.currentThread().getId());
        long[] times = new long[80];
        for (int i = 0; i < times.length; i++) { long start = System.nanoTime(); retained = copyLight(original); times[i] = System.nanoTime() - start; }
        long bytes = allocation == null ? -1 : (allocation.getThreadAllocatedBytes(Thread.currentThread().getId()) - before) / times.length;
        Arrays.sort(times);
        System.out.printf("LIGHT_STORAGE_COPY columns=5 sections=%d bothLayers=true mixed=%s medianMs=%.3f p95Ms=%.3f maxMs=%.3f allocatedBytes=%d%n",
                sections, allMixed ? "all" : "three_sections_per_layer", times[40] / 1e6, times[76] / 1e6, times[79] / 1e6, bytes);
    }
    private static DataLayer[][] copyLight(DataLayer[][] source) {
        DataLayer[][] copied = new DataLayer[source.length][];
        for (int c = 0; c < source.length; c++) {
            copied[c] = new DataLayer[source[c].length];
            for (int layer = 0; layer < source[c].length; layer++) copied[c][layer] = DhGroundObjectLightSnapshot.detached(source[c][layer]);
        }
        return copied;
    }

    @SuppressWarnings("unchecked")
    private static DhGroundObjectSnapshot terrain(double oreDensity) {
        PalettedContainer<BlockState>[] sections = (PalettedContainer<BlockState>[]) new PalettedContainer<?>[24];
        for (int i = 0; i < 24; i++) sections[i] = new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY,
                Blocks.AIR.defaultBlockState(), PalettedContainer.Strategy.SECTION_STATES);
        Random random = new Random(915927);
        BlockState[] ores = {Blocks.GRANITE.defaultBlockState(), Blocks.COPPER_ORE.defaultBlockState(),
                Blocks.IRON_ORE.defaultBlockState(), Blocks.DIAMOND_ORE.defaultBlockState()};
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0; y <= 132; y++) {
            BlockState state = y == 0 ? Blocks.BEDROCK.defaultBlockState() : y < 64 ? Blocks.DEEPSLATE.defaultBlockState()
                    : y < 130 ? Blocks.STONE.defaultBlockState() : y < 132 ? Blocks.DIRT.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
            if (y > 4 && y < 125 && random.nextDouble() < oreDensity) state = ores[random.nextInt(ores.length)];
            if (x >= 3 && x <= 11 && z >= 6 && z <= 10 && y >= 44 && y < 49) state = Blocks.AIR.defaultBlockState();
            set(sections, x, y, z, state);
        }
        for (int x = 3; x <= 9; x++) for (int z = 3; z <= 9; z++) if (x == 3 || x == 9 || z == 3 || z == 9)
            for (int y = 133; y < 144; y++) set(sections, x, y, z, Blocks.OAK_LOG.defaultBlockState());
        for (int x = 2; x <= 10; x++) for (int z = 2; z <= 10; z++) set(sections, x, 144, z, Blocks.RED_TERRACOTTA.defaultBlockState());
        for (int y = 133; y < 143; y++) set(sections, 13, y, 13, Blocks.OAK_LOG.defaultBlockState());
        for (int x = 12; x <= 14; x++) for (int z = 12; z <= 14; z++) for (int y = 141; y < 146; y++)
            set(sections, x, y, z, Blocks.OAK_LEAVES.defaultBlockState());
        int[] heights = new int[256]; Arrays.fill(heights, -64);
        byte[] lights = new byte[256 * 384];
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0; y < 384; y++) {
            BlockState state = sections[y >> 4].get(x, y & 15, z);
            if (!state.isAir()) heights[x * 16 + z] = y - 63;
            boolean house = x >= 2 && x <= 10 && z >= 2 && z <= 10 && y >= 133 && y < 144;
            int sky = y >= 133 ? house ? 3 : 15 : 0;
            if (x >= 12 && x <= 14 && z >= 12 && z <= 14 && y >= 133 && y < 146) sky = Math.max(6, y - 131);
            int block = house ? Math.max(0, 14 - Math.abs(x - 5) - Math.abs(z - 5) - Math.abs(y - 138)) : 0;
            if (state.canOcclude()) { sky = 0; block = 0; }
            lights[(x * 16 + z) * 384 + y] = (byte)((sky << 4) | block);
        }
        int[] grass = new int[16], foliage = new int[16], water = new int[16];
        Arrays.fill(grass, 0x75b142); Arrays.fill(foliage, 0x488b19); Arrays.fill(water, 0x3f76e4);
        return new DhGroundObjectSnapshot(1, 1, -64, 320, sections, grass, foliage, water,
                DhGroundObjectLightSnapshot.fromDense(-64, 320, true, lights, heights));
    }

    private static void set(PalettedContainer<BlockState>[] sections, int x, int y, int z, BlockState state) {
        sections[y >> 4].set(x, y & 15, z, state);
    }
    private static int span(DhGroundObjectChunk chunk, int x, int z, int y) {
        for (int i = chunk.offset(x * 16 + z); i < chunk.end(x * 16 + z); i++) if (chunk.bottom(i) <= y && y < chunk.top(i)) return i;
        return -1;
    }
    private static void check(boolean value, String what) {
        assertions++; if (!value) throw new AssertionError(what); System.out.println("PASS " + what);
    }
}
