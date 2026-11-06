package com.yourname.radaraddon.observer.record;

import java.nio.file.Path;

/**
 * One unit of IO work (OBS-07): runs on ReplayRecordWriter's thread only. A top-level class instead of lambdas on the tick path
 * (project rule for tick/network types).
 */
final class ReplayRecordTask implements Runnable {
    enum Op { BEGIN, APPEND, CLOSE_SEGMENT, FINISH, LIST, READ, BARRIER }

    final ReplayRecordWriter writer;
    final Op op;
    final Path root;
    final String id;
    final String file;
    final byte[] bytes;
    final ReplayRecordHeader header;
    final ReplayRecordManifest manifest;
    final long startMs, ticket;
    final String reason;

    ReplayRecordTask(ReplayRecordWriter writer, Op op, Path root, String id, String file, byte[] bytes, ReplayRecordHeader header,
                     ReplayRecordManifest manifest, long startMs, long ticket, String reason) {
        this.writer = writer;
        this.op = op;
        this.root = root;
        this.id = id;
        this.file = file;
        this.bytes = bytes;
        this.header = header;
        this.manifest = manifest;
        this.startMs = startMs;
        this.ticket = ticket;
        this.reason = reason;
    }

    @Override
    public void run() {
        writer.run(this);
    }
}
