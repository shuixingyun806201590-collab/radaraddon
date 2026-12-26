package com.yourname.radaraddon.client.director;

import com.google.gson.stream.JsonWriter;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Single producer (client thread), one disk consumer. Tail is published by the closing flag. */
final class CaptureWriter implements Runnable {
    static final int CAPACITY = 4096;
    // A frame can contain dozens of actors. Reserve the rest for events and bookmarks.
    private static final int FRAME_LIMIT = 128;
    private final ArrayBlockingQueue<CaptureFields> pending = new ArrayBlockingQueue<>(CAPACITY);
    private final Map<String,Integer> counts = new LinkedHashMap<>();
    private final Path directory;
    final String id;
    private final String dimension;
    private int duration, droppedFrames, droppedSounds, droppedEvents;
    private CaptureFields tail;
    private volatile boolean closing;
    volatile boolean done;
    volatile Exception failure;
    private Thread worker;

    CaptureWriter(Path directory, String id, String dimension) {
        this.directory = directory;
        this.id = id;
        this.dimension = dimension;
    }

    void start() {
        Thread writer = new Thread(this, "radaraddon-director-" + id);
        worker = writer;
        writer.setDaemon(false);
        writer.start();
    }

    boolean awaitLogout() {
        if (worker == null || done) return done;
        try { worker.join(3000); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
        return done;
    }

    void frame(CaptureFrame frame) {
        duration = frame.t() + 1;
        if (pending.size() >= FRAME_LIMIT || !pending.offer(frame)) droppedFrames++;
    }

    boolean event(CaptureEvent event) {
        String type = event.type();
        boolean sound = type.equals("SOUND");
        boolean bookmark = type.equals("MANUAL_MARK");
        int size = pending.size();
        if ((sound && (size >= 1024 || counts.getOrDefault(type, 0) >= 4096))
                || (!bookmark && size >= CAPACITY - 64) || !pending.offer(event)) {
            if (sound) droppedSounds++; else droppedEvents++;
            return false;
        }
        counts.merge(type, 1, Integer::sum);
        return true;
    }

    void finish(CaptureFields tail) {
        this.tail = tail;
        closing = true;
    }

    String summary() {
        return id + " · " + duration / 20.0 + " 秒 · 事件 " + counts
                + " · 丢弃 帧 " + droppedFrames + " / 声音 " + droppedSounds + " / 事件 " + droppedEvents;
    }

    @Override public void run() {
        try {
            Files.createDirectories(directory);
            Path part = Files.createTempFile(directory, id, ".part");
            try {
                Path spool = Files.createTempFile(directory, id, ".events");
                try {
                    write(part, spool);
                } finally {
                    Files.deleteIfExists(spool);
                }
                // Same filesystem. Expose only a fully closed take. Never replace an older recording.
                Files.move(part, directory.resolve(id + ".json"));
            } finally {
                Files.deleteIfExists(part);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            failure = e;
        } catch (IOException | RuntimeException e) {
            failure = e;
        } finally {
            done = true;
        }
    }

    // Keep the two arrays separate without retaining events, even for a long, noisy take.
    private void write(Path part, Path spool) throws IOException, InterruptedException {
        try (JsonWriter out = new JsonWriter(Files.newBufferedWriter(part))) {
            out.beginObject().name("schemaVersion").value(2).name("takeId").value(id)
                    .name("dimension").value(dimension).name("frames").beginArray();
            try (BufferedWriter lines = Files.newBufferedWriter(spool)) {
                StringWriter row = new StringWriter(256);
                while (!closing || !pending.isEmpty()) {
                    CaptureFields item = pending.poll(50, TimeUnit.MILLISECONDS);
                    if (item instanceof CaptureEvent event) {
                        row.getBuffer().setLength(0);
                        try (JsonWriter events = new JsonWriter(row)) { event.write(events); }
                        lines.write(row.toString());
                        lines.newLine();
                    } else if (item != null) item.write(out);
                }
            }
            out.endArray().name("durationTicks").value(duration).name("events").beginArray();
            try (var lines = Files.newBufferedReader(spool)) {
                for (String line; (line = lines.readLine()) != null; ) out.jsonValue(line);
            }
            out.endArray().name("summary").beginObject().name("droppedFrames").value(droppedFrames)
                    .name("droppedSounds").value(droppedSounds).name("droppedEvents").value(droppedEvents)
                    .name("counts").beginObject();
            for (var count : counts.entrySet()) out.name(count.getKey()).value(count.getValue());
            out.endObject().endObject();
            if (tail != null) tail.write(out);
            out.endObject();
        }
    }
}
