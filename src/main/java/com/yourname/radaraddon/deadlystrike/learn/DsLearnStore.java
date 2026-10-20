package com.yourname.radaraddon.deadlystrike.learn;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;

/** Bounded queue and disk quota. The game tick only copies bytes; it does not wait for the disk. */
public final class DsLearnStore {
    public static final int MAX_QUEUE = 32;
    public static final long MAX_DISK = 8L * 1024L * 1024L;
    private static final ArrayDeque<byte[]> QUEUE = new ArrayDeque<>();
    private static volatile Path dir;
    private static long used;
    private static long ceiling = MAX_DISK;
    private static int drops;
    private static int failures;
    private static Thread worker;
    private DsLearnStore() {}

    public static void bind(Path directory) { bind(directory, true); }

    public static synchronized void bind(Path directory, boolean async) {
        if (directory == null || dir != null) return;
        dir = directory;
        try {
            Files.createDirectories(directory);
            try (var list = Files.list(directory)) {
                used = list.filter(Files::isRegularFile).mapToLong(path -> {
                    try { return Files.size(path); } catch (Exception ex) { return 0L; }
                }).sum();
            }
        } catch (Exception ex) { failures++; }
        if (!async || worker != null) return;
        worker = new Thread(DsLearnStore::loop, "radaraddon-learn-log");
        worker.setDaemon(true);
        worker.start();
    }

    /**
     * Server stop: write what is queued, then forget this world's folder. Without this the next
     * world opened in the same JVM (single player) kept writing into the previous save.
     */
    public static synchronized void unbind() {
        for (int i = 0; i <= MAX_QUEUE && queued() > 0; i++) if (drain() == 0 && queued() > 0) break;
        synchronized (QUEUE) {
            QUEUE.clear();
            dir = null;
            used = 0L;
        }
    }

    public static void limitForTest(long bytes) { synchronized (QUEUE) { ceiling = Math.max(0L, bytes); } }

    public static boolean offer(DsLearnEpisode episode) {
        if (episode == null || dir == null) return false;
        byte[] raw = DsLearnLog.snapshot(episode);
        if (raw == null) return false;
        synchronized (QUEUE) {
            if (QUEUE.size() >= MAX_QUEUE) { episode.truncated = true; drops++; return false; }
            QUEUE.addLast(raw);
            QUEUE.notifyAll();
        }
        return true;
    }

    public static int drain() {
        byte[] raw; Path dest;
        synchronized (QUEUE) {
            if (dir == null || QUEUE.isEmpty() || used + QUEUE.peekFirst().length > ceiling) {
                if (dir != null && !QUEUE.isEmpty() && used + QUEUE.peekFirst().length > ceiling) { QUEUE.pollFirst(); drops++; }
                return 0;
            }
            raw = QUEUE.pollFirst();
            dest = dir.resolve("episode-" + System.nanoTime() + ".json");
        }
        try {
            if (!DsLearnLog.writeRaw(dest, raw)) { failures++; return 0; }
            synchronized (QUEUE) { used += raw.length; }
            return 1;
        } catch (RuntimeException ex) { failures++; return 0; }
    }

    public static int drops() { synchronized (QUEUE) { return drops; } }
    public static int queued() { synchronized (QUEUE) { return QUEUE.size(); } }
    public static int failures() { synchronized (QUEUE) { return failures; } }

    private static void loop() {
        while (!Thread.currentThread().isInterrupted()) {
            synchronized (QUEUE) {
                while (QUEUE.isEmpty()) { try { QUEUE.wait(1000L); } catch (InterruptedException ex) { return; } }
            }
            drain();
        }
    }
}
