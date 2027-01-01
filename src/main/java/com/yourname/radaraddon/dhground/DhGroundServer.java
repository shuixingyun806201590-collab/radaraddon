package com.yourname.radaraddon.dhground;

import com.yourname.radaraddon.RadarAddonMod;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import com.yourname.radaraddon.world.FlightWorkPressure;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

/**
 * PL-024 B, the server's part: rough ground for clients that ask for it.
 * <p>
 * A client that flies fast with Distant Horizons installed asks for the tiles ahead of it that it has nothing for
 * ({@link DhGroundAskPacket}). The server works each out once from the world generator ({@link DhGroundMaker}; no chunk
 * is made or loaded, on threads of its own) and sends heights and biomes back; the client has Distant Horizons draw
 * them. The server knows nothing of Distant Horizons and needs none installed.
 * <p>
 * What a client may cost: `tilesPerSecond` tiles a player, only within `rangeBlocks` of where the player is, never more
 * than WAITING tiles in the making for all together. What is over that is not answered; the client asks again later.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DhGroundServer {
	/** Tiles in the making for one player, and for all, at the most. */
	private static final int WAITING_EACH = 640, WAITING = 1920;
	private static final Map<ServerPlayer, DhGroundAsker> ASKERS = new HashMap<>();
	private static final Map<ResourceKey<Level>, DhGroundWorld> WORLDS = new HashMap<>();
	/** Read-only server-thread query. Never request a tile or touch the lazy disk-backed store. */
    /** Small, loaded-only truth patch after construction or retirement. */
    public static void missionPatch(ServerLevel level, int cx, int cz) {
        DhGroundWorld world = WORLDS.get(level.dimension());
        if (world == null) return;
        long tick = level.getGameTime();
        int step = DhGroundTruthDisk.LATTICE;
        for (int i=0; i<2; i++) for (int dx=-1; dx<=1; dx++) for (int dz=-1; dz<=1; dz++) {
            int x = (Math.floorDiv(cx,step)+dx)*step+i*step/2;
            int z = (Math.floorDiv(cz,step)+dz)*step+i*step/2;
            var chunk = level.getChunkSource().getChunkNow(x>>4,z>>4);
            if (chunk == null) continue;
            int[] c = DhGroundTruthHeights.read(level, chunk, x, z);
            if (c == null) continue;
            long k = DhGroundTruthHeights.key(x, z);
            world.heights.put(k, new DhGroundTruthHeights.Kept(c[0], c[1], c[2], tick));
            for (var e : ASKERS.entrySet()) if (e.getKey().level()==level && e.getValue().terrainWorld==world
                    && e.getValue().columnsToSend.size()<8192) e.getValue().columnsToSend.add(k);
        }
    }

	public static int cachedSurface(ServerLevel level, int x, int z) {
		var world = WORLDS.get(level.dimension());
		if (world == null || world.maker == null || !world.maker.current(level)) return Integer.MIN_VALUE;
		// True samples are on the lattice corners of the 4-block cells.
		var actual = world.heights.columns.get(DhGroundTruthHeights.key(x & ~3, z & ~3));
		if (actual != null) {
			int y = Math.max(actual.ground(), actual.water());
			if (y != Integer.MIN_VALUE) return y + 1;
		}
		for (int tier = 0; tier <= 2; tier++) {
			int size = DhGroundTile.size(tier);
			long key = DhGroundTile.key(tier, Math.floorDiv(x, size), Math.floorDiv(z, size));
			var pending = world.coloured.get(key);
			if (pending == null) pending = world.tiles.get(key);
			if (pending == null || !pending.isDone() || pending.isCompletedExceptionally()) continue;
			var tile = pending.getNow(null);
			if (tile == null) continue;
			double fx = (double) Math.floorMod(x, size) / tile.cell();
			double fz = (double) Math.floorMod(z, size) / tile.cell();
			double y = DhGroundFineSurface.surface(tile, fx, fz);
			if (Double.isFinite(y)) return (int) Math.round(y);
		}
		return Integer.MIN_VALUE;
	}

	private static final AtomicInteger waiting = new AtomicInteger();
	/** The tile threads' own CPU time on the tiles made (Fable 11-24: the per-tile cost apart from a busy machine's wall time). */
	private static final AtomicLong cpuNanos = new AtomicLong();
	private static final java.lang.management.ThreadMXBean CPU = java.lang.management.ManagementFactory.getThreadMXBean();
	private static final AtomicLong made = new AtomicLong(), nanos = new AtomicLong(), failed = new AtomicLong(), empty = new AtomicLong();
	/** Known already when asked (or when a tile thread came to it): counted on the server thread and the tile threads. */
	private static final AtomicLong known = new AtomicLong();
	private static long sent, overBudget, outOfRange, outOfRangeRiding, noGround, tick;
	/**
	 * Tiles asked for and let go without being worked out while still asked: since DhGroundQueue none is dropped for waiting
	 * (it is taken off when the client no longer wants it); only those dropped for want of room in a queue (past
	 * DhGroundQueue.MOST, the worst ranked) count. Read from the client thread by the self-check.
	 */
	private static final AtomicLong droppedUnmade = new AtomicLong();

	/** Tiles dropped without being worked out while still asked, so far (the self-check's "dropped as kept too long"; DhGroundQueue: for want of room only). */
	public static long staleDropped() {
		return droppedUnmade.get();
	}
	/** DH-B2-P0: worked out, sent, not answered (over the allowance or out of range), a second over the last ten. */
	private static final DhGroundRate RATE = new DhGroundRate(3);
	private static volatile ExecutorService pool;
	/**
	 * Fable 11-24: as many tiles worked out at once as the pool has threads, fewer while the server's ticks run long: the
	 * tick thread holds back half the permits over 45 ms an average tick and gives them back under 35.
	 */
	private static volatile java.util.concurrent.Semaphore gate;
	private static int poolThreads, heldBack;
	private static final boolean VS_PRIORITY = !Boolean.getBoolean("radar.farmesh.opt.noVsPriority");
	// A/B only: restore the frozen V4e.1 permit cadence without reverting visual geometry.
	private static final boolean LEGACY_PERMIT_GOVERNOR = Boolean.getBoolean("radar.farmesh.opt.legacyPermitGovernor");
	private static long vsPriorityUntil, vsPrefetchSkipped, vsPriorityTicks, prefetchRaces;
	private static int vsPendingPeak, vsUrgentPeak;
	private static boolean saidFailed;

	// One bounded catalogue per published guide. Its immutable arrays are shared across logins.
	private static DhGroundLandscapePacket catalogue;
	private static long catalogueId;

	@SubscribeEvent
	public static void landscape(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) {
		if (!(e.getEntity() instanceof ServerPlayer player)) return;
		var server = player.serverLevel().getServer();
		var snapshot = com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot.capture(server, server.overworld().getSeed());
		if (snapshot == null || snapshot.guide() == null || !snapshot.guide().v9()) return;
		var guide = snapshot.guide();
		if (catalogue == null || catalogueId != guide.id) {
			long identity = (snapshot.guideFingerprint() << 32) ^ snapshot.baseTerrainFingerprint()
					^ server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize().toString().hashCode();
			catalogue = new DhGroundLandscapePacket(identity == 0 ? 1 : identity,
					guide.trunks().bridges().toArray(com.yourname.radaraddon.worldgen.continent.TrunkBridgeSpan[]::new),
					com.yourname.radaraddon.worldgen.continent.WonderLandmark.all(guide));
			catalogueId = guide.id;
		}
		DhGroundNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), catalogue);
	}

	private DhGroundServer() {
	}

	/** Server thread: a client asks for these tiles of the world its player is in. */
	public static void asked(ServerPlayer player, long[] tiles) {
		asked(player, tiles, false, false);
	}

	/** `colours`: with colour codes (the mesh asks so; the boxes do not, and are not to wait for them). */
	public static void asked(ServerPlayer player, long[] tiles, boolean colours) {
		asked(player, tiles, colours, false);
	}

	/** v4: with the mesh client's camera and way (DhGroundAhead, and the order its tiles are worked out in: DhGroundQueue). */
	public static void asked(ServerPlayer player, long[] tiles, boolean colours, DhGroundAskPacket from) {
		if (colours) {
			// (the camera first: the tiles asked now are ranked and their tier's reach learnt by it)
			DhGroundAsker asker = ASKERS.get(player);
			if (asker == null) ASKERS.put(player, asker = new DhGroundAsker());
			asker.camX = from.camX;
			asker.camY = from.camY;
			asker.camZ = from.camZ;
			asker.camWayX = from.wayX;
			asker.camWayZ = from.wayZ;
			asker.camAt = System.nanoTime();
		}
		asked(player, tiles, colours, false);
	}

	/**
	 * Asked: what is made already goes back at once; what is being made goes to it when done; the rest waits in its queue
	 * (DhGroundQueue), worked out best first by the tile threads within its allowance ({@link #feed}). `again` is not used
	 * any more (the line of tiles kept for later is gone) and kept for the callers' sake.
	 */
	private static void asked(ServerPlayer player, long[] tiles, boolean colours, boolean again) {
		if (!DhGroundConfig.server() || !(player.level() instanceof ServerLevel level)) return;
		DhGroundMeshMath.curved = DhGroundConfig.meshCornerCurve();
		if (!migrated) {
			migrated = true;
			String m = DhGroundConfig.migrate();
			if (!m.isEmpty()) RadarAddonMod.LOGGER.info("[DhGround] config brought up to its new defaults:{}", m);
		}
		DhGroundWorld world = WORLDS.get(level.dimension());
		if (com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot.capture(level.getServer(), level.getSeed()) == null) return;
		if (world != null && world.maker != null && !world.maker.current(level)) {
			if (world.disk != null) world.disk.invalidate();
			WORLDS.remove(level.dimension());
			world = null;
		}
		if (world == null) {
			WORLDS.put(level.dimension(), world = new DhGroundWorld(level.dimension().location().hashCode(), DhGroundMaker.of(level)));
			if (world.maker != null) world.disk = disk(level, world.maker);
			if (world.maker != null && DhGroundConfig.meshTruthHeights()) world.heights.disk = truthDisk(level);
		}
		if (world.maker == null) {
			noGround += tiles.length;
			return;
		}
		DhGroundAsker asker = ASKERS.get(player);
		if (asker == null) ASKERS.put(player, asker = new DhGroundAsker());
		if (asker.world != world.name || asker.terrainWorld != world) {
			asker.ready.clear();
			asker.columnsToSend.clear();
			asker.queue.clear();
			asker.awaiting.clear();
			asker.clearSent();
			asker.world = world.name;
			asker.terrainWorld = world;
		}
		asker.colours = colours;
		java.util.concurrent.ConcurrentHashMap<Long, CompletableFuture<DhGroundTile>> kept = colours ? world.coloured : world.tiles;
		// Where the player is: itself, and the ship that carries it (one that sits in a seat of a ship can be at the ship's
		// own far-off blocks, not where the ship flies).
		// (DH-B2-P0, PL-025 H2c: VsPhysics.entityShip finds the ship by the seat's own block first, then by VS's mounted
		// ship, then by the deck stood on; worldPos is the ship's place in the world. A rider whose own place is in the
		// shipyard is therefore within range by the ship; one counted out of range while riding is counted apart.)
		double x = player.getX(), z = player.getZ(), sx = x, sz = z;
		Vec3 ship = com.yourname.radaraddon.vs2.VsPhysics.worldPos(com.yourname.radaraddon.vs2.VsPhysics.entityShip(player));
		if (ship != null) {
			sx = ship.x;
			sz = ship.z;
		}
		long now = System.nanoTime();
		// (the queue's camera: the mesh client's own (told with this ask, within 2 s), else where the player or its ship is, standing)
		if (colours && asker.camAt != 0 && now - asker.camAt < 2_000_000_000L) asker.queue.camera(asker.camX, asker.camZ, asker.camWayX, asker.camWayZ, now);
		else asker.queue.camera(sx, sz, 0, 0, now);
		// (DH-B2-P2: the far tier reaches farKm ahead; a range set lower in an older file is not to cut it off)
		double range = Math.max(DhGroundConfig.range(), Math.max(DhGroundConfig.tierAhead(DhGroundTile.BLOCK_TIERS - 1), meshReach()) + DhGroundTile.size(DhGroundTile.TIERS - 1) * 2);
		for (int k = 0; k < tiles.length; k++) {
			long key = tiles[k];
			int tier = DhGroundTile.keyTier(key);
			if (tier >= DhGroundTile.TIERS) continue;
			double cx = DhGroundTile.centre(tier, DhGroundTile.keyX(key)), cz = DhGroundTile.centre(tier, DhGroundTile.keyZ(key));
			if (Math.max(Math.abs(cx - x), Math.abs(cz - z)) > range && Math.max(Math.abs(cx - sx), Math.abs(cz - sz)) > range) {
				outOfRange++;
				if (ship != null || player.isPassenger()) outOfRangeRiding++;
				continue;
			}
			CompletableFuture<DhGroundTile> tile = kept.get(key);
			if (tile != null && tile.isDone()) {
				DhGroundTile t = tile.getNow(null);
				if (t != null) {
					asker.ready.add(t);
					known.incrementAndGet();
					continue;
				}
				// (failed last time: once more)
				kept.remove(key, tile);
				tile = null;
			}
			if (tile != null) {
				// (being made, for another or made ahead: to this one too when done, once)
				attach(asker, key, tile, world);
				continue;
			}
			long before = asker.queue.overflow;
			asker.queue.ask(key, now);
			if (asker.queue.overflow != before) {
				overBudget++;
				droppedUnmade.addAndGet(asker.queue.overflow - before);
			}
		}
		allowance(asker);
		wake(world, asker);
	}

	/** Tiles let go a second at the most when over the bound (a batch: no great part of the heap let go at once). */
	private static final int TRIM_BATCH = 1024;
	static long trimmed;

	/**
	 * Server thread, once a second: over TILES_KEPT, up to TRIM_BATCH of the made tiles farthest (the larger axis) from every
	 * asker's camera (or player) let go, down to 7/8 of the bound. (Was: every made tile let go at once whenever the bound was
	 * passed, on a tile thread: some tens of MB of long-lived tiles at a time, and the near ones made again.)
	 */
	private static void trim(java.util.Map<Long, CompletableFuture<DhGroundTile>> kept) {
		int limit = com.yourname.radaraddon.world.BackgroundBudget.LIVE.cacheLimit(DhGroundWorld.TILES_KEPT);
		int over = kept.size() - limit * 7 / 8;
		if (kept.size() <= limit || over <= 0) return;
		List<double[]> at = new ArrayList<>();
		for (Map.Entry<ServerPlayer, DhGroundAsker> e : ASKERS.entrySet()) {
			DhGroundAsker a = e.getValue();
			boolean cam = a.camAt != 0 && System.nanoTime() - a.camAt < 10_000_000_000L;
			at.add(new double[] {cam ? a.camX : e.getKey().getX(), cam ? a.camZ : e.getKey().getZ()});
		}
		DhGroundTrimSelection<CompletableFuture<DhGroundTile>> far = new DhGroundTrimSelection<>(Math.min(over, TRIM_BATCH));
		for (Map.Entry<Long, CompletableFuture<DhGroundTile>> e : kept.entrySet()) {
			CompletableFuture<DhGroundTile> candidate = e.getValue();
			if (!candidate.isDone()) continue;
			long k = e.getKey();
			int t = DhGroundTile.keyTier(k);
			double cx = DhGroundTile.centre(t, DhGroundTile.keyX(k)), cz = DhGroundTile.centre(t, DhGroundTile.keyZ(k)), d = at.isEmpty() ? 0 : Double.MAX_VALUE;
			// (in tile sizes of its own tier: a far coarse tile is as near as a near fine one, as the rings are)
			for (double[] p : at) d = Math.min(d, Math.max(Math.abs(cx - p[0]), Math.abs(cz - p[1])) / DhGroundTile.size(t));
			far.offer(d, k, candidate);
		}
		for (var candidate : far.selected()) {
			// The worker may have replaced a failed future since selection.
			if (kept.remove(candidate.key(), candidate.value())) trimmed++;
		}
	}

	/**
	 * Blocks the mesh client's rings reach: its coarsest tier's ring, cells x meshCells (DhGroundMesh.rings: the first tier whose
	 * ring reaches meshKm), not meshKm itself. (11-24, user status "out of range 136": with 48 cells and 64 km the coarsest ring
	 * reaches 98 km, the range was 64 + 2 x 16 = 97 km: its corner tiles were never answered.)
	 */
	static double meshReach() {
		int cells = DhGroundConfig.meshCells(), top = 0;
		while (top < DhGroundTile.TIERS - 1 && (double) DhGroundTile.cell(top) * cells < DhGroundConfig.meshKm() * 1000.0) top++;
		return Math.max(DhGroundConfig.meshKm() * 1000.0, (double) DhGroundTile.cell(top) * cells);
	}

	/** Tile `key` being made goes to `asker` when done (once, however often it asks meanwhile). */
	private static void attach(DhGroundAsker asker, long key, CompletableFuture<DhGroundTile> tile, DhGroundWorld world) {
		if (!asker.awaiting.add(key)) return;
		asker.waiting.incrementAndGet();
		tile.whenComplete((t, error) -> {
			if (asker.terrainWorld == world) asker.awaiting.remove(key);
			asker.waiting.decrementAndGet();
			if (t != null && asker.terrainWorld == world && world.maker.current()) asker.ready.add(t);
		});
	}

	/** Tiles one tile thread takes from a queue in one go before it goes to the back of the pool's line (fair among players). */
	private static final int TAKES_A_TURN = 8;

	/**
	 * Server tick: each asker's queue rid of what is no longer wanted, its allowance set, its tile threads woken. A thread takes
	 * the best ranked tile when it is free (not when the tile was asked for), works it out, and takes the next.
	 */
	private static void feed(ServerPlayer player, DhGroundAsker asker, long now) {
		if (!(player.level() instanceof ServerLevel level)) return;
		DhGroundWorld world = WORLDS.get(level.dimension());
		asker.queue.tick(now);
		if (world == null || world.maker == null || asker.terrainWorld != world || !world.maker.current(level)) return;
		allowance(asker);
		wake(world, asker);
	}

	private static void allowance(DhGroundAsker asker) {
		// (user 11-24: the mesh's 1200 tiles about a moving player at 60 a second never came near; for the mesh the allowance is at
		// least 50 a second a tile thread (8 threads: 400), the threads' own pace with 3 ms a tile being some 300 a second each)
		asker.queue.perSecond = asker.colours ? Math.max(DhGroundConfig.perSecond(), 50 * DhGroundConfig.threads()) : DhGroundConfig.perSecond();
		asker.queue.first = Math.max(asker.queue.perSecond, DhGroundConfig.laneTiles());
	}

	/**
	 * As many tile threads taking from its queue as the pool has, while it has tiles waiting: at once when asked (not at the
	 * tick's end), and every tick (the allowance refilled). (Container end-to-end bench 11-24, one tile thread: woken only at the
	 * tick's end and leaving after a turn, the thread stood idle four tenths of the time: 49 tiles a second against 110.)
	 */
	private static void wake(DhGroundWorld world, DhGroundAsker asker) {
		if (asker.queue.size() == 0) return;
		ensurePool();
		while (asker.takers.get() < poolThreads && asker.waiting.get() < WAITING_EACH && waiting.get() < WAITING) {
			asker.takers.incrementAndGet();
			ExecutorService p = pool;
			p.execute(() -> takeTurn(p, world, asker));
		}
	}

	/**
	 * On a tile thread: up to TAKES_A_TURN tiles of this asker's queue, best first; all of them taken and more waiting, its next
	 * turn goes straight to the back of the pool's line (another player's turn may come first); else it ends (woken again by the
	 * next ask or tick).
	 */
	private static void takeTurn(ExecutorService p, DhGroundWorld world, DhGroundAsker asker) {
		boolean more = false;
		try {
			int n = 0;
			for (; n < TAKES_A_TURN; n++) {
				if (asker.terrainWorld != world || !world.maker.current() || asker.waiting.get() >= WAITING_EACH || waiting.get() >= WAITING) break;
				long key = asker.queue.take(System.nanoTime());
				if (key == DhGroundQueue.NONE) break;
				boolean colours = asker.colours;
				java.util.Map<Long, CompletableFuture<DhGroundTile>> kept = colours ? world.coloured : world.tiles;
				CompletableFuture<DhGroundTile> tile = new CompletableFuture<>();
				CompletableFuture<DhGroundTile> had = kept.putIfAbsent(key, tile);
				if (had != null && had.isDone() && had.getNow(null) == null) {
					// (failed last time: once more, as an ask would have it)
					kept.remove(key, had);
					had = kept.putIfAbsent(key, tile);
				}
				if (had != null) {
					// (made or being made meanwhile, by another's ask or ahead)
					DhGroundTile t = had.getNow(null);
					if (had.isDone() && t != null) {
						asker.ready.add(t);
						known.incrementAndGet();
					} else attach(asker, key, had, world);
					continue;
				}
				attach(asker, key, tile, world);
				waiting.incrementAndGet();
				// (held here: the server stopping sets the field to null under a thread still at work)
				java.util.concurrent.Semaphore g = gate;
				if (g != null) g.acquireUninterruptibly();
				try {
					makeNow(world, key, colours, tile);
				} finally {
					if (g != null) g.release();
				}
			}
			more = n == TAKES_A_TURN && asker.queue.size() > 0;
		} finally {
			boolean again = false;
			if (more && !p.isShutdown()) {
				try {
					p.execute(() -> takeTurn(p, world, asker));
					again = true;
				} catch (java.util.concurrent.RejectedExecutionException stopped) {
					// (the server stopping: the pool takes nothing more; this turn simply ends)
				}
			}
			if (!again) asker.takers.decrementAndGet();
		}
	}

	/** Made ahead (DhGroundAhead) so far; of them asked for later (known when asked). */
	private static long madeAhead;

	private static void ahead(ServerPlayer player, DhGroundAsker asker) {
		if (!asker.colours || player.hasDisconnected() || !(player.level() instanceof ServerLevel level)) return;
		// Speculative visual work must not compete with overdue collision terrain.
		if (VS_PRIORITY && tick < vsPriorityUntil) { vsPrefetchSkipped++; return; }
		DhGroundWorld world = WORLDS.get(level.dimension());
		if (world == null || world.maker == null || asker.terrainWorld != world || !world.maker.current(level)) return;
		double x = player.getX(), z = player.getZ(), y = player.getEyeY();
		Vec3 ship = com.yourname.radaraddon.vs2.VsPhysics.worldPos(com.yourname.radaraddon.vs2.VsPhysics.entityShip(player));
		if (ship != null) {
			x = ship.x;
			z = ship.z;
		}
		long now = System.nanoTime();
		// (the camera its client told within the last two seconds, if any: that is where the mesh is about; its way as told.
		// Within the range a tile is answered for at all, else the player's own place)
		double[] cam = asker.camAt != 0 && now - asker.camAt < 2_000_000_000L ? DhGroundAhead.trusted(x, z, asker.camX, asker.camZ, asker.camWayX, asker.camWayZ, DhGroundConfig.range()) : null;
		if (cam != null) {
			double cy = Double.isFinite(asker.camY) ? Math.max(level.getMinBuildHeight(), Math.min(level.getMaxBuildHeight() + 4096, asker.camY)) : y;
			long[] keys = DhGroundAhead.keys(cam[0], cam[1], cam[2], cam[3], cy - level.getSeaLevel(), DhGroundConfig.meshCells(), DhGroundConfig.meshKm());
			makeAhead(world, keys, cam[0], cam[1]);
			return;
		}
		if (!Double.isNaN(asker.lastX)) {
			double dt = (now - asker.lastAt) / 1e9, dx = x - asker.lastX, dz = z - asker.lastZ;
			boolean jump = dt <= 0 || Math.abs(dx) > 4000 || Math.abs(dz) > 4000;
			asker.wayX = jump ? 0 : 0.5 * asker.wayX + 0.5 * dx / dt;
			asker.wayZ = jump ? 0 : 0.5 * asker.wayZ + 0.5 * dz / dt;
		}
		asker.lastX = x;
		asker.lastZ = z;
		asker.lastAt = now;
		long[] keys = DhGroundAhead.keys(x, z, asker.wayX, asker.wayZ, y - level.getSeaLevel(), DhGroundConfig.meshCells(), DhGroundConfig.meshKm());
		makeAhead(world, keys, x, z);
	}

	private static void makeAhead(DhGroundWorld world, long[] keys, double x, double z) {
        // Never fill the held-back slots with speculative work. Preserve
        // heading order and the existing queue for actually requested tiles.
        int threads = Math.max(1, DhGroundConfig.threads() - heldBack);
        for (long key : keys) {
			// (only while a tile thread is idle: what is asked for goes first)
			if (waiting.get() >= threads) break;
			if (world.coloured.containsKey(key)) continue;
			// Player requests and existing tiles are never charged as speculation.
			if (!com.yourname.radaraddon.world.BackgroundBudget.LIVE.admit(256L << 10)) break;
			// (kept within bounds on the server tick: DhGroundServer.trim)
			if (make(world, key, true, world.coloured) != null) madeAhead++;
		}
	}

	private static void ensurePool() {
		if (pool == null) {
			int threads = DhGroundConfig.threads();
			poolThreads = threads;
			gate = new java.util.concurrent.Semaphore(threads);
			AtomicInteger n = new AtomicInteger();
			pool = Executors.newFixedThreadPool(threads, r -> {
				Thread t = new Thread(r, "radaraddon-dh-ground-" + n.incrementAndGet());
				t.setDaemon(true);
				// (DH-B2-P0, PL-025 H2b: below normal, Windows really gives these threads less time, and on a busy server so little
				// that a tile could take seconds; the client then fell silent. They are few (`threads`) and only ask the generator.)
				t.setPriority(Thread.NORM_PRIORITY);
				return t;
			});
		}
	}

	private static CompletableFuture<DhGroundTile> make(DhGroundWorld world, long key, boolean colours, java.util.Map<Long, CompletableFuture<DhGroundTile>> into) {
		ensurePool();
		CompletableFuture<DhGroundTile> tile = new CompletableFuture<>();
		// A request worker may have reserved this key since containsKey().
		// Never replace its future or generate the same tile twice.
		if (into.putIfAbsent(key, tile) != null) { prefetchRaces++; return null; }
		waiting.incrementAndGet();
		java.util.concurrent.Semaphore g = gate;
		pool.execute(() -> {
			g.acquireUninterruptibly();
			try {
				makeNow(world, key, colours, tile);
			} finally {
				g.release();
			}
		});
		return tile;
	}

	private static boolean migrated;
	static final java.util.concurrent.atomic.AtomicLong fromDisk = new java.util.concurrent.atomic.AtomicLong();

	/**
	 * Level's disk cache (DhGroundDiskCache), or null (off, or no folder). Its stamp: the seed, the generator and its settings,
	 * the height range and sea, the biome numbers (in order), the rules' code (the classes' bytes) and the settings that change
	 * a tile; another stamp, the files are not read.
	 */
	private static String truthDiskStatus() {
		StringBuilder b = new StringBuilder();
		for (DhGroundWorld w : WORLDS.values()) if (w.heights.disk != null) b.append(b.length() == 0 ? "" : " / ").append(w.heights.disk.status());
		return b.length() == 0 ? "off" : b.toString();
	}

	private static String diskStatus() {
		long hits = 0, misses = 0, written = 0, files = 0, stale = 0, dropped = 0;
		boolean any = false;
		for (DhGroundWorld w : WORLDS.values()) {
			DhGroundDiskCache d = w.disk;
			if (d == null) continue;
			any = true;
			hits += d.hits.get();
			misses += d.misses.get();
			written += d.written.get();
			files += d.filesWritten.get();
			stale += d.stale.get();
			dropped += d.dropped.get();
		}
		return any ? String.format(Locale.ROOT, "%d hits, %d misses, %d tiles in %d files written, %d stale files, %d dropped", hits, misses, written, files, stale, dropped) : "off";
	}

	private static DhGroundDiskCache disk(ServerLevel level, DhGroundMaker maker) {
		int mb = DhGroundConfig.meshDiskCacheMB();
		if (mb <= 0) return null;
		var terrain = com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot.capture(level.getServer(), level.getSeed());
		// A third-party input that cannot be fingerprinted still renders, but must not reuse predictions across restarts.
		if (terrain != null && terrain.guide() != null && terrain.baseTerrainFingerprint() == 0) return null;
		try {
			long h = level.getSeed();
			h = h * 31 + level.getChunkSource().getGenerator().getClass().getName().hashCode();
			if (level.getChunkSource().getGenerator() instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator g)
				h = h * 31 + com.yourname.radaraddon.worldgen.continent.ContinentWorldOverlay.originalSettings(g)
						.unwrapKey().map(k -> k.location().toString()).orElse("?").hashCode();
			h = h * 31 + level.getMinBuildHeight();
			h = h * 31 + level.getHeight();
			h = h * 31 + level.getSeaLevel();
			// The runtime overlay is an anonymous holder. Preserve the original registry identity, then fingerprint the
			// effective resources/region separately; L0's observed-terrain stamp deliberately does not include that overlay.
			h = h * 31 + maker.terrainFingerprint();
			for (String pack : level.getServer().getWorldData().getDataConfiguration().dataPacks().getEnabled()) h = h * 31 + pack.hashCode();
			var biomes = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
			// (diskd2 11-24: no hits on a restart, 42 files stale: the registry's entries are not in the same order from run to run;
			// by number now)
			java.util.List<String> named = new java.util.ArrayList<>();
			for (var e : biomes.entrySet()) named.add(biomes.getId(e.getValue()) + "=" + e.getKey().location());
			java.util.Collections.sort(named);
			for (String n : named) h = h * 31 + n.hashCode();
			java.util.zip.CRC32 code = new java.util.zip.CRC32();
			var inputs = new java.util.ArrayList<Class<?>>();
			java.util.Collections.addAll(inputs, DhGroundEnvelope.class, DhGroundMaterial.class, DhGroundMaker.class, DhGroundColours.class, DhGroundTile.class, DhGroundColumnCache.class, DhGroundMeshMath.class, DhGroundFine.class, DhGroundSplit.class,
					DhGroundContinent.class, DhGroundWater.class, DhGroundFineSurface.class, com.yourname.radaraddon.worldgen.continent.ContinentField.class,
					com.yourname.radaraddon.worldgen.continent.ContinentSurface.class,
					com.yourname.radaraddon.worldgen.continent.WonderMesh.class,
					com.yourname.radaraddon.worldgen.continent.WonderLayout.class,
					com.yourname.radaraddon.worldgen.continent.ContinentRegion.class, com.yourname.radaraddon.worldgen.continent.ContinentRegionDensity.class,
					com.yourname.radaraddon.worldgen.continent.ContinentWorldOverlay.class,
					com.yourname.radaraddon.worldgen.continent.ContinentTransitionSampler.class,
					com.yourname.radaraddon.worldgen.continent.ContinentNativeColumns.class,
					com.yourname.radaraddon.worldgen.continent.ContinentOcean.class,
					com.yourname.radaraddon.worldgen.continent.ContinentShaping.Bed.class,
					com.yourname.radaraddon.worldgen.continent.ContinentNoiseChunk.class,
					com.yourname.radaraddon.worldgen.continent.ContinentShaping.class, com.yourname.radaraddon.worldgen.continent.ContinentGuide.class,
					com.yourname.radaraddon.worldgen.zone.ZoneFieldConstants.class, com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable.class);
			java.util.Collections.addAll(inputs, com.yourname.radaraddon.worldgen.continent.ContinentFarFingerprint.inputs());
			for (Class<?> c : inputs) {
				// Marker visitors/gates have their own class files. A change confined to one must invalidate predictions too.
				Class<?>[] members = c.getNestMembers();
				java.util.Arrays.sort(members, java.util.Comparator.comparing(Class::getName));
				for (Class<?> member : members) {
					String resource = member.getName().substring(member.getPackageName().length() + 1) + ".class";
					try (var in = member.getResourceAsStream(resource)) {
						if (in == null) throw new java.io.IOException("Missing FarMesh cache input " + resource);
						code.update(in.readAllBytes());
					}
				}
			}
			h = h * 31 + code.getValue();
			h = h * 31 + (DhGroundConfig.meshFinalDensity() ? 1 : 0) + (DhGroundConfig.meshClimateLerp() ? 2 : 0) + (DhGroundConfig.meshBiomeLattice4() ? 4 : 0) + (DhGroundConfig.meshSharedClimate() ? 8 : 0) + (DhGroundConfig.meshCornerCurve() ? 16 : 0) + (DhGroundMaker.heightsConfigured() == DhGroundMaker.HEIGHTS_COAST ? 32 : 0) + (DhGroundConfig.meshAdaptive() ? 64 : 0);
			String dim = level.dimension().location().toString().replaceAll("[^a-zA-Z0-9_.-]", "_");
			java.nio.file.Path dir = level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("radaraddon_farmesh").resolve(dim);
			return new DhGroundDiskCache(dir, h, mb * 1024L * 1024L, RadarAddonMod.LOGGER::warn, maker::current);
		} catch (RuntimeException | java.io.IOException e) {
			RadarAddonMod.LOGGER.warn("[DhGround] far ground disk cache not had: {}", e.toString());
			return null;
		}
	}

	/** True heights on disk kept at the most. */
	static final long TRUTH_DISK_BYTES = 512L * 1024 * 1024;

	/**
	 * FM2-1b: level's true columns on disk (DhGroundTruthDisk), under radaraddon_farmesh/<dim>/truth, or null (no folder). Its
	 * stamp: the seed, the generator and its settings, the height range and sea, and the surface rule's code (another stamp:
	 * the files are not read).
	 */
	private static DhGroundTruthDisk truthDisk(ServerLevel level) {
		try {
			long h = level.getSeed();
			h = h * 31 + level.getChunkSource().getGenerator().getClass().getName().hashCode();
			if (level.getChunkSource().getGenerator() instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator g)
				h = h * 31 + com.yourname.radaraddon.worldgen.continent.ContinentWorldOverlay.originalSettings(g)
						.unwrapKey().map(k -> k.location().toString()).orElse("?").hashCode();
			h = h * 31 + level.getMinBuildHeight();
			h = h * 31 + level.getHeight();
			h = h * 31 + level.getSeaLevel();
			java.util.zip.CRC32 code = new java.util.zip.CRC32();
			for (Class<?> c : new Class<?>[] {DhGroundSurfaceRule.class, DhGroundTruthHeights.class}) {
				try (var in = c.getResourceAsStream(c.getSimpleName() + ".class")) {
					if (in != null) code.update(in.readAllBytes());
				}
			}
			h = h * 31 + code.getValue();
			String dim = level.dimension().location().toString().replaceAll("[^a-zA-Z0-9_.-]", "_");
			java.nio.file.Path dir = level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("radaraddon_farmesh").resolve(dim).resolve("truth");
			return new DhGroundTruthDisk(dir, h, TRUTH_DISK_BYTES, RadarAddonMod.LOGGER::warn);
		} catch (RuntimeException | java.io.IOException e) {
			RadarAddonMod.LOGGER.warn("[DhGround] true heights on disk not had: {}", e.toString());
			return null;
		}
	}

	/** FM2-1b: a chunk going: its kept sample columns read once more (DhGroundTruthHeights.readChunk). */
	@SubscribeEvent
	public static void onChunkUnload(net.minecraftforge.event.level.ChunkEvent.Unload e) {
		if (!DhGroundConfig.meshTruthHeights() || !(e.getLevel() instanceof ServerLevel level) || !(e.getChunk() instanceof net.minecraft.world.level.chunk.LevelChunk chunk)) return;
		if (!level.getServer().isSameThread()) return;
		DhGroundWorld w = WORLDS.get(level.dimension());
		if (w == null || w.heights.columns.isEmpty()) return;
		DhGroundTruthHeights.readChunk(level, w.heights, chunk, tick);
	}

	private static void makeNow(DhGroundWorld world, long key, boolean colours, CompletableFuture<DhGroundTile> tile) {
		{
			long t0 = System.nanoTime(), c0 = CPU.isCurrentThreadCpuTimeSupported() ? CPU.getCurrentThreadCpuTime() : -1;
			DhGroundTile t = null;
			try {
				if (!world.maker.current()) return;
				DhGroundDiskCache disk = world.disk;
				t = disk == null ? null : disk.get(key, colours);
				if (t != null) fromDisk.incrementAndGet();
				else {
					t = world.maker.make(DhGroundTile.keyTier(key), DhGroundTile.keyX(key), DhGroundTile.keyZ(key), colours);
					if (!world.maker.current()) { t = null; return; }
					if (disk != null) disk.putGenerated(t, colours, t.truth);
				}
				if (!world.maker.current()) { t = null; return; }
				made.incrementAndGet();
				if (t.empty()) empty.incrementAndGet();
				nanos.addAndGet(System.nanoTime() - t0);
				if (c0 >= 0) cpuNanos.addAndGet(CPU.getCurrentThreadCpuTime() - c0);
			} catch (java.util.concurrent.CancellationException obsolete) {
				t = null;
			} catch (Throwable error) {
				failed.incrementAndGet();
				if (!saidFailed) {
					saidFailed = true;
					RadarAddonMod.LOGGER.warn("[DhGround] a tile of rough ground could not be worked out (said once; /radar_dhground counts them)", error);
				}
			} finally {
				waiting.decrementAndGet();
				tile.complete(world.maker.current() ? t : null);
			}
		}
	}

	/**
	 * FM2-1b adaptive cells (card §3h): 2 split where the ground asks for it, 1 (until DH columns are wired: as 0) only where whole
	 * columns are known, 0 none. Down at once while the tile threads are busy (over 80%: 0, over 60%: 1) or ticks run long (over
	 * 45 ms: 0); up again after ADAPTIVE_CALM seconds under 60% and 35 ms. Only the splitting goes, never a tile.
	 */
	private static volatile int adaptiveLevel = 2;
	private static long adaptiveLastCpu, adaptiveSwitches;
	private static int adaptiveCalm;
	private static double adaptiveBusy, adaptiveMspt;
	static int adaptiveLevel() {
		return adaptiveLevel;
	}

	/** Every second: the tile threads' busy share (their CPU over the last second) and the tick time, to the adaptive level. */
	static void adaptiveTick(double busy, double mspt) {
		adaptiveBusy = busy;
		adaptiveMspt = mspt;
		int[] lc = DhGroundSplit.nextLevel(adaptiveLevel, adaptiveCalm, busy, mspt);
		if (lc[0] != adaptiveLevel) adaptiveSwitches++;
		adaptiveLevel = lc[0];
		adaptiveCalm = lc[1];
	}

	private static String adaptiveStatus() {
		if (!DhGroundConfig.meshAdaptive()) return "off";
		long tiles = DhGroundMaker.ADAPTIVE_TILES.get();
		return String.format(Locale.ROOT, "level %d (tile threads busy %.0f%%, tick %.1f ms; %d switches), tiles made with it %d, their cells split %.1f%%", adaptiveLevel, 100 * adaptiveBusy, adaptiveMspt, adaptiveSwitches, tiles, tiles == 0 ? 0 : 100.0 * DhGroundMaker.ADAPTIVE_CELLS.get() / (tiles * DhGroundTile.N * DhGroundTile.N));
	}

	/** Every second: half the permits held back while the server's average tick is over 45 ms, given back under 35. */
	private static void govern(net.minecraft.server.MinecraftServer server) {
		if (gate == null || server == null) return;
		float mspt = server.getAverageTickTime();
		long cpuNow = cpuNanos.get();
		adaptiveTick(poolThreads <= 0 ? 0 : (cpuNow - adaptiveLastCpu) / (poolThreads * 1e9), mspt);
		adaptiveLastCpu = cpuNow;
		// Permit adjustment runs separately every tick, not only once per second.
	}
	private static void prioritizePhysics(net.minecraft.server.MinecraftServer server) {
		if (server == null) return;
		if (VS_PRIORITY && !ASKERS.isEmpty() && net.minecraftforge.fml.ModList.get().isLoaded("valkyrienskies")) {
			int pending=0, urgentMissing=0;
			for (ServerLevel level : server.getAllLevels()) {
				var ahead=com.yourname.radaraddon.vs2.VsTerrainAhead.peek(level);
				if (ahead!=null && (ahead.fastShips>0 || ahead.urgentMissing>0)) {
					pending=Math.max(pending,ahead.pending);
					urgentMissing=Math.max(urgentMissing,ahead.urgentMissing);
				}
			}
			vsPendingPeak=Math.max(vsPendingPeak,pending);
			vsUrgentPeak=Math.max(vsUrgentPeak,urgentMissing);
			if (pending>=96 || urgentMissing>=8) vsPriorityUntil=tick+20;
			if (tick<vsPriorityUntil) vsPriorityTicks++;
		}
		if (gate == null) return;
		float mspt=server.getAverageTickTime();
		int half=poolThreads/2;
		boolean urgent=VS_PRIORITY && tick<vsPriorityUntil;
        // Only the visual terrain workers yield extra CPU. VS collision preparation, real
        // loaded chunks and persistent 20 km combat tickets are not touched.
        int background = FlightWorkPressure.backgroundLevel();
        boolean lowFlight=FlightWorkPressure.active() || background != 0;
		if (LEGACY_PERMIT_GOVERNOR && !urgent && !lowFlight) {
            // Return any extra low-flight holdbacks before restoring the legacy policy.
            if (heldBack>half) { gate.release(heldBack-half); heldBack=half; }
			if (tick % 20 != 0) return;
			// Frozen V4e.1 policy: acquire the entire missing half in one nonblocking operation.
			if (mspt > 45 && heldBack < half && gate.tryAcquire(half - heldBack)) heldBack = half;
			else if (mspt < 35 && heldBack > 0) {
				gate.release(heldBack);
				heldBack = 0;
			}
			return;
		}
		int target=lowFlight ? Math.max(0,poolThreads-(background >= 2 ? 1 : 2))
                : urgent || mspt>45 ? half : mspt<35 ? 0 : heldBack;
		// Nonblocking, incremental: a busy pool rarely has all half free at once.
		while (heldBack<target && gate.tryAcquire()) heldBack++;
		if (heldBack>target) {
			gate.release(heldBack-target);
			heldBack=target;
		}
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent e) {
		if (e.phase != TickEvent.Phase.END) return;
		tick++;
		DhGroundTruth.tickStart();
		// (sampled whether anyone asks: "the last 10 s" goes to nothing when nobody does)
		if (tick % 20 == 0) RATE.sample(System.nanoTime(), made.get(), sent, overBudget + outOfRange);
		if (tick % 20 == 0) govern(net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer());
		prioritizePhysics(net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer());
		if (ASKERS.isEmpty()) return;
		// (the tiles kept, within bounds: the farthest from every asker go first, a batch at a time)
		if (tick % 20 == 0) for (DhGroundWorld w : WORLDS.values()) {
			trim(w.coloured);
			trim(w.tiles);
		}
		// (what each asked for and is not made yet: rid of what is no longer wanted, the tile threads set taking from it)
		long feedAt = System.nanoTime();
		for (Map.Entry<ServerPlayer, DhGroundAsker> at : new ArrayList<>(ASKERS.entrySet())) if (!at.getKey().hasDisconnected()) feed(at.getKey(), at.getValue(), feedAt);
		// (FAR-MESH: tiles a fast mesh client will want next, made while the tile threads are idle; DhGroundAhead)
		if (tick % 10 == 0 && DhGroundConfig.prefetchAhead()) for (Map.Entry<ServerPlayer, DhGroundAsker> at : ASKERS.entrySet()) ahead(at.getKey(), at.getValue());
		List<DhGroundTile> batch = new ArrayList<>(DhGroundTilesPacket.MOST);
		for (Iterator<Map.Entry<ServerPlayer, DhGroundAsker>> it = ASKERS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<ServerPlayer, DhGroundAsker> at = it.next();
			ServerPlayer p = at.getKey();
			DhGroundAsker asker = at.getValue();
			if (p.hasDisconnected() || p.isRemoved() && tick % 200 == 0) {
				// (removed and not disconnected: died, or on its way to another world; the player object of a respawn is another one)
				it.remove();
				continue;
			}
			if (asker.ready.isEmpty()) continue;
			DhGroundWorld serving = WORLDS.get(p.level().dimension());
			if (!(p.level() instanceof ServerLevel servingLevel) || serving == null || serving.maker == null
					|| asker.terrainWorld != serving || !serving.maker.current(servingLevel)) {
				asker.ready.clear();
				continue;
			}
			int here = p.level().dimension().location().hashCode();
			// (four packets a tick at the most: 32 tiles, about 11 KB)
			for (int packets = 0; packets < 4 && !asker.ready.isEmpty(); packets++) {
				batch.clear();
				DhGroundTile t;
				while (batch.size() < DhGroundTilesPacket.MOST && (t = asker.ready.poll()) != null) batch.add(t);
				if (asker.world != here) continue;
				// (FAR-MESH truth: the loaded world's tops on the samples it covers, Fable 11-24)
				if (p.level() instanceof ServerLevel sl && DhGroundConfig.meshTruth()) {
					DhGroundWorld w = WORLDS.get(sl.dimension());
					if (w != null) for (int i = 0; i < batch.size(); i++) batch.set(i, truth(sl, w, p, asker, batch.get(i)));
				}
				// (FM2-1b: the true columns kept laid into the tiles sent; the tiles remembered, their columns read as they come near)
				if (p.level() instanceof ServerLevel sl2 && DhGroundConfig.meshTruthHeights()) {
					DhGroundWorld w = WORLDS.get(sl2.dimension());
					if (w != null) for (int i = 0; i < batch.size(); i++) {
						DhGroundTile b = batch.get(i);
						if (b.colours == null) continue;
						asker.sent(b.key());
						batch.set(i, DhGroundTruthHeights.overlay(w.heights, b));
					}
				}
				if (!serving.maker.current(servingLevel)) { asker.ready.clear(); break; }
				DhGroundNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new DhGroundTilesPacket(here, batch.toArray(new DhGroundTile[0])));
				sent += batch.size();
			}
		}
		if (DhGroundConfig.meshTruth()) truthTick();
		if (DhGroundConfig.meshTruthHeights()) heightsTick();
	}

	/**
	 * FM2-1b, after the sending, within what is left of the truth budget: each player's lately sent tiles near it (in turn, from
	 * where the last tick stopped), their sample columns read where loaded (DhGroundTruthHeights); columns that changed queued
	 * for every player of that world near them, and up to DhGroundTruthPacket.MOST a tick sent to each.
	 */
	private static void heightsTick() {
		for (DhGroundWorld w : WORLDS.values()) w.heights.flush();
		for (Map.Entry<ServerPlayer, DhGroundAsker> at : ASKERS.entrySet()) {
			ServerPlayer p = at.getKey();
			DhGroundAsker asker = at.getValue();
			if (p.hasDisconnected() || !(p.level() instanceof ServerLevel level)) continue;
			DhGroundWorld world = WORLDS.get(level.dimension());
			if (world == null || world.maker == null || asker.terrainWorld != world || !world.maker.current(level)) continue;
			double reach = loadedReach(level);
			if (DhGroundTruth.budget() && asker.sentCount() != 0) {
				int keyCount = asker.sentCount();
				java.util.LinkedHashSet<Long> changed = new java.util.LinkedHashSet<>();
				for (int q = 0; q < keyCount && DhGroundTruth.budget(); q++) {
					int i = (asker.heightCursor + q) % keyCount;
					long key = asker.sentAt(i);
					if (!DhGroundTruth.near(key, p.getX(), p.getZ(), reach)) continue;
					asker.heightCursor = i;
					if (!DhGroundTruthHeights.readTile(level, world.heights, key, tick, changed)) break;
				}
				// (to every player of this world within twice its loaded reach of the column)
				if (!changed.isEmpty()) for (Map.Entry<ServerPlayer, DhGroundAsker> o : ASKERS.entrySet()) {
					if (o.getValue().world != world.name || o.getKey().level() != level) continue;
					for (long k : changed) {
						int x = (int) (k >> 32), z = (int) k;
						if (Math.max(Math.abs(x - o.getKey().getX()), Math.abs(z - o.getKey().getZ())) <= 2 * reach) o.getValue().columnsToSend.add(k);
					}
				}
			}
			if (asker.columnsToSend.isEmpty()) continue;
			int n = Math.min(DhGroundTruthPacket.MOST, asker.columnsToSend.size());
			int[] xs = new int[n], zs = new int[n], g = new int[n], w = new int[n], f = new int[n];
			int k = 0;
			for (java.util.Iterator<Long> it = asker.columnsToSend.iterator(); it.hasNext() && k < n; ) {
				long c = it.next();
				it.remove();
				DhGroundTruthHeights.Kept kept = world.heights.columns.get(c);
				if (kept == null) continue;
				xs[k] = (int) (c >> 32);
				zs[k] = (int) c;
				g[k] = kept.ground();
				w[k] = kept.water();
				f[k] = kept.flags();
				k++;
			}
			if (k == 0 || !world.maker.current(level)) continue;
			DhGroundNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new DhGroundTruthPacket(world.name, java.util.Arrays.copyOf(xs, k), java.util.Arrays.copyOf(zs, k), java.util.Arrays.copyOf(g, k), java.util.Arrays.copyOf(w, k), java.util.Arrays.copyOf(f, k)));
			columnsSent += k;
		}
		if (tick % 200 == 0) {
			List<ServerPlayer> ps = new ArrayList<>(ASKERS.keySet());
			double[] xs = new double[ps.size()], zs = new double[ps.size()];
			for (int i = 0; i < xs.length; i++) {
				xs[i] = ps.get(i).getX();
				zs[i] = ps.get(i).getZ();
			}
			if (xs.length > 0) for (DhGroundWorld w : WORLDS.values()) DhGroundTruthHeights.trim(w.heights, xs, zs);
		}
	}

	private static long columnsSent;

	/** The coloured tiles' CPU time a tile by stage (DhGroundMaker.STAGE), ms. */
	/** The climate check a tier (lerpcheck 11-24): " (tier t agreeing / checked ...)", none if nothing checked. */
	private static String climateTiers() {
		StringBuilder b = new StringBuilder();
		for (int t = 0; t < DhGroundMaker.CLIMATE_ALL_T.length(); t++) {
			long all = DhGroundMaker.CLIMATE_ALL_T.get(t);
			if (all > 0) b.append(b.length() == 0 ? " (by tier:" : ",").append(" t").append(t).append(' ').append(DhGroundMaker.CLIMATE_SAME_T.get(t)).append('/').append(all);
		}
		return b.length() == 0 ? "" : b.append(')').toString();
	}

	private static String stages() {
		long n = DhGroundMaker.STAGED.get();
		if (n == 0) return "";
		StringBuilder b = new StringBuilder("; CPU a coloured tile by stage (ms):");
		for (int i = 0; i < DhGroundMaker.STAGES.length; i++) b.append(String.format(Locale.ROOT, " %s %.2f", DhGroundMaker.STAGES[i], DhGroundMaker.STAGE[i].get() / 1e6 / n));
		b.append(String.format(Locale.ROOT, "; biome asks a tile %.0f at samples, %.0f at quarters", (double) DhGroundMaker.ASKS.get() / n, (double) DhGroundMaker.SUB_ASKS.get() / n));
		return b.toString();
	}

	private static int truthKept() {
		int n = 0;
		for (DhGroundWorld w : WORLDS.values()) n += w.truth.size();
		return n;
	}

	/** Blocks about a player within which chunks may be loaded (its view distance and one more chunk). */
	private static double loadedReach(ServerLevel level) {
		return (level.getServer().getPlayerList().getViewDistance() + 1) * 16.0;
	}

	/** Tile t as sent to p: what of it is read now where near (within the budget), and what is kept, as its truth. */
	private static DhGroundTile truth(ServerLevel level, DhGroundWorld world, ServerPlayer p, DhGroundAsker asker, DhGroundTile t) {
		if (t.colours == null) return t;
		long key = t.key();
		asker.sent(key);
		if (DhGroundTruth.near(key, p.getX(), p.getZ(), loadedReach(level)) && world.truth.merge(key, DhGroundTruth.read(level, t))) DhGroundTruth.gained++;
		int[] kept = world.truth.get(key);
		return kept == null ? t : t.withObservations(kept);
	}

	/**
	 * FAR-MESH truth, after the sending: within what is left of the tick's budget, the tiles each player was sent lately and that
	 * lie near it read again (in turn, from where the last tick stopped); those that gained truth sent to it again, at most 8 a
	 * second; every 10 s the kept truth bounded (the farthest go).
	 */
	private static void truthTick() {
		long now = System.nanoTime();
		for (Map.Entry<ServerPlayer, DhGroundAsker> at : ASKERS.entrySet()) {
			ServerPlayer p = at.getKey();
			DhGroundAsker asker = at.getValue();
			if (p.hasDisconnected() || !(p.level() instanceof ServerLevel level)) continue;
			DhGroundWorld world = WORLDS.get(level.dimension());
			if (world == null || world.maker == null || asker.terrainWorld != world || !world.maker.current(level)) continue;
			double reach = loadedReach(level);
			// (read again every fifth tick: chunks load slowly; the sending each tick)
			int keyCount = tick % 5 == 0 && DhGroundTruth.budget() ? asker.sentCount() : 0;
			for (int n = 0; n < keyCount && DhGroundTruth.budget(); n++) {
				int i = (asker.truthCursor + n) % keyCount;
				long key = asker.sentAt(i);
				if (!DhGroundTruth.near(key, p.getX(), p.getZ(), reach)) continue;
				CompletableFuture<DhGroundTile> made = world.coloured.get(key);
				DhGroundTile t = made == null || !made.isDone() ? null : made.getNow(null);
				if (t == null) continue;
				asker.truthCursor = i + 1;
				if (world.truth.merge(key, DhGroundTruth.read(level, t))) {
					DhGroundTruth.gained++;
					asker.pushes.offer(key);
				}
			}
			for (long key : asker.pushes.take(now)) {
				CompletableFuture<DhGroundTile> made = world.coloured.get(key);
				DhGroundTile t = made == null || !made.isDone() ? null : made.getNow(null);
				int[] kept = world.truth.get(key);
				if (t == null || kept == null) continue;
				if (!world.maker.current(level)) break;
				DhGroundTile fresh = t.withObservations(kept);
				if (DhGroundConfig.meshTruthHeights()) fresh = DhGroundTruthHeights.overlay(world.heights, fresh);
				DhGroundNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new DhGroundTilesPacket(world.name, new DhGroundTile[] {fresh}));
				DhGroundTruth.pushed++;
			}
		}
		if (tick % 200 == 0) {
			List<ServerPlayer> ps = new ArrayList<>(ASKERS.keySet());
			double[] xs = new double[ps.size()], zs = new double[ps.size()];
			for (int i = 0; i < xs.length; i++) {
				xs[i] = ps.get(i).getX();
				zs[i] = ps.get(i).getZ();
			}
			if (xs.length > 0) for (DhGroundWorld w : WORLDS.values()) w.truth.trim(xs, zs);
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent e) {
		for (DhGroundWorld w : WORLDS.values()) {
			if (w.disk != null) w.disk.close();
			if (w.heights.disk != null) w.heights.disk.close();
		}
		ASKERS.clear();
		WORLDS.clear();
		catalogue = null;
		RATE.forget();
		// Release governor-owned permits before stopping workers: acquireUninterruptibly
		// cannot be interrupted, including workers queued behind low-flight holdbacks.
		java.util.concurrent.Semaphore closingGate = gate;
		if (closingGate != null && heldBack > 0) closingGate.release(heldBack);
		heldBack = 0;
		if (pool != null) pool.shutdownNow();
		pool = null;
		gate = null;
		vsPriorityUntil=vsPrefetchSkipped=vsPriorityTicks=prefetchRaces=0;
		vsPendingPeak=vsUrgentPeak=0;
	}

	@SubscribeEvent
	public static void onCommands(RegisterCommandsEvent e) {
		e.getDispatcher().register(Commands.literal("radar_dhground").requires(s -> s.hasPermission(2)).executes(c -> {
			c.getSource().sendSuccess(() -> Component.literal(status()), false);
			return 1;
		}));
	}

	/** Over all askers: asked and kept to be worked out, waiting now, taken off as no longer wanted (DhGroundQueue). */
	private static long[] queues() {
		long[] q = new long[3];
		for (DhGroundAsker a : ASKERS.values()) {
			q[0] += a.queue.kept;
			q[1] += a.queue.size();
			q[2] += a.queue.withdrawn;
		}
		return q;
	}

	public static String status() {
		long n = made.get();
		int kept = 0;
		for (DhGroundWorld w : WORLDS.values()) kept += w.tiles.size() + w.coloured.size();
		double[] r = RATE.perSecond();
		long[] q = queues();
		return String.format(Locale.ROOT, "[DhGround] %s; last 10 s a second: worked out %.1f, sent %.1f, not answered %.1f; tiles worked out %d (%.1f ms each, %.1f ms of its thread's CPU, failed %d, in the making %d, kept %d, %d of them with no ground at all: the bottom of the world is not solid there); sent %d (%d of them known already); kept for later %d (now %d, dropped as kept too long 0: taken off when no longer wanted instead, %d so); not answered: no room left in the queue %d, out of range %d (%d of them riding), no ground to be had in that world %d; players asking %d",
			DhGroundConfig.server() ? "on" : "off (server.enabled = false)", r[0], r[1], r[2], n, n == 0 ? 0 : nanos.get() / 1e6 / n, n == 0 ? 0 : cpuNanos.get() / 1e6 / n, failed.get(), waiting.get(), kept, empty.get(), sent, known.get(), q[0], q[1], q[2], overBudget, outOfRange, outOfRangeRiding, noGround, ASKERS.size())
			+ (madeAhead > 0 ? "; made ahead of fast mesh clients " + madeAhead : "")
			+ stages()
			+ String.format(Locale.ROOT, "; tile threads %d (%d held back while ticks run long); kept tiles let go %d; true heights: columns read %d (%d as chunks went), changed %d, sent %d, on disk %s; adaptive cells %s; disk cache %s; biome cache %d hits, %d misses; climate lattice asks %d, interpolated agreeing %d of %d checked", poolThreads, heldBack, trimmed, DhGroundTruthHeights.read, DhGroundTruthHeights.unloadRead, DhGroundTruthHeights.changed, columnsSent, truthDiskStatus(), adaptiveStatus(), diskStatus(), DhGroundMaker.CACHE_HITS.get(), DhGroundMaker.CACHE_MISSES.get(), DhGroundMaker.LATTICE_ASKS.get(), DhGroundMaker.CLIMATE_SAME.get(), DhGroundMaker.CLIMATE_ALL.get()) + climateTiers()
			+ "; legacy permit governor " + LEGACY_PERMIT_GOVERNOR + "; VS priority " + VS_PRIORITY + " active " + (tick<vsPriorityUntil) + " ticks " + vsPriorityTicks + " pending peak " + vsPendingPeak + " urgent peak " + vsUrgentPeak + " speculative skips " + vsPrefetchSkipped + " duplicate prefetch prevented " + prefetchRaces
			+ (DhGroundConfig.meshTruth() ? String.format(Locale.ROOT, "; truth (loaded world's tops): read %.3f ms a tick on average, %.3f p99, %.3f at most (%d samples that tick; budget %.1f, %d samples a tick at most); its thread's CPU %.3f / %.3f / %.3f (%d samples that tick; %.0f ns a sample), samples %d, tiles gained %d, sent again %d, left for the next tick %d, kept %d", DhGroundTruth.ticks == 0 ? 0 : DhGroundTruth.spentAll / 1e6 / DhGroundTruth.ticks, DhGroundTruth.p99() / 1e6, DhGroundTruth.longest / 1e6, DhGroundTruth.longestSamples, DhGroundTruth.BUDGET_NS / 1e6, DhGroundTruth.SAMPLES_TICK, DhGroundTruth.ticks == 0 ? 0 : DhGroundTruth.cpuAll / 1e6 / DhGroundTruth.ticks, DhGroundTruth.cpuP99() / 1e6, DhGroundTruth.cpuLongest / 1e6, DhGroundTruth.cpuLongestSamples, DhGroundTruth.samples == 0 ? 0 : (double) DhGroundTruth.cpuAll / DhGroundTruth.samples, DhGroundTruth.samples, DhGroundTruth.gained, DhGroundTruth.pushed, DhGroundTruth.deferred, truthKept()) : "")
			+ (DhGroundMaker.TILES_CHECKED.get() > 0 ? String.format(Locale.ROOT, "; column cache proof: tiles %d checked, %d different; columns %d checked, %d different", DhGroundMaker.TILES_CHECKED.get(), DhGroundMaker.TILES_DIFFERENT.get(), DhGroundMaker.COLUMNS_CHECKED.get(), DhGroundMaker.COLUMNS_DIFFERENT.get()) : "");
	}
}

