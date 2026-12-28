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

    @SuppressWarnings("unchecked")
    private static <T> T field(String name) throws ReflectiveOperationException {
        var f = CLIENT.getDeclaredField(name);
        f.setAccessible(true);
        return (T) f.get(null);
    }

    private static Method entry(String name, Class<?>... types) throws ReflectiveOperationException {
        var method = CLIENT.getDeclaredMethod(name, types);
        method.setAccessible(true);
        return method;
    }

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        checks++;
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
        System.out.println("ObjectQueueChecks passed " + checks);
    }
}
