package com.yourname.radaraddon.dhground;

import com.yourname.radaraddon.RadarAddonMod;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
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
	private static final AtomicInteger waiting = new AtomicInteger();
	/** The tile threads' own CPU time on the tiles made (Fable 11-24: the per-tile cost apart from a busy machine's wall time). */
	private static final AtomicLong cpuNanos = new AtomicLong();
	private static final java.lang.management.ThreadMXBean CPU = java.lang.management.ManagementFactory.getThreadMXBean();
	private static final AtomicLong made = new AtomicLong(), nanos = new AtomicLong(), failed = new AtomicLong(), empty = new AtomicLong();
	/** When the tiles being tried again this tick were first kept; dropped for being kept too long. */
	private static final Map<Long, Long> laterSince = new HashMap<>();
	private static final long[] staleLater = new long[1];

	/** Tiles dropped for being kept too long, so far (the self-check's "dropped"). */
	public static long staleDropped() {
		return staleLater[0];
	}
	private static long keptForLater, sent, known, overBudget, outOfRange, outOfRangeRiding, noGround, tick;
	/** DH-B2-P0: worked out, sent, not answered (over the allowance or out of range), a second over the last ten. */
	private static final DhGroundRate RATE = new DhGroundRate(3);
	private static ExecutorService pool;
	/**
	 * Fable 11-24: as many tiles worked out at once as the pool has threads, fewer while the server's ticks run long: the
	 * tick thread holds back half the permits over 45 ms an average tick and gives them back under 35.
	 */
	private static java.util.concurrent.Semaphore gate;
	private static int poolThreads, heldBack;
	private static boolean saidFailed;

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

	/** v4: with the mesh client's camera and way (DhGroundAhead). */
	public static void asked(ServerPlayer player, long[] tiles, boolean colours, DhGroundAskPacket from) {
		asked(player, tiles, colours, false);
		DhGroundAsker asker = ASKERS.get(player);
		if (asker != null && colours) {
			asker.camX = from.camX;
			asker.camY = from.camY;
			asker.camZ = from.camZ;
			asker.camWayX = from.wayX;
			asker.camWayZ = from.wayZ;
			asker.camAt = System.nanoTime();
		}
	}

	/** `again`: tiles kept for later ({@link DhGroundAsker#later}); what still has no room goes back to the front, in order. */
	private static void asked(ServerPlayer player, long[] tiles, boolean colours, boolean again) {
		if (!DhGroundConfig.server() || !(player.level() instanceof ServerLevel level)) return;
		DhGroundMeshMath.curved = DhGroundConfig.meshCornerCurve();
		if (!migrated) {
			migrated = true;
			String m = DhGroundConfig.migrate();
			if (!m.isEmpty()) RadarAddonMod.LOGGER.info("[DhGround] config brought up to its new defaults:{}", m);
		}
		DhGroundWorld world = WORLDS.get(level.dimension());
		if (world == null) {
			WORLDS.put(level.dimension(), world = new DhGroundWorld(level.dimension().location().hashCode(), DhGroundMaker.of(level)));
			if (world.maker != null) world.disk = disk(level);
		}
		if (world.maker == null) {
			noGround += tiles.length;
			return;
		}
		DhGroundAsker asker = ASKERS.get(player);
		if (asker == null) ASKERS.put(player, asker = new DhGroundAsker());
		if (asker.world != world.name) {
			asker.ready.clear();
			asker.later.clear();
			asker.laterKeys.clear();
			asker.world = world.name;
		}
		if (!again) asker.colours = colours;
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
		// (DH-B2-P2: the far tier reaches farKm ahead; a range set lower in an older file is not to cut it off)
		double range = Math.max(DhGroundConfig.range(), Math.max(DhGroundConfig.tierAhead(DhGroundTile.BLOCK_TIERS - 1), DhGroundConfig.meshKm() * 1000.0) + DhGroundTile.size(DhGroundTile.TIERS - 1) * 2);
		// (user 11-24: the mesh's 1200 tiles about a moving player at 60 a second never came near; for the mesh the allowance is at
		// least 50 a second a tile thread (8 threads: 400), the threads' own pace with 3 ms a tile being some 300 a second each)
		int perSecond = colours ? Math.max(DhGroundConfig.perSecond(), 50 * DhGroundConfig.threads()) : DhGroundConfig.perSecond(), first = DhGroundConfig.laneTiles();
		long now = System.nanoTime();
		for (int k = 0; k < tiles.length; k++) {
			long key = tiles[k];
			if (!again && asker.laterKeys.containsKey(key)) continue;
			int tier = DhGroundTile.keyTier(key);
			if (tier >= DhGroundTile.TIERS) continue;
			double cx = DhGroundTile.centre(tier, DhGroundTile.keyX(key)), cz = DhGroundTile.centre(tier, DhGroundTile.keyZ(key));
			if (Math.max(Math.abs(cx - x), Math.abs(cz - z)) > range && Math.max(Math.abs(cx - sx), Math.abs(cz - sz)) > range) {
				outOfRange++;
				if (ship != null || player.isPassenger()) outOfRangeRiding++;
				continue;
			}
			if (asker.waiting.get() >= WAITING_EACH || waiting.get() >= WAITING || !asker.budget.take(now, perSecond, first)) {
				// (no room now: kept, not dropped; see DhGroundAsker.later)
				if (again) {
					// (back at the front, in order; how long they have been kept goes on counting from when they were first kept)
					for (int j = tiles.length - 1; j >= k; j--) asker.later(tiles[j], true, laterSince.getOrDefault(tiles[j], now));
					return;
				}
				if (asker.later(key, false, now)) keptForLater++;
				else overBudget++;
				continue;
			}
			CompletableFuture<DhGroundTile> tile = kept.get(key);
			if (tile != null && tile.isDone()) {
				DhGroundTile t = tile.getNow(null);
				if (t != null) {
					asker.ready.add(t);
					known++;
					continue;
				}
				// (failed last time: once more)
				kept.remove(key, tile);
				tile = null;
			}
			if (asker.waiting.get() >= WAITING_EACH) {
				overBudget++;
				continue;
			}
			if (tile == null) {
				if (waiting.get() >= WAITING) {
					overBudget++;
					continue;
				}
				if (kept.size() > DhGroundWorld.TILES_KEPT) kept.values().removeIf(CompletableFuture::isDone);
				tile = make(world, key, colours, kept);
			}
			DhGroundAsker to = asker;
			int of = world.name;
			asker.waiting.incrementAndGet();
			tile.whenComplete((t, error) -> {
				to.waiting.decrementAndGet();
				if (t != null && to.world == of) to.ready.add(t);
			});
		}
	}

	/** Made ahead (DhGroundAhead) so far; of them asked for later (known when asked). */
	private static long madeAhead;

	private static void ahead(ServerPlayer player, DhGroundAsker asker) {
		if (!asker.colours || player.hasDisconnected() || !(player.level() instanceof ServerLevel level)) return;
		DhGroundWorld world = WORLDS.get(level.dimension());
		if (world == null || world.maker == null || world.name != asker.world) return;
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
		int threads = DhGroundConfig.threads();
		for (long key : keys) {
			// (only while a tile thread is idle: what is asked for goes first)
			if (waiting.get() >= threads) break;
			if (world.coloured.containsKey(key)) continue;
			if (world.coloured.size() > DhGroundWorld.TILES_KEPT) {
				// (kept within bounds by distance: the made ones farthest from this player go, nearer ones (and any being made) stay)
				double px = x, pz = z, keep = Math.max(DhGroundConfig.range(), DhGroundConfig.meshKm() * 1000.0) / 2;
				world.coloured.entrySet().removeIf(e -> e.getValue().isDone() && Math.max(Math.abs(DhGroundTile.centre(DhGroundTile.keyTier(e.getKey()), DhGroundTile.keyX(e.getKey())) - px),
					Math.abs(DhGroundTile.centre(DhGroundTile.keyTier(e.getKey()), DhGroundTile.keyZ(e.getKey())) - pz)) > keep);
				if (world.coloured.size() > DhGroundWorld.TILES_KEPT) world.coloured.values().removeIf(CompletableFuture::isDone);
			}
			make(world, key, true, world.coloured);
			madeAhead++;
		}
	}

	private static CompletableFuture<DhGroundTile> make(DhGroundWorld world, long key, boolean colours, java.util.Map<Long, CompletableFuture<DhGroundTile>> into) {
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
		CompletableFuture<DhGroundTile> tile = new CompletableFuture<>();
		into.put(key, tile);
		waiting.incrementAndGet();
		pool.execute(() -> {
			gate.acquireUninterruptibly();
			try {
				makeNow(world, key, colours, tile);
			} finally {
				gate.release();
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

	private static DhGroundDiskCache disk(ServerLevel level) {
		int mb = DhGroundConfig.meshDiskCacheMB();
		if (mb <= 0) return null;
		try {
			long h = level.getSeed();
			h = h * 31 + level.getChunkSource().getGenerator().getClass().getName().hashCode();
			if (level.getChunkSource().getGenerator() instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator g)
				h = h * 31 + g.generatorSettings().unwrapKey().map(k -> k.location().toString()).orElse("?").hashCode();
			h = h * 31 + level.getMinBuildHeight();
			h = h * 31 + level.getHeight();
			h = h * 31 + level.getSeaLevel();
			var biomes = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
			// (diskd2 11-24: no hits on a restart, 42 files stale: the registry's entries are not in the same order from run to run;
			// by number now)
			java.util.List<String> named = new java.util.ArrayList<>();
			for (var e : biomes.entrySet()) named.add(biomes.getId(e.getValue()) + "=" + e.getKey().location());
			java.util.Collections.sort(named);
			for (String n : named) h = h * 31 + n.hashCode();
			java.util.zip.CRC32 code = new java.util.zip.CRC32();
			for (Class<?> c : new Class<?>[] {DhGroundMaker.class, DhGroundColours.class, DhGroundTile.class, DhGroundColumnCache.class, DhGroundMeshMath.class}) {
				try (var in = c.getResourceAsStream(c.getSimpleName() + ".class")) {
					if (in != null) code.update(in.readAllBytes());
				}
			}
			h = h * 31 + code.getValue();
			h = h * 31 + (DhGroundConfig.meshFinalDensity() ? 1 : 0) + (DhGroundConfig.meshClimateLerp() ? 2 : 0) + (DhGroundConfig.meshBiomeLattice4() ? 4 : 0) + (DhGroundConfig.meshSharedClimate() ? 8 : 0) + (DhGroundConfig.meshCornerCurve() ? 16 : 0);
			String dim = level.dimension().location().toString().replaceAll("[^a-zA-Z0-9_.-]", "_");
			java.nio.file.Path dir = level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("radaraddon_farmesh").resolve(dim);
			return new DhGroundDiskCache(dir, h, mb * 1024L * 1024L, RadarAddonMod.LOGGER::warn);
		} catch (RuntimeException | java.io.IOException e) {
			RadarAddonMod.LOGGER.warn("[DhGround] far ground disk cache not had: {}", e.toString());
			return null;
		}
	}

	private static void makeNow(DhGroundWorld world, long key, boolean colours, CompletableFuture<DhGroundTile> tile) {
		{
			long t0 = System.nanoTime(), c0 = CPU.isCurrentThreadCpuTimeSupported() ? CPU.getCurrentThreadCpuTime() : -1;
			DhGroundTile t = null;
			try {
				DhGroundDiskCache disk = world.disk;
				t = disk == null ? null : disk.get(key, colours);
				if (t != null) fromDisk.incrementAndGet();
				else {
					t = world.maker.make(DhGroundTile.keyTier(key), DhGroundTile.keyX(key), DhGroundTile.keyZ(key), colours);
					if (disk != null) disk.put(t, colours);
				}
				made.incrementAndGet();
				if (t.empty()) empty.incrementAndGet();
				nanos.addAndGet(System.nanoTime() - t0);
				if (c0 >= 0) cpuNanos.addAndGet(CPU.getCurrentThreadCpuTime() - c0);
			} catch (Throwable error) {
				failed.incrementAndGet();
				if (!saidFailed) {
					saidFailed = true;
					RadarAddonMod.LOGGER.warn("[DhGround] a tile of rough ground could not be worked out (said once; /radar_dhground counts them)", error);
				}
			} finally {
				waiting.decrementAndGet();
				tile.complete(t);
			}
		}
	}

	/** Every second: half the permits held back while the server's average tick is over 45 ms, given back under 35. */
	private static void govern(net.minecraft.server.MinecraftServer server) {
		if (gate == null || server == null) return;
		float mspt = server.getAverageTickTime();
		int half = poolThreads / 2;
		if (mspt > 45 && heldBack < half && gate.tryAcquire(half - heldBack)) heldBack = half;
		else if (mspt < 35 && heldBack > 0) {
			gate.release(heldBack);
			heldBack = 0;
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
		if (ASKERS.isEmpty()) return;
		// (tiles kept for later: as many as there is room for, in the order they were asked)
		for (Map.Entry<ServerPlayer, DhGroundAsker> at : new ArrayList<>(ASKERS.entrySet())) {
			DhGroundAsker asker = at.getValue();
			if (asker.later.isEmpty() || at.getKey().hasDisconnected()) continue;
			long now = System.nanoTime();
			laterSince.clear();
			for (Long key : asker.later) {
				if (laterSince.size() >= 32) break;
				laterSince.put(key, asker.laterKeys.getOrDefault(key, now));
			}
			long[] keys = asker.next(32, now, staleLater);
			if (keys.length > 0) asked(at.getKey(), keys, at.getValue().colours, true);
		}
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
				DhGroundNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new DhGroundTilesPacket(here, batch.toArray(new DhGroundTile[0])));
				sent += batch.size();
			}
		}
		if (DhGroundConfig.meshTruth()) truthTick();
	}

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
		return kept == null ? t : t.withTruth(kept.clone());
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
			if (world == null || world.name != asker.world) continue;
			double reach = loadedReach(level);
			// (read again every fifth tick: chunks load slowly; the sending each tick)
			Long[] keys = tick % 5 == 0 && DhGroundTruth.budget() ? asker.sentColoured.toArray(new Long[0]) : new Long[0];
			for (int n = 0; n < keys.length && DhGroundTruth.budget(); n++) {
				int i = (asker.truthCursor + n) % keys.length;
				long key = keys[i];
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
				DhGroundNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new DhGroundTilesPacket(world.name, new DhGroundTile[] {t.withTruth(kept.clone())}));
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
		for (DhGroundWorld w : WORLDS.values()) if (w.disk != null) w.disk.close();
		ASKERS.clear();
		WORLDS.clear();
		RATE.forget();
		if (pool != null) pool.shutdownNow();
		pool = null;
		gate = null;
		heldBack = 0;
	}

	@SubscribeEvent
	public static void onCommands(RegisterCommandsEvent e) {
		e.getDispatcher().register(Commands.literal("radar_dhground").requires(s -> s.hasPermission(2)).executes(c -> {
			c.getSource().sendSuccess(() -> Component.literal(status()), false);
			return 1;
		}));
	}

	private static int laterNow() {
		int n = 0;
		for (DhGroundAsker a : ASKERS.values()) n += a.later.size();
		return n;
	}

	public static String status() {
		long n = made.get();
		int kept = 0;
		for (DhGroundWorld w : WORLDS.values()) kept += w.tiles.size() + w.coloured.size();
		double[] r = RATE.perSecond();
		return String.format(Locale.ROOT, "[DhGround] %s; last 10 s a second: worked out %.1f, sent %.1f, not answered %.1f; tiles worked out %d (%.1f ms each, %.1f ms of its thread's CPU, failed %d, in the making %d, kept %d, %d of them with no ground at all: the bottom of the world is not solid there); sent %d (%d of them known already); kept for later %d (now %d, dropped as kept too long %d); not answered: over the allowance and the room for later %d, out of range %d (%d of them riding), no ground to be had in that world %d; players asking %d",
			DhGroundConfig.server() ? "on" : "off (server.enabled = false)", r[0], r[1], r[2], n, n == 0 ? 0 : nanos.get() / 1e6 / n, n == 0 ? 0 : cpuNanos.get() / 1e6 / n, failed.get(), waiting.get(), kept, empty.get(), sent, known, keptForLater, laterNow(), staleLater[0], overBudget, outOfRange, outOfRangeRiding, noGround, ASKERS.size())
			+ (madeAhead > 0 ? "; made ahead of fast mesh clients " + madeAhead : "")
			+ stages()
			+ String.format(Locale.ROOT, "; tile threads %d (%d held back while ticks run long); disk cache %s; biome cache %d hits, %d misses; climate lattice asks %d, interpolated agreeing %d of %d checked", poolThreads, heldBack, diskStatus(), DhGroundMaker.CACHE_HITS.get(), DhGroundMaker.CACHE_MISSES.get(), DhGroundMaker.LATTICE_ASKS.get(), DhGroundMaker.CLIMATE_SAME.get(), DhGroundMaker.CLIMATE_ALL.get()) + climateTiers()
			+ (DhGroundConfig.meshTruth() ? String.format(Locale.ROOT, "; truth (loaded world's tops): read %.3f ms a tick on average, %.3f p99, %.3f at most (%d samples that tick; budget %.1f, %d samples a tick at most); its thread's CPU %.3f / %.3f / %.3f (%d samples that tick; %.0f ns a sample), samples %d, tiles gained %d, sent again %d, left for the next tick %d, kept %d", DhGroundTruth.ticks == 0 ? 0 : DhGroundTruth.spentAll / 1e6 / DhGroundTruth.ticks, DhGroundTruth.p99() / 1e6, DhGroundTruth.longest / 1e6, DhGroundTruth.longestSamples, DhGroundTruth.BUDGET_NS / 1e6, DhGroundTruth.SAMPLES_TICK, DhGroundTruth.ticks == 0 ? 0 : DhGroundTruth.cpuAll / 1e6 / DhGroundTruth.ticks, DhGroundTruth.cpuP99() / 1e6, DhGroundTruth.cpuLongest / 1e6, DhGroundTruth.cpuLongestSamples, DhGroundTruth.samples == 0 ? 0 : (double) DhGroundTruth.cpuAll / DhGroundTruth.samples, DhGroundTruth.samples, DhGroundTruth.gained, DhGroundTruth.pushed, DhGroundTruth.deferred, truthKept()) : "")
			+ (DhGroundMaker.TILES_CHECKED.get() > 0 ? String.format(Locale.ROOT, "; column cache proof: tiles %d checked, %d different; columns %d checked, %d different", DhGroundMaker.TILES_CHECKED.get(), DhGroundMaker.TILES_DIFFERENT.get(), DhGroundMaker.COLUMNS_CHECKED.get(), DhGroundMaker.COLUMNS_DIFFERENT.get()) : "");
	}
}
