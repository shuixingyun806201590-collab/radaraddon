package com.yourname.radaraddon.dhground;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.material.Fluids;

/** Actual Minecraft block states/palettes through production material/build; no fake world implementation. */
public final class ObservedMaterialReview {
    private static int assertions;
    private static final int GRASS = 0x226633, FOLIAGE = 0x227722, WATER = 0x3344cc;

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        // The isolated primitive runtime has no server datapack reload. Bind only the vanilla tags this fixture uses.
        BuiltInRegistries.BLOCK.bindTags(Map.of(
                BlockTags.LEAVES, List.of(Blocks.OAK_LEAVES.builtInRegistryHolder(), Blocks.CHERRY_LEAVES.builtInRegistryHolder()),
                BlockTags.LOGS, List.of(Blocks.OAK_LOG.builtInRegistryHolder(), Blocks.BIRCH_LOG.builtInRegistryHolder())));
        BuiltInRegistries.FLUID.bindTags(Map.of(
                FluidTags.WATER, List.of(Fluids.WATER.builtInRegistryHolder(), Fluids.FLOWING_WATER.builtInRegistryHolder()),
                FluidTags.LAVA, List.of(Fluids.LAVA.builtInRegistryHolder(), Fluids.FLOWING_LAVA.builtInRegistryHolder())));
        PalettedContainer<BlockState>[] sections = sections(2);
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            for (int y = 0; y < 3; y++) put(sections, x, y, z, Blocks.STONE.defaultBlockState());
            put(sections, x, 3, z, Blocks.GRASS_BLOCK.defaultBlockState());
        }
        // A genuine hollow house: one-block walls and a red roof well above the ground.
        for (int x = 3; x <= 9; x++) for (int z = 3; z <= 9; z++) {
            if (x == 3 || x == 9 || z == 3 || z == 9)
                for (int y = 4; y <= 9; y++) put(sections, x, y, z, Blocks.OAK_LOG.defaultBlockState());
        }
        for (int x = 2; x <= 10; x++) for (int z = 2; z <= 10; z++)
            put(sections, x, 10, z, Blocks.RED_TERRACOTTA.defaultBlockState());
        // Odd coordinates expose the permanent blind spot of the rejected two-block sampling proposal.
        for (int y = 4; y < 9; y++) put(sections, 13, y, 11, Blocks.OAK_LOG.defaultBlockState());
        for (int x = 12; x <= 14; x++) for (int z = 10; z <= 12; z++)
            for (int y = 8; y <= 10; y++) put(sections, x, y, z, Blocks.OAK_LEAVES.defaultBlockState());
        for (int y = 4; y < 7; y++) put(sections, 1, y, 13, Blocks.BIRCH_LOG.defaultBlockState());
        for (int x = 0; x <= 2; x++) for (int z = 12; z <= 14; z++)
            for (int y = 7; y <= 9; y++) put(sections, x, y, z, Blocks.CHERRY_LEAVES.defaultBlockState());
        put(sections, 15, 4, 15, Blocks.LAVA.defaultBlockState());
        put(sections, 15, 4, 14, Blocks.WATER.defaultBlockState());
        put(sections, 15, 4, 13, Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true));
        put(sections, 15, 4, 12, Blocks.GLASS.defaultBlockState());

        DhGroundObjectChunk original = build(sections, 1);
        check(DhGroundObjectChunk.STEP == 1, "one-block structure sampling");
        int roof = span(original, 5, 5, 10), trunk = span(original, 13, 11, 5), crown = span(original, 13, 11, 9);
        check(roof >= 0 && original.top(roof) == 11 && original.bottom(roof) == 10, "separate one-block roof span");
        check(span(original, 5, 5, 7) < 0, "hollow house air survives capture");
        check(original.kind(span(original, 3, 5, 7)) == DhGroundObjectChunk.LOG, "wooden building logs survive");
        check(original.kind(trunk) == DhGroundObjectChunk.LOG, "odd-coordinate one-block trunk survives");
        check(original.kind(crown) == DhGroundObjectChunk.LEAVES, "canopy remains a distinct solid layer");
        check(original.color(crown) == FOLIAGE, "green leaves use captured biome tint");
        check(original.color(trunk) != original.color(crown), "trunk and canopy material differ");
        check(span(original, 12, 10, 6) < 0, "air under leaf overhang survives");
        int pink = span(original, 1, 13, 8);
        check(original.kind(pink) == DhGroundObjectChunk.LEAVES, "cherry canopy retains leaf semantics");
        check(original.color(pink) != FOLIAGE && red(original.color(pink)) > green(original.color(pink)), "pink canopy is not biome-green");
        check(original.color(span(original, 15, 14, 4)) == WATER, "water receives captured biome water tint");
        check(original.kind(span(original, 15, 15, 4)) == DhGroundObjectChunk.LAVA, "lava is not water");
        check(original.kind(span(original, 15, 13, 4)) == DhGroundObjectChunk.SOLID, "waterlogged stairs stay building material");
        check(original.color(span(original, 15, 12, 4)) == 0x9a9a9a, "visible MapColor.NONE glass remains visible");
        check(original.color(span(original, 5, 5, 3)) == GRASS, "real ground retains captured grass tint");

        // Replacement content identity must include material even when all span heights stay the same.
        put(sections, 5, 10, 5, Blocks.BLUE_TERRACOTTA.defaultBlockState());
        DhGroundObjectChunk recolored = build(sections, 2);
        check(!original.sameContent(recolored), "material-only edit changes complete snapshot");
        check(original.sameContent(original.withRevision(3)), "revision alone is not a material change");
        check(original.color(roof) != recolored.color(span(recolored, 5, 5, 10)), "red roof becomes blue at same height");
        DhGroundObjectChunk empty = build(sections(2), 4);
        check(empty.size() == 0 && !original.sameContent(empty), "complete empty observation is a valid replacement");

        // The overflow fallback may coalesce fully enclosed ore/strata colours, but no externally visible face.
        PalettedContainer<BlockState>[] strata = sections(4);
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0; y < 48; y++)
            put(strata, x, y, z, ((y & 1) == 0 ? Blocks.STONE : Blocks.RED_TERRACOTTA).defaultBlockState());
        put(strata, 5, 24, 5, Blocks.AIR.defaultBlockState());
        DhGroundObjectChunk reduced = build(strata, 5);
        int stone = original.color(span(original, 5, 5, 1)), terracotta = original.color(roof);
        check(reduced.size() <= DhGroundObjectChunk.MAX_SPANS, "enclosed mixed strata fit bounded fallback");
        check(reduced.color(span(reduced, 8, 8, 24)) == 0x777777, "only enclosed interior material is coalesced");
        check(reduced.color(span(reduced, 0, 8, 24)) == stone, "unknown-neighbor chunk boundary keeps exact colour");
        check(reduced.color(span(reduced, 8, 8, 47)) == terracotta, "exposed top keeps exact colour during fallback");
        check(span(reduced, 5, 5, 24) < 0, "interior cavity air survives fallback");
        check(reduced.color(span(reduced, 5, 5, 23)) == terracotta, "cavity floor retains its real material");
        check(reduced.color(span(reduced, 4, 5, 24)) == stone, "cavity wall retains its real material");

        // Excessively detailed observations must fail atomically, never publish a truncated occupied chunk as complete.
        int layers = DhGroundObjectChunk.MAX_SPANS / DhGroundObjectChunk.COLUMNS + 1;
        PalettedContainer<BlockState>[] crowded = sections((layers * 2 + 15) / 16);
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0; y < layers * 2; y += 2)
            put(crowded, x, y, z, Blocks.STONE.defaultBlockState());
        reject(() -> build(crowded, 6), "whole-chunk run overflow rejected");
        PalettedContainer<BlockState>[] tall = sections(9);
        for (int y = 0; y < 130; y += 2) put(tall, 1, y, 1, Blocks.STONE.defaultBlockState());
        reject(() -> build(tall, 7), "per-column run overflow rejected");
        System.out.println("OBSERVED_MATERIAL_REVIEW_PASS assertions=" + assertions + " spans=" + original.size());
        System.out.println("Actual production material/build + official Minecraft 1.20.1 palettes/states. Live chunk copy, Forge, networking and game visuals are outside this fixture.");
    }

    @SuppressWarnings("unchecked")
    private static PalettedContainer<BlockState>[] sections(int count) {
        PalettedContainer<BlockState>[] result = (PalettedContainer<BlockState>[]) new PalettedContainer<?>[count];
        for (int i = 0; i < count; i++) result[i] = new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY,
                Blocks.AIR.defaultBlockState(), PalettedContainer.Strategy.SECTION_STATES);
        return result;
    }
    private static void put(PalettedContainer<BlockState>[] sections, int x, int y, int z, BlockState state) {
        sections[y >> 4].set(x, y & 15, z, state);
    }
    private static DhGroundObjectChunk build(PalettedContainer<BlockState>[] sections, long revision) {
        int[] grass = new int[16], foliage = new int[16], water = new int[16];
        java.util.Arrays.fill(grass, GRASS); java.util.Arrays.fill(foliage, FOLIAGE); java.util.Arrays.fill(water, WATER);
        DhGroundObjectSnapshot snapshot = new DhGroundObjectSnapshot(7, -3, 0, sections.length * 16,
                sections, grass, foliage, water);
        IdentityHashMap<BlockState, DhGroundObjectMaterial> materials = new IdentityHashMap<>();
        for (BlockState state : snapshot.palette()) materials.put(state, DhGroundObjectCapture.material(snapshot, state));
        return DhGroundObjectCapture.build(snapshot, materials, revision);
    }
    private static int span(DhGroundObjectChunk chunk, int x, int z, int y) {
        int column = x * DhGroundObjectChunk.SIDE + z;
        for (int i = chunk.offset(column); i < chunk.end(column); i++)
            if (chunk.bottom(i) <= y && chunk.top(i) > y) return i;
        return -1;
    }
    private static int red(int rgb) { return (rgb >>> 16) & 255; }
    private static int green(int rgb) { return (rgb >>> 8) & 255; }
    private static void check(boolean valid, String label) {
        assertions++;
        if (!valid) throw new AssertionError(label);
        System.out.println("PASS " + label);
    }
    private static void reject(Runnable operation, String label) {
        try { operation.run(); }
        catch (IllegalArgumentException expected) { check(true, label); return; }
        throw new AssertionError(label);
    }
}
