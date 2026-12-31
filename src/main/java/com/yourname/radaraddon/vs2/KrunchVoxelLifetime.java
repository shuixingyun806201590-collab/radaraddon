package com.yourname.radaraddon.vs2;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Address ownership and native-use counts share one monitor. Never free a page with active users. */
public final class KrunchVoxelLifetime {
    private static final Object LOCK = new Object();
    private static final Set<Long> CLAIMED = new HashSet<>();
    private static final Set<Long> CLOSING = new HashSet<>();
    private static final Map<Long, Integer> IN_FLIGHT = new HashMap<>();
    private KrunchVoxelLifetime() { }

    static volatile boolean guarding;
    public static void claim(long addr) {
        if (!guarding) guarding = true;
        if (addr != 0L) synchronized (LOCK) { CLAIMED.add(addr); }
    }
    public static boolean beginUse(long addr) {
        synchronized (LOCK) {
            if (addr == 0L || CLOSING.contains(addr) || !CLAIMED.contains(addr)) return false;
            IN_FLIGHT.put(addr, count(addr) + 1);
            return true;
        }
    }
    public static void endUse(long addr) {
        synchronized (LOCK) {
            int n = count(addr);
            if (n <= 1) { IN_FLIGHT.remove(addr); LOCK.notifyAll(); }
            else IN_FLIGHT.put(addr, n - 1);
        }
    }
    public static boolean isClosed(long addr) {
        synchronized (LOCK) { return addr == 0L || CLOSING.contains(addr) || !CLAIMED.contains(addr); }
    }
    private static int count(long addr) { return IN_FLIGHT.getOrDefault(addr, 0); }
    private static long lastSkipLogMs;
    private static int skippedSinceLog;
    /** 拥有快照后跳过烘焙应不可能发生；发生即说明体素更新丢了，限频报出（不静默）。 */
    public static void skipped(String op) {
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            skippedSinceLog++;
            if (lastSkipLogMs != 0L && now - lastSkipLogMs < 10_000L) return;
            System.err.println("[RadarAddon] Krunch bakeChunk " + op + " skipped on a closed/unclaimed chunk (" + skippedSinceLog + " since last report)");
            lastSkipLogMs = now;
            skippedSinceLog = 0;
        }
    }
    public static int inFlight(long addr) { synchronized (LOCK) { return count(addr); } }
    public static int inFlight() {
        synchronized (LOCK) {
            int sum = 0;
            for (int n : IN_FLIGHT.values()) sum += n;
            return sum;
        }
    }
    /** Wait without spinning. Interruption is restored AFTER users drain, never treated as permission to free. */
    public static int markClosingAndWait(long addr) {
        if (addr == 0L) return 0;
        boolean interrupted = false;
        synchronized (LOCK) {
            CLOSING.add(addr);
            CLAIMED.remove(addr);
            int seen = count(addr);
            while (count(addr) > 0) {
                try { LOCK.wait(); }
                catch (InterruptedException e) { interrupted = true; }
            }
            if (interrupted) Thread.currentThread().interrupt();
            return seen;
        }
    }
    /** Called only AFTER native deletion. No permanent address tombstones: allocators may reuse addresses. */
    public static void released(long addr) {
        synchronized (LOCK) { CLOSING.remove(addr); }
    }
}
