package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Run in a fresh JVM with the mapped client classpath. No game, texture atlas or GL context. */
public final class ObjectQueueChecks {
    private static final Class<?> CLIENT = DhGroundObjectClient.class;
    private static int checks;

    private static <T> T field(String name) throws ReflectiveOperationException {
        return field(CLIENT, name);
    }

    @SuppressWarnings("unchecked")
    private static <T> T field(Class<?> owner, String name) throws ReflectiveOperationException {
        var f = owner.getDeclaredField(name);
        f.setAccessible(true);
        return (T) f.get(null);
    }

    private static Method entry(String name, Class<?>... types) throws ReflectiveOperationException {
        return entry(CLIENT, name, types);
    }

    private static Method entry(Class<?> owner, String name, Class<?>... types) throws ReflectiveOperationException {
        var method = owner.getDeclaredMethod(name, types);
        method.setAccessible(true);
        return method;
    }

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        checks++;
    }

    private static DhGroundObjectChunk sample(int x, int z, long revision) {
        return new DhGroundObjectChunk(x, z, -64, 320, revision, new int[257],
                new short[0], new short[0], new int[0], new byte[0]);
    }

    private static void incoming() throws ReflectiveOperationException {
        var offer = entry("enqueue", DhGroundObjectChunk.class);
        var drain = entry("drainIncoming");
        Map<Long,DhGroundObjectChunk> inbox = field("INCOMING"), cache = field("CACHE");
        var first = sample(0, 0, 0);
        offer.invoke(null, first);
        offer.invoke(null, sample(1, 0, 1));
        offer.invoke(null, first.withRevision(5));
        offer.invoke(null, first);
        offer.invoke(null, first.withRevision(3));
        check(inbox.size() == 2 && inbox.get(0L).revision == 5 && inbox.keySet().iterator().next() == 0L,
                "preview or older data overwrote a full snapshot or moved its FIFO slot");
        check(cache.isEmpty(), "packet bypassed the queue");
        for (int i = 2; i < 16; i++) offer.invoke(null, sample(i, 0, 1));
        offer.invoke(null, sample(100000, 0, 1));
        int ticks = 0;
        while (!inbox.isEmpty() && ++ticks <= 17) {
            int before = inbox.size();
            drain.invoke(null);
            if (inbox.size() >= before || before - inbox.size() > 8) throw new AssertionError("bad drain slice");
        }
        check(cache.size() == 16 && cache.get(0L).revision == 5 && (long)field("incomingBytes") == 0,
                "lost authority, admitted distant data or leaked bytes");
        for (int i = 0; i < 160; i++) offer.invoke(null, sample(i, 1, 2));
        check(inbox.size() == 128 && inbox.keySet().iterator().next() == DhGroundObjectChunk.key(32, 1),
                "overflow did not discard oldest keys");
        check((boolean)field("replayDropped"), "overflow cannot recover via demand replay");
        for (int i = 0; i < 128 && !inbox.isEmpty(); i++) drain.invoke(null);
        check((boolean)field("coverageReplay") && !(boolean)field("replayDropped"), "replay not armed after burst");
        String[] names = new String[512];
        java.util.Arrays.fill(names, "x".repeat(256));
        for (int i = 0; i < 24; i++) offer.invoke(null, new DhGroundObjectChunk(i, 1, -64, 320, 3,
                new int[257], new short[0], new short[0], new int[0], new byte[0], names,
                new byte[names.length], new short[0], new byte[0]));
        long used = inbox.values().stream().mapToLong(DhGroundObjectChunk::estimatedBytes).sum();
        check(inbox.size() < 24 && used <= (4L << 20) && used == (long)field("incomingBytes"), "byte cap");
        entry("clearData").invoke(null);
        check(inbox.isEmpty() && (long)field("incomingBytes") == 0 && !(boolean)field("replayDropped"),
                "queued snapshots crossed a world reset");
    }

    private static void sweep() throws ReflectiveOperationException {
        Class<?> owner = DhGroundObjectCoarse.class;
        var prune = entry(owner, "prune");
        var evict = entry(owner, "evict", DhGroundObjectCoarseChunk.class);
        Map<Long,DhGroundObjectCoarseChunk> cache = field(owner, "CACHE");
        Map<Long,DhGroundObjectLive> live = field(owner, "LIVE");
        Map<Long,Long> versions = field(owner, "VERSIONS");
        Set<Long> expanded = field(owner, "EXPANDED"), dirty = field(owner, "DIRTY");
        DhGroundObjectFirstPage first = field(owner, "FIRST");
        first.begin(0L, 10L, true);
        versions.put(0L, 11L); dirty.add(0L);
        var ready = owner.getDeclaredField("ready"); ready.setAccessible(true);
        ready.set(null, new DhGroundObjectBuilt(field(owner, "generation"), 0, 10, new long[0], List.of()));
        check(DhGroundObjectCoarse.uploadStep() && versions.get(0L) == 11L && dirty.contains(0L),
                "empty coarse first build lost newer revision");
        long bytes = 0;
        for (int i = 0; i < 6000; i++) {
            var c = new DhGroundObjectCoarseChunk(sample(i % 80, i / 80, 1), true);
            cache.put(c.key(), c); expanded.add(c.key()); bytes += c.bytes;
        }
        var cpu = owner.getDeclaredField("cpuBytes"); cpu.setAccessible(true); cpu.setLong(null, bytes);
        prune.invoke(null);
        long cursor = field(owner, "pruneAfter");
        check(cache.containsKey(cursor) && cache.keySet().iterator().next() == 0L, "scan changed eviction order");
        bytes -= cache.get(cursor).bytes;
        evict.invoke(null, cache.get(cursor));
        // Insert enough to rehash between slices. Include many candidate-only versions and a few LIVE pages.
        long used = bytes;
        for (int i = 0; i < 8192; i++) {
            var c = new DhGroundObjectCoarseChunk(sample(16000 + i, -1, 1), true);
            cache.put(c.key(), c); expanded.add(c.key()); used += c.bytes;
            long group = DhGroundObjectChunk.key(c.chunkX >> 4, -1);
            versions.put(group, 1L); dirty.add(group);
            if (i < 320) live.put(group, new DhGroundObjectLive(group, new long[]{c.key()}, List.of(), 0));
        }
        cpu.setLong(null, used);
        for (int i = 0; i < 1024 && cache.size() > 5999; i++) {
            int before = cache.size(), pages = live.size();
            prune.invoke(null);
            if (before - cache.size() > 128 || pages - live.size() > 2) throw new AssertionError("bad prune slice");
        }
        check(cache.size() == 5999 && cpu.getLong(null) == bytes && expanded.equals(cache.keySet()), "CPU residue");
        check(live.isEmpty() && versions.size() == 25 && dirty.equals(versions.keySet()), "stale page metadata");
        DhGroundObjectCoarse.clear();
        check(!DhGroundObjectCoarse.hasData() && (long)field(owner, "pruneAfter") == Long.MIN_VALUE,
                "sweep survived teardown");
    }

    public static void main(String[] args) throws ReflectiveOperationException {
        Set<Long> dirty = field("DIRTY"), waiting = field("WAITING_ROOM");
        Map<Long,Long> versions = field("VERSIONS");
        Map<Long,DhGroundObjectLive> live = field("LIVE");
        Map<Long,DhGroundObjectChunk> cache = field("CACHE");
        DhGroundObjectFirstPage first = field("FIRST");
        long key = DhGroundObjectChunk.key(0, 0);
        long other = DhGroundObjectChunk.key(6, -7);
        var start = entry("startBuild");
        dirty.add(key);
        dirty.add(other);
        versions.put(other, 11L);
        waiting.add(key);
        start.invoke(null);
        check(!dirty.contains(key) && !waiting.contains(key), "orphan not dropped");
        check(dirty.contains(other) && versions.get(other) == 11L, "valid neighbour lost");
        check(field("worker") == null && !(boolean)field("busy"), "job submitted for orphan");
        versions.clear();
        start.invoke(null);
        check(dirty.isEmpty(), "second orphan not dropped");

        var evict = entry("afterEviction", long.class);
        var finish = entry("finishBuild", long.class, long.class, boolean.class);
        var wake = entry("wakeWaiting");
        live.put(key, new DhGroundObjectLive(key, new long[]{key}, List.of(), 0));
        waiting.add(key);
        wake.invoke(null);
        check(dirty.isEmpty() && waiting.isEmpty(), "unversioned live requeued");
        entry("dirty", long.class).invoke(null, key);
        check(dirty.contains(key) && versions.containsKey(key), "live-only retirement missing");
        live.remove(key);
        evict.invoke(null, key);
        check(dirty.isEmpty() && waiting.isEmpty() && versions.isEmpty(), "GPU-only eviction leaked");

        // A neighbour arrives between an empty first build and its commit.
        first.begin(key, 12, true);
        dirty.add(key);
        versions.put(key, 13L);
        cache.put(key, new DhGroundObjectChunk(0, 0, -64, 320, 13,
                new int[257], new short[0], new short[0], new int[0], new byte[0]));
        check(first.current(key, 12, versions.get(key)), "partial page not admitted");
        finish.invoke(null, key, 12L, true);
        check(versions.get(key) == 13L && dirty.contains(key), "new revision lost on old empty commit");
        evict.invoke(null, key);
        check(!dirty.contains(key) && waiting.contains(key), "cached eviction not deferred");
        wake.invoke(null);
        check(dirty.contains(key) && waiting.isEmpty(), "valid requeue failed");
        finish.invoke(null, key, 13L, false);
        check(dirty.isEmpty() && versions.containsKey(key), "valid commit lost version");
        cache.clear();
        dirty.add(key);
        finish.invoke(null, key, 13L, true);
        check(dirty.isEmpty() && waiting.isEmpty() && versions.isEmpty(), "empty cleanup incomplete");
        start.invoke(null);
        incoming();
        sweep();
        System.out.println("ObjectQueueChecks passed " + checks);
    }
}
