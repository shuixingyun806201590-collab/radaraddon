package com.yourname.radaraddon.observer.record;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * All disk work of server recordings (OBS-07) on one daemon thread (ReplayRecordThreads.NAME). The server thread only submits
 * ReplayRecordTasks (immutable frame bytes and header snapshots) and polls ReplayRecordEvents; it never waits, except drain(...) while
 * the server stops. pending counts frame bytes and visual headers not yet written: past MAX_PENDING_IO_BYTES sampling skips.
 * A failed append marks that segment broken; closing it then discards it (a frame count that does not match its bytes would make the
 * whole file unreadable). Pure Java.
 */
public final class ReplayRecordWriter {
    private final ExecutorService io = Executors.newSingleThreadExecutor(new ReplayRecordThreads());
    private final AtomicLong pending = new AtomicLong();
    private final ConcurrentLinkedQueue<ReplayRecordEvent> events = new ConcurrentLinkedQueue<>();
    /** IO-thread owned. */
    private final Map<String, OutputStream> open = new HashMap<>();
    private final Map<String, ReplayRecordManifest> manifests = new HashMap<>();
    private final Set<String> broken = new HashSet<>();
    private final long retainBytes;
    /** Test hook: the thread that last ran a task. */
    static volatile String lastThread = "";

    public ReplayRecordWriter() {
        this(ReplayRecordLimits.RETAIN_BYTES);
    }

    ReplayRecordWriter(long retainBytes) {
        this.retainBytes = retainBytes;
    }

    public boolean backlogged() {
        return pending.get() > ReplayRecordLimits.MAX_PENDING_IO_BYTES;
    }

    public long pendingBytes() {
        return pending.get();
    }

    public void begin(Path root, ReplayRecordManifest m) {
        submit(new ReplayRecordTask(this, ReplayRecordTask.Op.BEGIN, root, m.id(), null, null, null, m, 0, 0, null));
    }

    public void append(Path root, String id, String file, byte[] bytes) {
        pending.addAndGet(bytes.length);
        submit(new ReplayRecordTask(this, ReplayRecordTask.Op.APPEND, root, id, file, bytes, null, null, 0, 0, null));
    }

    public void closeSegment(Path root, String id, String file, ReplayRecordHeader header, long startMs) {
        pending.addAndGet(headerBytes(header));
        submit(new ReplayRecordTask(this, ReplayRecordTask.Op.CLOSE_SEGMENT, root, id, file, null, header, null, startMs, 0, null));
    }

    private static long headerBytes(ReplayRecordHeader header) {
        long bytes = 512 + 192L * header.munitions().size() + (long)header.events().size()*com.yourname.radaraddon.observer.ReplayCombatEvent.COST;
        for (ReplayRecordBody body : header.bodies()) bytes += ReplayRecordLimits.BODY_COST + body.visualCost();
        return bytes;
    }

    public void finish(Path root, String id, String reason, long durationMs) {
        submit(new ReplayRecordTask(this, ReplayRecordTask.Op.FINISH, root, id, null, null, null, null, durationMs, 0, reason));
    }

    public void list(Path root, long ticket) {
        submit(new ReplayRecordTask(this, ReplayRecordTask.Op.LIST, root, null, null, null, null, null, 0, ticket, null));
    }

    public void read(Path root, String id, String file, long ticket) {
        submit(new ReplayRecordTask(this, ReplayRecordTask.Op.READ, root, id, file, null, null, null, 0, ticket, null));
    }

    public ReplayRecordEvent poll() {
        return events.poll();
    }

