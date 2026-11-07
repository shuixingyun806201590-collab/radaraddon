package com.yourname.radaraddon.client.observer.replay;

import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

/**
 * OBS-07: reassembles one server segment from in-order pieces (ObserverArchiveChunkPacket). Piece 0 opens the ticket; any piece of
 * another ticket, out of order or with a changed count/total aborts. Bounded by the client codec's file limit. Pure Java; client thread.
 */
public final class ReplayDownload {
    public enum State { IGNORED, PROGRESS, DONE, ABORTED }

    private final String recordingId, file, dimension, mapKey;
    private int ticket, next, count, total;
    private ByteArrayOutputStream buffer;
    private String error = "";

    public ReplayDownload(String recordingId, String file) {
        this(recordingId, file, "", "");
    }

    public ReplayDownload(String recordingId, String file, String dimension, String mapKey) {
        this.recordingId = recordingId;
        this.file = file;
        this.dimension = dimension;
        this.mapKey = mapKey;
    }

    public String recordingId() { return recordingId; }
    public String file() { return file; }
    public String dimension() { return dimension; }
    public String mapKey() { return mapKey; }
    public String error() { return error; }
    public int received() { return next; }
    public int count() { return count; }

    public State accept(int ticket, String id, String file, int index, int count, int total, byte[] data) {
        if (!recordingId.equals(id) || !this.file.equals(file)) return State.IGNORED;
        if (buffer == null) {
            if (index != 0) return abort("下载从中间开始，已取消");
            if (total < 0 || total > ReplayLimits.MAX_FILE_BYTES) return abort("下载文件过大");
            this.ticket = ticket;
            this.count = count;
            this.total = total;
            buffer = new ByteArrayOutputStream(Math.max(32, total));
        }
        if (ticket != this.ticket || count != this.count || total != this.total || index != next) return abort("下载数据乱序，已取消");
        if (buffer.size() + data.length > total) return abort("下载数据超出声明大小");
        buffer.write(data, 0, data.length);
        next++;
        if (next < count) return State.PROGRESS;
        return buffer.size() == total ? State.DONE : abort("下载数据长度不符");
    }

    public byte[] bytes() {
        return buffer == null ? new byte[0] : buffer.toByteArray();
    }

    public CompletableFuture<Path> save(Path gameDir) {
        return save(gameDir,null);
    }

    public CompletableFuture<Path> save(Path gameDir, java.util.function.Consumer<ReplayClip> onSaved) {
        return ReplayIO.importAsync(gameDir, localName(), bytes(), dimension, mapKey, file,onSaved);
    }

    /** Local file name: srv-<recording id>-<segment file>, safe for ReplayIO.importAsync. */
    public String localName() {
        return "srv-" + recordingId + "-" + file;
    }

    private State abort(String why) {
        error = why;
        buffer = null;
        return State.ABORTED;
    }
}
