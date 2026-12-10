package com.yourname.radaraddon.dhground;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.material.Fluids;

/** Reproducible real-palette cost and strict codec/cache checks. No artificial live world. */
public final class ObservedCaptureChecks {
    private static int assertions;
    private static volatile Object retained;

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        BuiltInRegistries.BLOCK.bindTags(Map.of(
                BlockTags.LEAVES, List.of(Blocks.OAK_LEAVES.builtInRegistryHolder()),
                BlockTags.LOGS, List.of(Blocks.OAK_LOG.builtInRegistryHolder())));
        BuiltInRegistries.FLUID.bindTags(Map.of(
                FluidTags.WATER, List.of(Fluids.WATER.builtInRegistryHolder(), Fluids.FLOWING_WATER.builtInRegistryHolder()),
                FluidTags.LAVA, List.of(Fluids.LAVA.builtInRegistryHolder(), Fluids.FLOWING_LAVA.builtInRegistryHolder())));
        codec();
        copyAndBuild();
        disk(Path.of(args[0]));
        store(Path.of(args[0]).resolve("store"));
        revisions(Path.of(args[0]).resolve("revisions"));
        System.out.println("OBSERVED_CAPTURE_CHECKS_PASS assertions=" + assertions);
    }

    private static DhGroundObjectChunk one(int x, int color, long revision) {
        int[] offsets = new int[257]; Arrays.fill(offsets, 1); offsets[0] = 0;
        return new DhGroundObjectChunk(x, -5, -64, 320, revision, offsets, new short[]{5}, new short[]{6}, new int[]{color}, new byte[]{1});
    }
    private static DhGroundObjectChunk empty(int x, long revision) {
        return new DhGroundObjectChunk(x, -5, -64, 320, revision, new int[257], new short[0], new short[0], new int[0], new byte[0]);
    }
    private static void codec() {
        DhGroundObjectChunk chunk = one(-7, 0xab12ef, 99);
        byte[] body = DhGroundObjectCodec.encode(chunk);
        check(body.length == DhGroundObjectCodec.HEADER_BYTES + 3 + DhGroundObjectCodec.SPAN_BYTES, "fixed exact V2 body size including fallback palette");
        DhGroundObjectChunk decoded = DhGroundObjectCodec.decode(body);
        check(chunk.sameContent(decoded) && decoded.revision == 99, "codec material/coordinates/revision round trip");
        check(DhGroundObjectChunk.x(chunk.key()) == -7 && DhGroundObjectChunk.z(chunk.key()) == -5, "negative chunk key round trip");
        byte[] invalid = body.clone(); invalid[29] = 65;
        reject(() -> DhGroundObjectCodec.decode(invalid), "per-column bound before spans allocated");
        byte[] count = body.clone(); count[25] = (byte) 0xff; count[26] = (byte) 0xff;
        reject(() -> DhGroundObjectCodec.decode(count), "global span bound before allocation");
        byte[] trailing = Arrays.copyOf(body, body.length + 1);
        reject(() -> DhGroundObjectCodec.decode(trailing), "trailing bytes rejected");
        byte[] kind = body.clone(); kind[kind.length - DhGroundObjectCodec.SPAN_BYTES + 7] = 0;
        reject(() -> DhGroundObjectCodec.decode(kind), "unknown material rejected");
        reject(() -> DhGroundObjectCodec.decode(new byte[DhGroundObjectCodec.MAX_BYTES + 1]), "oversize payload rejected");
        int[] offsets = new int[257]; for (int c = 0; c < 257; c++) offsets[c] = c * 16;
        short[] bottom = new short[4096], top = new short[4096]; int[] colors = new int[4096]; byte[] kinds = new byte[4096];
        for (int i = 0; i < 4096; i++) { bottom[i] = (short)((i & 15) * 2); top[i] = (short)(bottom[i] + 1); colors[i] = i; kinds[i] = 1; }
        DhGroundObjectChunk max = new DhGroundObjectChunk(0, 0, -64, 320, 1, offsets, bottom, top, colors, kinds);
        check(DhGroundObjectCodec.encode(max).length == 65824, "4096-span fallback-palette V2 body is exactly 65824 bytes");
        check(max.sameContent(DhGroundObjectCodec.decode(DhGroundObjectCodec.encode(max))), "maximum complete chunk round trip");
        offsets[1] = 0; colors[0] = 0xffffff;
        check(max.end(0) == 16 && max.color(0) == 0, "DTO owns immutable copies");
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        DhGroundObjectPacket original = new DhGroundObjectPacket("minecraft:overworld", 8123, 774, max);
        DhGroundObjectPacket.encode(original, buffer);
        DhGroundObjectPacket packet = DhGroundObjectPacket.decode(buffer);
        check(packet.dimension.equals(original.dimension) && packet.epoch == 8123 && packet.subscription == 774
                && packet.chunk.sameContent(max), "actual FriendlyByteBuf packet carries epoch/subscription and chunk");
        buffer.release();
        FriendlyByteBuf old = new FriendlyByteBuf(Unpooled.buffer()); old.writeByte(11).writeInt(3);
        check(DhGroundObjectPacket.decode(old).chunk == null && old.readableBytes() == 0, "old format is inert and consumed"); old.release();
    }

    @SuppressWarnings("unchecked")
    private static PalettedContainer<BlockState>[] sections(int count) {
        PalettedContainer<BlockState>[] out = (PalettedContainer<BlockState>[]) new PalettedContainer<?>[count];
        for (int i = 0; i < count; i++) out[i] = new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, Blocks.AIR.defaultBlockState(), PalettedContainer.Strategy.SECTION_STATES);
        return out;
    }
    private static void set(PalettedContainer<BlockState>[] s, int x, int y, int z, BlockState state) { s[y >> 4].set(x, y & 15, z, state); }
    private static PalettedContainer<BlockState>[] copy(PalettedContainer<BlockState>[] source) {
        var out = source.clone(); for (int i = 0; i < out.length; i++) out[i] = source[i].copy(); return out;
    }
    private static DhGroundObjectSnapshot snapshot(PalettedContainer<BlockState>[] sections) {
        int[] grass = new int[16], foliage = new int[16], water = new int[16];
        Arrays.fill(grass, 0x75b142); Arrays.fill(foliage, 0x488b19); Arrays.fill(water, 0x3f76e4);
        return new DhGroundObjectSnapshot(1, 1, -64, sections.length * 16 - 64, sections, grass, foliage, water);
    }
    private static IdentityHashMap<BlockState, DhGroundObjectMaterial> materials(DhGroundObjectSnapshot snapshot) {
        IdentityHashMap<BlockState, DhGroundObjectMaterial> result = new IdentityHashMap<>();
        for (BlockState state : snapshot.palette()) result.put(state, DhGroundObjectCapture.material(snapshot, state));
        return result;
    }
    private static void copyAndBuild() {
        var primitive = sections(1);
        set(primitive, 0, 0, 0, Blocks.STONE.defaultBlockState());
        var cloned = copy(primitive);
        set(primitive, 0, 0, 0, Blocks.WATER.defaultBlockState());
        check(cloned[0].get(0, 0, 0).is(Blocks.STONE), "real palette copy separates bit storage");
        for (int i = 1; i < 256; i++) primitive[0].set(i & 15, (i >> 4) & 15, 1, Block.BLOCK_STATE_REGISTRY.byId(i));
        check(cloned[0].get(0, 0, 0).is(Blocks.STONE) && cloned[0].get(1, 0, 1).isAir(), "palette expansion after copy stays detached");

        for (int scenario = 0; scenario < 2; scenario++) {
            var sections = terrain(scenario == 0 ? .012 : .055);
            var snap = snapshot(copy(sections)); var materials = materials(snap);
            long started = System.nanoTime(); DhGroundObjectChunk chunk = DhGroundObjectCapture.build(snap, materials, 1);
            long cold = System.nanoTime() - started;
            long[] nanos = new long[16];
            for (int i = 0; i < 20; i++) retained = DhGroundObjectCapture.build(snap, materials, 1);
            for (int i = 0; i < nanos.length; i++) { started = System.nanoTime(); retained = DhGroundObjectCapture.build(snap, materials, 1); nanos[i] = System.nanoTime() - started; }
            Arrays.sort(nanos);
            check(span(chunk, 5, 5, 73) < 0, "house air preserved with full terrain scenario " + scenario);
            check(span(chunk, 5, 5, 80) >= 0, "red roof preserved with full terrain scenario " + scenario);
            check(span(chunk, 4, 8, -20) < 0, "deep cave air preserved scenario " + scenario);
            check(span(chunk, 4, 8, -21) >= 0, "deep cave floor preserved scenario " + scenario);
            System.out.printf("BUILD scenario=%s height=384 spans=%d payload=%d coldMs=%.3f medianMs=%.3f p95Ms=%.3f%n",
                    scenario == 0 ? "terrain_1.2pct_ores_cave_house_tree" : "terrain_5.5pct_ores_cave_house_tree", chunk.size(),
                    DhGroundObjectCodec.encode(chunk).length, cold / 1e6, nanos[8] / 1e6, nanos[15] / 1e6);
            benchmarkCopy(scenario == 0 ? "typical_24sections" : "complex_24sections", sections);
        }
        var maximum = sections(256);
        for (int n = 0; n < maximum.length; n++) for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++)
            maximum[n].set(x, y, z, Block.BLOCK_STATE_REGISTRY.byId(1 + ((y * 256 + x * 16 + z) % 8192)));
        benchmarkCopy("maximum_4096height_globalpalette", maximum);
    }

    private static PalettedContainer<BlockState>[] terrain(double ores) {
        var sections = sections(24); Random random = new Random(915927);
        BlockState[] ore = {Blocks.GRANITE.defaultBlockState(), Blocks.COPPER_ORE.defaultBlockState(), Blocks.IRON_ORE.defaultBlockState(), Blocks.DIAMOND_ORE.defaultBlockState()};
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0; y <= 132; y++) {
            BlockState state = y == 0 ? Blocks.BEDROCK.defaultBlockState() : y < 64 ? Blocks.DEEPSLATE.defaultBlockState()
                    : y < 130 ? Blocks.STONE.defaultBlockState() : y < 132 ? Blocks.DIRT.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
            if (y > 4 && y < 125 && random.nextDouble() < ores) state = ore[random.nextInt(ore.length)];
            if (x >= 3 && x <= 11 && z >= 6 && z <= 10 && y >= 44 && y < 49) state = Blocks.AIR.defaultBlockState();
            set(sections, x, y, z, state);
        }
        // World ground is y=68. House walls + roof at y=80, one-block trunk and overhanging leaf crown.
        for (int x = 3; x <= 9; x++) for (int z = 3; z <= 9; z++) if (x == 3 || x == 9 || z == 3 || z == 9)
            for (int y = 133; y < 144; y++) set(sections, x, y, z, Blocks.OAK_LOG.defaultBlockState());
        for (int x = 2; x <= 10; x++) for (int z = 2; z <= 10; z++) set(sections, x, 144, z, Blocks.RED_TERRACOTTA.defaultBlockState());
        for (int y = 133; y < 143; y++) set(sections, 13, y, 13, Blocks.OAK_LOG.defaultBlockState());
        for (int x = 12; x <= 14; x++) for (int z = 12; z <= 14; z++) for (int y = 141; y < 146; y++)
            set(sections, x, y, z, Blocks.OAK_LEAVES.defaultBlockState());
        return sections;
    }
    private static int span(DhGroundObjectChunk chunk, int x, int z, int y) {
        for (int i = chunk.offset(x * 16 + z); i < chunk.end(x * 16 + z); i++) if (chunk.bottom(i) <= y && y < chunk.top(i)) return i;
        return -1;
    }
    private static void benchmarkCopy(String label, PalettedContainer<BlockState>[] source) {
        for (int i = 0; i < 30; i++) retained = copy(source);
        var mx = ManagementFactory.getThreadMXBean();
        com.sun.management.ThreadMXBean alloc = mx instanceof com.sun.management.ThreadMXBean t && t.isThreadAllocatedMemorySupported() ? t : null;
        if (alloc != null && !alloc.isThreadAllocatedMemoryEnabled()) alloc.setThreadAllocatedMemoryEnabled(true);
        long before = alloc == null ? 0 : alloc.getThreadAllocatedBytes(Thread.currentThread().getId());
        long[] nanos = new long[80];
        for (int i = 0; i < nanos.length; i++) { long start = System.nanoTime(); retained = copy(source); nanos[i] = System.nanoTime() - start; }
        long bytes = alloc == null ? -1 : (alloc.getThreadAllocatedBytes(Thread.currentThread().getId()) - before) / nanos.length;
        Arrays.sort(nanos);
        System.out.printf("COPY scenario=%s medianMs=%.3f p95Ms=%.3f maxMs=%.3f allocatedBytes=%d%n", label, nanos[40]/1e6, nanos[76]/1e6, nanos[79]/1e6, bytes);
    }

    private static void disk(Path root) throws Exception {
        Files.createDirectories(root);
        Path common = root.resolve("cache");
        DhGroundObjectDisk first = new DhGroundObjectDisk(common, 91, System.out::println);
        check(first.put(one(1, 0xff1122, 1)), "initial disk write accepted");
        check(first.put(one(1, 0x1122ff, 2)), "same-key latest material coalesced");
        first.close(); awaitClosed(first);
        DhGroundObjectDisk reopened = new DhGroundObjectDisk(common, 91, System.out::println);
        check(reopened.request(1, -5, 71), "nonblocking disk read accepted");
        DhGroundObjectDiskLoad result = awaitLoad(reopened);
        check(result.generation() == 71 && result.chunk() != null && result.chunk().color(0) == 0x1122ff, "latest material survives restart");
        check(reopened.put(empty(1, 3)), "complete empty replacement accepted"); reopened.close(); awaitClosed(reopened);
        DhGroundObjectDisk tombstone = new DhGroundObjectDisk(common, 91, System.out::println); tombstone.request(1, -5, 3);
        check(awaitLoad(tombstone).chunk().size() == 0, "empty complete snapshot survives restart and removes old building");
        tombstone.close(); awaitClosed(tombstone);
        DhGroundObjectDisk foreign = new DhGroundObjectDisk(common, 92, System.out::println); foreign.request(1, -5, 1);
        check(awaitLoad(foreign).chunk() == null, "foreign world stamp is absence, not empty replacement"); foreign.close(); awaitClosed(foreign);
        Path file = common.resolve("o.1.-5.bin"); byte[] corrupted = Files.readAllBytes(file); corrupted[corrupted.length - 1] ^= 1; Files.write(file, corrupted);
        DhGroundObjectDisk corrupt = new DhGroundObjectDisk(common, 91, System.out::println); corrupt.request(1, -5, 1);
        check(awaitLoad(corrupt).chunk() == null, "bad checksum cannot delete known geometry"); corrupt.close(); awaitClosed(corrupt);
        for (int i = 0; i < 40; i++) {
            Path path = root.resolve("close-" + i); DhGroundObjectDisk closing = new DhGroundObjectDisk(path, 1, System.out::println);
            check(closing.put(one(i, i, 1)), "close-race accepted write " + i); closing.close(); awaitClosed(closing);
            check(Files.isRegularFile(path.resolve("o." + i + ".-5.bin")), "close-race write flushed " + i);
        }
        Path shared = root.resolve("owner");
        DhGroundObjectDisk retired = new DhGroundObjectDisk(shared, 1, System.out::println);
        for (int i = 0; i < 60; i++) retired.put(one(i, 0xaa0000, 1));
        DhGroundObjectDisk current = new DhGroundObjectDisk(shared, 1, System.out::println);
        current.put(one(1, 0x00aa00, 2)); retired.close(); current.close(); awaitClosed(retired); awaitClosed(current);
        DhGroundObjectDisk verify = new DhGroundObjectDisk(shared, 1, System.out::println); verify.request(1, -5, 1);
        check(awaitLoad(verify).chunk().color(0) == 0x00aa00, "retired session cannot overwrite current world cache"); verify.close(); awaitClosed(verify);
    }
    @SuppressWarnings("unchecked")
    private static void store(Path directory) throws Exception {
        // Exercise the REAL store's completed-job transition without inventing a fake Minecraft Level. Live copy remains
        // outside this test; snapshots/futures model only data already detached by the production same-tick boundary.
        DhGroundObjectStore store = new DhGroundObjectStore(directory, 1, 700, s -> {});
        var entriesField = DhGroundObjectStore.class.getDeclaredField("entries"); entriesField.setAccessible(true);
        var jobField = DhGroundObjectStore.class.getDeclaredField("job"); jobField.setAccessible(true);
        var advance = DhGroundObjectStore.class.getDeclaredMethod("advance", long.class, long.class); advance.setAccessible(true);
        Map<Long, DhGroundObjectEntry> entries = (Map<Long, DhGroundObjectEntry>) entriesField.get(store);
        store.request(1, -5, 1); DhGroundObjectEntry entry = entries.get(DhGroundObjectChunk.key(1, -5));
        DhGroundObjectSnapshot snap = snapshot(sections(24));
        DhGroundObjectJob first = completed(entry, snap, one(1, 0xff0000, 0)); jobField.set(store, first);
        advance.invoke(store, 2L, System.nanoTime() + 10_000_000L);
        DhGroundObjectChunk initial = store.get(1, -5);
        check(initial != null && initial.revision > 0 && store.drain(8).size() == 1, "completed store job publishes one complete revision");
        DhGroundObjectJob stale = completed(entry, snap, one(1, 0x00ff00, 0)); jobField.set(store, stale);
        store.dirty(1, -5); advance.invoke(store, 3L, System.nanoTime() + 10_000_000L);
        check(store.get(1, -5) == initial && store.drain(8).isEmpty(), "dirty generation rejects old completed future without deleting geometry");
        DhGroundObjectJob overflow = completed(entry, snap, null);
        overflow.buildFuture = CompletableFuture.failedFuture(new IllegalArgumentException("bounded run overflow"));
        jobField.set(store, overflow); advance.invoke(store, 4L, System.nanoTime() + 10_000_000L);
        check(store.get(1, -5) == initial && store.buildRejected == 1 && store.drain(8).isEmpty(), "overflow keeps previous complete snapshot and emits no tombstone");
        jobField.set(store, completed(entry, snap, one(1, 0x0011ff, 0))); advance.invoke(store, 5L, System.nanoTime() + 10_000_000L);
        DhGroundObjectChunk recolored = store.get(1, -5);
        check(recolored.revision > initial.revision && recolored.color(0) == 0x0011ff && store.drain(8).size() == 1,
                "material-only completed job increases per-world revision");
        jobField.set(store, completed(entry, snap, empty(1, 0))); advance.invoke(store, 6L, System.nanoTime() + 10_000_000L);
        check(store.get(1, -5).size() == 0 && store.get(1, -5).revision > recolored.revision && store.drain(8).size() == 1,
                "successful empty job is a complete newer replacement");
        for (int x = 0; x < 5000; x++) store.request(x, -4, 7);
        check(entries.size() <= DhGroundObjectStore.MAX_CACHE, "store cache remains bounded under 5000 requests");
        var pendingField = DhGroundObjectStore.class.getDeclaredField("pending"); pendingField.setAccessible(true);
        check(((Map<?, ?>) pendingField.get(store)).size() <= DhGroundObjectStore.MAX_REQUESTS, "capture requests remain bounded under flood");
        store.close();
        check(store.get(1, -5) == null && store.drain(8).isEmpty(), "world close clears completed/cache state");
    }
    private static DhGroundObjectJob completed(DhGroundObjectEntry entry, DhGroundObjectSnapshot snapshot, DhGroundObjectChunk chunk) {
        DhGroundObjectJob job = new DhGroundObjectJob(entry, snapshot); job.palette = List.of();
        job.buildFuture = CompletableFuture.completedFuture(chunk); return job;
    }

    @SuppressWarnings("unchecked")
    private static void revisions(Path root) throws Exception {
        Path path = root.resolve("stable");
        DhGroundObjectDisk seed = new DhGroundObjectDisk(path, 1, System.out::println);
        seed.put(one(23, 0xaa3344, 5000)); seed.close(); awaitClosed(seed);
        DhGroundObjectStore store = new DhGroundObjectStore(path, 1, 701, s -> {});
        var entriesField = DhGroundObjectStore.class.getDeclaredField("entries"); entriesField.setAccessible(true);
        var pendingField = DhGroundObjectStore.class.getDeclaredField("pending"); pendingField.setAccessible(true);
        var jobField = DhGroundObjectStore.class.getDeclaredField("job"); jobField.setAccessible(true);
        var diskField = DhGroundObjectStore.class.getDeclaredField("disk"); diskField.setAccessible(true);
        var sequenceField = DhGroundObjectStore.class.getDeclaredField("sequence"); sequenceField.setAccessible(true);
        var advance = DhGroundObjectStore.class.getDeclaredMethod("advance", long.class, long.class); advance.setAccessible(true);
        var restored = DhGroundObjectStore.class.getDeclaredMethod("restored", DhGroundObjectDiskLoad.class); restored.setAccessible(true);
        var evict = DhGroundObjectStore.class.getDeclaredMethod("evict"); evict.setAccessible(true);
        long key = DhGroundObjectChunk.key(23, -5);
        Map<Long, DhGroundObjectEntry> entries = (Map<Long, DhGroundObjectEntry>) entriesField.get(store);
        Map<Long, DhGroundObjectEntry> pending = (Map<Long, DhGroundObjectEntry>) pendingField.get(store);
        DhGroundObjectDisk disk = (DhGroundObjectDisk) diskField.get(store);
        DhGroundObjectSnapshot snapshot = snapshot(sections(24));
        store.request(23, -5, 1); restored.invoke(store, awaitLoad(disk));
        DhGroundObjectChunk baseline = store.get(23, -5);
        check(baseline.revision == 5000 && sequenceField.getLong(store) == 5000, "disk baseline keeps persisted revision and raises world floor");
        DhGroundObjectEntry entry = entries.get(key);
        jobField.set(store, completed(entry, snapshot, one(23, 0xaa3344, 0)));
        advance.invoke(store, 2L, System.nanoTime() + 10_000_000L);
        check(store.get(23, -5).revision == 5000 && sequenceField.getLong(store) == 5000, "unchanged live observation does not invent revision");
        store.drain(128); pending.remove(key); // The detached fixture bypasses the live tick's normal queue removal.
        check((boolean) evict.invoke(store) && store.get(23, -5) == null, "real Store LRU eviction removes observed RAM entry");
        store.request(23, -5, 3); restored.invoke(store, awaitLoad(disk));
        check(store.get(23, -5).revision == 5000 && sequenceField.getLong(store) == 5000, "evict then disk restore has stable revision for Watch.sent deduplication");
        entry = entries.get(key); jobField.set(store, completed(entry, snapshot, one(23, 0x33aabb, 0)));
        advance.invoke(store, 4L, System.nanoTime() + 10_000_000L);
        DhGroundObjectChunk changed = store.get(23, -5);
        check(changed.revision == 5001 && changed.color(0) == 0x33aabb, "actual material edit after restore increments above disk revision");
        restored.invoke(store, new DhGroundObjectDiskLoad(key, entry.generation, one(23, 0xaa3344, 5000)));
        check(store.get(23, -5) == changed, "late disk result cannot replace newer live geometry");
        pending.remove(key); check((boolean) evict.invoke(store), "fresh accepted write can leave RAM");
        store.request(23, -5, 5); restored.invoke(store, awaitLoad(disk));
        check(store.get(23, -5).revision == 5001 && store.get(23, -5).color(0) == 0x33aabb,
                "write-first IO order restores new content with unchanged revision");
        entry = entries.get(key); jobField.set(store, completed(entry, snapshot, empty(23, 0)));
        advance.invoke(store, 6L, System.nanoTime() + 10_000_000L);
        check(store.get(23, -5).revision == 5002 && store.get(23, -5).size() == 0, "subsequent genuine removal still advances monotonically");
        store.close(); awaitClosed(disk);

        // Deterministically force a real IO error while an older high-revision read is waiting to be consumed.
        // The executor latch only arranges the race; file writes, failure, queue drain and Store transitions are production.
        Path failedPath = root.resolve("failure");
        DhGroundObjectDisk old = new DhGroundObjectDisk(failedPath, 1, System.out::println);
        old.put(one(23, 0xbb0000, 9000)); old.close(); awaitClosed(old);
        Files.createDirectories(failedPath.resolve("o.999.-5.bin")); // moving a replacement file onto this directory fails
        DhGroundObjectStore failing = new DhGroundObjectStore(failedPath, 1, 702, s -> System.out.println("EXPECTED_IO_FAILURE " + s));
        DhGroundObjectDisk failingDisk = (DhGroundObjectDisk) diskField.get(failing);
        Map<Long, DhGroundObjectEntry> failedEntries = (Map<Long, DhGroundObjectEntry>) entriesField.get(failing);
        Map<Long, DhGroundObjectEntry> failedPending = (Map<Long, DhGroundObjectEntry>) pendingField.get(failing);
        failing.request(23, -5, 1);
        var completeField = DhGroundObjectDisk.class.getDeclaredField("complete"); completeField.setAccessible(true);
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < until) {
            boolean ready;
            synchronized (failingDisk) { ready = !((java.util.Deque<?>) completeField.get(failingDisk)).isEmpty(); }
            if (ready) break;
            Thread.sleep(2);
        }
        synchronized (failingDisk) { check(!((java.util.Deque<?>) completeField.get(failingDisk)).isEmpty(), "old disk result ready before arranged IO failure"); }
        var workerField = DhGroundObjectDisk.class.getDeclaredField("worker"); workerField.setAccessible(true);
        CountDownLatch blocked = new CountDownLatch(1), release = new CountDownLatch(1);
        ((ExecutorService) workerField.get(failingDisk)).execute(() -> {
            blocked.countDown(); try { release.await(5, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        });
        check(blocked.await(5, TimeUnit.SECONDS), "test controls disk write ordering without blocking game thread");
        check(failingDisk.put(one(999, 1, 1)), "failing replacement is queued first");
        DhGroundObjectEntry freshEntry = failedEntries.get(key);
        jobField.set(failing, completed(freshEntry, snapshot, one(23, 0x00bb00, 0)));
        advance.invoke(failing, 2L, System.nanoTime() + 10_000_000L);
        DhGroundObjectChunk fresh = failing.get(23, -5);
        check(fresh.revision == 1 && fresh.color(0) == 0x00bb00, "new epoch may publish live revision before older disk read");
        failedPending.remove(key);
        check(!(boolean) evict.invoke(failing), "in-flight disk baseline pins RAM entry until completion notice");
        restored.invoke(failing, new DhGroundObjectDiskLoad(key, freshEntry.generation, one(23, 0xbb0000, 9000)));
        check(failing.get(23, -5) == fresh && sequenceField.getLong(failing) == 9000, "late high disk revision raises floor but cannot overwrite live content");
        release.countDown();
        until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (failingDisk.isWriting() && System.nanoTime() < until) Thread.sleep(2);
        check(!failingDisk.isWriting(), "real failed move disables this disk owner");
        DhGroundObjectDiskLoad invalidated = awaitLoad(failingDisk);
        check(invalidated.chunk() == null, "read completed before write failure becomes unknown at drain");
        restored.invoke(failing, invalidated);
        check(!freshEntry.loading && failing.get(23, -5) == fresh, "miss clears loading without deleting newer RAM geometry");
        byte[] stillOld = Files.readAllBytes(failedPath.resolve("o.23.-5.bin"));
        check(DhGroundObjectCodec.decode(Arrays.copyOfRange(stillOld, DhGroundObjectDisk.FILE_HEADER_BYTES, stillOld.length)).revision == 9000,
                "failure fixture really retains stale high-revision file");
        failing.drain(128); check((boolean) evict.invoke(failing), "completed miss releases entry for bounded eviction");
        failing.request(23, -5, 3); DhGroundObjectDiskLoad refusedOld = awaitLoad(failingDisk); restored.invoke(failing, refusedOld);
        check(refusedOld.chunk() == null && failing.get(23, -5) == null && failing.drain(128).isEmpty(),
                "evict and reread after write failure cannot resurrect stale high-revision geometry");
        DhGroundObjectEntry afterFailure = failedEntries.get(key);
        check(!afterFailure.loading, "disabled cache still delivers miss notices without pinned entries");
        jobField.set(failing, completed(afterFailure, snapshot, one(23, 0x0000bb, 0)));
        advance.invoke(failing, 4L, System.nanoTime() + 10_000_000L);
        check(failing.get(23, -5).revision == 9001 && failing.get(23, -5).color(0) == 0x0000bb,
                "live observations continue above learned floor after disk failure");
        failing.close(); awaitClosed(failingDisk);
    }
    private static DhGroundObjectDiskLoad awaitLoad(DhGroundObjectDisk disk) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < end) { List<DhGroundObjectDiskLoad> done = disk.drain(16); if (!done.isEmpty()) return done.get(0); Thread.sleep(2); }
        throw new AssertionError("disk load timeout");
    }
    private static void awaitClosed(DhGroundObjectDisk disk) throws Exception {
        var field = DhGroundObjectDisk.class.getDeclaredField("worker"); field.setAccessible(true);
        check(((ExecutorService) field.get(disk)).awaitTermination(5, TimeUnit.SECONDS), "disk close terminates bounded worker");
    }
    private static void check(boolean valid, String label) { assertions++; if (!valid) throw new AssertionError(label); }
    private static void reject(Runnable operation, String label) {
        try { operation.run(); } catch (IllegalArgumentException expected) { check(true, label); return; }
        throw new AssertionError(label);
    }
}
