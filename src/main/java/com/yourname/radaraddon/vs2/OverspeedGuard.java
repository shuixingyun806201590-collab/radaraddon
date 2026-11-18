package com.yourname.radaraddon.vs2;

import com.mojang.brigadier.CommandDispatcher;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiFarKeep;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

/**
 * VSPEED-1 (docs/ai/tasks/2026-11-17-vspeed1-overspeed-chunks.md 3.1-3.3): fast crewed VS ships and the terrain ahead of them.
 * VS 2.3 takes a chunk into physics only when it ticks and is a key of the ticket map; a ship reaching one that is not in physics
 * meets solid terrain and stops dead (container: 168-773 such hits per run at 100-400 m/s, real speed 21-33 m/s). Vanilla lets a
 * dimension have only 4 player-view chunks on their way at once. Here, once a tick at the end of the server tick:
 * <ul>
 * <li>scope: ships with a real player (PlayerList, not a spectator) inside their world box grown by 2 / 3 / 2 m; not hulls whose
 * chunks AiFarKeep holds (AI aircraft); nothing for pilotless ships;</li>
 * <li>hysteresis: fast from onSpeed; no longer fast only after offTicks below offSpeed;</li>
 * <li>lane (option A): a radius-1 ticket of our own on each chunk the hull sweeps in laneSeconds, near first, while the ship has
 * fewer than inflightPerShip of them still not ticking (and the world fewer than inflightGlobal), scaled down by the tick time:
 * only the next few chunks the ship is about to reach are being generated at any time;</li>
 * <li>limit (option E): the columns round the hull and along the lane that are in physics for bakeTicks go to the ship's
 * {@link VsOverspeedInducer} through {@link VsPhysics#speedLimit}.</li>
 * </ul>
 * State is kept per (dimension, ship id), cleared when a world unloads, the server stops, or VS deletes the ship. Off unless the
 * config says enabled (user 11-18). No VS types here: all VS access goes through VsPhysics. Top-level class, no nested types.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class OverspeedGuard {
	static final TicketType<ChunkPos> LANE = TicketType.create("radaraddon_vs_lane", Comparator.comparingLong(ChunkPos::toLong), 40);
	/** Radius 1: the centre chunk ticks (level 32), which VS needs; radius 0 only reaches FULL and VS ignores it (bench p1). */
	static final int LANE_R = 1;
	/** Columns round the hull also checked for readiness (not ticketed): the footprint grown by this many metres. */
	static final double AROUND = 32.0;
	static final int REFRESH_TICKS = 5, NOTICE_TICKS = 20, CREW_HOLD = 40;

	private static final Map<ResourceKey<Level>, Map<Long, OverspeedShipState>> STATE = new ConcurrentHashMap<>();
	/** Per world: the game tick each chunk was first seen ticking with a ticket (pruned after 200 ticks unseen). */
	private static final Map<ResourceKey<Level>, Long2LongOpenHashMap> FIRST_READY = new ConcurrentHashMap<>();
	private static volatile boolean deleteHooked;
	private static Method visibleHolder;
	private static Field ticketsField;
	private static volatile boolean reflectTried, reflectOk;
	private static boolean wasEnabled;

	private OverspeedGuard() {}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent e) {
		if (e.phase != TickEvent.Phase.END) return;
		MinecraftServer server = e.getServer();
		if (!OverspeedConfig.enabled() || !(OverspeedConfig.lane() || OverspeedConfig.limit())) {
			if (wasEnabled) {
				clearAll(server);
				wasEnabled = false;
			}
			return;
		}
		if (!reflection()) {
			if (wasEnabled) {
				clearAll(server);
				wasEnabled = false;
			}
			return;
		}
		wasEnabled = true;
		hookDeletes();
		double mspt = mspt20(server);
		for (ServerLevel level : server.getAllLevels()) {
			try {
				tickLevel(server, level, mspt);
			} catch (RuntimeException ex) {
				RadarAddonMod.LOGGER.warn("[Overspeed] tick of {} failed", level.dimension().location(), ex);
			}
		}
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload e) {
		if (!(e.getLevel() instanceof ServerLevel sl)) return;
		Map<Long, OverspeedShipState> m = STATE.remove(sl.dimension());
		FIRST_READY.remove(sl.dimension());
		if (m != null && !m.isEmpty()) RadarAddonMod.LOGGER.info("[Overspeed] {} unloaded: {} ship states dropped", sl.dimension().location(), m.size());
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent e) {
		STATE.clear();
		FIRST_READY.clear();
		wasEnabled = false;
	}

	@SubscribeEvent
	public static void onRegisterCommands(RegisterCommandsEvent e) {
		register(e.getDispatcher());
	}

	static void register(CommandDispatcher<CommandSourceStack> d) {
		d.register(Commands.literal("radar_overspeed").requires(s -> s.hasPermission(2)).executes(c -> {
			for (String line : status(c.getSource().getServer())) c.getSource().sendSuccess(() -> Component.literal(line), false);
			return 1;
		}));
	}

	/** Lines of /radar_overspeed (also written to the log by the bench). */
	public static List<String> status(MinecraftServer server) {
		List<String> out = new ArrayList<>();
		out.add(String.format(Locale.ROOT, "[Overspeed] enabled %s lane %s limit %s onSpeed %.0f mspt(20) %.1f inflight cap %d/ship %d/world",
				OverspeedConfig.enabled(), OverspeedConfig.lane(), OverspeedConfig.limit(), OverspeedConfig.onSpeed(), server == null ? 0 : mspt20(server),
				OverspeedConfig.inflightPerShip(), OverspeedConfig.inflightGlobal()));
		int n = 0;
		for (Map.Entry<ResourceKey<Level>, Map<Long, OverspeedShipState>> en : STATE.entrySet()) {
			for (OverspeedShipState s : en.getValue().values()) {
				n++;
				out.add(String.format(Locale.ROOT, "  %s ship %d: speed %.1f allowed %s room %s | lane %d held %d inflight %d new/s %d | limited %.0f%% walls/s %d decel max %.1f notices %d",
						en.getKey().location(), s.id, s.speed, Double.isFinite(s.allowed) ? String.format(Locale.ROOT, "%.1f", s.allowed) : "-",
						Double.isFinite(s.room) ? String.format(Locale.ROOT, "%.0f", s.room) : "-", s.laneSize, s.held.size(), s.inflight, s.newPerSecond,
						100 * s.limitedShare, s.wallsPerSecond, s.maxNetDecel, s.notices));
			}
		}
		if (n == 0) out.add("  no fast crewed ship");
		return out;
	}

	private static void tickLevel(MinecraftServer server, ServerLevel level, double mspt) {
		ResourceKey<Level> dim = level.dimension();
		List<ServerPlayer> crew = new ArrayList<>();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (p.level() == level && !p.isSpectator()) crew.add(p);
		}
		Map<Long, OverspeedShipState> states = STATE.get(dim);
		if (crew.isEmpty() && (states == null || states.isEmpty())) return;
		if (states == null) STATE.put(dim, states = new ConcurrentHashMap<>());
		long now = level.getGameTime();
		double on = OverspeedConfig.onSpeed(), off = Math.min(OverspeedConfig.offSpeed(), on);
		int globalLeft = OverspeedConfig.inflightGlobal();
		for (OverspeedShipState s : states.values()) globalLeft -= s.inflight;
		java.util.HashSet<Long> seen = new java.util.HashSet<>();
		for (Object ship : VsPhysics.allShips(level)) {
			if (!VsPhysics.isShipInDimension(level, ship)) continue;
			long id = VsPhysics.shipId(ship);
			if (id == 0L) continue;
			OverspeedShipState s = states.get(id);
			Vec3 v = VsPhysics.linearVelocity(ship);
			double vh = Math.hypot(v.x, v.z);
			if (s == null && !(vh >= on)) continue;
			AABB box = VsPhysics.worldBounds(ship);
			// N1 (review 8.2): at 250 m/s the player's and the ship's server poses differ by metres; the box is grown with the speed
			// and a ship stays crewed for CREW_HOLD ticks after the last tick it was seen crewed
			boolean crewedNow = box != null && hasCrew(crew, id, box, vh);
			if (crewedNow && s != null) s.lastCrew = now;
			boolean crewed = box != null && !AiFarKeep.holdsChunksFor(level, id) && (crewedNow || s != null && now - s.lastCrew <= CREW_HOLD);
			if (!crewed) {
				if (s != null) {
					RadarAddonMod.LOGGER.info("[Overspeed] {} ship {} no longer crewed: limit lifted", dim.location(), id);
					drop(ship, states, s);
				}
				continue;
			}
			if (s == null) {
				states.put(id, s = new OverspeedShipState(id));
				s.lastCrew = now;
				RadarAddonMod.LOGGER.info("[Overspeed] {} ship {} is fast and crewed ({} m/s)", dim.location(), id, String.format(Locale.ROOT, "%.0f", vh));
			}
			if (vh >= on) s.slowTicks = 0;
			else if (vh < off && ++s.slowTicks >= OverspeedConfig.offTicks()) {
				RadarAddonMod.LOGGER.info("[Overspeed] {} ship {} no longer fast: limit lifted", dim.location(), id);
				drop(ship, states, s);
				continue;
			}
			seen.add(id);
			globalLeft += s.inflight;
			s.inflight = 0;
			globalLeft -= process(level, ship, s, box, v, vh, mspt, globalLeft, now, crew);
		}
		states.entrySet().removeIf(en -> {
			if (seen.contains(en.getKey())) return false;
			// gone from this world's list (unloaded, another dimension): lift its limit if VS still has it loaded
			VsPhysics.clearSpeedLimit(VsPhysics.loadedShipById(level, en.getKey()));
			RadarAddonMod.LOGGER.info("[Overspeed] {} ship {} no longer listed: state dropped", dim.location(), en.getKey());
			return true;
		});
		pruneFirstReady(dim, now);
	}

	/** @return the ship's lane chunks still in flight (ticketed by us, not ticking yet) after this tick. */
	private static int process(ServerLevel level, Object ship, OverspeedShipState s, AABB box, Vec3 v, double vh, double mspt, int globalLeft, long now,
			List<ServerPlayer> crew) {
		s.speed = vh;
		long[] lane = OverspeedMath.lane(box.minX, box.minZ, box.maxX, box.maxZ, v.x, v.z, OverspeedConfig.laneSeconds(), OverspeedConfig.laneMaxAhead(),
				OverspeedConfig.lanePerShip());
		s.laneSize = lane.length;
		Long2LongOpenHashMap first = FIRST_READY.computeIfAbsent(level.dimension(), k -> new Long2LongOpenHashMap());
		int bake = OverspeedConfig.bakeTicks();
		LongArrayList ready = new LongArrayList();
		boolean[] ticking = new boolean[lane.length];
		int inflight = 0;
		java.util.HashSet<Long> inLane = new java.util.HashSet<>();
		for (int i = 0; i < lane.length; i++) {
			long p = lane[i];
			inLane.add(p);
			ticking[i] = tickingWithTicket(level, p);
			if (readyAged(first, p, ticking[i], now, bake)) ready.add(p);
			if (!ticking[i] && s.held.containsKey(p)) inflight++;
		}
		// code review C3: our tickets on an old lane (after a turn) are still being loaded until they run out: they count too
		for (Long p : s.held.keySet()) {
			if (!inLane.contains(p) && !tickingWithTicket(level, p)) inflight++;
		}
		// lane tickets: refresh ours in the lane, add new ones near first within the in-flight caps
		if (OverspeedConfig.lane()) {
			boolean refresh = now - s.lastRefresh >= REFRESH_TICKS;
			// globalLeft is what the other ships leave; this ship's own chunks in flight count against it too (container fix-250-cap12:
			// without this a ship alone reached its per-ship cap of 16 over a global cap of 12)
			int budget = OverspeedMath.newTickets(OverspeedConfig.inflightPerShip(), inflight, globalLeft - inflight, mspt, OverspeedConfig.msptSoft(),
					OverspeedConfig.msptHard());
			for (int i = 0; i < lane.length; i++) {
				long p = lane[i];
				Long at = s.held.get(p);
				if (at != null) {
					if (refresh) {
						addTicket(level, p);
						s.held.put(p, now);
					}
				} else if (!ticking[i] && budget > 0) {
					int cx = OverspeedMath.x(p), cz = OverspeedMath.z(p);
					if (VS2ReflectionHelper.chunkRegionTouchesShipyard(level, cx, cz, LANE_R)) continue;
					addTicket(level, p);
					s.held.put(p, now);
					budget--;
					inflight++;
					s.newThisSecond++;
				}
			}
			if (refresh) s.lastRefresh = now;
			// ours no longer refreshed run out by themselves (lifespan 40 ticks): forget them after that
			s.held.entrySet().removeIf(en -> now - en.getValue() > 40);
		}
		s.inflight = inflight;
		// readiness round the hull too (turns): not ticketed here
		int x0 = (int) Math.floor(box.minX - AROUND) >> 4, x1 = (int) Math.floor(box.maxX + AROUND) >> 4;
		int z0 = (int) Math.floor(box.minZ - AROUND) >> 4, z1 = (int) Math.floor(box.maxZ + AROUND) >> 4;
		for (int cx = x0; cx <= x1; cx++) {
			for (int cz = z0; cz <= z1; cz++) {
				long p = OverspeedMath.pack(cx, cz);
				if (readyAged(first, p, tickingWithTicket(level, p), now, bake)) ready.add(p);
			}
		}
		if (!reflectOk) {
			// the holder lookup failed this tick: no snapshot (an empty one would brake the ship hard); off from the next tick
			VsPhysics.clearSpeedLimit(ship);
			return inflight;
		}
		if (OverspeedConfig.limit()) {
			// code review C1: the reference point is the transform's positionInWorld (centre of mass), what the physics thread reads
			Vec3 c = VsPhysics.tickPositionInWorld(ship);
			if (c == null) VsPhysics.clearSpeedLimit(ship);
			else VsPhysics.speedLimit(ship, new OverspeedSnapshot(OverspeedMath.sorted(dedupe(ready)), box.minX, box.minZ, box.maxX, box.maxZ, c.x, c.z,
					OverspeedConfig.decel(), OverspeedConfig.aMax(), OverspeedConfig.margin(), now));
		} else VsPhysics.clearSpeedLimit(ship);
		if (now - s.lastSecond >= 20) second(ship, s, now, crew, box);
		return inflight;
	}

	/** Once a second: the limiter's numbers, the action-bar notice. */
	private static void second(Object ship, OverspeedShipState s, long now, List<ServerPlayer> crew, AABB box) {
		s.lastSecond = now;
		s.newPerSecond = s.newThisSecond;
		s.newThisSecond = 0;
		double[] st = VsPhysics.speedLimitStats(ship);
		if (st != null) {
			s.allowed = st[0];
			s.room = st[1];
			double steps = st[3];
			s.limitedShare = steps > 0 ? st[4] / steps : 0;
			s.wallsPerSecond = (int) st[5];
			s.maxNetDecel = st[6];
		}
		if (OverspeedConfig.limit() && OverspeedConfig.notice() && s.limitedShare > 0.1 && Double.isFinite(s.allowed)) {
			Component msg = Component.translatable("radaraddon.overspeed.notice", (int) Math.floor(s.allowed));
			double h = Math.max(2, s.speed * 0.1);
			AABB near = box.inflate(h, 3, h);
			for (ServerPlayer p : crew) {
				if (rides(p, s.id) || p.getBoundingBox().intersects(near)) p.displayClientMessage(msg, true);
			}
			s.notices++;
		}
	}

	/**
	 * A real player of this world aboard the ship (code review C2, in the order of campaign/CampaignPlayerShip): the ship under the
	 * player's feet; the ship a seat the player rides stands on (Create / TAOV seats stay in the shipyard while VS shows the rider
	 * in the world); the ship VS mounts the player to (VsPhysics.entityShip); else the player's box meets the ship's world box
	 * grown by max(2, speed * 0.1 s) (at 250 m/s the server poses of player and ship differ by metres).
	 */
	private static boolean hasCrew(List<ServerPlayer> crew, long id, AABB box, double speed) {
		double h = Math.max(2, speed * 0.1);
		AABB near = box.inflate(h, 3, h);
		for (ServerPlayer p : crew) {
			if (rides(p, id) || p.getBoundingBox().intersects(near)) return true;
		}
		return false;
	}

	private static boolean rides(ServerPlayer p, long id) {
		if (VsPhysics.shipId(VsPhysics.shipAt(p.level(), p.blockPosition())) == id) return true;
		for (net.minecraft.world.entity.Entity v = p.getVehicle(); v != null; v = v.getVehicle()) {
			if (VsPhysics.shipId(VsPhysics.shipAt(v.level(), v.blockPosition())) == id) return true;
		}
		return VsPhysics.shipId(VsPhysics.entityShip(p)) == id;
	}

	private static void drop(Object ship, Map<Long, OverspeedShipState> states, OverspeedShipState s) {
		VsPhysics.clearSpeedLimit(ship);
		states.remove(s.id);
	}

	private static void clearAll(MinecraftServer server) {
		for (ServerLevel level : server.getAllLevels()) {
			Map<Long, OverspeedShipState> m = STATE.get(level.dimension());
			if (m == null) continue;
			for (Object ship : VsPhysics.allShips(level)) {
				if (m.containsKey(VsPhysics.shipId(ship))) VsPhysics.clearSpeedLimit(ship);
			}
		}
		STATE.clear();
		FIRST_READY.clear();
		RadarAddonMod.LOGGER.info("[Overspeed] switched off: limits lifted, lane tickets run out within 40 ticks");
	}

	private static boolean readyAged(Long2LongOpenHashMap first, long p, boolean ticking, long now, int bake) {
		if (!ticking) {
			first.remove(p);
			return false;
		}
		long since = first.getOrDefault(p, Long.MIN_VALUE);
		if (since == Long.MIN_VALUE || since > now) {
			first.put(p, now);
			since = now;
		}
		return now - since >= bake;
	}

	private static void pruneFirstReady(ResourceKey<Level> dim, long now) {
		Long2LongOpenHashMap first = FIRST_READY.get(dim);
		if (first == null || first.size() < 20_000) return;
		first.long2LongEntrySet().removeIf(en -> now - en.getLongValue() > 12_000);
		if (first.size() >= 20_000) first.clear();
	}

	private static long[] dedupe(LongArrayList list) {
		return new it.unimi.dsi.fastutil.longs.LongOpenHashSet(list).toLongArray();
	}

	private static void addTicket(ServerLevel level, long p) {
		ChunkPos cp = new ChunkPos(p);
		level.getChunkSource().addRegionTicket(LANE, cp, LANE_R, cp);
	}

	/**
	 * VS's own condition (MixinServerLevel.postTick): the chunk's holder has its ticking future done (SRG m_140026_) and the chunk
	 * is a key of DistanceManager.tickets (SRG f_140761_). Never loads anything.
	 */
	@SuppressWarnings("unchecked")
	static boolean tickingWithTicket(ServerLevel level, long p) {
		try {
			ChunkMap map = level.getChunkSource().chunkMap;
			ChunkHolder h = (ChunkHolder) visibleHolder.invoke(map, p);
			if (h == null) return false;
			var either = h.getTickingChunkFuture().getNow(ChunkHolder.UNLOADED_LEVEL_CHUNK);
			if (either == null || either.left().isEmpty()) return false;
			Object tickets = ticketsField.get(map.getDistanceManager());
			return tickets instanceof it.unimi.dsi.fastutil.longs.Long2ObjectMap<?> m && m.containsKey(p);
		} catch (ReflectiveOperationException ex) {
			reflectOk = false;
			RadarAddonMod.LOGGER.error("[Overspeed] reading chunk holders failed; switched off until restart", ex);
			return false;
		}
	}

	/** Holder lookup and the ticket map by reflection (both private in 1.20.1); without them the feature stays off (logged once). */
	private static boolean reflection() {
		if (reflectTried) return reflectOk;
		reflectTried = true;
		try {
			visibleHolder = ObfuscationReflectionHelper.findMethod(ChunkMap.class, "m_140327_", long.class);
			ticketsField = ObfuscationReflectionHelper.findField(net.minecraft.server.level.DistanceManager.class, "f_140761_");
			reflectOk = true;
		} catch (RuntimeException ex) {
			reflectOk = false;
			RadarAddonMod.LOGGER.error("[Overspeed] ChunkMap.getVisibleChunkIfPresent / DistanceManager.tickets not found: overspeed stays off", ex);
		}
		return reflectOk;
	}

	private static void hookDeletes() {
		if (deleteHooked) return;
		deleteHooked = true;
		VsPhysics.onShipDeleting(ship -> {
			long id = VsPhysics.shipId(ship);
			for (Map<Long, OverspeedShipState> m : STATE.values()) m.remove(id);
		});
	}

	/** Mean tick time of the last 20 ticks, ms (MinecraftServer.tickTimes, nanoseconds). */
	static double mspt20(MinecraftServer server) {
		long[] t = server.tickTimes;
		int n = server.getTickCount();
		if (t == null || t.length == 0 || n <= 0) return 0;
		int k = Math.min(20, Math.min(n, t.length));
		long sum = 0;
		for (int i = 1; i <= k; i++) sum += t[Math.floorMod(n - i, t.length)];
		return sum / 1e6 / k;
	}
}
