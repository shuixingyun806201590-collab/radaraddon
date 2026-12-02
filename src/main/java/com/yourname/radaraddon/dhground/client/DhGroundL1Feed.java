package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.DhGroundTile;
import com.yourname.radaraddon.dhground.DhGroundTruthApply;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;

/**
 * FM2-1b, L1 wired in (0.1.6.9, meshDhData): the mesh's sample columns past the loaded chunks read from Distant Horizons' own
 * data (DhGroundDhTerrain.surface: DH's runs through the same surface rule as the loaded world's) and offered to
 * DhGroundMeshTruth as L1 columns, which lays them into the tiles exactly as the server's true columns (L0, which win over
 * these). Read on a worker thread of its own (the call blocks on DH's disk), a pass at a time about where the camera was:
 * tier by tier from the finest, each tier's corners and cell middles out to its ring. A column found is offered again after
 * AGAIN_NS (a tile that came later takes it then; one unchanged changes nothing), one not found tried again after MISSED_NS
 * (DH fills in as it generates). Nothing is generated for these reads. Top-level (project rule).
 */
public final class DhGroundL1Feed {
	/**
	 * Whether DH's data goes into the mesh now: meshDhData. On a server (user 12-02) only near the camera ({@link #reach}):
	 * DH there has what this client saw close up (a levelled hill is level), while far off its data is patchy and coarse
	 * (grey patches over the sea when it was used everywhere). Render / client thread.
	 */
	public static boolean dhDataNow() {
		return DhGroundConfig.meshDhData() && (reach() != 0);
	}

	/** Blocks each way from the camera within which DH's columns are read: -1 everywhere (single player, or meshDhDataOnServers). */
	public static int reach() {
		var mc = net.minecraft.client.Minecraft.getInstance();
		if (mc.hasSingleplayerServer() || DhGroundConfig.meshDhDataOnServers()) return -1;
		return DhGroundConfig.meshDhDataServerReach();
	}

	/** The macro layer from DH: only where DH's data is read everywhere. */
	public static boolean macroNow() {
		return dhDataNow() && reach() < 0;
	}

	/** This pass's reach (set on the render thread at tick, read by the worker): -1 everywhere. */
	private static volatile int passReach = -1;

	private DhGroundL1Feed() {
	}

	/** A pass at the most: this long on the worker, this many columns read. */
	static final long PASS_NS = 250_000_000L, EVERY_NS = 1_000_000_000L, AGAIN_NS = 300_000_000_000L, MISSED_NS = 30_000_000_000L;
	/** The mesh's backlog of columns past which no pass is started and a running one stops (the server's true columns first). */
	static final int HOLD_AT = 4096;
	static final int PASS_COLUMNS = 1024, KEPT_MOST = 600_000, REACH_MOST = 4608;
	/** Tiers read (cells of 8 to 256 blocks: out to about what Distant Horizons holds). */
	static final int TOP_TIER = 5;
	private static volatile boolean busy, paused;
	private static volatile int epoch;
	private static volatile int pauseSerial;
	private static final Object PUBLISH_GATE = new Object();
	private static volatile long readRetryAt, limitedUntil;
	private static final boolean RECOVERY = !Boolean.getBoolean("radar.farmesh.opt.noDhReadRecovery");
	private static long recoveryPasses, rejectedPasses;
	static volatile long slowReads, readMostNs, abandoned;
	static volatile long pressureSkips, limitedPasses;
	private static final boolean ADAPTIVE = !Boolean.getBoolean("radar.farmesh.opt.noAdaptiveDhRead");
	private static long lastPass;
	private static java.util.concurrent.ExecutorService worker;
	/** Worker thread only: a column (x, z packed) to when it was last read (found: the time; not found: minus the time). */
	private static final Long2LongOpenHashMap SEEN = new Long2LongOpenHashMap();
	private static int seenWorld, seenEpoch = -1;
	static volatile long read, found, offered, refused, passes, passNanos, passMost;
	private static boolean said;

