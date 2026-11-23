package com.yourname.radaraddon.campaign;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * CAMP-PERF (PL-025, spark 11-23: CampaignRoadJournal.save compressed and wrote 2 M entries on the server thread, 7 s in one
 * go): campaign files written on one thread of their own. No game types (tools/ai/test_campaign_perf.py runs it).
 * <p>
 * The server thread hands over a snapshot (the body writes it out; it must not read anything the game changes). Each file is
 * written to "name.tmp" and moved over the old one only when it is complete: a crash or kill mid-write leaves the old file whole.
 * Writes and deletions run one at a time in the order they were asked for; a write of a file still waiting for its turn is
 * replaced by a newer one (only the newest is written). {@link #flush} waits until all is written: before a file is read again,
 * and when the server has stopped. What fails is told through `failed` (from the writer's thread), so the owner can write anew.
 */
public final class CampaignFileWriter {
	/** What writes the content; anything it throws fails the write and leaves the old file. */
	public interface Body {
		void write(OutputStream out) throws IOException;
	}

	private static final Object LOCK = new Object();
	/** Per file: the newest job not yet started (null once it has started). */
	private static final Map<Path, Job> WAITING = new HashMap<>();
	private static ExecutorService thread;
	private static Future<?> last;
	/** The file being written this moment (null: none). */
	private static Path current;
	/** Seconds to wait in {@link #flush} at the most. */
	static final long FLUSH_SECONDS = 120;

	private CampaignFileWriter() {
	}

	private static final class Job {
		final Path file;
		final Body body;
		final Consumer<Throwable> failed;

		Job(Path file, Body body, Consumer<Throwable> failed) {
			this.file = file;
			this.body = body;
			this.failed = failed;
		}
	}

	/** Writes `file` from `body` on the writer's thread (body null: deletes it). */
	public static void write(Path file, Body body, Consumer<Throwable> failed) {
		Path key = file.toAbsolutePath().normalize();
		Job job = new Job(key, body, failed);
		synchronized (LOCK) {
			// (one waiting already: it takes this content when its turn comes, and keeps its place in the order)
			if (WAITING.put(key, job) != null) return;
			if (thread == null) {
				thread = Executors.newSingleThreadExecutor(r -> {
					Thread t = new Thread(r, "radaraddon-campaign-files");
					t.setDaemon(true);
					return t;
				});
			}
			last = thread.submit(() -> run(key));
		}
	}

	public static void delete(Path file, Consumer<Throwable> failed) {
		write(file, null, failed);
	}

	private static void run(Path key) {
		Job job;
		synchronized (LOCK) {
			job = WAITING.remove(key);
			current = job == null ? null : key;
		}
		if (job == null) return;
		try {
			if (job.body == null) Files.deleteIfExists(job.file);
			else writeNow(job.file, job.body);
		} catch (Throwable t) {
			if (job.failed != null) job.failed.accept(t);
		} finally {
			synchronized (LOCK) {
				current = null;
			}
		}
	}

	/** Whole or not at all: to the side, to the disk, then over the old file. */
	static void writeNow(Path file, Body body) throws IOException {
		Path dir = file.getParent();
		if (dir != null) Files.createDirectories(dir);
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		try (FileChannel ch = FileChannel.open(tmp, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
			OutputStream out = Channels.newOutputStream(ch);
			body.write(new java.io.FilterOutputStream(out) {
				@Override
				public void write(byte[] b, int off, int len) throws IOException {
					out.write(b, off, len);
				}

				@Override
				public void close() throws IOException {
					// (the body's streams close down to here; the channel is forced and closed below)
					flush();
				}
			});
			ch.force(true);
		} catch (IOException | RuntimeException | Error e) {
			try {
				Files.deleteIfExists(tmp);
			} catch (IOException ignored) {
				// the old file is untouched either way; a stray .tmp is written over next time
			}
			throw e;
		}
		// (Windows: a virus scanner or a backup tool holding the old file open makes the replacing fail for a moment; tried again)
		for (int attempt = 1; ; attempt++) {
			try {
				move(tmp, file);
				return;
			} catch (IOException e) {
				if (attempt >= MOVE_TRIES) {
					try {
						Files.deleteIfExists(tmp);
					} catch (IOException ignored) {
						// the old file is whole either way
					}
					throw e;
				}
				try {
					Thread.sleep(MOVE_WAIT_MS);
				} catch (InterruptedException stop) {
					Thread.currentThread().interrupt();
					throw e;
				}
			}
		}
	}

	/** Tries at replacing the old file, and ms between them (AIRC review 11-23). */
	static final int MOVE_TRIES = 3, MOVE_WAIT_MS = 200;

	private static void move(Path tmp, Path file) throws IOException {
		try {
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/** Waits until everything asked for so far is written (or FLUSH_SECONDS have gone). True when all is done. */
	public static boolean flush() {
		Future<?> f;
		synchronized (LOCK) {
			f = last;
		}
		if (f == null) return true;
		try {
			f.get(FLUSH_SECONDS, TimeUnit.SECONDS);
			return true;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return false;
		} catch (Exception e) {
			return false;
		}
	}

	/** Before `file` is read: waits only if that file is waiting or being written (others do not hold the server thread up). */
	public static boolean flush(Path file) {
		Path key = file.toAbsolutePath().normalize();
		synchronized (LOCK) {
			if (!WAITING.containsKey(key) && !key.equals(current)) return true;
		}
		return flush();
	}

	/** Anything waiting or being written? */
	public static boolean busy() {
		synchronized (LOCK) {
			return last != null && !last.isDone();
		}
	}
}
