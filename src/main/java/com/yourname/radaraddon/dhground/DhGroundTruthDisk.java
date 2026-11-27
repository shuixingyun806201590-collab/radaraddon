package com.yourname.radaraddon.dhground;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * FM2-1b (11-25): the true columns (L0, DhGroundTruthHeights) kept on disk, that a place seen once has them after its chunks
 * are unloaded and after a restart. What it is for: players' buildings, ground they changed, and where the generated chunks
 * differ from the noise the tiles are made from (FM2-2: 12.6% of columns); it does not make the mesh any finer (mountains:
 * the cell size, card §3f).
 * <p>
 * Only the sample lattice is kept: the columns at multiples of LATTICE both ways (cells' corners of tiers 0 to 2, the middles
 * of tiers 1 and 2) and LATTICE / 2 off them both ways (tier 0's middles). A file a region of REGION x REGION columns,
 * 2 (REGION / LATTICE)^2 slots of {ground short, water short, flags byte} (flags 0: none kept), headed by `stamp` (another
 * stamp: not read, and deleted). Regions are loaded off the caller's thread (get answers null until then: the server thread
 * never waits on the disk), written by one thread of its own a while after their last change, to a .tmp and moved over; over
 * maxBytes the files least lately used go. Any failure to write: writing stops, said once. No game types (tested offline).
 */
public final class DhGroundTruthDisk {
	public static final int REGION = 512, LATTICE = 8, SIDE = REGION / LATTICE, SLOTS = 2 * SIDE * SIDE, MAGIC = 0x464D5443, VERSION = 1;
	/** Regions kept in memory at most (about 40 KB each). */
	static final int REGIONS_KEPT = 256;
	static final long WRITE_AFTER_MS = 4000;
	static final int KEPT = 0x80;

	private final Path dir;
	private final long stamp, maxBytes;
	private final Consumer<String> say;
	private final java.util.concurrent.ScheduledExecutorService worker;
	private volatile boolean writing = true;
	// Under this monitor; prevents new loads/updates after the final worker barrier.
	private boolean closing;
	/** Region name -> its slots, access ordered; under the lock. */
	private final LinkedHashMap<String, Region> regions = new LinkedHashMap<>(64, 0.75f, true);
	private final java.util.Set<String> loading = new java.util.HashSet<>();
	public final java.util.concurrent.atomic.AtomicLong read = new java.util.concurrent.atomic.AtomicLong(), written = new java.util.concurrent.atomic.AtomicLong(),
		filesRead = new java.util.concurrent.atomic.AtomicLong(), filesWritten = new java.util.concurrent.atomic.AtomicLong(), stale = new java.util.concurrent.atomic.AtomicLong();
	private long sinceTrim;

	static final class Region {
		final short[] ground = new short[SLOTS], water = new short[SLOTS];
		final byte[] flags = new byte[SLOTS];
		/** When it last changed (ms); 0: on disk as it is. */
		long dirty;
	}

