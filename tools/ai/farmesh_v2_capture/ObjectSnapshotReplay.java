package com.yourname.radaraddon.dhground;

import java.io.DataInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.GZIPInputStream;
import net.minecraft.SharedConstants;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.material.Fluids;

/** Test-only exact replay of the detached snapshot exported by the official DedicatedServer probe. */
public final class ObjectSnapshotReplay {
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        DhGroundObjectSnapshot snapshot = read(Path.of(args[0]));
        Map<BlockState, DhGroundObjectMaterial> materials = new IdentityHashMap<>();
        for (BlockState state : snapshot.palette()) materials.put(state, DhGroundObjectCapture.material(snapshot, state));
        System.out.println("REAL_SNAPSHOT chunk=" + snapshot.chunkX + "," + snapshot.chunkZ + " min=" + snapshot.minY + " max=" + snapshot.maxY + " palette=" + materials.size());
        for (BlockState state : snapshot.palette()) System.out.println("STATE " + BlockStateParser.serialize(state));
        long start = System.nanoTime();
        DhGroundObjectChunk result = DhGroundObjectCapture.build(snapshot, materials, 1);
        if (!result.sameContent(DhGroundObjectCodec.decode(DhGroundObjectCodec.encode(result)))) throw new AssertionError("Real chunk codec differs");
        int occupied = 0, air = 0, normalized = 0;
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = snapshot.minY; y < snapshot.maxY; y++) {
            BlockState state = snapshot.state(x, y, z); DhGroundObjectMaterial material = materials.get(state);
            int span = -1;
            for (int i = result.offset(x * 16 + z); i < result.end(x * 16 + z); i++)
                if (result.bottom(i) <= y && y < result.top(i)) { span = i; break; }
            if (material.kind() == 0) {
                if (span >= 0) throw new AssertionError("Air/non-geometry was filled at " + x + "," + y + "," + z);
                air++;
            } else {
                if (span < 0) throw new AssertionError("Original occupancy was truncated at " + x + "," + y + "," + z);
                if (result.material(span).isEmpty()) normalized++;
                else if (!result.material(span).equals(BlockStateParser.serialize(state))) throw new AssertionError("Visible material identity differs");
                occupied++;
            }
        }
        System.out.println("REAL_SNAPSHOT_REPLAY_PASS spans=" + result.size() + " palette=" + result.materialCount()
                + " body=" + DhGroundObjectCodec.encodedSize(result) + " occupied=" + occupied + " air=" + air + " normalized=" + normalized
                + " buildAndValidationMs=" + (System.nanoTime() - start) / 1e6);
    }

    @SuppressWarnings("unchecked")
    static DhGroundObjectSnapshot read(Path path) throws Exception {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(path)))) {
            int format = in.readInt();
            if (format != 0x46534e32 && format != 0x46534e33) throw new IllegalArgumentException("Not a detached snapshot dump");
            int cx = in.readInt(), cz = in.readInt(), min = in.readInt(), max = in.readInt();
            int count = in.readInt();
            BlockState[] palette = new BlockState[count];
            Set<net.minecraft.core.Holder<Block>> leaves = new HashSet<>(), logs = new HashSet<>();
            for (int i = 0; i < count; i++) {
                String name = in.readUTF(); palette[i] = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), name, false).blockState();
                if (name.contains("_leaves[")) leaves.add(palette[i].getBlock().builtInRegistryHolder());
                if (name.contains("_log[") || name.contains("_wood[")) logs.add(palette[i].getBlock().builtInRegistryHolder());
            }
            BuiltInRegistries.BLOCK.bindTags(Map.of(BlockTags.LEAVES, List.copyOf(leaves), BlockTags.LOGS, List.copyOf(logs)));
            BuiltInRegistries.FLUID.bindTags(Map.of(FluidTags.WATER, List.of(Fluids.WATER.builtInRegistryHolder(), Fluids.FLOWING_WATER.builtInRegistryHolder()),
                    FluidTags.LAVA, List.of(Fluids.LAVA.builtInRegistryHolder(), Fluids.FLOWING_LAVA.builtInRegistryHolder())));
            int lowSection = Math.floorDiv(min, 16);
            PalettedContainer<BlockState>[] sections = (PalettedContainer<BlockState>[]) new PalettedContainer<?>[Math.floorDiv(max - 1, 16) - lowSection + 1];
            for (int i = 0; i < sections.length; i++) sections[i] = new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY,
                    Blocks.AIR.defaultBlockState(), PalettedContainer.Strategy.SECTION_STATES);
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = min; y < max; y++)
                sections[Math.floorDiv(y, 16) - lowSection].set(x, y & 15, z, palette[in.readUnsignedShort()]);
            int[] grass = ints(in, 16), foliage = ints(in, 16), water = ints(in, 16);
            byte[] grassKinds = format == 0x46534e33 ? in.readNBytes(16) : null;
            byte[] foliageKinds = format == 0x46534e33 ? in.readNBytes(16) : null;
            boolean hasSky = in.readBoolean();
            DataLayer[][] sky = layers(in), block = layers(in);
            int[] surface = ints(in, in.readInt());
            if (in.read() != -1) throw new IllegalArgumentException("Trailing snapshot data");
            var ctor = DhGroundObjectLightSnapshot.class.getDeclaredConstructor(int.class, int.class, boolean.class,
                    DataLayer[][].class, DataLayer[][].class, int[].class, byte[].class);
            ctor.setAccessible(true);
            DhGroundObjectLightSnapshot light = ctor.newInstance(min, max, hasSky, sky, block, surface, null);
            return new DhGroundObjectSnapshot(cx, cz, min, max, sections, grass, foliage, water, light, grassKinds, foliageKinds);
        }
    }
    private static int[] ints(DataInputStream in, int count) throws Exception {
        int[] values = new int[count]; for (int i = 0; i < count; i++) values[i] = in.readInt(); return values;
    }
    private static DataLayer[][] layers(DataInputStream in) throws Exception {
        int columns = in.readInt(), count = in.readInt(); DataLayer[][] result = new DataLayer[columns][count];
        for (int c = 0; c < columns; c++) for (int s = 0; s < count; s++) if (in.readBoolean()) {
            byte[] bytes = in.readNBytes(2048); if (bytes.length != 2048) throw new IllegalArgumentException("Truncated light layer");
            result[c][s] = new DataLayer(bytes);
        }
        return result;
    }
}
