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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * FAR-MESH disk cache D (Fable 11-24): tiles made once kept on disk, that a world come back to has its far ground at once.
 * Files a region (REGION x REGION tiles of a tier, coloured or not) under `dir`; each file headed by `stamp` (the seed, the
 * generator, the biome numbers, the rules' code and the settings that change a tile: a file of another stamp is not read and
 * is written over). Read by the tile threads (a few regions kept in memory); written by one thread of its own, a file at a time
 * to a .tmp and then moved over the old (no half file after a crash), a while after its last new tile. Over `maxBytes` the
 * files least lately used go. Any failure to write: writing stops, said once, the game goes on without it. Observations
 * are not kept. A predicted wonder tile may carry a 32x32 RGB overlay (at most 4096 bytes before region compression).
 * No game types (tested offline).
 */
public final class DhGroundDiskCache {
	public static final int REGION = 32, MAGIC = 0x464D4443, VERSION = 3;
	/** Regions kept in memory at most. */
	static final int REGIONS_KEPT = 48;
	/** A dirty region written this long after its last new tile (ms), or at once when it leaves memory or on close. */
	static final long WRITE_AFTER_MS = 4000;

	private final Path dir;
	private final long stamp, maxBytes;
	private final Consumer<String> say;
	private final java.util.function.BooleanSupplier current;
	private final String temporary = "." + java.util.UUID.randomUUID() + ".tmp";
	private final java.util.concurrent.ScheduledExecutorService writer;
	private volatile boolean writing = true;
	/** Region name -> its tiles (local index -> encoded tile), access ordered. */
	private final LinkedHashMap<String, Map<Integer, byte[]>> regions = new LinkedHashMap<>(64, 0.75f, true);
	/** Regions with tiles not yet on disk -> when the last came (ms). */
	private final HashMap<String, Long> dirty = new HashMap<>();
	public final java.util.concurrent.atomic.AtomicLong hits = new java.util.concurrent.atomic.AtomicLong(), misses = new java.util.concurrent.atomic.AtomicLong(),
		written = new java.util.concurrent.atomic.AtomicLong(), filesWritten = new java.util.concurrent.atomic.AtomicLong(), dropped = new java.util.concurrent.atomic.AtomicLong(),
		stale = new java.util.concurrent.atomic.AtomicLong();
	private long sinceTrim;

	public DhGroundDiskCache(Path dir, long stamp, long maxBytes, Consumer<String> say) {
		this(dir, stamp, maxBytes, say, () -> true);
	}