	public DhGroundTruthDisk(Path dir, long stamp, long maxBytes, Consumer<String> say) {
		this.dir = dir;
		this.stamp = stamp;
		this.maxBytes = maxBytes;
		this.say = say;
		this.worker = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
			Thread t = new Thread(r, "radaraddon-dh-ground-truth-disk");
			t.setDaemon(true);
			return t;
		});
		worker.scheduleWithFixedDelay(this::writeDue, 1000, 1000, java.util.concurrent.TimeUnit.MILLISECONDS);
	}

	/** Column (x, z)'s slot in its region, or -1: not on the sample lattice. */
	public static int slot(int x, int z) {
		int h = LATTICE / 2;
		int ax = Math.floorMod(x, REGION), az = Math.floorMod(z, REGION);
		if (ax % LATTICE == 0 && az % LATTICE == 0) return (ax / LATTICE) * SIDE + az / LATTICE;
		if (ax % LATTICE == h && az % LATTICE == h) return SIDE * SIDE + (ax / LATTICE) * SIDE + az / LATTICE;
		return -1;
	}

	static String name(int x, int z) {
		return "t." + Math.floorDiv(x, REGION) + "." + Math.floorDiv(z, REGION) + ".bin";
	}

	/**
	 * Column (x, z) as kept: {ground, water (DhGroundSurfaceRule.NO_WATER: none), flags}, or null: not kept, not on the lattice,
	 * or its region not loaded yet (asked for now, off this thread).
	 */
	public int[] get(int x, int z) {
		int s = slot(x, z);
		if (s < 0) return null;
		String name = name(x, z);
		synchronized (this) {
			if (closing) return null;
			Region r = regions.get(name);
			if (r == null) {
				if (loading.add(name)) {
					try {
						worker.execute(() -> load(name));
					} catch (java.util.concurrent.RejectedExecutionException e) {
						loading.remove(name);
					}
				}
				return null;
			}
			if ((r.flags[s] & KEPT) == 0) return null;
			read.incrementAndGet();
			return new int[] {r.ground[s], r.water[s] == Short.MIN_VALUE ? DhGroundSurfaceRule.NO_WATER : r.water[s], r.flags[s] & 0x7F};
		}
	}

	/** Keeps column (x, z) (on the lattice; else nothing). False: its region is not loaded yet (asked for now): put it again later. */
	public boolean put(int x, int z, int ground, int water, int flags) {
		int s = slot(x, z);
		if (s < 0 || !writing) return true;
		String name = name(x, z);
		synchronized (this) {
			if (closing) return false;
			Region r = regions.get(name);
			if (r == null) {
				if (loading.add(name)) {
					try {
						worker.execute(() -> load(name));
					} catch (java.util.concurrent.RejectedExecutionException e) {
						loading.remove(name);
					}
				}
				return false;
			}
			r.ground[s] = (short) Math.max(Short.MIN_VALUE + 1, Math.min(Short.MAX_VALUE, ground));
			r.water[s] = water == DhGroundSurfaceRule.NO_WATER ? Short.MIN_VALUE : (short) Math.max(Short.MIN_VALUE + 1, Math.min(Short.MAX_VALUE, water));
			r.flags[s] = (byte) (KEPT | (flags & 0x7F));
			r.dirty = System.currentTimeMillis();
			return true;
		}
	}

	/** On the worker: region `name` read (empty if no file, a bad one or another stamp), then kept. */
	private void load(String name) {
		Region r = new Region();
		Path f = dir.resolve(name);
		if (Files.isRegularFile(f)) {
			try (DataInputStream in = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(Files.readAllBytes(f))))) {
				if (in.readInt() != MAGIC || in.readInt() != VERSION || in.readLong() != stamp) {
					stale.incrementAndGet();
					in.close();
					Files.deleteIfExists(f);
				} else {
					for (int s = 0; s < SLOTS; s++) {
						r.ground[s] = in.readShort();
						r.water[s] = in.readShort();
						r.flags[s] = in.readByte();
					}
					filesRead.incrementAndGet();
					try {
						Files.setLastModifiedTime(f, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis()));
					} catch (IOException ignored) {
						// (least lately used only: no matter)
					}
				}
			} catch (IOException | RuntimeException e) {
				r = new Region();
				stale.incrementAndGet();
				try {
					Files.deleteIfExists(f);
				} catch (IOException ignored) {
					// (written over later)
				}
			}
		}
		List<Snapshot> out = new ArrayList<>();
		synchronized (this) {
			loading.remove(name);
			regions.put(name, r);
			// (over REGIONS_KEPT: the least lately used let go, written first if changed)
			for (var it = regions.entrySet().iterator(); regions.size() > REGIONS_KEPT && it.hasNext();) {
				var e = it.next();
				if (e.getKey().equals(name)) continue;
				if (e.getValue().dirty != 0) out.add(snapshot(e.getKey(), e.getValue()));
				it.remove();
			}
		}
		for (Snapshot o : out) writeSnapshot(o);
	}

	/** Under the lock: copy immutable inputs only; compression happens after release. */
	private record Snapshot(String name, short[] ground, short[] water, byte[] flags) {}
	private Snapshot snapshot(String name, Region r) {
		Snapshot s = new Snapshot(name,r.ground.clone(),r.water.clone(),r.flags.clone());
		r.dirty=0;
		return s;
	}
	private void writeSnapshot(Snapshot r) {
		if (!writing) return;
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes))) {
			out.writeInt(MAGIC);
			out.writeInt(VERSION);
			out.writeLong(stamp);
			for (int s = 0; s < SLOTS; s++) {
				out.writeShort(r.ground[s]);
				out.writeShort(r.water[s]);
				out.writeByte(r.flags[s]);
			}
		} catch (IOException | RuntimeException e) {
			writing=false;
			say.accept("[DhGround] true heights on disk: could not compress region; writing disabled ("+e.getClass().getSimpleName()+")");
			return;
		}
		write(r.name(), bytes.toByteArray());
	}

	/** Every second on the worker: regions quiet for WRITE_AFTER_MS written; now and then the files trimmed to maxBytes. */
	private void writeDue() {
		long now = System.currentTimeMillis();
		List<Snapshot> due = new ArrayList<>();
		synchronized (this) {
			for (Map.Entry<String, Region> e : regions.entrySet()) if (e.getValue().dirty != 0 && now - e.getValue().dirty >= WRITE_AFTER_MS) due.add(snapshot(e.getKey(), e.getValue()));
		}
		for (Snapshot d : due) writeSnapshot(d);
		if (!due.isEmpty() && now - sinceTrim > 30_000) {
			sinceTrim = now;
			trim();
		}
	}

	private void write(String name, byte[] b) {
		if (!writing) return;
		try {
			Files.createDirectories(dir);
			Path tmp = dir.resolve(name + ".tmp");
			Files.write(tmp, b);
			try {
				Files.move(tmp, dir.resolve(name), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (java.nio.file.AtomicMoveNotSupportedException e) {
				Files.move(tmp, dir.resolve(name), StandardCopyOption.REPLACE_EXISTING);
			}
			written.incrementAndGet();
			filesWritten.incrementAndGet();
		} catch (IOException | RuntimeException e) {
			writing = false;
			say.accept("[DhGround] true heights on disk: could not write " + name + " (" + e + "); kept in memory only from now on");
		}
	}

	/** The files over maxBytes, the least lately used first, deleted (to 90% of it); regions in memory with changes kept. */
	void trim() {
		if (!Files.isDirectory(dir)) return;
		try (var s = Files.list(dir)) {
			List<Path> files = new ArrayList<>(s.filter(p -> p.getFileName().toString().endsWith(".bin")).toList());
			long total = 0;
			Map<Path, long[]> info = new HashMap<>();
			for (Path p : files) {
				long[] v = {Files.size(p), Files.getLastModifiedTime(p).toMillis()};
				info.put(p, v);
				total += v[0];
			}
			if (total <= maxBytes) return;
			files.sort((a, b) -> Long.compare(info.get(a)[1], info.get(b)[1]));
			for (Path p : files) {
				if (total <= maxBytes * 0.9) break;
				String n = p.getFileName().toString();
				synchronized (this) {
					Region r = regions.get(n);
					if (r != null && r.dirty != 0) continue;
					regions.remove(n);
				}
				Files.deleteIfExists(p);
				total -= info.get(p)[0];
			}
		} catch (IOException | RuntimeException e) {
			// (trimming again later)
		}
	}

	/** Everything changed written now (the server stopping; 5 s at most), and the worker stopped. */
	public void close() {
		synchronized (this) {
			if (closing) return;
			closing = true;
		}
		try {
			worker.submit(() -> {
				// All earlier loads/evictions/writes are ordered ahead of this final snapshot.
				List<Snapshot> due = new ArrayList<>();
				synchronized (this) {
					for (Map.Entry<String, Region> e : regions.entrySet()) if (e.getValue().dirty != 0) due.add(snapshot(e.getKey(), e.getValue()));
				}
				for (Snapshot d : due) writeSnapshot(d);
				trim();
			}).get(5, java.util.concurrent.TimeUnit.SECONDS);
		} catch (Exception e) {
			say.accept("[DhGround] true heights on disk: not all written on stopping (" + e.getClass().getSimpleName() + "); read again when next seen");
		}
		worker.shutdown();
	}

	/** Tests: waits until the regions asked for are loaded (the worker idle). */
	void settle() throws Exception {
		worker.submit(() -> {
		}).get(5, java.util.concurrent.TimeUnit.SECONDS);
	}

	/** Regions in memory, files read and written so far (the status line). */
	public String status() {
		int n;
		synchronized (this) {
			n = regions.size();
		}
		return String.format(java.util.Locale.ROOT, "%d columns read, %d regions in memory, %d files read, %d written, %d stale", read.get(), n, filesRead.get(), filesWritten.get(), stale.get());
	}
}