    /** Waits until everything submitted so far ran (server stopping only; never on a tick). */
    public boolean drain(long timeoutMs) {
        try {
            Future<?> f = io.submit(new ReplayRecordTask(this, ReplayRecordTask.Op.BARRIER, null, null, null, null, null, null, 0, 0, null));
            f.get(timeoutMs, TimeUnit.MILLISECONDS);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void submit(ReplayRecordTask t) {
        io.execute(t);
    }

    void run(ReplayRecordTask t) {
        lastThread = Thread.currentThread().getName();
        String key = t.id + "/" + t.file;
        try {
            switch (t.op) {
                case BEGIN -> {
                    manifests.put(t.id, t.manifest);
                    ReplayRecordStore.recover(t.root, t.id);
                    ReplayRecordStore.writeManifest(t.root.resolve(t.id), t.manifest);
                    prune(t.root, t.id);
                }
                case APPEND -> {
                    try {
                        if (broken.contains(key)) return;
                        OutputStream out = open.get(key);
                        if (out == null) {
                            out = new BufferedOutputStream(ReplayRecordStore.openFrames(t.root.resolve(t.id), t.file), 1 << 16);
                            open.put(key, out);
                        }
                        ReplayRecordStore.append(out, t.bytes);
                    } catch (IOException e) {
                        broken.add(key);
                        throw e;
                    } finally {
                        pending.addAndGet(-t.bytes.length);
                    }
                }
                case CLOSE_SEGMENT -> {
                    OutputStream out = open.remove(key);
                    if (out != null) out.close();
                    if (broken.remove(key)) {
                        java.nio.file.Files.deleteIfExists(t.root.resolve(t.id).resolve(t.file + ".frames"));
                        throw new IOException("分段 " + t.file + " 写入失败，已丢弃");
                    }
                    long size = ReplayRecordStore.writeSegment(t.root.resolve(t.id), t.file, t.header);
                    ReplayRecordManifest m = manifests.get(t.id);
                    if (m != null) {
                        m = m.with(new ReplayRecordSegmentInfo(t.header.dimension(), t.header.index(), t.file, size, t.startMs, t.header.durationMs(), t.header.frames()));
                        manifests.put(t.id, m);
                        ReplayRecordStore.writeManifest(t.root.resolve(t.id), m);
                    }
                    events.add(ReplayRecordEvent.of(ReplayRecordEvent.Kind.SEGMENT_SAVED, t.id, m == null ? size : m.bytes(), t.file));
                    prune(t.root, t.id);
                }
                case FINISH -> {
                    ReplayRecordManifest m = manifests.remove(t.id);
                    if (m != null) {
                        m = m.finish(t.reason, t.startMs);
                        ReplayRecordStore.writeManifest(t.root.resolve(t.id), m);
                    }
                    events.add(ReplayRecordEvent.of(ReplayRecordEvent.Kind.FINISHED, t.id, m == null ? 0 : m.bytes(), t.reason));
                    prune(t.root, "");
                }
                case LIST -> {
                    List<ReplayRecordManifest> all = ReplayRecordStore.list(t.root);
                    events.add(new ReplayRecordEvent(ReplayRecordEvent.Kind.LISTING, null, 0, "", all, null, t.ticket));
                }
                case READ -> {
                    byte[] data = ReplayRecordStore.readSegment(t.root, t.id, t.file);
                    events.add(new ReplayRecordEvent(ReplayRecordEvent.Kind.SEGMENT_DATA, t.id, data.length, t.file, List.of(), data, t.ticket));
                }
                case BARRIER -> {
                }
            }
        } catch (IOException | RuntimeException e) {
            String why = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            events.add(new ReplayRecordEvent(ReplayRecordEvent.Kind.FAILED, t.id, 0, t.op + ": " + why, List.of(), null, t.ticket));
        } finally {
            if (t.op == ReplayRecordTask.Op.CLOSE_SEGMENT) pending.addAndGet(-headerBytes(t.header));
        }
    }

    private void prune(Path root, String activeId) throws IOException {
        List<String> gone = ReplayRecordStore.prune(root, retainBytes, activeId);
        if (!gone.isEmpty()) events.add(ReplayRecordEvent.of(ReplayRecordEvent.Kind.PRUNED, null, gone.size(), String.join(", ", gone)));
    }
}
