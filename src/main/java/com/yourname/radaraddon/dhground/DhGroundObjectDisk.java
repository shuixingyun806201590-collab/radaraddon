package com.yourname.radaraddon.dhground;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.zip.CRC32;

/**
 * Bounded asynchronous observed-chunk cache. Each replacement (including a genuinely empty chunk)
 * is checksummed and replaced with an atomic move where the filesystem supports it. Missing/corrupt
 * files are not geometry deletion commands (also protects the replacement-move fallback).
 * No game classes, Level or Chunk references are ever retained by the IO worker.
 */
public final class DhGroundObjectDisk implements AutoCloseable {
    public static final int MAGIC = 0x44484f42, VERSION = 2, FILE_HEADER_BYTES = 24;
    public static final int MAX_PENDING_WRITES = 64, MAX_PENDING_READS = 16, MAX_FILES = 8192;
    public static final long MAX_DISK_BYTES = 128L * 1024 * 1024;
    private static final Map<Path, DhGroundObjectDisk> OWNERS = new HashMap<>();
    private final Path dir;
    private final long stamp;
    private final Consumer<String> warn;
    private final ExecutorService worker;
    private final LinkedHashMap<Long, DhGroundObjectChunk> writes = new LinkedHashMap<>();
    private final LinkedHashMap<Long, DhGroundObjectDiskRead> reads = new LinkedHashMap<>();
    private final ArrayDeque<DhGroundObjectDiskLoad> complete = new ArrayDeque<>();
    private boolean running, closed, writing = true, warned;
    private int written;

