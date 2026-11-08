package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.LoadedChunkScan;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.Ticket;
import net.minecraft.server.level.TicketType;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * CZ-3 chunk-ticket census: who keeps which chunk holders, and how fast tickets move (spark w3zWH1LOrx 10-27: ticket level
 * propagation took 19 % of the server thread, 30k-160k holders with 3-5 players, and a profile cannot say whose tickets).
 * Observation only: reads the DistanceManager's ticket map and player registrations, counts ticket adds/removes and holder
 * level changes (mixin.perf.MixinDistanceManagerCensus / MixinChunkMapCensus), changes nothing.
 * <p>
 * Every {@link #REPORT_TICKS} (and on {@code /radar_chunks}) the server thread copies each level's tickets (packed position,
 * level, group) and the background census thread works out with {@link ChunkTicketCoverage} how many holders / full chunks
 * each group covers and keeps alone; one log line per level, the whole table on the command. Groups are ticket types by name;
 * PLAYER tickets split into those near a connected player and the rest (fake players such as TAOV's AiBoundFakePlayer).
 * Off switch: {@code -Dradaraddon.chunkCensus=false}. Top-level, no inner classes (tick / EventBus path).
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ChunkTicketCensus {
	static final int REPORT_TICKS = 6000;
	private static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("radaraddon.chunkCensus"));
	private static final Object LOCK = new Object();
	/**
	 * TicketType -> two rows {adds, new tickets, removes, tickets gone, reach-weighted new}: [0] near a connected player (or any
	 * ticket of a type that is not player-driven), [1] player-driven ticket away from every connected player (fake players).
	 */
	private static final IdentityHashMap<Object, long[][]> CHURN = new IdentityHashMap<>();
	private static final IdentityHashMap<Object, Boolean> DRIVEN = new IdentityHashMap<>();
	/** Chunk x, z pairs of connected players, refreshed once a second on the server thread. */
	private static volatile int[] realChunks = new int[0];
	private static volatile int nearChunks = 10;
	private static long levelChanges, holdersCreated, loads, unloads, since = System.nanoTime();
	private static long serverTicks;
	private static volatile ExecutorService worker;
	private static Field ticketsField, playersField, distanceField, pendingField;
	/** DistanceManager -> its level, for the UNKNOWN sampler's "chunk already FULL" check. Weak both ways. */
	private static final java.util.WeakHashMap<Object, java.lang.ref.WeakReference<ServerLevel>> DM_LEVELS = new java.util.WeakHashMap<>();
	/** Ticket type -> census label; ticket name -> the type that owns the plain name (vanilla's first). Under LOCK. */
	private static final IdentityHashMap<Object, String> LABELS = new IdentityHashMap<>();
	private static final Map<String, Object> NAME_OWNERS = new HashMap<>();
	private static boolean fieldsResolved, fieldsLogged;

	private ChunkTicketCensus() {}

	public static boolean enabled() {
		return ENABLED;
	}

	/** DistanceManager.addTicket returned; {@code fresh}: the position holds one ticket more than before (not a refresh). */
	public static void noteAdd(TicketType<?> type, long pos, int level, boolean fresh) {
		synchronized (LOCK) {
			long[] c = rowFor(type, pos);
			c[0]++;
			if (fresh) {
				c[1]++;
				c[4] += reachArea(level);
			}
		}
	}

	/** DistanceManager.removeTicket returned; {@code gone}: the position holds one ticket less. */
	public static void noteRemove(TicketType<?> type, long pos, boolean gone) {
		synchronized (LOCK) {
			long[] c = rowFor(type, pos);
			c[2]++;
			if (gone) c[3]++;
		}
	}

	/**
	 * PERF-4: DistanceManager.addTicket is adding a vanilla UNKNOWN ticket (a main-thread chunk read that missed the chunk cache).
	 * Inside the sample budget: the calling class and whether that chunk was FULL already ({@link ChunkTicketSources}).
	 */
	public static void noteUnknown(Object distanceManager, long pos) {
		if (!ENABLED || !ChunkTicketSources.admitUnknown(System.nanoTime())) return;
		String caller = ChunkTicketSources.callerNow();
		ServerLevel level = levelOf(distanceManager);
		boolean ready = level == null || LoadedBlocks.chunkLoaded(level, (int) pos, (int) (pos >>> 32));
		ChunkTicketSources.noteUnknown(caller, ready);
	}

	/**
	 * PERF-4: a ticket of a type named "forced" is being added (vanilla FORCED straight into the DistanceManager, or a mod's own type
	 * of that name). Inside its own sample budget: the calling class, and the type's census label when it is not vanilla's.
	 */
	public static void noteForcedTicket(Object type) {
		if (!ENABLED || !ChunkTicketSources.admitForcedTicket(System.nanoTime())) return;
		ChunkTicketSources.noteForcedTicket(ChunkTicketSources.callerNow(), label(type));
	}

	/** Vanilla FORCED, or another ticket type that took the same name. */
	public static boolean forcedNamed(Object type) {
		return type == TicketType.FORCED || "forced".equals(String.valueOf(type));
	}

	/**
	 * Census name of a ticket type: its name, except that a second instance under a name already taken (vanilla's own first) gets
	 * "#" and its identity hash, so a mod's own "forced" type is counted apart from vanilla FORCED.
	 */
	static String label(Object type) {
		synchronized (LOCK) {
			String l = LABELS.get(type);
			if (l != null) return l;
			if (NAME_OWNERS.isEmpty()) {
				for (Object v : new Object[]{TicketType.START, TicketType.DRAGON, TicketType.PLAYER, TicketType.FORCED, TicketType.LIGHT,
						TicketType.PORTAL, TicketType.POST_TELEPORT, TicketType.UNKNOWN}) NAME_OWNERS.put(String.valueOf(v), v);
			}
			String n = String.valueOf(type);
			Object owner = NAME_OWNERS.putIfAbsent(n, type);
			l = owner == null || owner == type ? n : n + "#" + Integer.toHexString(System.identityHashCode(type));
			LABELS.put(type, l);
			return l;
		}
	}

	/** PERF-4: a forced chunk is being added (ServerLevel, add = true; mixin.perf.MixinServerLevelForcedCensus). */
	public static void noteForcedCall() {
		if (!ENABLED || !ChunkTicketSources.admitForced(System.nanoTime())) return;
		ChunkTicketSources.noteForcedCall(ChunkTicketSources.callerNow());
	}

	/** The level whose chunk map owns this DistanceManager (identity; rebuilt from the running server on a miss). */
	private static ServerLevel levelOf(Object distanceManager) {
		synchronized (LOCK) {
			java.lang.ref.WeakReference<ServerLevel> ref = DM_LEVELS.get(distanceManager);
			ServerLevel level = ref == null ? null : ref.get();
			if (level != null) return level;
			MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
			resolveFields();
			if (server == null || distanceField == null) return null;
			DM_LEVELS.clear();
			for (ServerLevel l : server.getAllLevels()) {
				try {
					Object dm = distanceField.get(l.getChunkSource().chunkMap);
					if (dm != null) DM_LEVELS.put(dm, new java.lang.ref.WeakReference<>(l));
					if (dm == distanceManager) level = l;
				} catch (Throwable t) {
					return null;
				}
			}
			return level;
		}
	}

	/** ChunkMap.updateChunkScheduling: one holder level change; {@code created} when it makes a new holder. */
	public static void noteSchedule(boolean created) {
		synchronized (LOCK) {
			levelChanges++;
			if (created) holdersCreated++;
		}
	}

	/**
	 * Player-driven tickets: vanilla PLAYER (simulation distance) and c2me notickvd's view-distance tickets, which go through the
	 * same ticket tracker. They are split by whether a connected player is near, the rest coming from fake players (TAOV AI).
	 */
	static boolean playerDriven(Object type) {
		if (type == TicketType.PLAYER) return true;
		String n = String.valueOf(type).toLowerCase(java.util.Locale.ROOT);
		return n.contains("no_tick") || n.contains("notick");
	}

	/** Under LOCK: the counter row of this ticket (player-driven decided once per type, no allocation per call). */
	private static long[] rowFor(Object type, long pos) {
		Boolean driven = DRIVEN.get(type);
		if (driven == null) DRIVEN.put(type, driven = playerDriven(type));
		long[][] rows = CHURN.get(type);
		if (rows == null) CHURN.put(type, rows = new long[2][5]);
		return rows[driven && !near(realChunks, (int) pos, (int) (pos >>> 32), nearChunks) ? 1 : 0];
	}

	static boolean near(int[] chunks, int x, int z, int d) {
		for (int i = 0; i + 1 < chunks.length; i += 2) if (Math.abs(chunks[i] - x) <= d && Math.abs(chunks[i + 1] - z) <= d) return true;
		return false;
	}

	/** Group name of one ticket for the coverage table. */
	static String groupName(Object type, boolean nearReal) {
		String n = type == TicketType.PLAYER ? "player" : label(type);
		return playerDriven(type) ? n + (nearReal ? "(real)" : "(other)") : n;
	}

	/** Holders one ticket of this level can reach (square of radius MAX_LEVEL - level). */
	static long reachArea(int level) {
		int r = ChunkTicketCoverage.MAX_LEVEL - level;
		if (r < 0) return 0;
		long side = 2L * r + 1;
		return side * side;
	}

	/** Tickets at one position of this DistanceManager (0 when unknown); the census mixin compares it before and after. */
	public static int ticketsAt(Object distanceManager, long pos) {
		resolveFields();
		if (ticketsField == null) return 0;
		try {
			Object map = ticketsField.get(distanceManager);
			if (!(map instanceof Long2ObjectMap<?> m)) return 0;
			Object set = m.get(pos);
			return set instanceof java.util.Collection<?> c ? c.size() : 0;
		} catch (Throwable t) {
			return 0;
		}
	}

	@SubscribeEvent
	public static void onChunkLoad(ChunkEvent.Load event) {
		if (!ENABLED || event.getLevel() == null || event.getLevel().isClientSide()) return;
		synchronized (LOCK) {
			loads++;
		}
	}

	@SubscribeEvent
	public static void onChunkUnload(ChunkEvent.Unload event) {
		if (!ENABLED || event.getLevel() == null || event.getLevel().isClientSide()) return;
		synchronized (LOCK) {
			unloads++;
		}
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent event) {
		if (!ENABLED || event.phase != TickEvent.Phase.END || event.getServer() == null) return;
		if (++serverTicks % 20 == 0) {
			List<ServerPlayer> players = event.getServer().getPlayerList().getPlayers();
			int[] at = new int[players.size() * 2];
			for (int i = 0; i < players.size(); i++) {
				at[2 * i] = players.get(i).chunkPosition().x;
				at[2 * i + 1] = players.get(i).chunkPosition().z;
			}
			realChunks = at;
			nearChunks = event.getServer().getPlayerList().getViewDistance() + 2;
		}
		if (serverTicks % REPORT_TICKS != 0) return;
		report(event.getServer(), null);
	}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("radar_chunks")
				.requires(s -> s.hasPermission(2))
				.executes(ctx -> {
					CommandSourceStack src = ctx.getSource();
					if (!ENABLED) {
						src.sendFailure(Component.literal("区块票普查已关闭（-Dradaraddon.chunkCensus=false）"));
						return 0;
					}
					src.sendSuccess(() -> Component.literal("区块票普查计算中（后台线程），结果稍后发出并写入日志"), false);
					report(src.getServer(), src);
					return 1;
				}));
	}

	/** Server thread: snapshot every level and the counters, then hand the arithmetic to the census thread. */
	static void report(MinecraftServer server, CommandSourceStack replyTo) {
		long now = System.nanoTime();
		long[] totals;
		Map<String, long[]> churn = new HashMap<>();
		synchronized (LOCK) {
			double secs = Math.max(1e-3, (now - since) / 1e9);
			totals = new long[]{levelChanges, holdersCreated, loads, unloads, Math.round(secs * 1000)};
			for (Map.Entry<Object, long[][]> e : CHURN.entrySet()) {
				long[][] rows = e.getValue();
				churn.merge(groupName(e.getKey(), true), rows[0].clone(), ChunkTicketCensus::sum);
				if (playerDriven(e.getKey())) churn.merge(groupName(e.getKey(), false), rows[1].clone(), ChunkTicketCensus::sum);
			}
			CHURN.clear();
			levelChanges = holdersCreated = loads = unloads = 0;
			since = now;
		}
		Map<String, long[]> unknownBy = new HashMap<>(), forcedBy = new HashMap<>(), forcedTicketsBy = new HashMap<>();
		long[][] sourceTotals = ChunkTicketSources.drain(unknownBy, forcedBy, forcedTicketsBy);
		double windowSecs = totals[4] / 1000.0;
		List<ChunkCensusSnapshot> snaps = new ArrayList<>();
		for (ServerLevel level : server.getAllLevels()) {
			ChunkCensusSnapshot s = snapshot(server, level);
			if (s != null) snaps.add(s);
		}
		ExecutorService w = worker();
		w.execute(() -> {
			List<String> lines = new ArrayList<>();
			List<String> sources = new ArrayList<>();
			try {
				lines.add(ChunkCensusSnapshot.ratesLine(totals, churn));
				for (ChunkCensusSnapshot s : snaps) s.describe(lines, replyTo != null);
				// PERF-4: who adds UNKNOWN tickets, where the forced chunks are and who forces new ones (log and command)
				ChunkTicketSources.describeUnknown(sources, sourceTotals[0], unknownBy, windowSecs);
				for (ChunkCensusSnapshot s : snaps)
					if (!s.forced.isEmpty()) sources.add(ChunkTicketSources.describeForced(s.dimension, s.forced.toLongArray()));
				sources.add(ChunkTicketSources.describeForcedTickets(sourceTotals[2], forcedTicketsBy));
				sources.add(ChunkTicketSources.describeForcedCalls(sourceTotals[1], forcedBy));
			} catch (Throwable t) {
				RadarAddonMod.LOGGER.warn("[ChunkCensus] report failed", t);
				lines.add("区块票普查失败：" + t);
			}
			List<String> logged = new ArrayList<>(replyTo != null ? lines : lines.subList(0, Math.min(lines.size(), 1 + snaps.size())));
			logged.addAll(sources);
			lines.addAll(sources);
			for (String line : logged) RadarAddonMod.LOGGER.info("[ChunkCensus] {}", line);
			if (replyTo != null) server.execute(() -> {
				for (String line : lines) replyTo.sendSuccess(() -> Component.literal(line), false);
			});
		});
	}

	private static long[] sum(long[] a, long[] b) {
		for (int i = 0; i < a.length; i++) a[i] += b[i];
		return a;
	}

	private static ExecutorService worker() {
		ExecutorService w = worker;
		if (w != null) return w;
		synchronized (LOCK) {
			if (worker == null) worker = Executors.newSingleThreadExecutor(r -> {
				Thread t = new Thread(r, "radaraddon-chunk-census");
				t.setDaemon(true);
				t.setPriority(Thread.MIN_PRIORITY);
				return t;
			});
			return worker;
		}
	}

	/** Server thread, a copy of what the census needs (a few ms for tens of thousands of tickets). */
	static ChunkCensusSnapshot snapshot(MinecraftServer server, ServerLevel level) {
		resolveFields();
		ChunkMap map = level.getChunkSource().chunkMap;
		Object dm;
		Long2ObjectMap<?> tickets;
		Long2ObjectMap<?> perChunk;
		try {
			dm = distanceField == null ? null : distanceField.get(map);
			tickets = dm == null || ticketsField == null ? null : (Long2ObjectMap<?>) ticketsField.get(dm);
			perChunk = dm == null || playersField == null ? null : (Long2ObjectMap<?>) playersField.get(dm);
		} catch (Throwable t) {
			return null;
		}
		if (tickets == null) return null;
		int holders = level.getChunkSource().getLoadedChunksCount();
		if (tickets.isEmpty() && holders == 0) return null; // an idle dimension: no line
		ChunkCensusSnapshot s = new ChunkCensusSnapshot(level.dimension().location().toString());
		s.holders = holders;
		s.ticking = level.getChunkSource().getTickingGenerated();
		try {
			Object pending = pendingField == null ? null : pendingField.get(map);
			s.pendingUnload = pending instanceof Map<?, ?> pm ? pm.size() : -1;
		} catch (Throwable t) {
			s.pendingUnload = -1;
		}
		Long2ObjectMap<?> visible = LoadedChunkScan.visibleMap(map);
		if (visible != null) {
			for (Object o : visible.values()) if (o instanceof ChunkHolder h && h.getTicketLevel() <= ChunkTicketCoverage.FULL_LEVEL) s.fullLevel++;
		}
		// Players registered for chunk tickets: connected ones, the rest (fake), removed ones, and any listed under more than one chunk.
		IdentityHashMap<Object, Integer> seen = new IdentityHashMap<>();
		List<Integer> realAt = new ArrayList<>();
		if (perChunk != null) {
			for (Long2ObjectMap.Entry<?> e : perChunk.long2ObjectEntrySet()) {
				if (!(e.getValue() instanceof java.util.Collection<?> players)) continue;
				for (Object o : players) {
					if (!(o instanceof ServerPlayer p)) continue;
					if (seen.merge(p, 1, Integer::sum) > 1) continue;
					boolean real = p.connection != null && server.getPlayerList().getPlayer(p.getUUID()) == p;
					if (real) {
						s.realPlayers++;
						long pos = e.getLongKey();
						realAt.add((int) pos);
						realAt.add((int) (pos >>> 32));
					} else {
						s.otherPlayers++;
						s.otherKinds.merge(p.getClass().getSimpleName(), 1, Integer::sum);
					}
					if (p.isRemoved()) s.removedPlayers++;
				}
			}
			for (Integer n : seen.values()) if (n > 1) s.multiRegistered++;
		}
		int d = server.getPlayerList().getViewDistance() + 2;
		int[] at = new int[realAt.size()];
		for (int i = 0; i < at.length; i++) at[i] = realAt.get(i);
		IdentityHashMap<Object, String[]> names = new IdentityHashMap<>(); // per type: {near a connected player / not driven, away}
		for (Long2ObjectMap.Entry<?> e : tickets.long2ObjectEntrySet()) {
			if (!(e.getValue() instanceof Iterable<?> set)) continue;
			long pos = e.getLongKey();
			int x = (int) pos, z = (int) (pos >>> 32);
			for (Object o : set) {
				if (!(o instanceof Ticket<?> t)) continue;
				String[] n = names.get(t.getType());
				if (n == null) {
					boolean driven = playerDriven(t.getType());
					names.put(t.getType(), n = new String[]{groupName(t.getType(), true), driven ? groupName(t.getType(), false) : null});
				}
				s.add(n[1] == null || near(at, x, z, d) ? n[0] : n[1], pos, t.getTicketLevel());
				if (n[0].equals("forced") || n[0].startsWith("forced#")) s.forced.add(pos); // vanilla FORCED and same-named types
			}
		}
		return s;
	}

	private static void resolveFields() {
		if (fieldsResolved) return;
		synchronized (LOCK) {
			if (fieldsResolved) return;
			ticketsField = field(net.minecraft.server.level.DistanceManager.class, "f_140761_");
			playersField = field(net.minecraft.server.level.DistanceManager.class, "f_140760_");
			distanceField = field(ChunkMap.class, "f_140145_");
			pendingField = field(ChunkMap.class, "f_140131_");
			fieldsResolved = true;
		}
	}

	private static Field field(Class<?> owner, String srg) {
		try {
			return ObfuscationReflectionHelper.findField(owner, srg);
		} catch (Throwable t) {
			if (!fieldsLogged) {
				fieldsLogged = true;
				RadarAddonMod.LOGGER.warn("[ChunkCensus] field {}.{} not found; that part of the census is skipped", owner.getSimpleName(), srg);
			}
			return null;
		}
	}
}
