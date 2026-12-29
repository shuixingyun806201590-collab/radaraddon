package com.yourname.radaraddon.destruction;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;
import java.util.function.LongPredicate;
import java.util.function.Predicate;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** No world or server. Uses a wall clock supplied by the test and the actual worker, palette and saved data. */
public final class TerrainRestoreChecks {
    private static final long START = 1_800_000_000_000L;
    private static final long DUE = START + 21_600_000L;
    private static int checks;

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        checks++;
    }

    private static int run(TerrainRestoreQueue queue, long now, int limit, LongPredicate loaded,
                           Predicate<TerrainRestoreCell> consume) {
        int used = queue.tick(now, limit, System.nanoTime() + 100_000_000L, loaded, consume);
        if (used < 0 || used > limit) throw new AssertionError("per tick budget");
        return used;
    }

    private static void drain(TerrainRestoreQueue queue, long now, int left, int budget, LongPredicate loaded,
                              Predicate<TerrainRestoreCell> consume) {
        long timeout = System.nanoTime() + 5_000_000_000L;
        while (queue.size() > left && System.nanoTime() < timeout) {
            if (run(queue, now, budget, loaded, consume) == 0) LockSupport.parkNanos(50_000);
        }
        check(queue.size() == left, "pending count " + left + ", got " + queue.size());
    }

    private static void clockAndPhase() {
        var queue = new TerrainRestoreQueue();
        check(TerrainRestoreQueue.DELAY == DUE - START, "six real hours");
        check(queue.record(7, 0, 30, 1, 3, START), "entity");
        check(queue.record(7, 1, 6, 2, 1, START), "water");
        check(queue.record(7, 2, -4, 3, 0, START), "soil");
        check(queue.record(7, 3, -50, 4, 0, START + 1), "deep rock");
        check(queue.record(7, 4, 7, 5, 2, START), "plant");
        check(queue.record(7, 5, 8, 6, 0, START + 10_000), "later impact in same chunk");
        check(!queue.record(7, 0, 0, 9, 1, START + 10), "first state wins");
        var caller = Thread.currentThread();
        List<Integer> order = new ArrayList<>();
        Predicate<TerrainRestoreCell> apply = c -> {
            check(Thread.currentThread() == caller, "caller owns world");
            order.add(c.state());
            return true;
        };
        run(queue, DUE - 1, 8, c -> { throw new AssertionError("early chunk access"); }, apply);
        check(queue.tick(DUE + 1, 8, System.nanoTime() - 10, c -> true, apply) == 0, "expired slice");
        drain(queue, DUE + 1, 1, 1, c -> true, apply);
        check(order.equals(List.of(4, 3, 2, 5, 1)), "terrain then water, attachment, BE");
        drain(queue, DUE + 10_000, 0, 8, c -> true, apply);
        check(order.equals(List.of(4, 3, 2, 5, 1, 6)), "independent due times");
    }

    private static void retryAndEdit() {
        var queue = new TerrainRestoreQueue();
        queue.record(-10, 1, 1, 1, 0, START);
        queue.record(5, 2, 2, 2, 0, START);
        drain(queue, DUE, 1, 2, chunk -> chunk == 5, cell -> {
            check(cell.position() == 2, "unloaded chunk untouched");
            return true;
        });
        check(queue.contains(-10, 1), "deferred on unloaded");
        run(queue, DUE + 30_000, 1, chunk -> true, cell -> true);
        check(queue.cancel(-10, 1), "player modified during sort");
        check(!queue.cancel(-10, 1), "idempotent cancellation");
        check(queue.record(-10, 1, 1, 9, 0, DUE + 31_000), "new impact after edit");
        drain(queue, DUE * 2, 0, 1, c -> true, cell -> {
            check(cell.state() == 9, "stale sort cannot overwrite replacement");
            return true;
        });
        queue.record(1, 2, 3, 4, 0, START);
        run(queue, DUE, 1, c -> true, cell -> true);
        for (int i = 0; i < 30; i++) {
            run(queue, DUE - 2, 1, c -> true, cell -> { throw new AssertionError("clock rollback"); });
            LockSupport.parkNanos(50_000);
        }
        check(queue.size() == 1, "rollback safe");
        var attempts = new ArrayList<Long>();
        for (int i = 0; i < 1000 && attempts.isEmpty(); i++) {
            run(queue, DUE + 30_000, 1, c -> true, cell -> { attempts.add(cell.position()); return false; });
            LockSupport.parkNanos(50_000);
        }
        check(attempts.size() == 1 && queue.size() == 1, "living entity defers");
        drain(queue, DUE + 60_000, 0, 1, c -> true, cell -> true);
    }

    private static void boundedWork() {
        var queue = new TerrainRestoreQueue();
        int rows = TerrainRestoreQueue.MAX_PER_CHUNK;
        for (int i = 0; i < rows; i++) check(queue.record(1, i, -i, i, 0, START), "insert");
        check(!queue.record(1, rows, 0, 0, 0, START), "bounded detached copy");
        int[] last = {rows};
        drain(queue, DUE, 0, 48, c -> true, cell -> {
            check(cell.state() == --last[0], "full chunk bottom first");
            return true;
        });
        for (int i = 0; i < 100; i++) queue.record(i, i, 0, 1, 0, START);
        int[] visits = {0};
        run(queue, DUE, 48, c -> { visits[0]++; return false; }, cell -> true);
        check(visits[0] <= 12 && queue.size() == 100, "bounded missing chunks");
    }

    private static void persistenceAndPolicy() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Forge normally fills these caches and runtime ids on registry freeze.
        for (Block b : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
            for (var s : b.getStateDefinition().getPossibleStates()) {
                s.initCache();
                if (Block.BLOCK_STATE_REGISTRY.getId(s) < 0) Block.BLOCK_STATE_REGISTRY.add(s);
            }
        }
        var soil = Blocks.GRASS_BLOCK.defaultBlockState().setValue(BlockStateProperties.SNOWY, true);
        var water = Blocks.WATER.defaultBlockState();
        var air = Blocks.AIR.defaultBlockState();
        check(TerrainRestoreRules.phase(soil) == 0, "soil");
        check(TerrainRestoreRules.phase(water) == 1, "source");
        check(TerrainRestoreRules.phase(Blocks.GRASS.defaultBlockState()) == 2, "grass");
        check(TerrainRestoreRules.phase(Blocks.SCULK_SENSOR.defaultBlockState()) == 3, "inactive empty sensor only");
        for (var unsafe : new Block[]{ Blocks.BARREL, Blocks.CHEST, Blocks.BEE_NEST, Blocks.FURNACE, Blocks.SPAWNER,
                Blocks.DIAMOND_ORE, Blocks.DIAMOND_BLOCK, Blocks.WHEAT, Blocks.LAVA, Blocks.TNT, Blocks.AIR }) {
            var state = unsafe.defaultBlockState();
            check(TerrainRestoreRules.phase(state) == -1, "no valuable state " + unsafe);
            if (unsafe != Blocks.AIR) check(!TerrainRestoreRules.replaceable(state, soil), "protect " + unsafe);
        }
        check(!TerrainRestoreRules.replaceable(Blocks.OAK_STAIRS.defaultBlockState()
                .setValue(BlockStateProperties.WATERLOGGED, true), soil), "waterlogged construction stays");
        check(TerrainRestoreRules.replaceable(water, soil), "re-flooded crater floor");
        check(TerrainRestoreRules.replaceable(air, water), "water after solids");
        var data = new TerrainRestoreData();
        var pos = new BlockPos(-9_999, -55, 300);
        UUID owner = UUID.randomUUID();
        data.beds.put(owner, pos);
        check(data.queue.record(TerrainRestoreData.chunk(pos), pos.asLong(), pos.getY(), Block.getId(soil), 0, START),
                "negative coordinates");
        run(data.queue, DUE, 1, c -> true, cell -> true);
        var tag = data.save(new CompoundTag());
        check(tag.getList("Palette", 10).getCompound(0).getString("Name").equals("minecraft:grass_block"), "name palette");
        var restored = TerrainRestoreData.load(tag);
        check(restored.queue.size() == 1 && pos.equals(restored.beds.get(owner)), "outstanding and offline bases");
        run(restored.queue, DUE - 1, 1, c -> { throw new AssertionError("early after reload"); }, cell -> true);
        drain(restored.queue, DUE, 0, 1, c -> true, cell -> {
            check(Block.stateById(cell.state()) == soil && cell.position() == pos.asLong()
                    && cell.brokenAt() == START && cell.y() == -55, "state properties, timestamp and coordinates");
            return true;
        });
        tag.putInt("Version", 42);
        var future = TerrainRestoreData.load(tag);
        check(future.locked() && future.save(new CompoundTag()).equals(tag), "future schema preserved");
    }

    public static void main(String[] args) {
        clockAndPhase();
        retryAndEdit();
        boundedWork();
        System.out.println("terrain queue passed " + checks);
        persistenceAndPolicy();
        System.out.println("terrain queue, palette and policy passed " + checks);
    }
}
