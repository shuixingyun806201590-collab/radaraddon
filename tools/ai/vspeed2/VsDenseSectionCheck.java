package com.yourname.radaraddon.vs2;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import kotlin.Pair;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.joml.Vector3i;
import org.valkyrienskies.core.apigame.world.chunks.BlockType;
import org.valkyrienskies.core.apigame.world.chunks.TerrainUpdate;
import org.valkyrienskies.core.impl.game.BlockTypeImpl;
import org.valkyrienskies.core.impl.shadow.Aa;
import org.valkyrienskies.core.impl.shadow.zX;
import org.valkyrienskies.mod.common.BlockStateInfo;
import org.valkyrienskies.physics_api.voxel.updates.DenseVoxelShapeUpdate;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;

/** Standalone 1.20.1 / VS 2.3.0-beta.10 regression. Only the cache's registered provider results are supplied. */
public final class VsDenseSectionCheck {
    private static final Vector3i POS = new Vector3i(9, -3, 14);
    private static final BlockStateInfo.Cache CACHE = new BlockStateInfo.Cache();
    private static final BlockType AIR = new BlockTypeImpl(0);
    private static int updates;

    private static void check(boolean condition, String issue) {
        if (!condition) throw new AssertionError(issue);
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        Field f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static Object idle() {
        try {
            return field(VsDenseScratch.class, "idle").get(null);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static LevelChunkSection section(BlockState state) {
        return new LevelChunkSection(new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, state,
                PalettedContainer.Strategy.SECTION_STATES), null);
    }

    private static LevelChunkSection mixed(BlockState[] states, int offset) {
        LevelChunkSection s = section(states[0]);
        for (int x = 0; x < 16; x++) for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++)
            s.setBlockState(x, y, z, states[(x + 3 * y + 7 * z + offset) % states.length], false);
        return s;
    }

    private static TerrainUpdate.Builder nativeBuilder() {
        return new zX(POS.x(), POS.y(), POS.z());
    }

    private static int[] data(TerrainUpdate update) {
        check(update.getChunkX() == POS.x() && update.getChunkY() == POS.y() && update.getChunkZ() == POS.z(), "section position");
        return ((DenseVoxelShapeUpdate) ((Aa) update).a()).getVoxelDataRaw();
    }

    private static int[] original(LevelChunkSection s) {
        TerrainUpdate.Builder builder = nativeBuilder();
        for (int x = 0; x < 16; x++) for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) {
            Pair<Double, BlockType> pair = CACHE.get(s.getBlockState(x, y, z));
            builder.addBlock(x, y, z, pair == null || pair.getSecond() == null ? AIR : pair.getSecond());
        }
        return data(builder.build());
    }

    private static int[] run(LevelChunkSection section, boolean server, Runnable midway) {
        TerrainUpdate.Builder delegate = nativeBuilder();
        TerrainUpdate.Builder checked = new TerrainUpdate.Builder() {
            int count;
            public void addBlock(int x, int y, int z, BlockType t) {
                check(count == (x << 8 | y << 4 | z), "VS voxel order");
                if (count++ == 517 && midway != null) midway.run();
                delegate.addBlock(x, y, z, t);
            }
            public TerrainUpdate build() {
                check(count == 4096, "incomplete update");
                return delegate.build();
            }
        };
        try {
            int[] values = data(VsDenseTerrainFast.convert(section, POS, CACHE, AIR, checked, server));
            check(Arrays.equals(original(section), values), "voxel mismatch");
            updates++;
            return values;
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new AssertionError(t);
        }
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        BlockState[] states = { Blocks.AIR.defaultBlockState(), Blocks.CAVE_AIR.defaultBlockState(),
                Blocks.VOID_AIR.defaultBlockState(), Blocks.WATER.defaultBlockState(), Blocks.STONE.defaultBlockState() };
        Int2ObjectMap<Pair<Double, BlockType>> cache = (Int2ObjectMap<Pair<Double, BlockType>>)
                field(BlockStateInfo.Cache.class, "blockStateCache").get(CACHE);
        // Give the three air variants distinct provider answers and also exercise a nullable provider answer.
        for (int i = 0; i < states.length; i++) cache.put(Block.getId(states[i]),
                new Pair<>(1.0, i == 0 ? null : new BlockTypeImpl(i)));
        Method link = VsDenseTerrainFast.class.getDeclaredMethod("link");
        link.setAccessible(true);
        check((boolean) link.invoke(null), "VS 2.3 lookup linkage");
        for (BlockState state : states) run(section(state), true, null);
        check(idle() == null, "uniform section borrowed scratch");
        LevelChunkSection a = mixed(states, 1), b = mixed(states, 3);
        int[] owned = run(a, true, null), before = owned.clone();
        Object spare = idle();
        check(spare != null, "mixed section did not leave a spare");
        check(field(VsDenseTerrainFast.class, "dataField").get(null) != null, "packed layout not exercised");
        run(a, true, () -> {
            check(idle() == null, "outer buffer still available during output");
            run(b, true, null);
            check(idle() != spare, "reentrant call took outer buffer");
        });
        check(idle() == spare && Arrays.equals(before, owned), "nested ownership");
        CompletableFuture.runAsync(() -> run(b, false, () -> check(idle() == spare, "worker borrowed server spare"))).join();
        check(idle() == spare, "worker changed server spare");
        // Unknown packed layout uses each real block-state read, overwriting a previously used scratch completely.
        field(VsDenseTerrainFast.class, "rawOk").setBoolean(null, false);
        run(b, true, null);
        IllegalStateException injected = new IllegalStateException("injected builder failure");
        try {
            run(a, true, () -> { throw injected; });
            throw new AssertionError("failure was swallowed");
        } catch (IllegalStateException e) {
            check(e == injected && idle() == spare, "failed builder kept scratch");
        }
        run(b, true, null);
        for (int i = 0; i < 65; i++) run((i & 1) == 0 ? a : section(states[3]), true, null);
        check(field(VsDenseTerrainFast.class, "verified").getInt(null) == 64, "VS self-check quota");
        check(Arrays.equals(before, owned), "subsequent conversions modified a published native update");
        VsDenseScratch.clear();
        check(idle() == null, "shutdown retained scratch");
        System.out.println("PASS " + updates + " native VS dense updates compared at 4096 voxels each, 64 self-checks");
    }
}
