package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 挡住 TAOV {@code expireDistance=550} 过远 OUT_OF_RANGE 收回池。
 * 飞机挂世界区块票，避免飞出玩家视距后被卸块。顶层类，禁止内部类型。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AiFarKeep {

	public static final double EXPIRE = 8000.0;
	private static final TicketType<ChunkPos> TICKET = TicketType.create(
			"radaraddon_ai_air",
			Comparator.comparingLong(ChunkPos::toLong),
			80
	);
	private static final int RADIUS = 3;
	/**
	 * Second ticket where the aircraft will be in LEAD_TICKS (hitch 10-23: TAOV's AiBoundFakePlayer and VS terrain loading waited
	 * 0.4-1 s for chunks on the server thread). The follow ticket moves every 4-10 ticks with a 3-chunk radius; a fighter covers
	 * that in about a second, and chunks still being generated were then loaded synchronously the moment the hull entered them.
	 */
	private static final TicketType<ChunkPos> LEAD_TICKET = TicketType.create(
			"radaraddon_ai_air_lead",
			Comparator.comparingLong(ChunkPos::toLong),
			80
	);
	static final double LEAD_TICKS = 40, LEAD_MAX = 256, TELEPORT = 600;
	private static final ConcurrentHashMap<Long, ChunkPos> LEADS = new ConcurrentHashMap<>();
	/** {x, z, game time} of the last pulse per ship (velocity for the lead ticket). */
	private static final ConcurrentHashMap<Long, double[]> LAST = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, ChunkPos> TICKETS = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Integer> DIM = new ConcurrentHashMap<>();
	/**
	 * Physics terrain (10-25: AI aircraft slowed or stopped at the edge of loaded chunks). VS only loads terrain for chunks that are a
	 * key of the ticket map, and the follow / lead tickets above key only their centre chunk: one radius-1 ticket per chunk from
	 * {@link AiTerrainChunks}. They expire on their own (re-adding refreshes the lifespan), so a chunk left behind drops 3 s later.
	 */
	private static final TicketType<ChunkPos> TERRAIN_TICKET = TicketType.create(
			"radaraddon_ai_air_terrain",
			Comparator.comparingLong(ChunkPos::toLong),
			60
	);
	static final int TERRAIN_R = 1, TERRAIN_BUDGET = 256;
	/** {vx, vz (blocks per second), game time} from the last two pulses. */
	private static final ConcurrentHashMap<Long, double[]> VEL = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Set<Long>> HELD = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Long> TERRAIN_AT = new ConcurrentHashMap<>();
	/** {speed, game time, vx, vz} about a second ago, and the last [AiTerrain] line per ship. */
	private static final ConcurrentHashMap<Long, double[]> REF = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Long> SLOW_LOG = new ConcurrentHashMap<>();
	private static long budgetTick = Long.MIN_VALUE;
	private static int budgetUsed;

	private AiFarKeep() {}

	@SubscribeEvent
	public static void onUnload(LevelEvent.Unload event) {
		if (!(event.getLevel() instanceof ServerLevel sl)) return;
		int dimKey = System.identityHashCode(sl.dimension());
		Iterator<Map.Entry<Long, Integer>> it = DIM.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Long, Integer> en = it.next();
			if (en.getValue() == null || en.getValue() != dimKey) continue;
			long id = en.getKey();
			ChunkPos pos = TICKETS.remove(id);
			if (pos != null) {
				try {
					sl.getChunkSource().removeRegionTicket(TICKET, pos, RADIUS, pos, true);
				} catch (Throwable ignored) {
				}
			}
			dropLead(sl, id);
			dropTerrain(sl, id);
			it.remove();
		}
	}

	public static boolean keepFromManager(Object be) {
		if (be == null) return false;
		try {
			Object idObj = be.getClass().getMethod("getShipOrGroundID").invoke(be);
			long id = idObj instanceof Number n ? n.longValue() : 0L;
			if (id == 0L) return false;
			String name = "";
			String type = "";
			try {
				Method aiNet = be.getClass().getMethod("aiNetwork");
				Object opt = aiNet.invoke(be);
				if (opt instanceof Optional<?> o && o.isPresent()) {
					Object network = o.get();
					Object attached = network.getClass().getMethod("getAttachedData").invoke(network);
					Class<?> addrClz = Class.forName("com.verr1.taov.unstable.ai.core.Address");
					Object addr = Class.forName("com.verr1.taov.util.TaovAISpawningUtils")
							.getField("AI_INFO").get(null);
					Object bb = attached.getClass().getMethod("get", addrClz).invoke(attached, addr);
					if (bb != null) {
						Field nf = bb.getClass().getField("name");
						Field tf = bb.getClass().getField("type");
						Object nv = nf.get(bb);
						Object tv = tf.get(bb);
						name = nv == null ? "" : String.valueOf(nv);
						type = tv == null ? "" : String.valueOf(tv);
					}
				}
			} catch (Throwable ignored) {
			}
			// Campaign hulls stay whatever their blueprint is called (they spawn 1800 blocks from the player, far past TAOV's 550 expire range).
			Object lvl = levelOf(be);
			com.yourname.radaraddon.campaign.AcePilot.note(lvl, id, name); // a /cai-spawned ace (FV-80) flies the ace figures too
			AiContraptions.ensure(lvl, id, name); // moving parts the TAOV blueprint cannot hold (FV-80 control surfaces)
			boolean campaign = lvl instanceof ServerLevel csl && com.yourname.radaraddon.campaign.CampaignBodies.member(csl, id);
			if (!campaign && !isAir(name, type) && !isMissileShip(name)) {
				return false;
			}
			apply(be);
			// A campaign shell (static, flown by teleport) keeps TAOV's 8000 expire range but no world-chunk ticket.
			if (campaign && com.yourname.radaraddon.campaign.CampaignShell.isShell((ServerLevel) lvl, id)) return true;
			Object level = levelOf(be);
			if (level instanceof ServerLevel sl && VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
				Vec3 pos = worldOf(be, sl, id);
				if (pos != null) pulse(sl, id, pos.x, pos.y, pos.z);
			}
			return true;
		} catch (Throwable ignored) {
			return false;
		}
	}

	/** Drop this ship's follow ticket (campaign shell: no world chunks needed). */
	public static void release(ServerLevel sl, long shipId) {
		ChunkPos pos = TICKETS.remove(shipId);
		DIM.remove(shipId);
		LAST.remove(shipId);
		dropLead(sl, shipId);
		dropTerrain(sl, shipId);
		if (sl == null || pos == null) return;
		try {
			sl.getChunkSource().removeRegionTicket(TICKET, pos, RADIUS, pos, true);
		} catch (Throwable ignored) {
		}
	}

	public static void touch(ServerLevel sl, Object ship, long myId, net.minecraft.core.BlockPos brainPos) {
		if (sl == null || myId == 0L || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
		if (pos == null && brainPos != null) {
			pos = VS2ReflectionHelper.shipyardPosToWorld(ship, brainPos.getX() + 0.5, brainPos.getY() + 0.5, brainPos.getZ() + 0.5);
		}
		if (pos == null) return;
		pulse(sl, myId, pos.x, pos.y, pos.z);
		bumpManagers(ship);
	}

	public static void pulse(ServerLevel sl, long shipId, double x, double y, double z) {
		if (sl == null || shipId == 0L) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		if (com.yourname.radaraddon.campaign.CampaignShell.isShell(sl, shipId)) return; // static shell: no world chunks
		if (!Double.isFinite(y)) y = 64.0;
		Vec3 world = VS2ReflectionHelper.worldPosForFlightTicket(sl, x, y, z);
		if (world == null) return;
		x = world.x;
		z = world.z;
		if (Math.abs(x) > 8.0e6 || Math.abs(z) > 8.0e6) return;
		int cx = Mth.floor(x) >> 4;
		int cz = Mth.floor(z) >> 4;
		if (VS2ReflectionHelper.chunkRegionTouchesShipyard(sl, cx, cz, RADIUS)) return;
		ChunkPos next = new ChunkPos(cx, cz);
		ChunkPos old = TICKETS.get(shipId);
		int dimKey = System.identityHashCode(sl.dimension());
		Integer oldDim = DIM.get(shipId);
		if (old != null && (oldDim == null || oldDim != dimKey || old.x != next.x || old.z != next.z)) {
			try {
				sl.getChunkSource().removeRegionTicket(TICKET, old, RADIUS, old, true);
			} catch (Throwable ignored) {
			}
		}
		try {
			sl.getChunkSource().addRegionTicket(TICKET, next, RADIUS, next, true);
			TICKETS.put(shipId, next);
			DIM.put(shipId, dimKey);
		} catch (Throwable ignored) {
		}
		lead(sl, shipId, x, z, next);
		terrain(sl, shipId, x, z);
	}

	/** Moves the lead ticket to where the hull will be LEAD_TICKS from now (velocity from the last two pulses). */
	private static void lead(ServerLevel sl, long shipId, double x, double z, ChunkPos here) {
		long now = sl.getGameTime();
		double[] last = LAST.get(shipId);
		if (last != null && now == (long) last[2]) return; // several callers pulse in one tick
		if (LAST.size() > 4096) LAST.values().removeIf(r -> now - r[2] > 1200);
		LAST.put(shipId, new double[]{x, z, now});
		if (last == null || now < last[2] || now - last[2] > 40) { VEL.remove(shipId); return; }
		double dt = now - last[2], dx = x - last[0], dz = z - last[1];
		if (dx * dx + dz * dz > TELEPORT * TELEPORT) { VEL.remove(shipId); dropLead(sl, shipId); return; } // spawn / pool teleport, not flight
		VEL.put(shipId, new double[]{dx / dt * 20.0, dz / dt * 20.0, now});
		double ax = dx / dt * LEAD_TICKS, az = dz / dt * LEAD_TICKS, len = Math.hypot(ax, az);
		if (len > LEAD_MAX) { ax *= LEAD_MAX / len; az *= LEAD_MAX / len; }
		ChunkPos next = new ChunkPos(Mth.floor(x + ax) >> 4, Mth.floor(z + az) >> 4);
		if (Math.max(Math.abs(next.x - here.x), Math.abs(next.z - here.z)) <= 2
				|| VS2ReflectionHelper.chunkRegionTouchesShipyard(sl, next.x, next.z, RADIUS)) { dropLead(sl, shipId); return; }
		if (!next.equals(LEADS.get(shipId))) dropLead(sl, shipId); // re-adding the same ticket only refreshes its 80-tick lifespan
		try {
			sl.getChunkSource().addRegionTicket(LEAD_TICKET, next, RADIUS, next, true);
			LEADS.put(shipId, next);
		} catch (Throwable ignored) {
		}
	}

	private static void dropLead(ServerLevel sl, long shipId) {
		ChunkPos old = LEADS.remove(shipId);
		if (old == null || sl == null) return;
		try {
			sl.getChunkSource().removeRegionTicket(LEAD_TICKET, old, RADIUS, old, true);
		} catch (Throwable ignored) {
		}
	}

	/** One radius-1 ticket per chunk the hull needs as physics terrain; near chunks first, new ones within the per-tick budget. */
	private static void terrain(ServerLevel sl, long shipId, double x, double z) {
		long now = sl.getGameTime();
		Long at = TERRAIN_AT.put(shipId, now);
		if (at != null && at == now) return; // several callers pulse in one tick
		if (TERRAIN_AT.size() > 1024) TERRAIN_AT.entrySet().removeIf(e -> {
			if (now - e.getValue() <= 1200 && e.getValue() <= now) return false;
			long id = e.getKey();
			HELD.remove(id); VEL.remove(id); REF.remove(id); SLOW_LOG.remove(id);
			return true;
		});
		if (now != budgetTick) { budgetTick = now; budgetUsed = 0; }
		double[] v = VEL.get(shipId);
		if (v != null && (now - (long) v[2] > 40 || now < (long) v[2])) v = null;
		long[] want = AiTerrainChunks.select(x, z, v == null ? 0 : v[0], v == null ? 0 : v[1], AiTerrainChunks.MAX);
		Set<Long> had = HELD.getOrDefault(shipId, Set.of());
		Set<Long> held = new HashSet<>(want.length * 2);
		for (long p : want) {
			if (!had.contains(p)) {
				if (budgetUsed >= TERRAIN_BUDGET) continue; // the rest next pulse; the near ones were first
				if (VS2ReflectionHelper.isShipyardClaimChunk(sl, AiTerrainChunks.x(p), AiTerrainChunks.z(p))) continue;
				budgetUsed++;
			}
			ChunkPos c = new ChunkPos(p);
			try {
				sl.getChunkSource().addRegionTicket(TERRAIN_TICKET, c, TERRAIN_R, c, true);
				held.add(p);
			} catch (Throwable ignored) {
			}
		}
		HELD.put(shipId, held);
		slow(sl, shipId, x, z, v, now, held);
	}

	/** [AiTerrain] slow: speed halved within about a second and a chunk on the path it was flying is not ticking (once per 10 s per hull). */
	private static void slow(ServerLevel sl, long shipId, double x, double z, double[] v, long now, Set<Long> held) {
		double speed = v == null ? 0 : Math.hypot(v[0], v[1]);
		double[] ref = REF.get(shipId);
		if (ref != null && now >= (long) ref[1] && now - (long) ref[1] < 20) return;
		REF.put(shipId, new double[]{speed, now, v == null ? 0 : v[0], v == null ? 0 : v[1]});
		if (ref == null || now - (long) ref[1] > 40 || ref[0] < 10.0 || speed >= ref[0] * 0.5) return;
		Long logged = SLOW_LOG.get(shipId);
		if (logged != null && now >= logged && now - logged < 200) return;
		for (long p : AiTerrainChunks.select(x, z, ref[2], ref[3], AiTerrainChunks.MAX)) {
			if (sl.shouldTickBlocksAt(p)) continue;
			SLOW_LOG.put(shipId, now);
			RadarAddonMod.LOGGER.info(String.format(Locale.ROOT,
					"[AiTerrain] slow ship=%d v=%.0f->%.0f m/s at (%.0f, %.0f) ahead chunk [%d, %d] ticking=no ticket=%s held=%d budget=%d/%d",
					shipId, ref[0], speed, x, z, AiTerrainChunks.x(p), AiTerrainChunks.z(p), held.contains(p) ? "yes" : "no",
					held.size(), budgetUsed, TERRAIN_BUDGET));
			return;
		}
	}

	private static void dropTerrain(ServerLevel sl, long shipId) {
		Set<Long> held = HELD.remove(shipId);
		VEL.remove(shipId);
		REF.remove(shipId);
		TERRAIN_AT.remove(shipId);
		SLOW_LOG.remove(shipId);
		if (held == null || sl == null) return;
		for (long p : held) {
			ChunkPos c = new ChunkPos(p);
			try {
				sl.getChunkSource().removeRegionTicket(TERRAIN_TICKET, c, TERRAIN_R, c, true);
			} catch (Throwable ignored) {
			}
		}
	}

	private static boolean isAir(String name, String type) {
		String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
		String t = type == null ? "" : type.toLowerCase(Locale.ROOT);
		if (t.contains("aircraft")) return true;
		return n.contains("noxes") || n.contains("fox") || n.contains("bvr")
				|| n.contains("il-28") || n.contains("il28") || n.contains("ye28")
				|| n.contains("rseji") || n.contains("rseaji") || n.contains("heli");
	}

	private static boolean isMissileShip(String name) {
		return com.yourname.radaraddon.deadlystrike.DsMissileShipAirframe.named(name);
	}

	private static void apply(Object be) {
		try {
			be.getClass().getMethod("setExpireDistance", double.class).invoke(be, EXPIRE);
			be.getClass().getMethod("setLifetime", int.class).invoke(be, -1);
			Field npc = be.getClass().getDeclaredField("noPlayerCounts");
			npc.setAccessible(true);
			npc.setInt(be, 0);
		} catch (Throwable ignored) {
		}
	}

	private static void bumpManagers(Object ship) {
		try {
			Class<?> shipClz = Class.forName("org.valkyrienskies.core.api.ships.ServerShip");
			if (!shipClz.isInstance(ship)) return;
			Class<?> netClz = Class.forName("com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork");
			Object network = netClz.getMethod("get", shipClz).invoke(null, ship);
			if (network == null) return;
			Class<?> mgr = Class.forName("com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity");
			java.util.function.Consumer<Object> cons = AiFarKeep::apply;
			network.getClass().getMethod("forEachObject", Class.class, java.util.function.Consumer.class)
					.invoke(network, mgr, cons);
		} catch (Throwable ignored) {
		}
	}

	private static Object levelOf(Object be) {
		try {
			return be.getClass().getMethod("getLevel").invoke(be);
		} catch (Throwable ignored) {
			return null;
		}
	}

	private static Vec3 worldOf(Object be, ServerLevel sl, long id) {
		try {
			Object ship = VS2ReflectionHelper.getShipById(sl, id);
			Vec3 p = VS2ReflectionHelper.getShipPos(ship);
			if (p != null) return p;
		} catch (Throwable ignored) {
		}
		try {
			Object v = be.getClass().getMethod("position").invoke(be);
			if (v != null) {
				Method x = v.getClass().getMethod("x");
				Method y = v.getClass().getMethod("y");
				Method z = v.getClass().getMethod("z");
				return new Vec3(((Number) x.invoke(v)).doubleValue(),
						((Number) y.invoke(v)).doubleValue(),
						((Number) z.invoke(v)).doubleValue());
			}
		} catch (Throwable ignored) {
		}
		return null;
	}

}
