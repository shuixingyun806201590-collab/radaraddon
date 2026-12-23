import java.util.List;
import com.yourname.radaraddon.debug.AirCombatProbe;
import it.unimi.dsi.fastutil.longs.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.common.ForgeConfigSpec.IntValue;
import rbasamoyai.ritchiesprojectilelib.chunkloading.ChunkManager;
import rbasamoyai.ritchiesprojectilelib.config.RPLConfigs;

public final class RplQueueChecks {
    static final long A = 554, B = -123456789876L, C = 0, D = 0x1ffffffffL;
    final ServerLevel level = new ServerLevel();
    final ChunkManager manager = new ChunkManager();

    private Object field(String name) throws Exception {
        var field = ChunkManager.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(manager);
    }

    private void enqueue(long... keys) {
        for (long k : keys) manager.queueForceLoad(new ChunkPos(k));
    }

    private void state(long... expected) throws Exception {
        LongArrayFIFOQueue fifo = (LongArrayFIFOQueue)field("queue");
        assert fifo.size() == expected.length : fifo.size();
        for (long k : expected) {
            long got = fifo.dequeueLong();
            assert got == k : got;
            fifo.enqueue(got);
        }
        assert field("inQueue").equals(new LongOpenHashSet(expected));
        var active = new LongOpenHashSet(((Long2IntOpenHashMap)field("loaded")).keySet());
        active.addAll((LongSet)field("inQueue"));
        assert field("chunks").equals(active);
        var tag = manager.m_7176_(new CompoundTag());
        assert active.equals(new LongOpenHashSet(tag.chunks));
        assert active.equals(new LongOpenHashSet(ChunkManager.load(tag).m_7176_(new CompoundTag()).chunks));
    }

    private void tick(int expected, int deferred) {
        var before = ServerLevel.nanoTime();
        manager.tick(level);
        long[] words = new long[AirCombatProbe.WORDS];
        AirCombatProbe.drain(words, 0);
        assert (int)words[11] == expected : (int)words[11];
        assert words[10] >>> 32 == deferred : words[10];
        long micros = expected > 0 ? (ServerLevel.nanoTime() - before) / 1000 : 0;
        assert words[11] >>> 32 == micros : words[11];
    }

    private void fifo() throws Exception {
        tick(0, 0);
        assert level.checks == 0 && manager.dirty == 0;
        enqueue(A, B, A, C);
        state(A, B, C);
        level.chunks.delay = 2_000_000;
        tick(1, 1);
        state(B, C);
        enqueue(B, D, C);
        state(B, C, D);
        tick(1, 1);
        state(C, D);
        tick(1, 1);
        state(D);
        tick(1, 0);
        state();
        assert level.chunks.on.equals(List.of(A, B, C, D));
        assert level.chunks.reads.equals(level.chunks.on);
        for (int i=0; i<3; ++i) tick(0, 0);
        state();
        assert level.chunks.off.equals(level.chunks.on);
        int checks = level.checks;
        tick(0, 0);
        assert level.checks == checks;
        System.out.println("PASS idle, FIFO, de-dup, save/load membership, expiry, probe");
    }

    private void deadline() throws Exception {
        level.chunks.delay = 1_999_999;
        enqueue(B, C, A);
        tick(2, 1);
        state(A);
        level.setup = 9_000_000;
        enqueue(D);
        tick(1, 1);
        state(D);
        level.chunks.missing.add(D);
        tick(1, 0);
        assert !level.chunks.on.contains(D);
        state();
        System.out.println("PASS cold 1,999,999 ns admission, over-budget first, missing chunk");
    }

    private void hotAndForced() throws Exception {
        level.chunks.delay = 2_000_000;
        level.chunks.hot.add(B);
        level.forced.add(C);
        enqueue(A, B, C, D);
        tick(3, 1);
        state(D);
        assert level.chunks.on.equals(List.of(A, B));
        assert level.chunks.reads.equals(List.of(A));
        enqueue(A);
        tick(2, 0);
        state();
        assert level.chunks.reads.equals(List.of(A, D));
        assert !level.chunks.off.contains(A);
        System.out.println("PASS hot, forced, lease renewal, negative coordinates");
    }

    private void release() throws Exception {
        level.chunks.delay = 5_000_000;
        enqueue(D);
        tick(1, 0);
        tick(0, 0);
        tick(0, 0);
        enqueue(C, B, A);
        tick(1, 1);
        state(B, A);
        assert level.chunks.off.equals(List.of(D));
        level.ready = false;
        tick(1, 1);
        state(A);
        tick(1, 0);
        for (int i=0; i<4; ++i) tick(0, 0);
        state();
        assert level.chunks.off.equals(level.chunks.on);
        System.out.println("PASS expiry on yielded tick, unloaded entity timeout");
    }

    private void backlog() throws Exception {
        level.chunks.delay = 5_000_000;
        for (int i=0; i<32; ++i) enqueue(i);
        tick(3, 1);
        assert level.chunks.reads.equals(List.of(0L, 1L, 2L));
        RPLConfigs.cfg.maxChunksLoadedEachTick = new IntValue(1);
        tick(1, 0);
        assert level.chunks.reads.get(3) == 3;
        RPLConfigs.cfg.maxChunksForceLoaded = new IntValue(4);
        tick(0, 0);
        assert level.chunks.reads.size() == 4;
        System.out.println("PASS backlog floor, RPL per-tick and total caps");
    }

    public static void main(String[] args) throws Exception {
        AirCombatProbe.enable(true);
        new RplQueueChecks().fifo();
        new RplQueueChecks().deadline();
        new RplQueueChecks().hotAndForced();
        new RplQueueChecks().release();
        new RplQueueChecks().backlog();
    }
}
