package com.yourname.radaraddon.dhground;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.material.Fluids;

/** Real block state/palette/light data, production V2 import/codec/disk. No fake light engine or live server. */
public final class ObjectV2Checks {
    private static int assertions;
    private static final int GRASS = 0x76b94a, FOLIAGE = 0x559b32, WATER = 0x3f76e4;
    private static BlockState AIR, STONE;

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        AIR = Blocks.AIR.defaultBlockState(); STONE = Blocks.STONE.defaultBlockState();
        BuiltInRegistries.BLOCK.bindTags(Map.of(
                BlockTags.LEAVES, List.of(Blocks.OAK_LEAVES.builtInRegistryHolder(), Blocks.BIRCH_LEAVES.builtInRegistryHolder(),
                        Blocks.SPRUCE_LEAVES.builtInRegistryHolder(), Blocks.CHERRY_LEAVES.builtInRegistryHolder()),
                BlockTags.LOGS, List.of(Blocks.OAK_LOG.builtInRegistryHolder(), Blocks.BIRCH_LOG.builtInRegistryHolder())));
        BuiltInRegistries.FLUID.bindTags(Map.of(
                FluidTags.WATER, List.of(Fluids.WATER.builtInRegistryHolder(), Fluids.FLOWING_WATER.builtInRegistryHolder()),
                FluidTags.LAVA, List.of(Fluids.LAVA.builtInRegistryHolder(), Fluids.FLOWING_LAVA.builtInRegistryHolder())));
        columnsAndLighting();
        codec();
        detachedLights();
        disk(Path.of(args[0]));
        System.out.println("FARMESH_V2_CAPTURE_PASS assertions=" + assertions);
    }

    private static DhGroundObjectColumnData run(int b, int t, BlockState state, int sky, int block) {
        return new DhGroundObjectColumnData(b, t, state, sky, block);
    }
    @SuppressWarnings("unchecked")
    private static List<DhGroundObjectColumnData>[] columns() {
        List<DhGroundObjectColumnData>[] out = (List<DhGroundObjectColumnData>[]) new List<?>[256];
        for (int c = 0; c < 256; c++) out[c] = ground(15, 0);
        return out;
    }
    private static List<DhGroundObjectColumnData> ground(int sky, int block) {
        return List.of(run(0, 9, STONE, 0, 0), run(9, 10, Blocks.GRASS_BLOCK.defaultBlockState(), 0, 0), run(10, 64, AIR, sky, block));
    }
    private static int[] tint(int color) { int[] out = new int[16]; Arrays.fill(out, color); return out; }
    private static DhGroundObjectChunk build(List<DhGroundObjectColumnData>[] columns, long revision) {
        return DhGroundObjectCapture.fromColumns(-17, 6, 0, 64, revision, columns, tint(GRASS), tint(FOLIAGE), tint(WATER), true);
    }
    private static int span(DhGroundObjectChunk chunk, int x, int z, int y) {
        for (int i = chunk.offset(x * 16 + z); i < chunk.end(x * 16 + z); i++) if (chunk.bottom(i) <= y && y < chunk.top(i)) return i;
        return -1;
    }

    private static void columnsAndLighting() {
        List<DhGroundObjectColumnData>[] source = columns();
        for (int x = 5; x <= 8; x++) for (int z = 5; z <= 8; z++) source[x * 16 + z] = List.of(
                run(0, 9, STONE, 0, 0), run(9, 10, Blocks.GRASS_BLOCK.defaultBlockState(), 0, 0),
                run(10, 20, AIR, 3, 0), run(20, 21, Blocks.RED_TERRACOTTA.defaultBlockState(), 0, 0), run(21, 64, AIR, 15, 0));
        source[3 * 16 + 3] = List.of(run(0, 9, STONE, 0, 0), run(9, 10, Blocks.GRASS_BLOCK.defaultBlockState(), 0, 0),
                run(10, 15, STONE, 0, 0), run(15, 64, AIR, 15, 0));
        source[4 * 16 + 3] = ground(12, 7);
        source[13 * 16 + 13] = List.of(run(0, 10, STONE, 0, 0), run(10, 20, AIR, 10, 0),
                run(20, 21, Blocks.BIRCH_LEAVES.defaultBlockState(), 12, 0), run(21, 64, AIR, 15, 0));
        source[14 * 16 + 13] = List.of(run(0, 10, STONE, 0, 0), run(10, 20, AIR, 10, 0),
                run(20, 21, Blocks.SPRUCE_LEAVES.defaultBlockState(), 12, 0), run(21, 64, AIR, 15, 0));
        source[12 * 16 + 13] = List.of(run(0, 10, STONE, 0, 0), run(10, 20, AIR, 10, 0),
                run(20, 21, Blocks.CHERRY_LEAVES.defaultBlockState(), 12, 0), run(21, 64, AIR, 15, 0));
        source[15 * 16 + 15] = List.of(run(0, 10, STONE, 0, 0), run(10, 11, Blocks.LAVA.defaultBlockState(), 0, 0), run(11, 64, AIR, 15, 0));
        source[15 * 16 + 14] = List.of(run(0, 10, STONE, 0, 0), run(10, 11,
                Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true), 0, 0), run(11, 64, AIR, 15, 0));
        DhGroundObjectChunk scene = build(source, 5);
        int grass = span(scene, 0, 0, 9), shade = span(scene, 6, 6, 9), roof = span(scene, 6, 6, 20), wall = span(scene, 3, 3, 12);
        check(scene.chunkX == -17 && scene.chunkZ == 6, "negative world coordinates retain exact chunk identity");
        check(scene.material(grass).startsWith("minecraft:grass_block["), "grass material preserves BlockState identity");
        check(scene.tintKind(grass) == DhGroundObjectMaterial.GRASS && scene.color(grass) == GRASS, "grass tint is separate from future client texture albedo");
        check(scene.material(roof).equals("minecraft:red_terracotta") && scene.tintKind(roof) == 0, "roof texture identity is preserved instead of only map RGB");
        check(span(scene, 6, 6, 15) < 0, "air below roof remains actual air");
        check(scene.light(grass, DhGroundObjectChunk.UP) == 0xf0, "exposed ground samples sky from adjacent air");
        check(scene.light(shade, DhGroundObjectChunk.UP) == 0x30, "roof shading captures reduced sky on underlying ground");
        check(scene.light(roof, DhGroundObjectChunk.UP) == 0xf0, "opaque roof top samples exterior sky instead of solid internal zero");
        check(scene.light(roof, DhGroundObjectChunk.DOWN) == 0x30, "roof underside samples sheltered interior air");
        check(scene.light(wall, DhGroundObjectChunk.EAST) == 0xc7, "east wall retains both neighbor sky and lamp light");
        check(scene.light(wall, DhGroundObjectChunk.WEST) == 0xf0, "west and east wall lights are independent");
        int birch = span(scene, 13, 13, 20), spruce = span(scene, 14, 13, 20), pink = span(scene, 12, 13, 20);
        check(scene.kind(birch) == DhGroundObjectChunk.LEAVES && scene.tintKind(birch) == DhGroundObjectMaterial.FIXED,
                "birch gray texture retains fixed foliage tint flag");
        check(scene.color(birch) == FoliageColor.getBirchColor(), "birch does not incorrectly inherit biome green");
        check(scene.color(spruce) == FoliageColor.getEvergreenColor() && scene.tintKind(spruce) == DhGroundObjectMaterial.FIXED,
                "spruce preserves fixed foliage color");
        check(scene.tintKind(pink) == 0 && scene.material(pink).startsWith("minecraft:cherry_leaves"), "pink leaves stay untinted material");
        int lava = span(scene, 15, 15, 10), stair = span(scene, 15, 14, 10);
        check(scene.kind(lava) == DhGroundObjectChunk.LAVA && (scene.light(lava, DhGroundObjectChunk.UP) & 15) == 15,
                "lava remains emissive with missing emitted-light sample");
        check(scene.kind(stair) == DhGroundObjectChunk.SOLID && scene.material(stair).contains("waterlogged=true"),
                "waterlogged stairs retain shape state and do not become water");
        check(scene.sameContent(DhGroundObjectCodec.decode(DhGroundObjectCodec.encode(scene))), "complete colored lit scene round trips through V2 codec");
        check(scene.withRevision(99).sameContent(scene) && scene.withRevision(99).revision == 99,
                "revision change preserves material and all face light values");
        // Only local light changes: blocks, heights, tint and geometry are identical.
        source[4 * 16 + 3] = ground(12, 2);
        DhGroundObjectChunk lampOff = build(source, 6);
        check(!scene.sameContent(lampOff), "light-only update invalidates content identity");
        check((lampOff.light(span(lampOff, 3, 3, 12), DhGroundObjectChunk.EAST) & 15) == 2, "lamp change reaches neighboring wall face");
        for (int c = 0; c < 256; c++) {
            ArrayList<DhGroundObjectColumnData> reversed = new ArrayList<>(source[c]); java.util.Collections.reverse(reversed); source[c] = reversed;
        }
        check(lampOff.sameContent(build(source, 7)), "top-down DH columns yield deterministic palette and identical geometry");
        List<DhGroundObjectColumnData>[] missing = source.clone(); missing[77] = null;
        reject(() -> build(missing, 8), "missing DH column is not silently published as empty");
        List<DhGroundObjectColumnData>[] missingRun = source.clone(); missingRun[77] = Arrays.asList((DhGroundObjectColumnData)null);
        reject(() -> build(missingRun, 8), "missing DH segment is not silently published as air");
        List<DhGroundObjectColumnData>[] overlap = source.clone(); overlap[77] = List.of(run(0, 12, STONE, 0, 0), run(11, 20, AIR, 15, 0));
        reject(() -> build(overlap, 8), "overlapping imported spans are rejected");
        List<DhGroundObjectColumnData>[] outside = source.clone(); outside[77] = List.of(run(-1, 12, STONE, 0, 0));
        reject(() -> build(outside, 8), "out-of-world import is rejected instead of truncating");
        List<DhGroundObjectColumnData>[] empty = source.clone(); Arrays.fill(empty, List.of());
        check(build(empty, 8).size() == 0, "known complete empty DH data is a valid removal snapshot");
        DhGroundObjectChunk roofNether = DhGroundObjectCapture.fromColumns(0, 0, 0, 64, 1, empty, tint(GRASS), tint(FOLIAGE), tint(WATER), false);
        check(roofNether.size() == 0, "dimension without sky supports complete empty data");
        reject(() -> new DhGroundObjectColumnData(5, 5, STONE, 0, 0), "zero height source segment rejected");
        reject(() -> new DhGroundObjectColumnData(5, 6, STONE, 16, 0), "invalid source light nibble rejected");
        System.out.println("SCENE spans=" + scene.size() + " palette=" + scene.materialCount() + " body=" + DhGroundObjectCodec.encodedSize(scene));
    }

    private static DhGroundObjectChunk one(int value) {
        int[] offsets = new int[257]; Arrays.fill(offsets, 1); offsets[0] = 0;
        byte[] lights = {(byte)value, 0x31, 0x02, (byte)0xf3, 0x54, 0x65};
        return new DhGroundObjectChunk(2, -6, -64, 320, 42, offsets, new short[]{9}, new short[]{10}, new int[]{0xabcdef}, new byte[]{1},
                new String[]{"minecraft:oak_log[axis=x]"}, new byte[]{0}, new short[]{0}, lights);
    }
    private static void codec() {
        DhGroundObjectChunk original = one(0xf0);
        byte[] encoded = DhGroundObjectCodec.encode(original);
        check(encoded.length == DhGroundObjectCodec.encodedSize(original), "network budget uses exact UTF8 palette-inclusive byte size");
        DhGroundObjectChunk decoded = DhGroundObjectCodec.decode(encoded);
        for (int face = 0; face < 6; face++) check(decoded.light(0, face) == original.light(0, face), "wire preserves independent face " + face);
        check(decoded.material(0).equals("minecraft:oak_log[axis=x]"), "serialized log axis survives network/disk codec");
        check(!one(0x20).sameContent(original), "new six-face light fields participate in equality");
        byte[] bad = encoded.clone(); bad[4] = 1; reject(() -> DhGroundObjectCodec.decode(bad), "old body format is rejected explicitly");
        byte[] previous = encoded.clone(); previous[4] = 2; reject(() -> DhGroundObjectCodec.decode(previous), "pre-climate body format is rejected explicitly");
        byte[] magic = encoded.clone(); magic[0] = 0; reject(() -> DhGroundObjectCodec.decode(magic), "unknown body magic rejected");
        byte[] trailing = Arrays.copyOf(encoded, encoded.length + 1); reject(() -> DhGroundObjectCodec.decode(trailing), "trailing body bytes rejected");
        byte[] shortBody = Arrays.copyOf(encoded, encoded.length - 1); reject(() -> DhGroundObjectCodec.decode(shortBody), "truncated body rejected");
        byte[] count = encoded.clone(); count[25] = (byte)0xff; count[26] = (byte)0xff;
        reject(() -> DhGroundObjectCodec.decode(count), "span count validated before allocation");
        byte[] pal = encoded.clone(); pal[27] = 0x7f; pal[28] = (byte)0xff;
        reject(() -> DhGroundObjectCodec.decode(pal), "palette count validated before allocation");
        byte[] utf = encoded.clone(); utf[DhGroundObjectCodec.HEADER_BYTES + 3] = (byte)0xc0;
        reject(() -> DhGroundObjectCodec.decode(utf), "malformed UTF8 material rejected without replacement characters");
        byte[] control = encoded.clone(); control[DhGroundObjectCodec.HEADER_BYTES + 3] = 0;
        reject(() -> DhGroundObjectCodec.decode(control), "material control characters rejected");
        byte[] kind = encoded.clone(); kind[encoded.length - 16 + 7] = 9;
        reject(() -> DhGroundObjectCodec.decode(kind), "unknown run kind rejected");
        byte[] index = encoded.clone(); index[encoded.length - 16 + 8] = 1;
        reject(() -> DhGroundObjectCodec.decode(index), "out-of-palette material id rejected");
        byte[] tint = encoded.clone(); tint[DhGroundObjectCodec.HEADER_BYTES] = 9;
        reject(() -> DhGroundObjectCodec.decode(tint), "unknown tint mode rejected");
        reject(() -> DhGroundObjectCodec.decode(new byte[DhGroundObjectCodec.MAX_BYTES + 1]), "absolute payload size bounded");
        reject(() -> original.light(0, 6), "invalid face index rejected");
        int n = DhGroundObjectChunk.MAX_SPANS;
        int perColumn = n / 256;
        int[] offsets = new int[257]; for (int c = 0; c <= 256; c++) offsets[c] = c * perColumn;
        short[] bottom = new short[n], top = new short[n], ids = new short[n]; int[] rgb = new int[n]; byte[] kinds = new byte[n], lights = new byte[n * 6];
        String[] palette = new String[DhGroundObjectChunk.MAX_MATERIALS]; byte[] tints = new byte[palette.length];
        for (int p = 0; p < palette.length; p++) {
            String suffix = "_" + p; palette[p] = "minecraft:" + "a".repeat(256 - 10 - suffix.length()) + suffix;
        }
        for (int i = 0; i < n; i++) { bottom[i] = (short)((i % perColumn) * 2); top[i] = (short)(bottom[i] + 1); kinds[i] = 1; ids[i] = (short)(i % palette.length); }
        Arrays.fill(lights, (byte)0xf7);
        DhGroundObjectChunk maximum = new DhGroundObjectChunk(1, -1, -64, 320, 4, offsets, bottom, top, rgb, kinds, palette, tints, ids, lights);
        byte[] maxBody = DhGroundObjectCodec.encode(maximum);
        check(maxBody.length == DhGroundObjectCodec.MAX_BYTES && maxBody.length == 263965, "maximum allowed palette and spans encode to exact 263965-byte bound");
        check(maximum.sameContent(DhGroundObjectCodec.decode(maxBody)), "maximum complete payload round trip");
        String name = maximum.material(0); palette[0] = "mutated"; lights[0] = 0; ids[0] = 2;
        check(maximum.material(0).equals(name) && maximum.light(0, 0) == 0xf7 && maximum.materialIndex(0) == 0,
                "chunk owns detached palette ids and light arrays");
        check(maximum.estimatedBytes() >= maxBody.length, "estimated payload residency accounts for added material and light data");
    }

    private static void detachedLights() {
        DataLayer live = new DataLayer(); live.set(3, 7, 9, 12);
        DataLayer copied = DhGroundObjectLightSnapshot.detached(live); live.set(3, 7, 9, 1);
        check(copied.get(3, 7, 9) == 12, "actual MC DataLayer is deep-copied by production light capture helper");
        DataLayer fullSky = new DataLayer(15), detachedSky = DhGroundObjectLightSnapshot.detached(fullSky);
        fullSky.fill(0);
        check(detachedSky.get(1, 2, 3) == 15, "uniform sky DataLayer copy retains its detached constant");
        check(DhGroundObjectLightSnapshot.detached(null) == null, "missing light storage is explicit unknown/null");
        DataLayer above = new DataLayer(); above.set(3, 0, 9, 11); above.set(3, 7, 9, 5);
        DataLayer[] omittedSky = {null, null, above};
        check(DhGroundObjectLightSnapshot.skyValue(omittedSky, 0, 3, 7, 9, 0) == 11,
                "omitted empty sky sections inherit next stored first-plane skylight");
        check(DhGroundObjectLightSnapshot.skyValue(omittedSky, 2, 3, 7, 9, 0) == 5,
                "present sky sections retain local Y rather than first-plane light");
        check(DhGroundObjectLightSnapshot.skyValue(new DataLayer[]{null}, 0, 3, 7, 9, 15) == 15,
                "no stored sky above uses explicit missing-column fallback");
        byte[] light = new byte[16 * 16 * 16]; Arrays.fill(light, (byte)0xa2);
        int[] heights = new int[256]; Arrays.fill(heights, 7);
        DhGroundObjectLightSnapshot snapshot = DhGroundObjectLightSnapshot.fromDense(0, 16, true, light, heights);
        light[0] = 0; heights[0] = 15;
        check(snapshot.sample(0, 0, 0) == 0xa2, "detached light volume owns its data");
        check(snapshot.sample(-1, 8, 0) == 0xf0 && snapshot.sample(-1, 6, 0) == 0, "missing cardinal halo uses bounded surface-based fallback");
        check(snapshot.sample(0, -1, 0) == 0 && snapshot.sample(0, 16, 0) == 0xf0, "above/below-world light has explicit sky semantics");
        check(DhGroundObjectLightSnapshot.fromDense(0, 16, false, light, heights).sample(0, 16, 0) == 0,
                "no artificial skylight above nether-style dimension");
        reject(() -> DhGroundObjectLightSnapshot.fromDense(0, 16, true, new byte[3], heights), "incomplete dense light volume rejected");
    }

    private static void disk(Path path) throws Exception {
        Files.createDirectories(path);
        path = Files.createTempDirectory(path, "capture-v2-");
        DhGroundObjectChunk chunk = one(0x82);
        DhGroundObjectDisk writer = new DhGroundObjectDisk(path, 123456, s -> System.out.println("DISK " + s));
        check(writer.put(chunk), "V2 chunk accepted by bounded disk queue");
        Path file = path.resolve("o.2.-6.bin");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!Files.exists(file) && System.nanoTime() < deadline) Thread.sleep(2);
        check(Files.isRegularFile(file), "V2 disk bytes written asynchronously");
        writer.close();
        DhGroundObjectDisk reader = new DhGroundObjectDisk(path, 123456, s -> System.out.println("DISK " + s));
        reader.request(2, -6, 99); DhGroundObjectDiskLoad load = await(reader);
        check(load.chunk() != null && load.generation() == 99 && load.chunk().sameContent(chunk), "disk restart retains six-face light and full material identity");
        reader.close();
        byte[] bytes = Files.readAllBytes(file); bytes[7] = 1; Files.write(file, bytes);
        DhGroundObjectDisk old = new DhGroundObjectDisk(path, 123456, s -> System.out.println("DISK " + s));
        old.request(2, -6, 100);
        check(await(old).chunk() == null, "V1 cache format is a miss, never misread as new lit geometry"); old.close();
        bytes[7] = 2; Files.write(file, bytes);
        DhGroundObjectDisk previous = new DhGroundObjectDisk(path, 123456, s -> System.out.println("DISK " + s));
        previous.request(2, -6, 101);
        check(await(previous).chunk() == null, "pre-climate V2 cache is a miss, never reused as climate data"); previous.close();
        bytes[7] = (byte) DhGroundObjectDisk.VERSION; bytes[bytes.length - 1] ^= 1; Files.write(file, bytes);
        DhGroundObjectDisk corrupt = new DhGroundObjectDisk(path, 123456, s -> System.out.println("DISK " + s));
        corrupt.request(2, -6, 102);
        check(await(corrupt).chunk() == null, "light byte corruption is caught by CRC"); corrupt.close();
    }
    private static DhGroundObjectDiskLoad await(DhGroundObjectDisk disk) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) { List<DhGroundObjectDiskLoad> done = disk.drain(1); if (!done.isEmpty()) return done.get(0); Thread.sleep(2); }
        throw new AssertionError("Timed out awaiting disk result");
    }
    private static void check(boolean value, String what) { assertions++; if (!value) throw new AssertionError(what); System.out.println("PASS " + what); }
    private static void reject(Runnable action, String what) {
        try { action.run(); } catch (IllegalArgumentException expected) { check(true, what); return; }
        throw new AssertionError(what);
    }
}