    public DhGroundObjectDisk(Path dir, long stamp, Consumer<String> warn) {
        this.dir = dir.toAbsolutePath().normalize(); this.stamp = stamp; this.warn = warn;
        this.worker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "radaraddon-object-disk"); t.setDaemon(true); return t;
        });
        synchronized (OWNERS) { OWNERS.put(this.dir, this); }
    }

    public synchronized boolean request(int cx, int cz, long generation) {
        long key = DhGroundObjectChunk.key(cx, cz);
        if (closed || (!reads.containsKey(key) && reads.size() >= MAX_PENDING_READS)) return false;
        reads.put(key, new DhGroundObjectDiskRead(key, generation)); start(); return true;
    }

    /** False is backpressure: the caller retains its dirty immutable chunk and retries later. */
    public synchronized boolean put(DhGroundObjectChunk chunk) {
        if (closed || !writing || (!writes.containsKey(chunk.key()) && writes.size() >= MAX_PENDING_WRITES)) return false;
        writes.put(chunk.key(), chunk); start(); return true;
    }

    public synchronized List<DhGroundObjectDiskLoad> drain(int limit) {
        List<DhGroundObjectDiskLoad> out = new ArrayList<>();
        for (int i = 0; i < Math.min(MAX_PENDING_READS, Math.max(0, limit)) && !complete.isEmpty(); i++) {
            DhGroundObjectDiskLoad loaded = complete.removeFirst();
            // A failed replacement may have left older files behind. Deliver a miss (so loading flags clear), never
            // resurrect those old files after the RAM cache evicts a newer live observation from this same owner.
            out.add(writing ? loaded : new DhGroundObjectDiskLoad(loaded.key(), loaded.generation(), null));
        }
        start(); return out;
    }

    public synchronized boolean isWriting() { return writing; }
    public synchronized int pendingWrites() { return writes.size(); }

    private void start() {
        if (running || (writes.isEmpty() && (closed || reads.isEmpty() || complete.size() >= MAX_PENDING_READS))) return;
        running = true;
        try { worker.execute(this::pump); }
        catch (RejectedExecutionException e) { running = false; }
    }

    private void pump() {
            while (true) {
                DhGroundObjectChunk write = null; DhGroundObjectDiskRead read = null;
                synchronized (this) {
                    if (!writes.isEmpty()) {
                        var it = writes.entrySet().iterator(); write = it.next().getValue(); it.remove();
                    } else if (!closed && !reads.isEmpty() && complete.size() < MAX_PENDING_READS) {
                        var it = reads.entrySet().iterator(); read = it.next().getValue(); it.remove();
                    } else {
                        // There is exactly one transition to idle, under the same lock as put/request/close.
                        running = false;
                        if (closed) synchronized (OWNERS) { if (OWNERS.get(dir) == this) OWNERS.remove(dir); }
                        return;
                    }
                }
                if (write != null) {
                    try {
                        writeFile(write);
                        if ((written++ & 127) == 0) trim();
                    } catch (IOException | RuntimeException e) {
                        synchronized (this) { writing = false; writes.clear(); }
                        warning("Observed object disk cache disabled after write failure: " + e.getClass().getSimpleName() + ": " + e.getMessage());
                    }
                } else {
                    DhGroundObjectChunk chunk = readFile(read.key());
                    synchronized (this) {
                        if (!closed) complete.addLast(new DhGroundObjectDiskLoad(read.key(), read.generation(), chunk));
                    }
                }
            }
    }

    private Path file(long key) { return dir.resolve("o." + DhGroundObjectChunk.x(key) + "." + DhGroundObjectChunk.z(key) + ".bin"); }

    private DhGroundObjectChunk readFile(long key) {
        synchronized (this) { if (!writing) return null; }
        Path file = file(key);
        try {
            if (!Files.isRegularFile(file)) return null;
            long length = Files.size(file);
            if (length < FILE_HEADER_BYTES + DhGroundObjectCodec.HEADER_BYTES || length > FILE_HEADER_BYTES + DhGroundObjectCodec.MAX_BYTES) return null;
            byte[] bytes = Files.readAllBytes(file);
            if (bytes.length != length) return null;
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
            if (in.readInt() != MAGIC || in.readInt() != VERSION || in.readLong() != stamp) return null;
            int count = in.readInt(), checksum = in.readInt();
            if (count < DhGroundObjectCodec.HEADER_BYTES || count > DhGroundObjectCodec.MAX_BYTES || count + FILE_HEADER_BYTES != bytes.length) return null;
            byte[] body = in.readNBytes(count); CRC32 crc = new CRC32(); crc.update(body);
            if ((int) crc.getValue() != checksum) return null;
            DhGroundObjectChunk chunk = DhGroundObjectCodec.decode(body);
            if (chunk.key() != key) return null;
            return chunk;
        } catch (IOException | RuntimeException e) {
            warning("Observed object cache read ignored: " + e.getClass().getSimpleName() + ": " + e.getMessage()); return null;
        }
    }

    private void writeFile(DhGroundObjectChunk chunk) throws IOException {
        synchronized (OWNERS) { if (OWNERS.get(dir) != this) return; }
        Files.createDirectories(dir);
        byte[] body = DhGroundObjectCodec.encode(chunk); CRC32 crc = new CRC32(); crc.update(body);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(FILE_HEADER_BYTES + body.length);
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(MAGIC); out.writeInt(VERSION); out.writeLong(stamp); out.writeInt(body.length); out.writeInt((int) crc.getValue()); out.write(body);
        Path tmp = Files.createTempFile(dir, "o.", ".tmp");
        try {
            Files.write(tmp, bytes.toByteArray());
            // Reopening the same world retires the old writer before it can overwrite a newer session's observations.
            synchronized (OWNERS) {
                if (OWNERS.get(dir) != this) return;
                try { Files.move(tmp, file(chunk.key()), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
                catch (AtomicMoveNotSupportedException e) { Files.move(tmp, file(chunk.key()), StandardCopyOption.REPLACE_EXISTING); }
            }
        } finally { Files.deleteIfExists(tmp); }
    }

    /** One bounded metadata heap; disk inventory can never allocate an unbounded list. IO is off the server thread. */
    private void trim() throws IOException {
        PriorityQueue<DhGroundObjectDiskFile> kept = new PriorityQueue<>(Comparator.comparingLong(DhGroundObjectDiskFile::modified));
        long bytes = 0;
        try (var files = Files.newDirectoryStream(dir, "o.*.bin")) {
            for (Path path : files) {
                synchronized (OWNERS) { if (OWNERS.get(dir) != this) return; }
                long size = Files.size(path);
                kept.add(new DhGroundObjectDiskFile(path, Files.getLastModifiedTime(path).toMillis(), size)); bytes += size;
                while (kept.size() > MAX_FILES || bytes > MAX_DISK_BYTES) {
                    DhGroundObjectDiskFile old = kept.remove(); bytes -= old.bytes();
                    synchronized (OWNERS) {
                        if (OWNERS.get(dir) != this) return;
                        Files.deleteIfExists(old.path());
                    }
                }
            }
        }
    }

    private synchronized void warning(String message) { if (!warned) { warned = true; if (warn != null) warn.accept(message); } }

    /** Flushes already accepted writes asynchronously; no server-thread disk wait. */
    @Override public synchronized void close() {
        if (closed) return;
        closed = true; reads.clear(); complete.clear(); start(); worker.shutdown();
        if (!running) synchronized (OWNERS) { if (OWNERS.get(dir) == this) OWNERS.remove(dir); }
    }
}
