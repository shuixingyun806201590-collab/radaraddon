package com.yourname.radaraddon.dhground;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;

/** Production import/palette/codec with actual dedicated-exported biome descriptors arranged into a controlled mixed chunk. */
public final class TintPaletteChecks {
    private static int assertions;
    private static final int X = -21, Z = 12;
    private static final int[] grass = new int[16], foliage = new int[16], water = new int[16];
    private static final byte[] grassKinds = new byte[16], foliageKinds = new byte[16];
    private static void check(boolean condition, String reason) { assertions++; if (!condition) throw new AssertionError(reason); }
    private static void reject(Runnable action, String reason) {
        boolean rejected = false;
        try { action.run(); } catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, reason);
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        BuiltInRegistries.BLOCK.bindTags(Map.of(BlockTags.LEAVES, List.of(Blocks.OAK_LEAVES.builtInRegistryHolder())));
        JsonObject exported = JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject();
        Map<String, JsonObject> nativeSamples = new HashMap<>();
        for (var value : exported.getAsJsonArray("cases")) {
            JsonObject sample = value.getAsJsonObject(); nativeSamples.putIfAbsent(sample.get("name").getAsString(), sample);
        }
        String[] order = {"plains", "badlands", "dark_forest", "swamp"};
        for (int cell = 0; cell < 16; cell++) {
            JsonObject sample = nativeSamples.get(order[cell % order.length]);
            if (sample == null) throw new AssertionError("Missing actual dedicated biome sample " + order[cell % order.length]);
            grass[cell] = sample.get("grass").getAsInt(); foliage[cell] = sample.get("foliage").getAsInt(); water[cell] = sample.get("water").getAsInt();
            grassKinds[cell] = sample.get("grassKind").getAsByte(); foliageKinds[cell] = sample.get("foliageKind").getAsByte();
        }
        mixed(); invalid(); capacity();
        System.out.println("TINT_PALETTE_PASS assertions=" + assertions
                + " cases=mixed-native-descriptors/same-state-tint-variants/codec/revision/malformed-climate/palette-cap"
                + " data=actual-dedicated-export fixture=controlled-column-arrangement liveWorld=not-started");
    }

    @SuppressWarnings("unchecked")
    private static void mixed() {
        List<DhGroundObjectColumnData>[] columns = (List<DhGroundObjectColumnData>[]) new List<?>[256];
        for (int column = 0; column < 256; column++) columns[column] = List.of(
                new DhGroundObjectColumnData(0, 1, Blocks.GRASS_BLOCK.defaultBlockState(), 15, 0),
                new DhGroundObjectColumnData(1, 2, Blocks.AIR.defaultBlockState(), 15, 0),
                new DhGroundObjectColumnData(2, 3, Blocks.OAK_LEAVES.defaultBlockState(), 15, 0),
                new DhGroundObjectColumnData(3, 16, Blocks.AIR.defaultBlockState(), 15, 0));
        DhGroundObjectChunk chunk = DhGroundObjectCapture.fromColumns(X, Z, 0, 16, 17, columns,
                grass, foliage, water, true, grassKinds, foliageKinds);
        check(chunk.size() == 512, "mixed tint payload retains every grass/leaf run and their air gap");
        Set<Integer> grassModes = new HashSet<>(), leafModes = new HashSet<>();
        for (int i = 0; i < chunk.materialCount(); i++) {
            if (chunk.materialName(i).startsWith("minecraft:grass_block[")) grassModes.add(chunk.materialTint(i));
            if (chunk.materialName(i).startsWith("minecraft:oak_leaves[")) leafModes.add(chunk.materialTint(i));
        }
        check(grassModes.equals(Set.of(1, 5, 7)), "one grass state has RGB, climate and dark-forest palette entries");
        check(leafModes.equals(Set.of(2, 6)), "one oak-leaf state has override and climate palette entries");
        check(chunk.materialCount() == 6, "all five tint variants plus hidden-interior entry count toward palette capacity");
        for (int column = 0; column < 256; column++) {
            int cell = (column / 16 / 4) * 4 + column % 16 / 4;
            int g = chunk.offset(column), f = g + 1;
            check(chunk.end(column) - g == 2 && chunk.bottom(g) == 0 && chunk.top(g) == 1
                    && chunk.bottom(f) == 2 && chunk.top(f) == 3, "column retains exact two-run occupancy and air gap");
            check(chunk.tintKind(g) == grassKinds[cell] && chunk.color(g) == grass[cell], "grass descriptor is paired with its cell's palette variant");
            check(chunk.tintKind(f) == foliageKinds[cell] && chunk.color(f) == foliage[cell], "leaf descriptor is paired with its cell's palette variant");
        }
        DhGroundObjectChunk decoded = DhGroundObjectCodec.decode(DhGroundObjectCodec.encode(chunk));
        check(decoded.sameContent(chunk), "codec roundtrip preserves duplicate material names with independent tint modes");
        check(chunk.withRevision(18).sameContent(chunk) && chunk.withRevision(18).revision == 18,
                "withRevision preserves all tint variants without mutating their content");
        System.out.println("TINT_MIXED_PALETTE spans=" + chunk.size() + " palette=" + chunk.materialCount()
                + " grassModes=" + new java.util.TreeSet<>(grassModes) + " leafModes=" + new java.util.TreeSet<>(leafModes)
                + " bodyBytes=" + DhGroundObjectCodec.encodedSize(chunk));
    }

    private static DhGroundObjectChunk one(int mode, int payload) {
        int[] offsets = new int[257]; Arrays.fill(offsets, 1); offsets[0] = 0;
        return new DhGroundObjectChunk(X, Z, 0, 16, 1, offsets, new short[]{0}, new short[]{1}, new int[]{payload}, new byte[]{1},
                new String[]{"minecraft:grass_block[snowy=false]"}, new byte[]{(byte) mode}, new short[]{0}, new byte[6]);
    }

    private static void invalid() {
        for (int mode : new int[]{5, 6, 7}) {
            reject(() -> one(mode, 0x010000), "constructor rejects climate payload beyond 16 bits for mode " + mode);
            reject(() -> one(mode, 0x0000ff), "constructor rejects unreachable climate row smaller than column for mode " + mode);
            DhGroundObjectChunk good = one(mode, 0xad32);
            byte[] body = DhGroundObjectCodec.encode(good);
            int rgb = DhGroundObjectCodec.HEADER_BYTES + good.paletteWireBytes() + 4;
            byte[] wide = body.clone(); wide[rgb] = 1; wide[rgb + 1] = wide[rgb + 2] = 0;
            reject(() -> DhGroundObjectCodec.decode(wide), "wire decoder rejects out-of-range climate payload for mode " + mode);
            byte[] inverted = body.clone(); inverted[rgb] = inverted[rgb + 1] = 0; inverted[rgb + 2] = (byte) 255;
            reject(() -> DhGroundObjectCodec.decode(inverted), "wire decoder rejects unreachable climate row for mode " + mode);
            check(good.sameContent(DhGroundObjectCodec.decode(body)), "valid edge-independent climate descriptor roundtrips for mode " + mode);
        }
        reject(() -> one(8, 0xad32), "unknown tint mode stays invalid");
    }

    @SuppressWarnings("unchecked")
    private static void capacity() {
        PalettedContainer<BlockState>[] sections = (PalettedContainer<BlockState>[]) new PalettedContainer<?>[1];
        sections[0] = new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, Blocks.AIR.defaultBlockState(), PalettedContainer.Strategy.SECTION_STATES);
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) sections[0].set(x, 0, z, Blocks.GRASS_BLOCK.defaultBlockState());
        DhGroundObjectSnapshot snapshot = new DhGroundObjectSnapshot(X, Z, 0, 16, sections, grass, foliage, water, null, grassKinds, foliageKinds);
        Map<BlockState, DhGroundObjectMaterial> materials = new IdentityHashMap<>();
        BlockState grassState = Blocks.GRASS_BLOCK.defaultBlockState(); materials.put(grassState, DhGroundObjectCapture.material(snapshot, grassState));
        BlockState overflow = null;
        for (BlockState state : Block.BLOCK_STATE_REGISTRY) {
            if (state.isAir() || state.is(Blocks.GRASS_BLOCK)) continue;
            if (materials.size() == 509) { overflow = state; break; }
            // These additional registry states are controlled palette pressure, not claims about their visual material.
            materials.put(state, new DhGroundObjectMaterial(DhGroundObjectChunk.SOLID, 0, DhGroundObjectMaterial.NONE, BlockStateParser.serialize(state)));
        }
        check(overflow != null && materials.size() == 509, "capacity fixture contains 508 distinct real registry states plus grass");
        DhGroundObjectChunk maximum = DhGroundObjectCapture.build(snapshot, materials, 1);
        check(maximum.materialCount() == 512 && maximum.size() == 256, "508 ordinary entries plus three grass variants plus hidden entry exactly fit 512");
        check(maximum.sameContent(DhGroundObjectCodec.decode(DhGroundObjectCodec.encode(maximum))), "maximum variant palette is preserved without truncation");
        materials.put(overflow, new DhGroundObjectMaterial(DhGroundObjectChunk.SOLID, 0, DhGroundObjectMaterial.NONE, BlockStateParser.serialize(overflow)));
        reject(() -> DhGroundObjectCapture.build(snapshot, materials, 2), "513 entries including tint variants reject the entire new capture");
        check(maximum.materialCount() == 512 && maximum.revision == 1, "rejected overflow does not mutate the previous complete chunk");
        System.out.println("TINT_PALETTE_CAP exact=512 overflow=513 action=reject-whole-capture priorChunkPreserved=true");
    }
}
