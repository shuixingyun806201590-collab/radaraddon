package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsAheadConfig;
import it.unimi.dsi.fastutil.longs.LongIterator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.Ticket;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.lang.reflect.Method;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * VSPEED-2: nothing new is generated for a view that will be gone before it is made.
 * <p>
 * Vanilla gives a player's view its tickets a few at a time and takes each back when the chunk leaves the view. That holds
 * the work down for a player on foot. It does not for one carried at 200 m/s (measured in the container, one player on
 * one ship, 40 s): a chunk enters the view, is given its ticket, and leaves the view a second later, long before it is
 * made; but a chunk that has once been asked for whole is pinned by the "light" ticket of its own generation until that
 * generation is through. Every chunk the view ever swept is therefore made to the end, at the pace the machine makes
 * them, however long ago the player left: 2 400 such chunks were waiting when the flight ended, 20 000 chunks were held
 * loaded about them, the heap had grown by 1.5 GB, and they were then saved all at once.
 * <p>
 * So, while a player is that fast (the config's noNewChunksSpeed, by the clock), a chunk of its view gets its ticket
 * only if giving it generates nothing: the chunk and every chunk within AREA of it are saved whole (or loaded whole). A
 * flight over land that has been explored loads it as before; over land that has not, nothing is asked for. What was
 * left out is remembered, and asked for the vanilla way as soon as the reason is gone: the player has slowed down, a
 * player that is not fast has the chunk in view, or the look-ups have come back and the chunk is there after all.
 * <p>
 * "Saved whole" is read from the chunk's own "Status" on disk by vanilla's storage thread (ChunkScanAccess: pending
 * writes included, nothing but that one field parsed), a chunk once, a "no" asked again after RETRY ticks.
 * <p>
 * Entered from two mixins woven into vanilla: DistanceManager.runAllUpdates brackets a world's turn ({@link #begin},
 * {@link #end}); the player ticket tracker asks {@link #intercept} for each ticket it would give or take. Server thread.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ChunkDemand {
	/**
	 * A player ticket (level 31) wants the chunks within 2 of it whole, those at 3 with their features, those at 4 with
	 * their terrain. Whole within 4: nothing of that is still to be made.
	 */
	public static final int AREA = 4;
	private static final int RETRY = 600, LOOK_UPS_A_TICK = 96, LOOK_UPS_OUT = 512;
	private static final Map<Object, ChunkDemandWorld> BY_MANAGER = new IdentityHashMap<>(), BY_TRACKER = new IdentityHashMap<>();
	private static ChunkDemandWorld now;
	private static boolean replaying, broken, said;
	private static Method again, put;
	private static boolean handing, brokenView;
	private static final int OUT_MOST = 24, OUT_TICKS = 600;
	private static final Map<Object, Boolean> VIEW_TYPES = new IdentityHashMap<>();
	private static java.lang.reflect.Field viewField;
	private static boolean noView;

	private ChunkDemand() {
	}

	private static ChunkDemandWorld brakeReadTrace(ServerLevel level) {
		ChunkDemandWorld w = BY_MANAGER.get(level.getChunkSource().chunkMap.getDistanceManager());
		return w != null && w.traceBrakeColumns != null && RiderChunkGate.ticks() <= w.traceBrakeUntil ? w : null;
	}

	public static boolean tracingBrakeReads(ServerLevel level) {
		return brakeReadTrace(level) != null;
	}

	public static void traceBrakeRead(ServerLevel level, int x, int z, net.minecraft.world.level.chunk.ChunkStatus status, boolean create, boolean pendingFull) {
		ChunkDemandWorld w = brakeReadTrace(level);
		if (w == null) return;
		long key = ChunkPos.asLong(x, z);
		if (w.brake != null) w.brake.traceRead(x, z, status, create, pendingFull);
		if (!pendingFull || status != net.minecraft.world.level.chunk.ChunkStatus.FULL || w.traceReadCount >= 2
				|| (w.traceReadCount > 0 && key == w.traceReadKey)) return;
		boolean near = false;
		for (int i = 0; i < w.traceBrakeCount; i++) {
			long k = w.traceBrakeColumns[i];
			if (k == key) return;
			if (Math.abs((long) ChunkPos.getX(k) - x) <= 3 && Math.abs((long) ChunkPos.getZ(k) - z) <= 3) near = true;
		}
		if (!near) return;
		w.traceReadKey = key;
		w.traceReadCount++;
		String caller = StackWalker.getInstance().walk(frames -> frames.skip(2).limit(16)
				.map(f -> f.getClassName() + "." + f.getMethodName()).collect(java.util.stream.Collectors.joining(" <- ")));
		RadarAddonMod.LOGGER.info("[ChunkDemand] brake outside pending FULL ({}, {}) tick {} nano {} caller {}", x, z, RiderChunkGate.ticks(), System.nanoTime(), caller);
	}

	/** A world's distance manager is about to run its updates. */
	public static void begin(Object manager) {
		if (!RiderChunkGate.onServerThread()) return;
		ChunkDemandWorld w = BY_MANAGER.get(manager);
		if (w == null) w = find(manager);
		now = w;
		if (w != null && w.turned != RiderChunkGate.ticks()) {
			w.turned = RiderChunkGate.ticks();
			FastPlayerPlace.settle(manager);
			turn(w);
		}
	}

	public static void end() {
		now = null;
	}

	private static ChunkDemandWorld find(Object manager) {
		MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
		if (server == null) return null;
		for (ServerLevel level : server.getAllLevels()) {
			if (level.getChunkSource().chunkMap.getDistanceManager() != manager) continue;
			ChunkDemandWorld w = new ChunkDemandWorld(level);
			BY_MANAGER.put(manager, w);
			return w;
		}
		return null;
	}

	/**
	 * Vanilla's player ticket tracker is about to give (`give`) or take back the ticket of a view chunk. True: leave it be,
	 * this has it (held back, or never given and so nothing to take back).
	 */
	public static boolean intercept(Object tracker, long pos, boolean give) {
		// (the tracker's own world where it is known: `now` stands only while a world's updates run to their end)
		ChunkDemandWorld w = BY_TRACKER.get(tracker);
		if (w == null) w = now;
		if (w == null || replaying || !RiderChunkGate.onServerThread()) return false;
		if (!give && w.primeOwner != null && w.primeKey == pos) w.primeOwner = null;
		if (!give && w.recovery != null) w.recovery.removed(pos);
		if (!give && w.brake != null) {
			var leaving = w.brake.get(pos);
			if (leaving != null) leaving.close(w, "left_view", RiderChunkGate.ticks());
		}
		if (!give) return w.held.remove(pos);
		if (w.tracker == null) {
			w.tracker = tracker;
			BY_TRACKER.put(tracker, w);
		}
		if (broken || !holds(w, ChunkPos.getX(pos), ChunkPos.getZ(pos))) return false;
		if (again == null && !resolve(tracker)) return false;
		w.held.add(pos);
		w.heldEver++;
		return true;
	}

	/**
	 * Any ticket is about to be put on a chunk (`add`) or taken off it, at the world's distance manager. A view ticket of
	 * another mod's own kind (C2ME's no-tick view distance: its "c2me_no_tick_vd" covers the view beyond the simulation
	 * distance, a ticket a chunk, a few at a time, taken back when the chunk leaves the view, and so leaves the same work
	 * behind as vanilla's does) is held back by the same rule as vanilla's player ticket, and put on after all when the
	 * reason is gone, a few at a time. True: leave it be. (C2ME, 0.2.0 alpha 12 read: with no ticket there is no chunk holder, and its own
	 * wait for the chunk ends at once; when it takes the ticket back, there is none to take.) Vanilla's own player ticket
	 * is not handled here: see {@link #intercept}.
	 */
	public static boolean interceptView(Object manager, long pos, Ticket<?> ticket, boolean add) {
		if (handing || ticket == null) return false;
		Object type = ticket.getType();
		// (the commonest first, without the look-up: its name would not match either)
		if (type == TicketType.PLAYER) return false;
		Boolean view = VIEW_TYPES.get(type);
		if (view == null) {
			String name = String.valueOf(type).toLowerCase(java.util.Locale.ROOT);
			VIEW_TYPES.put(type, view = name.contains("no_tick") || name.contains("notick"));
		}
		if (!view || !RiderChunkGate.onServerThread()) return false;
		ChunkDemandWorld w = BY_MANAGER.get(manager);
		if (w == null) w = find(manager);
		if (w == null) return false;
		if (!add) {
			w.handedAt.remove(pos);
			return w.heldView.remove(pos) != null;
		}
		if (brokenView || !holds(w, ChunkPos.getX(pos), ChunkPos.getZ(pos))) return false;
		if (put == null && !resolvePut()) return false;
		w.manager = manager;
		w.heldView.put(pos, ticket);
		w.heldViewEver++;
		return true;
	}

	/** Vanilla's own "put this ticket on this chunk" of the distance manager (package-private; named differently in the game as shipped). */
	private static boolean resolvePut() {
		for (String name : new String[]{"m_140784_", "addTicket"}) {
			try {
				Method m = net.minecraft.server.level.DistanceManager.class.getDeclaredMethod(name, long.class, Ticket.class);
				m.setAccessible(true);
				put = m;
				return true;
			} catch (ReflectiveOperationException | RuntimeException e) {
				// the other name
			}
		}
		brokenView = true;
		RadarAddonMod.LOGGER.warn("[ChunkDemand] vanilla's ticket method was not found; other mods' view tickets are not held back");
		return false;
	}

	/** What of another mod's view tickets was held back and need not be any more: put on, nearest first, a few at a time. */
	private static void handBackView(ChunkDemandWorld w) {
		if (w.heldView.isEmpty() || w.manager == null || put == null) return;
		// No more than OUT_MOST out at a time, a chunk counting until it is loaded (or OUT_TICKS have gone by): the mod whose
		// tickets these are gives them a few at a time for a reason, and all of a view put on at once is the very pile of
		// work this is here to prevent (seen in the container with C2ME: six players stopped for eight seconds and flew
		// on, 1 400 tickets were handed back in three seconds, and 2 100 chunks were left to be made to the end).
		long tick = RiderChunkGate.ticks();
		if (!w.handedAt.isEmpty()) {
			for (it.unimi.dsi.fastutil.longs.LongIterator out = w.handedAt.keySet().iterator(); out.hasNext(); ) {
				long pos = out.nextLong();
				if (tick - w.handedAt.get(pos) > OUT_TICKS || w.level.getChunkSource().getChunkNow(ChunkPos.getX(pos), ChunkPos.getZ(pos)) != null) out.remove();
			}
		}
		// Up to twelve extra slots only for the rider's immediate view, even if older outer requests are still in flight.
		if (w.recovery != null && !brokenView) {
			w.recovery.returnNearViews(w, tick, OUT_MOST + 12 - w.handedAt.size());
			if (brokenView) return;
		}
		int room = Math.min(OUT_MOST - w.handedAt.size(), TerrainPacing.outerLimit(OUT_MOST, w.terrainPressure));
		if (room <= 0) return;
		int done = 0, waiting = 0;
		for (it.unimi.dsi.fastutil.objects.ObjectIterator<it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry<Object>> it = w.heldView.long2ObjectEntrySet().fastIterator(); it.hasNext(); ) {
			it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry<Object> e = it.next();
			long pos = e.getLongKey();
			int cx = ChunkPos.getX(pos), cz = ChunkPos.getZ(pos);
			int why = why(w, cx, cz);
			if (why == 0) continue;
			boolean local = w.recovery != null && w.recovery.local(cx, cz);
			if (local && !w.recovery.canReturnView(cx, cz)) {
				// Recovery admission, not distance, withheld this one; it must not grow the normal search ring.
				continue;
			}
			if (done >= room || (RiderChunkGate.viewers(w.dimension, cx, cz, 64) >> 2) > w.ring) {
				waiting++;
				continue;
			}
			Object ticket = e.getValue();
			it.remove();
			done++;
			if (local) w.recovery.returnedView();
			replayView(w, pos, ticket, why, tick);
			if (brokenView) return;
		}
		// (nothing left to hand back: start from the players again next time; some left further out: a ring further)
		w.ring = waiting == 0 ? 0 : done < room ? Math.min(64, w.ring + 1) : w.ring;
	}

	static boolean returnNearView(ChunkDemandWorld w, int x, int z, long tick, boolean early) {
		long key = ChunkPos.asLong(x, z);
		if (brokenView || w.heldView.get(key) == null) return false;
		int reason = why(w, x, z);
		if (reason == 0) {
			if (!early || !knownAbsent(w, x, z, key)) return false;
			reason = 5;
		}
		replayView(w, key, w.heldView.remove(key), reason, tick);
		return !brokenView;
	}

	private static void replayView(ChunkDemandWorld w, long pos, Object ticket, int reason, long tick) {
		w.releasedViewEver++;
		w.releasedWhy[reason]++;
		w.handedAt.put(pos, tick);
		handing = true;
		try {
			put.invoke(w.manager, pos, ticket);
		} catch (ReflectiveOperationException | RuntimeException x) {
			brokenView = true;
			RadarAddonMod.LOGGER.error("[ChunkDemand] could not put a held view ticket on its chunk; other mods' view tickets are no longer held back in this run", x);
		} finally {
			handing = false;
		}
	}

	/** Is the ticket of this view chunk to be held back now? */
	private static boolean holds(ChunkDemandWorld w, int cx, int cz) {
		return why(w, cx, cz) == 0;
	}

	/** 0: the ticket of this view chunk is to be held back now. Or why not: 1 the switch is off, 2 nobody is too fast, 3 a player that is not fast has it in view, 4 it is saved whole with all about it. */
	private static int why(ChunkDemandWorld w, int cx, int cz) {
		if (!VsAheadConfig.noNewChunks()) return 1;
		return why(w, cx, cz, RiderChunkGate.viewers(w.dimension, cx, cz, view(w)));
	}

	private static int why(ChunkDemandWorld w, int cx, int cz, int v) {
		if ((v & 1) == 0) return 2;
		if ((v & 2) != 0) return 3;
		return saved(w, cx, cz, AREA) ? 4 : 0;
	}

	/**
	 * How many chunks from a player a view chunk can be, and one more (the players' places are a tick old). The tracker's own
	 * number where it can be read (it gives tickets as far as its "viewDistance" less 2); the server's setting otherwise.
	 */
	private static int view(ChunkDemandWorld w) {
		long tick = RiderChunkGate.ticks();
		if (w.viewAt == tick) return w.view;
		int v = w.level.getServer().getPlayerList().getViewDistance() + 2;
		if (w.tracker != null && !noView) {
			try {
				if (viewField == null) {
					for (String name : new String[]{"f_140905_", "viewDistance"}) {
						try {
							viewField = w.tracker.getClass().getDeclaredField(name);
							viewField.setAccessible(true);
							break;
						} catch (NoSuchFieldException e) {
							// the other name
						}
					}
				}
				if (viewField == null) noView = true;
				else {
					w.vanillaRadius = viewField.getInt(w.tracker);
					v = Math.max(v, w.vanillaRadius - 1);
				}
			} catch (ReflectiveOperationException | RuntimeException e) {
				w.vanillaRadius = -1;
				noView = true;
			}
		}
		w.viewAt = tick;
		return w.view = v;
	}

	/**
	 * Are the chunk (cx, cz) and all within `radius` of it saved whole or loaded whole, as far as is known now? What is not
	 * known yet is looked up (the answer is there some ticks later) and counts as "no" until then. For whoever would ask for
	 * chunks about something too fast for them to be made: a ticket there generates nothing if this says yes.
	 */
	public static boolean saved(ServerLevel level, int cx, int cz, int radius) {
		if (level == null || !RiderChunkGate.onServerThread()) return false;
		ChunkDemandWorld w = BY_MANAGER.get(level.getChunkSource().chunkMap.getDistanceManager());
		if (w == null) w = find(level.getChunkSource().chunkMap.getDistanceManager());
		return w != null && saved(w, cx, cz, radius);
	}

	private static boolean saved(ChunkDemandWorld w, int cx, int cz, int radius) {
		long pos = ChunkPos.asLong(cx, cz), tick = RiderChunkGate.ticks();
		if (radius == AREA) {
			if (w.areaWhole.contains(pos)) return true;
			if (w.areaNot.get(pos) > tick) return false;
		}
		// (the chunk itself first: over land that was never made, its "no" settles it with one look-up)
		int own = known(w, cx, cz, tick);
		boolean all = own > 0, unknown = own == 0;
		if (own > 0) {
			around:
			for (int dx = -radius; dx <= radius; dx++) {
				for (int dz = -radius; dz <= radius; dz++) {
					if (dx == 0 && dz == 0) continue;
					int k = known(w, cx + dx, cz + dz, tick);
					if (k > 0) continue;
					all = false;
					if (k < 0) {
						unknown = false;
						break around;
					}
					unknown = true;
				}
			}
		}
		if (radius == AREA) {
			if (all) w.areaWhole.add(pos);
			else if (!unknown) w.areaNot.put(pos, tick + RETRY);
		}
		return all;
	}

    /** No ticket or chunk generation. Existing-region scans share the view gate's bounded I/O queue. */
    public static boolean ungeneratedForFlight(ServerLevel level, int cx, int cz) {
        if (!RiderChunkGate.onServerThread() || level.getChunkSource().getChunkNow(cx, cz) != null) return false;
        var manager = level.getChunkSource().chunkMap.getDistanceManager();
        ChunkDemandWorld w = BY_MANAGER.get(manager);
        if (w == null) w = find(manager);
        if (w == null || w.priorHistoryFull) return false;
        long key = ChunkPos.asLong(cx, cz), tick = RiderChunkGate.ticks();
        if (w.whole.contains(key) || w.previouslyUnloaded.contains(key)) return false;
        if (w.absent.get(key) > tick || !region(w, cx >> 5, cz >> 5, tick)) return true;
        known(w, cx, cz, tick);
        return false;
    }

    public static void noteFlightChunkUnload(ServerLevel level, long key) {
        var manager = level.getChunkSource().chunkMap.getDistanceManager();
        ChunkDemandWorld w = BY_MANAGER.get(manager);
        if (w == null) w = find(manager);
        if (w == null || w.priorHistoryFull) return;
        w.absent.remove(key);
        // A chunk can be waiting for its first save after getChunkNow() stops finding it.
        if (w.previouslyUnloaded.size() < 262144) w.previouslyUnloaded.add(key);
        else w.priorHistoryFull = true;
    }

	/** 1 saved or loaded whole, -1 not, 0 not known yet (and looked up, if there is room for one more look-up). */
	private static int known(ChunkDemandWorld w, int cx, int cz, long tick) {
		long pos = ChunkPos.asLong(cx, cz);
		if (w.whole.contains(pos)) return 1;
		if (w.not.get(pos) > tick) return -1;
		if (w.asked.contains(pos)) return 0;
		if (w.level.getChunkSource().getChunkNow(cx, cz) != null) {
			w.whole.add(pos);
			return 1;
		}
		// (no region file: nothing of that region was ever saved; and asking the storage for a chunk of it would leave an empty
		// file behind, one for every region a flight crosses)
		if (!region(w, cx >> 5, cz >> 5, tick)) {
			w.not.put(pos, tick + RETRY);
			return -1;
		}
		if (w.askedThisTick >= (LOOK_UPS_A_TICK >> w.terrainPressure)
                || w.asked.size() >= (LOOK_UPS_OUT >> w.terrainPressure)) return 0;
		w.askedThisTick++;
		w.asked.add(pos);
		w.lookedUp++;
		CollectFields status = new CollectFields(new FieldSelector(StringTag.TYPE, "Status"));
		try {
			w.level.getChunkSource().chunkMap.chunkScanner().scanChunk(new ChunkPos(cx, cz), status).whenComplete((nothing, failed) -> {
				long is = -1;
				if (failed == null) {
					Tag tag = status.getResult();
					String s = tag instanceof CompoundTag c ? c.getString("Status") : "";
					is = s.equals("minecraft:full") || s.equals("full") ? 1 : 0;
				}
				w.results.add(new long[]{pos, is, failed == null && status.getResult() == null ? 1 : 0});
			});
		} catch (RuntimeException e) {
			w.results.add(new long[]{pos, -1});
		}
		return 0;
	}

	/** Is there a file of the region (rx, rz) of this world? Asked of the disk once in RETRY ticks a region. */
	private static boolean region(ChunkDemandWorld w, int rx, int rz, long tick) {
		long key = ChunkPos.asLong(rx, rz), was = w.regions.get(key);
		// (kept as: the tick it was asked at, doubled, and one more if the file was there)
		if (was != 0 && tick - (was >> 1) < RETRY) return (was & 1) != 0;
		boolean is;
		try {
			if (w.regionDir == null) w.regionDir = net.minecraft.world.level.dimension.DimensionType.getStorageFolder(w.level.dimension(), w.level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)).resolve("region");
			is = !java.nio.file.Files.notExists(w.regionDir.resolve("r." + rx + "." + rz + ".mca"));
		} catch (RuntimeException e) {
			// (a path that cannot be made: let the storage answer)
			is = true;
		}
		w.regions.put(key, Math.max(1, tick) << 1 | (is ? 1 : 0));
		return is;
	}

	/** Once a tick, a world: the look-ups that came back; then what was held back and need not be any more. */
	private static void turn(ChunkDemandWorld w) {
		long tick = RiderChunkGate.ticks();
		w.askedThisTick = 0;
        // Sample once per world tick. Only optional status reads and outer
        // hand-backs are paced. Do not withhold near recovery or cancel submitted I/O.
        var server = w.level.getServer();
        w.terrainPressure = Math.max(FlightWorkPressure.backgroundLevel(), Math.max(server.getAverageTickTime() >= 45f ? 1 : 0,
                server.isDedicatedServer() ? 0 : TerrainPacing.integrated(System.nanoTime())));
		if (w.primeOwner != null && (w.primeOwner.dimension != w.dimension || w.primeOwner.lead == null || !w.primeOwner.lead.valid()
				|| tick - w.primeOwner.brakeSampleTick > 1 || tick - w.primeTick >= 60 || !VsAheadConfig.noNewChunks()
				|| RiderChunkGate.sharesRecoveryView(w.level, w.primeOwner, view(w)))) w.primeOwner = null;
		if (w.brake != null) w.brake.poll(w, tick);
		if (w.recovery != null) w.recovery.turn(w, tick, view(w));
		for (long[] r = w.results.poll(); r != null; r = w.results.poll()) {
			w.asked.remove(r[0]);
            if (r.length > 2 && r[2] == 1 && !w.previouslyUnloaded.contains(r[0])) w.absent.put(r[0], tick + RETRY);
			if (r[1] > 0) {
				w.whole.add(r[0]);
				w.not.remove(r[0]);
			} else {
				w.not.put(r[0], tick + RETRY);
				if (r[1] < 0 && w.lookUpsFailed++ == 0) RadarAddonMod.LOGGER.warn("[ChunkDemand] a chunk's status could not be read from disk (taken for not saved; counted in /radar_vsahead)");
			}
		}
		if (tick % 1200 == 0) {
			w.not.values().removeIf(until -> until <= tick);
			w.areaNot.values().removeIf(until -> until <= tick);
            w.absent.values().removeIf(until -> until <= tick);
			if (w.regions.size() > 20_000) w.regions.clear();
			// (a long session over a lot of land: what was known is looked up again when it is next wanted)
			if (w.whole.size() > 400_000) w.whole.clear();
			if (w.areaWhole.size() > 400_000) w.areaWhole.clear();
		}
		if ((tick & 1) == 0) handBackView(w);
		if (w.held.isEmpty() || (tick & 1) != 0 || w.tracker == null || again == null) return;
		replayVanilla(w);
	}

	private static void replayVanilla(ChunkDemandWorld w) {
		// Slowing down can make the entire view eligible in one update. Bound the submissions to vanilla's
		// own throttle as well as the work it accepts. Recheck the current view on every pass so re-acceleration
		// and vanilla's removals still cancel demand before it is submitted.
		final int batch = ChunkDemandWorld.REPLAYS_PER_TURN;
		boolean enabled = VsAheadConfig.noNewChunks();
		int viewRange = enabled ? view(w) : 64;
		java.util.Arrays.fill(w.replayCounts, 0);
		for (LongIterator it = w.held.iterator(); it.hasNext(); ) {
			long pos = it.nextLong();
			int cx = ChunkPos.getX(pos), cz = ChunkPos.getZ(pos);
			// Range only controls the slow-view bit. The distance in the high bits is independent of it.
			int viewers = RiderChunkGate.viewers(w.dimension, cx, cz, viewRange);
			int near = viewers >> 2;
			int priority = Math.max(0, Math.min(near, 32));
			boolean local = w.recovery != null && w.recovery.local(cx, cz);
			if (!local && w.replayCounts[priority] == batch) continue;
			int reason = enabled ? why(w, cx, cz, viewers) : 1;
			if (reason == 0) continue;
			if (local) {
				w.recovery.offer(pos, cx, cz, priority, reason);
				continue;
			}
			int slot = priority * batch + w.replayCounts[priority]++;
			w.replayKeys[slot] = pos;
			w.replayReasons[slot] = (byte) reason;
		}
		int left = TerrainPacing.outerLimit(batch, w.terrainPressure) - (w.recovery != null && w.recovery.running() ? w.recovery.returnPlayer(w) : 0);
		for (int priority = 0; priority < w.replayCounts.length && left > 0; priority++) {
			for (int i = 0; i < w.replayCounts[priority] && left > 0; i++) {
				int slot = priority * batch + i;
				long pos = w.replayKeys[slot];
				if (replayOne(w, pos, priority, w.replayReasons[slot])) left--;
				if (broken) return;
			}
		}
	}

	static boolean replayOne(ChunkDemandWorld w, long pos, int priority, int reason) {
		if (!w.held.remove(pos)) return false;
		replaying = true;
		try {
			again.invoke(w.tracker, pos, priority, false, true);
			if (w.brake != null) {
				var returned = w.brake.get(pos);
				if (returned != null) {
					returned.handedBack = true;
					returned.trace("natural_player_request", RiderChunkGate.ticks());
				}
			}
			w.releasedEver++;
			w.releasedWhy[reason]++;
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			broken = true;
			RadarAddonMod.LOGGER.error("[ChunkDemand] could not hand a view chunk back to vanilla; holding back is off for this run (chunks held back so far are asked for again when their view next changes)", e);
			return false;
		} finally {
			replaying = false;
		}
	}

	/** Advance at most one existing forward PLAYER request while its FULL area is still clear of the rider. */
	static boolean primeForward(ServerLevel level, RiderTrack rider, int x, int z) {
		if (broken || again == null || !VsAheadConfig.noNewChunks() || !RiderChunkGate.onServerThread()
				|| !BrakeTerrain.supported() || !rider.beforeFullArea(x, z)) return false;
		var cache = level.getChunkSource();
		ChunkDemandWorld w = BY_MANAGER.get(cache.chunkMap.getDistanceManager());
		long tick = RiderChunkGate.ticks(), key = ChunkPos.asLong(x, z);
		if (w == null || w.tracker == null || w.primeOwner != null || w.brake != null || w.recovery != null || tick - w.lastBrake < 40
				|| rider.dimension != w.dimension || !RiderChunkGate.stillTooFast(rider)
				|| RiderChunkGate.sharesRecoveryView(level, rider, view(w)) || noView) return false;
		long distance = Math.max(Math.abs((long) x - rider.brakeViewX), Math.abs((long) z - rider.brakeViewZ));
		if (distance > w.vanillaRadius || !w.held.contains(key) || !knownAbsent(w, x, z, key) || cache.hasChunk(x, z) || cache.getChunkNow(x, z) != null) {
			if (BrakeTerrain.TRACE && rider.lead != null && rider.lead.traceSkipped()) {
				RadarAddonMod.LOGGER.info("[ChunkDemand] recovery approach skipped ({}, {}) distance {} radius {} held {} knownAbsent {} pendingOrFull {} resident {} tick {}",
						x, z, distance, w.vanillaRadius, w.held.contains(key), knownAbsent(w, x, z, key), cache.hasChunk(x, z), cache.getChunkNow(x, z) != null, tick);
			}
			return false;
		}
		if (!replayOne(w, key, (int) Math.min(32, distance), 5)) return false;
		w.primeOwner = rider;
		w.primeKey = key;
		w.primeTick = tick;
		if (BrakeTerrain.TRACE) RadarAddonMod.LOGGER.info("[ChunkDemand] recovery approaching natural ({}, {}) view ({}, {}) distance {} tick {} nano {}",
				x, z, rider.brakeViewX, rider.brakeViewZ, distance, tick, System.nanoTime());
		return true;
	}

	static void braking(ServerLevel level, RiderTrack rider, int cx, int cz, int viewX, int viewZ) {
		if (!RiderChunkGate.onServerThread()) return;
		ChunkDemandWorld w = BY_MANAGER.get(level.getChunkSource().chunkMap.getDistanceManager());
		long tick = RiderChunkGate.ticks();
		if (BrakeTerrain.TRACE) RadarAddonMod.LOGGER.info("[ChunkDemand] brake candidate tick {} seed ({}, {}) view ({}, {}) tracker {} replay {} busy {} cooldown {}",
				tick, cx, cz, viewX, viewZ, w != null && w.tracker != null, !broken && again != null,
				w != null && w.brake != null, w != null && tick - w.lastBrake < 40);
		if (!VsAheadConfig.noNewChunks() || broken || again == null || !BrakeTerrain.supported()) return;
		if (w == null || w.brake != null || w.tracker == null || tick - w.lastBrake < 40) return;
		if (rider.dimension != w.dimension || !rider.keepsApproach(tick) || !RiderChunkGate.stillTooFast(rider)
				|| RiderChunkGate.sharesRecoveryView(level, rider, view(w))) return;
		BrakePreparation.start(w, rider, cx, cz, viewX, viewZ, tick);
	}

	/** Evidence already collected for natural view requests. Unknown, saved and previously unloaded columns stay vanilla. */
	static boolean knownAbsent(ChunkDemandWorld w, int cx, int cz, long key) {
		if (w.priorHistoryFull || w.whole.contains(key) || w.previouslyUnloaded.contains(key)) return false;
		long tick = RiderChunkGate.ticks(), region = w.regions.get(ChunkPos.asLong(cx >> 5, cz >> 5));
		return w.absent.get(key) > tick || (region != 0 && (region & 1) == 0 && tick - (region >> 1) < RETRY);
	}

	enum HeldRiderDemand { NONE, UNRESOLVED, COLD }

	static HeldRiderDemand heldRiderDemand(ChunkDemandWorld w, int viewX, int viewZ) {
		if (w.held.isEmpty() || noView || w.vanillaRadius < 0 || w.priorHistoryFull) return HeldRiderDemand.NONE;
		HeldRiderDemand demand = HeldRiderDemand.NONE;
		var cache = w.level.getChunkSource();
		for (LongIterator it = w.held.iterator(); it.hasNext();) {
			long key = it.nextLong();
			int cx = ChunkPos.getX(key), cz = ChunkPos.getZ(key);
			if (Math.abs((long) cx - viewX) > w.vanillaRadius || Math.abs((long) cz - viewZ) > w.vanillaRadius
					|| w.whole.contains(key) || w.previouslyUnloaded.contains(key)) continue;
			boolean absent = knownAbsent(w, cx, cz, key);
			if ((!absent && demand == HeldRiderDemand.UNRESOLVED) || cache.hasChunk(cx, cz) || cache.getChunkNow(cx, cz) != null) continue;
			if (absent) return HeldRiderDemand.COLD;
			demand = HeldRiderDemand.UNRESOLVED;
		}
		return demand;
	}

	static boolean preparable(ChunkDemandWorld w, int cx, int cz, int viewX, int viewZ) {
		if (!VsAheadConfig.noNewChunks() || broken) return false;
		int ownerDistance = Math.max(Math.abs(cx - viewX), Math.abs(cz - viewZ));
		if (ownerDistance > 4 || !w.held.contains(ChunkPos.asLong(cx, cz))) return false;
		var cache = w.level.getChunkSource();
		if (cache.hasChunk(cx, cz) || cache.getChunkNow(cx, cz) != null) return false;
		int range = view(w);
		// A held key is global to this world: prove this particular rider also requests it.
		if (noView || ownerDistance > w.vanillaRadius) return false;
		int viewers = RiderChunkGate.viewers(w.dimension, cx, cz, range);
		// A slow viewer of this area or a saved neighbourhood already follows the regular return path.
		return why(w, cx, cz, viewers) == 0 && knownAbsent(w, cx, cz, ChunkPos.asLong(cx, cz));
	}

	/** Vanilla's own "give or take the player ticket of this chunk" (private; named differently in the game as shipped). */
	private static boolean resolve(Object tracker) {
		for (String name : new String[]{"m_140918_", "onLevelChange"}) {
			try {
				Method m = tracker.getClass().getDeclaredMethod(name, long.class, int.class, boolean.class, boolean.class);
				m.setAccessible(true);
				again = m;
				return true;
			} catch (ReflectiveOperationException | RuntimeException e) {
				// the other name
			}
		}
		broken = true;
		if (!said) {
			said = true;
			RadarAddonMod.LOGGER.warn("[ChunkDemand] vanilla's player ticket method was not found; nothing is held back (noNewChunksWhileFast has no effect)");
		}
		return false;
	}

	@SubscribeEvent
	public static void onServerStopping(net.minecraftforge.event.server.ServerStoppingEvent e) {
		for (ChunkDemandWorld w : BY_MANAGER.values()) {
			w.primeOwner = null;
			if (w.brake != null) w.brake.close(w, "stopping", RiderChunkGate.ticks());
			if (w.recovery != null) w.recovery.finish(w, "stopping", RiderChunkGate.ticks());
		}
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload e) {
		if (!(e.getLevel() instanceof ServerLevel level)) return;
		ChunkDemandWorld unloading = BY_MANAGER.get(level.getChunkSource().chunkMap.getDistanceManager());
		if (unloading != null && unloading.brake != null) unloading.brake.close(unloading, "unload", RiderChunkGate.ticks());
		if (unloading != null && unloading.recovery != null) unloading.recovery.finish(unloading, "unload", RiderChunkGate.ticks());
		BY_MANAGER.values().removeIf(w -> w.level == level);
		BY_TRACKER.values().removeIf(w -> w.level == level);
		if (now != null && now.level == level) now = null;
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent e) {
		BY_MANAGER.clear();
		BY_TRACKER.clear();
		now = null;
		replaying = false;
		broken = false;
		again = null;
		viewField = null;
		noView = false;
		put = null;
		handing = false;
		brokenView = false;
		VIEW_TYPES.clear();
	}

	/** One line for /radar_vsahead and the bench, a world; null if the world has not been seen. */
	public static String status(ServerLevel level) {
		ChunkDemandWorld w = BY_MANAGER.get(level.getChunkSource().chunkMap.getDistanceManager());
		if (w == null) return null;
		return String.format(java.util.Locale.ROOT, "view chunks held back now %d (ever %d, handed back %d), of other mods' view tickets %d (ever %d, handed back %d); handed back because: switched off %d, nobody too fast any more %d, a slow player looks %d, saved %d, braking rider priority %d; looked up on disk %d (%d waiting, %d failed), known saved whole %d%s",
				w.held.size(), w.heldEver, w.releasedEver, w.heldView.size(), w.heldViewEver, w.releasedViewEver, w.releasedWhy[1], w.releasedWhy[2], w.releasedWhy[3], w.releasedWhy[4], w.releasedWhy[5],
				w.lookedUp, w.asked.size(), w.lookUpsFailed, w.whole.size(), broken || brokenView ? "; OFF in part: a vanilla ticket method was not found" : "");
	}
}