	/** Client tick (meshTruthHeights and meshDhData on, the mesh drawn): a pass started when none is running. */
	static void tick(String dimension, int world, double camX, double camZ, int loadedBlocks, boolean pressure, boolean macro, boolean limited) {
		passReach = reach();
		if (pressure) { suspend(); pressureSkips++; return; }
		paused = false;
		if (busy || !DhGroundDhTerrain.available() || DhGroundMeshTruth.backlog() > HOLD_AT) return;
		long now = System.nanoTime();
		boolean recovering = RECOVERY && limitedUntil != 0 && now - limitedUntil < 0;
		final boolean budgeted = ADAPTIVE && (limited || recovering);
		if ((lastPass != 0 && now - lastPass < DhGroundUploadPacer.dhInterval(budgeted)) || (readRetryAt != 0 && now - readRetryAt < 0)) return;
		lastPass = now;
		if (worker == null) worker = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
			Thread th = new Thread(r, "radaraddon-far-mesh-dh-data");
			th.setDaemon(true);
			th.setPriority(Thread.MIN_PRIORITY);
			return th;
		});
		int cx = (int) Math.floor(camX), cz = (int) Math.floor(camZ), cells = DhGroundConfig.meshCells();
		int ticket = epoch, serial = pauseSerial;
		busy = true;
		try {
		worker.execute(() -> {
			long t0 = System.nanoTime();
			try {
				if (budgeted) limitedPasses++;
				pass(dimension, world, cx, cz, loadedBlocks, cells, t0, ticket, macro && !budgeted, budgeted, serial);
			} catch (Throwable e) {
				if (!said) {
					said = true;
					RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: Distant Horizons' data could not be read for the mesh ({}); said once", e.toString());
				}
			} finally {
				long d = System.nanoTime() - t0;
				passes++;
				passNanos += d;
				passMost = Math.max(passMost, d);
				busy = false;
			}
		});
		if (recovering && budgeted) recoveryPasses++;
		} catch (RuntimeException failure) {
			busy = false;
			rejectedPasses++;
			lastPass = now;
			if (rejectedPasses == 1) RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: DH read worker rejected a pass", failure);
		}
	}

	private static void pass(String dimension, int world, int cx, int cz, int loadedBlocks, int cells, long t0, int ticket, boolean macro, boolean limited, int serial) {
		long budget = DhGroundUploadPacer.dhBudget(limited);
		int columns = DhGroundUploadPacer.dhColumns(limited);
		if (cancelled(ticket, serial)) return;
		if (ticket != seenEpoch || world != seenWorld || SEEN.size() > KEPT_MOST) {
			SEEN.clear();
			seenWorld = world;
			seenEpoch = ticket;
		}
		Object level = DhGroundDhTerrain.level(dimension);
		if (level == null) return;
		Object cache = DhGroundDhTerrain.cache();
		int did = 0;
		try {
			if (macro && passReach < 0 && DhGroundMacroLod.ENABLED) {
				DhGroundMacroLod.Probe probe;
				synchronized (PUBLISH_GATE) {
					probe = cancelled(ticket, serial) ? null : DhGroundMacroLod.next(ticket,cx,cz,System.nanoTime());
				}
				if (probe != null) {
					long at=System.nanoTime();
					int[] surface=DhGroundDhTerrain.surface(level,probe.x(),probe.z(),cache);
					long elapsed=System.nanoTime()-at;
					synchronized(PUBLISH_GATE) {
						if(!cancelled(ticket, serial)) DhGroundMacroLod.accept(ticket,probe,surface);
					}
					did++;
					if(elapsed>=25_000_000L) {
						slowReads++;readMostNs=Math.max(readMostNs,elapsed);
						retry(ticket, serial, elapsed);
						return;
					}
				}
			}
			for (int t = 0; t <= Math.min(TOP_TIER, DhGroundTile.TIERS - 1); t++) {
				// (the tier's ring is cells of its cells each way (DhGroundRings), two more for the tiles' outer corners; not past
				// what Distant Horizons can hold)
				int cell = DhGroundTile.cell(t), half = cell / 2, reach = Math.min((cells + 2) * cell, REACH_MOST);
				int bx = Math.floorDiv(cx, half) * half, bz = Math.floorDiv(cz, half) * half, shells = reach / half;
				// (corners at the multiples of the cell, middles half a cell off both ways: every half cell, the mixed ones left
				// out; shell by shell outward from the camera, so what is near comes first when a pass is cut short)
				for (int d = 0; d <= shells; d++) {
					for (int i = -d; i <= d; i++) {
						boolean edge = i == -d || i == d;
						for (int j = -d; j <= d; j += edge || d == 0 ? 1 : 2 * d) {
							if (cancelled(ticket, serial) || System.nanoTime() - t0 > budget) return;
							int x = bx + i * half, z = bz + j * half;
							if ((Math.floorMod(x, cell) == 0) != (Math.floorMod(z, cell) == 0)) continue;
							// (on a server: only near the camera, where DH has what was seen close up; user 12-02)
							int lim = passReach;
							if (lim > 0 && (Math.abs(x - cx) > lim || Math.abs(z - cz) > lim)) continue;
							// (inside the loaded chunks the server's true columns come: L0, better than these)
							if (Math.abs(x - cx) < loadedBlocks && Math.abs(z - cz) < loadedBlocks) continue;
							long key = (long) x << 32 | z & 0xFFFFFFFFL, now = System.nanoTime();
							long seen = SEEN.get(key);
							if ((seen != 0 || SEEN.containsKey(key)) && (seen > 0 ? now - seen < AGAIN_NS : now + seen < MISSED_NS)) continue;
							long readAt = System.nanoTime();
							int[] s = DhGroundDhTerrain.surface(level, x, z, cache);
							long readNs = System.nanoTime() - readAt;
							readMostNs = Math.max(readMostNs, readNs);
							if (readNs >= 25_000_000L) {
								slowReads++;
								retry(ticket, serial, readNs);
							}
							read++;
							did++;
							if (cancelled(ticket, serial)) { abandoned++; return; }
							if (s == null) SEEN.put(key, -now);
							else {
								found++;
								if (!publish(ticket, serial, world, x, z, s)) {
									// (the mesh has enough waiting: the rest the next pass)
									refused++;
									return;
								}
								offered++;
								SEEN.put(key, now);
							}
							if (readNs >= 25_000_000L || did >= columns || System.nanoTime() - t0 > budget || DhGroundMeshTruth.backlog() > HOLD_AT) return;
						}
					}
				}
			}
		} finally {
			DhGroundDhTerrain.clear(cache);
		}
	}

	// Only a nonblocking queue offer is under this gate. Never acquire it
	// across a DH read, so world exit and render thread cannot wait on disk.
	private static boolean publish(int ticket, int serial, int world, int x, int z, int[] surface) {
		var column = DhGroundL1.column(x, z, surface);
		synchronized (PUBLISH_GATE) {
			if (cancelled(ticket, serial)) { abandoned++; return false; }
			return DhGroundMeshTruth.offer(world, column);
		}
	}

	private static boolean cancelled(int ticket, int serial) {
		return paused || ticket != epoch || serial != pauseSerial;
	}

	static void suspend() {
		if (!paused) {
			synchronized (PUBLISH_GATE) {
				pauseSerial++;
				paused = true;
			}
		}
	}
	private static void retry(int ticket, int serial, long elapsed) {
		synchronized (PUBLISH_GATE) {
			if (!cancelled(ticket, serial)) {
				long now = System.nanoTime();
				readRetryAt = now + Math.min(3_000_000_000L, Math.max(250_000_000L, 8 * elapsed));
				// Permit a reduced pass after backoff, before normal throughput resumes.
				if (RECOVERY) limitedUntil = readRetryAt + 3_000_000_000L;
			}
		}
	}

	/** Invalidate publication BEFORE the caller clears the truth queue. */
	static void forget() {
		synchronized (PUBLISH_GATE) {
			epoch++;
			pauseSerial++;
			paused = true;
			readRetryAt = limitedUntil = 0;
			DhGroundMacroLod.forgetData();
		}
		lastPass = 0;
		recoveryPasses = rejectedPasses = 0;
	}

	static String status() {
		return String.format(java.util.Locale.ROOT, "Distant Horizons' data (L1): %s; columns read %d, found %d, offered %d, passes %d (%.0f ms each, %.0f ms at most), stopped/refused %d, read errors %d, pressure skips %d, slow reads %d, max read %.1f ms, abandoned %d, limited passes %d, recovery passes %d, rejected passes %d",
			!dhDataNow() ? "off (meshDhData, or a server reach of 0)" : reach() > 0 ? "on a server within " + reach() + " blocks (meshDhDataServerReach)" : DhGroundDhTerrain.available() ? "on" : "not there", read, found, offered, passes, passes == 0 ? 0 : passNanos / 1e6 / passes, passMost / 1e6, refused, DhGroundDhTerrain.surfaceErrors, pressureSkips, slowReads, readMostNs / 1e6, abandoned, limitedPasses, recoveryPasses, rejectedPasses);
	}
}
