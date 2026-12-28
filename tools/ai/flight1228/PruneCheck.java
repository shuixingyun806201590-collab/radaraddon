package com.yourname.radaraddon.dhground.client;

import com.sun.management.ThreadMXBean;
import com.yourname.radaraddon.dhground.DhGroundTile;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.management.ManagementFactory;
import java.util.Map;
import java.util.Set;

/** Isolated JVM. Exercise the real membership scan without starting a game or a GL context. */
public final class PruneCheck {
    private static Object field(String name) throws ReflectiveOperationException {
        var f = DhGroundMesh.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(null);
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Throwable {
        var prune = MethodHandles.privateLookupIn(DhGroundMesh.class, MethodHandles.lookup())
                .findStatic(DhGroundMesh.class, "pruneTiles", MethodType.methodType(
                        void.class, LongOpenHashSet.class, LongOpenHashSet.class));
        var have = (Map<Long, DhGroundTile>) field("HAVE");
        var requests = (LongOpenHashSet) field("REQUEST_HAVE");
        var drawn = (LongLinkedOpenHashSet) field("drawn");
        var deferred = (Set<Long>) field("RELEASE_LATER");
        var live = (LongOpenHashSet[]) field("LIVE_KEYS");
        var wanted = new LongOpenHashSet();
        var above = new LongOpenHashSet();
        live[0] = new LongOpenHashSet();
        for (int i = 0; i < 1523; i++) {
            var tile = new DhGroundTile(0, i - 761, -5, (short) 63, (short) -64, new short[100], new short[64]);
            have.put(tile.key(), tile);
            requests.add(tile.key());
            wanted.add(tile.key());
        }
        for (int i = 0; i < 400; i++) prune.invokeExact(wanted, above);
        if (ManagementFactory.getThreadMXBean() instanceof ThreadMXBean meter && meter.isThreadAllocatedMemoryEnabled()) {
            long before = meter.getCurrentThreadAllocatedBytes();
            for (int i = 0; i < 1000; i++) prune.invokeExact(wanted, above);
            long allocated = meter.getCurrentThreadAllocatedBytes() - before;
            System.out.println("1523 resident tiles, bytes per no-change scan = " + allocated / 1000);
        }
        var came = (Map<Long, Long>) field("CAME");
        for (Long key : have.keySet()) came.put(key, 100L);
        LongOpenHashSet snapshot = requests.clone();
        boolean cached = false;
        try {
            var f = DhGroundMesh.class.getDeclaredField("ringSnapshot");
            f.setAccessible(true);
            f.set(null, snapshot);
            cached = true;
        } catch (NoSuchFieldException baseline) {
            System.out.println("No snapshot cache in this baseline");
        }
        prune.invokeExact(wanted, above);
        if (cached && snapshot != field("ringSnapshot")) throw new AssertionError("invalidated unchanged snapshot");
        wanted.clear();
        for (int i = 0; i < 1523; i++) {
            long key = DhGroundTile.key(0, i - 761, -5);
            switch (i % 5) {
                case 0 -> wanted.add(key);
                case 1 -> above.add(key);
                case 2 -> drawn.add(key);
                case 3 -> live[0].add(key);
            }
            DhGroundMesh.FIRST_LIVE.put(key, 1);
        }
        prune.invokeExact(wanted, above);
        if (cached && (field("ringSnapshot") != null || snapshot.size() != 1523))
            throw new AssertionError("snapshot invalidation or worker isolation");
        for (int i = 0; i < 1523; i++) {
            long key = DhGroundTile.key(0, i - 761, -5);
            boolean kept = i % 5 < 3;
            if (have.containsKey(key) != kept || requests.contains(key) != kept || came.containsKey(key) != kept
                    || DhGroundMesh.FIRST_LIVE.containsKey(key) != kept || deferred.contains(key) != (i % 5 == 3))
                throw new AssertionError("membership or delayed release at " + i);
        }
        System.out.println("PASS wanted, parent, drawn, live colour protection and immediate removal");
    }
}