	/** The captured terrain epoch is checked at reads, admission, and immediately before a physical write/rename. */
	public DhGroundDiskCache(Path dir, long stamp, long maxBytes, Consumer<String> say, java.util.function.BooleanSupplier current) {
		this.dir = dir;
		this.stamp = stamp;
		this.maxBytes = maxBytes;
		this.say = say;
		this.current = current;
		this.writer = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
			Thread t = new Thread(r, "radaraddon-dh-ground-disk");
			t.setDaemon(true);
			return t;
		});
		writer.scheduleWithFixedDelay(this::writeDue, 1000, 1000, java.util.concurrent.TimeUnit.MILLISECONDS);
	}

	static String region(long key, boolean colours) {
		int tier = DhGroundTile.keyTier(key);
		return (colours ? "c" : "p") + tier + "." + Math.floorDiv(DhGroundTile.keyX(key), REGION) + "." + Math.floorDiv(DhGroundTile.keyZ(key), REGION) + ".bin";
	}

	static int local(long key) {
		return Math.floorMod(DhGroundTile.keyX(key), REGION) * REGION + Math.floorMod(DhGroundTile.keyZ(key), REGION);
	}

	/** Tile `key` from disk, or null. */
	public DhGroundTile get(long key, boolean colours) {
		if (!current.getAsBoolean()) return null;
		byte[] b;
		synchronized (this) {
			b = load(region(key, colours)).get(local(key));
		}
		if (b == null) {
			misses.incrementAndGet();
			return null;
		}
		try {
			DhGroundTile t = decode(b);
			if (t.key() != key || (t.colours != null) != colours) throw new IOException("wrong tile");
			hits.incrementAndGet();
			return current.getAsBoolean() ? t : null;
		} catch (IOException | RuntimeException e) {
			misses.incrementAndGet();
			return null;
		}
	}

	/** Keeps tile t (written a while later by the writer). */
	public void put(DhGroundTile t, boolean colours) {
		putGenerated(t, colours, null);
	}

	/** The maker alone supplies the optional predicted caps. Observed truth is never persisted here. */
	void putGenerated(DhGroundTile t, boolean colours, int[] caps) {
		if (!writing || !current.getAsBoolean() || t == null || (t.colours != null) != colours) return;
		byte[] b;
		try {
			b = encode(t, caps);
		} catch (IOException e) {
			return;
		}
		String name = region(t.key(), colours);
		synchronized (this) {
			if (!writing || !current.getAsBoolean()) return;
			Map<Integer, byte[]> region = load(name);
			if (!writing || !current.getAsBoolean()) return;
			region.put(local(t.key()), b);
			dirty.put(name, System.currentTimeMillis());
		}
	}

	/** Region `name`'s tiles, read from disk the first time (none if no file, a bad one or another stamp). Under the lock. */
	private Map<Integer, byte[]> load(String name) {
		if (!current.getAsBoolean()) return new HashMap<>();
		Map<Integer, byte[]> r = regions.get(name);
		if (r != null) return r;
		r = new HashMap<>();
		Path f = dir.resolve(name);
		if (Files.isRegularFile(f)) {
			try (DataInputStream in = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(Files.readAllBytes(f))))) {
				if (in.readInt() != MAGIC || in.readInt() != VERSION || in.readLong() != stamp) {
					// (Fable 11-24: a file of another stamp gone at once, not left holding room)
					stale.incrementAndGet();
					in.close();
					Files.deleteIfExists(f);
				}
				else {
					int n = in.readInt();
					if (n < 0 || n > REGION * REGION) throw new IOException("count " + n);
					for (int i = 0; i < n; i++) {
						int at = in.readUnsignedShort(), len = in.readInt();
						if (at >= REGION * REGION || len < 0 || len > 1 << 20) throw new IOException("entry");
						byte[] b = new byte[len];
						in.readFully(b);
						r.put(at, b);
					}
				}
				try {
					Files.setLastModifiedTime(f, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis()));
				} catch (IOException ignored) {
					// (least lately used only: no matter)
				}
			} catch (IOException | RuntimeException e) {
				r.clear();
				stale.incrementAndGet();
				try {
					Files.deleteIfExists(f);
				} catch (IOException ignored) {
					// (written over later)
				}
			}
		}
		regions.put(name, r);
		while (regions.size() > REGIONS_KEPT) {
			String eldest = regions.keySet().iterator().next();
			Map<Integer, byte[]> gone = regions.remove(eldest);
			if (dirty.remove(eldest) != null) {
				Map<Integer, byte[]> copy = new HashMap<>(gone);
				writer.execute(() -> write(eldest, copy));
			}
		}
		return r;
	}

	/** Every second on the writer: regions quiet for WRITE_AFTER_MS written; now and then the files trimmed to maxBytes. */
	private void writeDue() {
		long now = System.currentTimeMillis();
		List<Object[]> due = new ArrayList<>();
		synchronized (this) {
			for (var it = dirty.entrySet().iterator(); it.hasNext();) {
				var e = it.next();
				if (now - e.getValue() < WRITE_AFTER_MS) continue;
				Map<Integer, byte[]> r = regions.get(e.getKey());
				if (r != null) due.add(new Object[] {e.getKey(), new HashMap<>(r)});
				it.remove();
			}
		}
		for (Object[] d : due) {
			@SuppressWarnings("unchecked")
			Map<Integer, byte[]> r = (Map<Integer, byte[]>) d[1];
			write((String) d[0], r);
		}
		if (!due.isEmpty() && now - sinceTrim > 30_000) {
			sinceTrim = now;
			trim();
		}
	}

	private void write(String name, Map<Integer, byte[]> tiles) {
		if (!writing || !current.getAsBoolean()) return;
		try {
			Files.createDirectories(dir);
			ByteArrayOutputStream bytes = new ByteArrayOutputStream();
			try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes))) {
				out.writeInt(MAGIC);
				out.writeInt(VERSION);
				out.writeLong(stamp);
				out.writeInt(tiles.size());
				for (Map.Entry<Integer, byte[]> e : tiles.entrySet()) {
					out.writeShort(e.getKey());
					out.writeInt(e.getValue().length);
					out.write(e.getValue());
				}
			}
			if (!writing || !current.getAsBoolean()) return;
			Path tmp = dir.resolve(name + temporary);
			Files.write(tmp, bytes.toByteArray());
			if (!writing || !current.getAsBoolean()) { Files.deleteIfExists(tmp); return; }
			try {
				Files.move(tmp, dir.resolve(name), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (java.nio.file.AtomicMoveNotSupportedException e) {
				Files.move(tmp, dir.resolve(name), StandardCopyOption.REPLACE_EXISTING);
			}
			written.addAndGet(tiles.size());
			filesWritten.incrementAndGet();
		} catch (IOException | RuntimeException e) {
			writing = false;
			dropped.addAndGet(tiles.size());
			say.accept("[DhGround] far ground disk cache: could not write " + name + " (" + e + "); kept in memory only from now on");
		}
	}

	/** The files over maxBytes, the least lately used first, deleted (to 90% of it). */
	void trim() {
		if (!writing || !current.getAsBoolean()) return;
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
			Set<String> inMemory;
			synchronized (this) {
				inMemory = new HashSet<>(dirty.keySet());
			}
			for (Path p : files) {
				if (!writing || !current.getAsBoolean()) return;
				if (total <= maxBytes * 0.9) break;
				if (inMemory.contains(p.getFileName().toString())) continue;
				Files.deleteIfExists(p);
				total -= info.get(p)[0];
				synchronized (this) {
					regions.remove(p.getFileName().toString());
				}
			}
		} catch (IOException | RuntimeException e) {
			// (trimming again later)
		}
	}

	/** Everything not yet on disk written now (the server stopping), and the writer stopped. */
	public void close() {
		List<Object[]> due = new ArrayList<>();
		synchronized (this) {
			for (String name : dirty.keySet()) {
				Map<Integer, byte[]> r = regions.get(name);
				if (r != null) due.add(new Object[] {name, new HashMap<>(r)});
			}
			dirty.clear();
		}
		try {
			writer.submit(() -> {
				for (Object[] d : due) {
					@SuppressWarnings("unchecked")
					Map<Integer, byte[]> r = (Map<Integer, byte[]>) d[1];
					write((String) d[0], r);
				}
				trim();
			}).get(5, java.util.concurrent.TimeUnit.SECONDS);
		} catch (Exception e) {
			// (Fable 11-24: a server stopping waits 5 s at most; what is left is made again next time)
			say.accept("[DhGround] far ground disk cache: not all written on stopping (" + e.getClass().getSimpleName() + "); the rest is worked out again next time");
		}
		writer.shutdown();
		writing = false;
	}

	/** Obsolete world's pending predictions are discarded without blocking the server tick on disk work. */
	public void invalidate() {
		writing = false;
		synchronized (this) { dirty.clear(); regions.clear(); }
		writer.shutdownNow();
	}

	static byte[] encode(DhGroundTile t) throws IOException {
		return encode(t, null);
	}

	static byte[] encode(DhGroundTile t, int[] caps) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream(512);
		DataOutputStream out = new DataOutputStream(bytes);
		out.writeByte(t.tier);
		out.writeInt(t.tx);
		out.writeInt(t.tz);
		out.writeShort(t.sea);
		out.writeShort(t.floor);
		for (short h : t.heights) out.writeShort(h);
		for (short k : t.biomes) out.writeShort(k);
		out.writeShort(DhGroundColours.layout(t));
		if (t.colours != null) {
			for (short k : t.palette) out.writeShort(k);
			out.write(t.colours);
		}
		// (11-25, corner sampling: none, or the corners' heights)
		out.writeBoolean(t.corners != null);
		if (t.corners != null) for (short h : t.corners) out.writeShort(h);
		// (FM2-1b adaptive cells: none, or the fine samples)
		out.writeBoolean(t.fine != null);
		if (t.fine != null) DhGroundFine.write(out, t);
		DhGroundWater.write(out, t);
		// Pre-V9 wonder overlays use this fixed bounded suffix.
		if (caps != null) for (int rgb : caps) out.writeInt(rgb);
		return bytes.toByteArray();
	}

	static DhGroundTile decode(byte[] b) throws IOException {
		DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
		int tier = in.readUnsignedByte(), tx = in.readInt(), tz = in.readInt();
		short sea = in.readShort(), floor = in.readShort();
		short[] heights = new short[DhGroundTile.LATTICE * DhGroundTile.LATTICE], biomes = new short[DhGroundTile.N * DhGroundTile.N];
		for (int i = 0; i < heights.length; i++) heights[i] = in.readShort();
		for (int i = 0; i < biomes.length; i++) biomes[i] = in.readShort();
		int layout = in.readUnsignedShort(), p = DhGroundColours.paletteSize(layout);
		short[] palette = null;
		byte[] colours = null;
		if (p >= 0) {
			if (p > DhGroundColours.PALETTE) throw new IOException("palette " + p);
			palette = new short[p];
			for (int i = 0; i < p; i++) palette[i] = in.readShort();
			colours = new byte[DhGroundColours.bytes(layout)];
			in.readFully(colours);
		}
		short[] corners = null;
		if (in.readBoolean()) {
			corners = new short[DhGroundTile.CORNERS * DhGroundTile.CORNERS];
			for (int i = 0; i < corners.length; i++) corners[i] = in.readShort();
		}
		DhGroundTile t = new DhGroundTile(tier, tx, tz, sea, floor, heights, biomes, palette, colours, null, corners);
		boolean fine = in.readBoolean();
		if (fine && corners == null) throw new IOException("fine samples without corners");
		if (fine) t = t.withFine(DhGroundFine.read(in, t));
		t = DhGroundWater.read(in, t);
		if (in.available() == 0) return t;
		if (colours == null || in.available() != DhGroundColours.SAMPLES * Integer.BYTES) throw new IOException("wonder colours");
		int[] caps = new int[DhGroundColours.SAMPLES];
		for (int i = 0; i < caps.length; i++) {
			int rgb = in.readInt();
			if (rgb != 0 && (rgb & 0xff000000) != DhGroundTile.TRUTH_RGB) throw new IOException("wonder RGB");
			caps[i] = rgb;
		}
		return t.withTruth(caps);
	}
}

