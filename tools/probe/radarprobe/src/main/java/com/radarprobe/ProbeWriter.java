package com.radarprobe;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Background JSONL writer: the server thread only enqueues a string (no file IO in a tick). One file per server start,
 * rotated by size; bounded queue, lines dropped (and counted) when the disk cannot keep up.
 */
public final class ProbeWriter {
	private static final int QUEUE_MAX = 200_000;
	private static final LinkedBlockingQueue<String> QUEUE = new LinkedBlockingQueue<>(QUEUE_MAX);
	private static final AtomicLong DROPPED = new AtomicLong();
	private static final AtomicLong WRITTEN = new AtomicLong();
	private static volatile Thread thread;
	private static volatile boolean running;
	private static volatile Path dir;
	private static volatile String stamp;
	private static volatile Path current;
	private static volatile String lastError;

	private ProbeWriter() {}

	public static synchronized void start(Path folder) {
		stop();
		dir = folder;
		stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
		running = true;
		Thread t = new Thread(ProbeWriter::loop, "radarprobe-writer");
		t.setDaemon(true);
		thread = t;
		t.start();
	}

	public static synchronized void stop() {
		running = false;
		Thread t = thread;
		thread = null;
		if (t != null) {
			try {
				t.join(3000);
			} catch (InterruptedException ignored) {
				Thread.currentThread().interrupt();
			}
		}
	}

	public static void emit(Json line) {
		emit(line.toString());
	}

	public static void emit(String line) {
		if (!running || line == null) return;
		if (!QUEUE.offer(line)) DROPPED.incrementAndGet();
	}

	public static String status() {
		return "file=" + (current == null ? "none" : current.getFileName()) + " written=" + WRITTEN.get() + " queued=" + QUEUE.size()
				+ " dropped=" + DROPPED.get() + (lastError == null ? "" : " lastError=" + lastError);
	}

	public static Path folder() {
		return dir;
	}

	private static void loop() {
		int part = 0;
		long size = 0;
		BufferedWriter w = null;
		List<String> batch = new ArrayList<>(512);
		try {
			while (running || !QUEUE.isEmpty()) {
				String first = QUEUE.poll(500, TimeUnit.MILLISECONDS);
				if (first == null) {
					if (w != null) w.flush();
					continue;
				}
				batch.clear();
				batch.add(first);
				QUEUE.drainTo(batch, 4096);
				for (String line : batch) {
					if (w == null || size >= ProbeConfig.maxFileBytes) {
						if (w != null) w.close();
						w = null;
						if (part >= ProbeConfig.maxFiles) {
							DROPPED.incrementAndGet();
							continue;
						}
						part++;
						current = dir.resolve("probe-" + stamp + (part > 1 ? "-" + part : "") + ".jsonl");
						Files.createDirectories(dir);
						w = Files.newBufferedWriter(current, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
						size = 0;
					}
					w.write(line);
					w.write('\n');
					size += line.length() + 1L;
					WRITTEN.incrementAndGet();
				}
			}
		} catch (IOException e) {
			lastError = e.toString();
			running = false;
			RadarProbe.LOGGER.error("[radarprobe] writer stopped: cannot write {}", current, e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} finally {
			if (w != null) {
				try {
					w.close();
				} catch (IOException ignored) {
				}
			}
		}
	}
}
