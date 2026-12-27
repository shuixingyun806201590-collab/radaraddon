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
	/**
	 * Follow / lead tickets stay put while their point is within this many chunks of the ticket (PERF-1). Moving a radius-3
	 * ticket by one chunk re-levels about 400 chunk holders (its 14-chunk reach); a fighter crossed a chunk every few ticks.
	 * Radius 3 still keeps 2 loaded chunks round the hull and the lead point; VS terrain keys are the terrain tickets, unchanged.
	 */
	static final int SLACK = 1;
	private static final ConcurrentHashMap<Long, ChunkPos> LEADS = new ConcurrentHashMap<>();
	/** {x, z, game time} of the last pulse per ship (velocity for the lead ticket). */
	private static final ConcurrentHashMap<Long, double[]> LAST = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, ChunkPos> TICKETS = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Integer> DIM = new ConcurrentHashMap<>();
	/** Hulls our own pilots flew lately (game tick of the last touch); see owned(). */
	private static final ConcurrentHashMap<Long, Long> CLAIMED = new ConcurrentHashMap<>();
	static final long CLAIM_TICKS = 200;
	/**
	 * Hulls that passed our ownership test (campaign unit, raid / strike / bench / arena team, or flown by our pilots) and when
	 * (game tick). With our follow ticket held, their TAOV pilot does not need its own view-distance tickets (AiPilotTickets).
	 */
	private static final ConcurrentHashMap<Long, Long> OURS = new ConcurrentHashMap<>();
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
	private static long budgetTick = Long.MIN_VALUE;
	private static int budgetUsed;

	private AiFarKeep() {}

	@SubscribeEvent
	public static void onUnload(LevelEvent.Unload event) {
		if (!(event.getLevel() instanceof ServerLevel sl)) return;
		if (sl.dimension() == net.minecraft.world.level.Level.OVERWORLD) KEEP_NOTE.clear(); // diagnostics of this save only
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
			String team = "";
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
						Object nv = bb.getClass().getField("name").get(bb);
						Object tv = bb.getClass().getField("team").get(bb);
						name = nv == null ? "" : String.valueOf(nv);
						team = tv == null ? "" : String.valueOf(tv);
					}
				}
			} catch (Throwable ignored) {
			}
			// Campaign hulls stay whatever their blueprint is called (they spawn 1800 blocks from the player, far past TAOV's 550 expire range).
			Object lvl = levelOf(be);
			com.yourname.radaraddon.campaign.AcePilot.note(lvl, id, name); // a /cai-spawned ace (FV-80) flies the ace figures too
			AiContraptions.ensure(lvl, id, name); // moving parts the TAOV blueprint cannot hold (FV-80 control surfaces)
			// Patrols have their own 700/880 m policy. Never pulse flight tickets for them.
			if (lvl instanceof ServerLevel ground && com.yourname.radaraddon.campaign.FriendlyArmor.patrol(ground, id)) {
				note(id, "road_patrol");
				return true;
			}
			boolean campaign = lvl instanceof ServerLevel csl && com.yourname.radaraddon.campaign.CampaignBodies.member(csl, id);
			// SP-1 (user 10-26 "你不删我的怪我也不删你的怪"): only our own hulls get the long expire range and no-player reset. The name match
			// that used to cover every TAOV aircraft made TAOV's wild AI immortal: they piled up to its 12-AI cap and natural spawning stopped.
			if (!campaign && !owned(id, team, lvl)) {
				note(id, lvl == null ? "no_level" : "not_ours");
				return false;
			}
			note(id, campaign ? "campaign" : "owned");
			if (lvl instanceof ServerLevel osl) noteOurs(osl, id);
			apply(be);
			// A campaign shell (static, flown by teleport) keeps TAOV's 8000 expire range but no world-chunk ticket.
			if (campaign && com.yourname.radaraddon.campaign.CampaignShell.isShell((ServerLevel) lvl, id)) return true;
			Object level = levelOf(be);
			if (level instanceof ServerLevel sl && VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
				Vec3 pos = worldOf(be, sl, id);
				if (pos != null) pulse(sl, id, pos.x, pos.y, pos.z);
			}
			return true;
		} catch (Throwable failure) {
			long id = 0L;
			try {
				Object idObj = be.getClass().getMethod("getShipOrGroundID").invoke(be);
				if (idObj instanceof Number n) id = n.longValue();
			} catch (Throwable ignored) {
				// the id is only for the note
			}
			note(id, "error:" + failure.getClass().getSimpleName());
			// Not swallowed silently (PERF-PHYS): a failure here leaves the hull on TAOV's 550 expire range and its fake player loading chunks.
			long nowMs = System.currentTimeMillis();
			if (nowMs - lastWarnMs > 60_000L) {
				lastWarnMs = nowMs;
				RadarAddonMod.LOGGER.warn("AiFarKeep.keepFromManager failed for ship {} (kept on TAOV's own range this time)", id, failure);
			}
			return false;
		}
	}

	private static volatile long lastWarnMs;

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

	/** A hull one of our own systems flies (tactical / ground-attack / helicopter AI, bench): keeps it from TAOV's expiry. */
	public static void touch(ServerLevel sl, Object ship, long myId, net.minecraft.core.BlockPos brainPos) {
		touch(sl, ship, myId, brainPos, true);
	}

	/**
	 * ours=false (the legacy fighter brain and missile-ship brain inside TAOV's own aircraft): chunk tickets only; the hull keeps TAOV's
	 * own lifecycle unless it is a campaign unit (SP-1).
	 */
	public static void touch(ServerLevel sl, Object ship, long myId, net.minecraft.core.BlockPos brainPos, boolean ours) {
		if (sl == null || myId == 0L || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
		if (pos == null && brainPos != null) {
			pos = VS2ReflectionHelper.shipyardPosToWorld(ship, brainPos.getX() + 0.5, brainPos.getY() + 0.5, brainPos.getZ() + 0.5);
		}
		if (pos == null) return;
		pulse(sl, myId, pos.x, pos.y, pos.z);
		if (ours) {
			if (CLAIMED.size() > 4096) CLAIMED.clear();
			CLAIMED.put(myId, sl.getGameTime());
		}
		if (ours || com.yourname.radaraddon.campaign.CampaignBodies.member(sl, myId)) {
			bumpManagers(ship);
			noteOurs(sl, myId);
		}
	}

	private static void noteOurs(ServerLevel sl, long id) {
		if (OURS.size() > 4096) OURS.clear();
		OURS.put(id, sl.getGameTime());
	}

	/**
	 * PERF-3 (plan A): one of our hulls, seen as ours within CLAIM_TICKS, whose follow ticket we hold in this dimension right now.
	 * Its chunks stay loaded by that ticket (radius 3, entity-ticking round the hull) and the lead / terrain tickets.
	 */
	public static boolean holdsChunksFor(ServerLevel sl, long id) {
		if (sl == null || id <= 0L) return false;
		Long at = OURS.get(id);
		if (at == null || sl.getGameTime() - at > CLAIM_TICKS) return false;
		Integer dim = DIM.get(id);
		return dim != null && dim == System.identityHashCode(sl.dimension()) && TICKETS.containsKey(id);
	}

	/** Ours: a raid / strike / bench team tag, an arena side, or touched by one of our pilots in the last CLAIM_TICKS. */
	static boolean owned(long id, String team, Object lvl) {
		if (team != null && (team.equals(com.yourname.radaraddon.strike.BomberRaidOps.TEAM)
				|| team.equals(com.yourname.radaraddon.strike.StrikeInterceptOps.TEAM) || team.startsWith("bench_"))) return true;
		if (com.yourname.radaraddon.arena.ArenaTeamRegistry.sideOfShipRaw(id) != com.yourname.radaraddon.arena.ArenaSide.NONE) return true;
		Long at = CLAIMED.get(id);
		return at != null && lvl instanceof ServerLevel sl && sl.getGameTime() - at <= CLAIM_TICKS;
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
		ChunkPos here = new ChunkPos(cx, cz);
		ChunkPos next = here;
		ChunkPos old = TICKETS.get(shipId);
		int dimKey = System.identityHashCode(sl.dimension());
		Integer oldDim = DIM.get(shipId);
		if (old != null && oldDim != null && oldDim == dimKey && near(old, here, SLACK)) next = old;
		// VSPEED-2: a hull too fast for chunks to be made about it (config noNewChunksSpeed) has its physics ground from
		// VsTerrainAhead and asks the world only for what is saved already: a ticket there loads and generates nothing. Over land
		// that was never made it holds no ticket at all (every chunk once asked for is generated to the end, long after the hull
		// has gone: 11-18, container). TICKETS / DIM are kept all the same: the hull is still ours to keep (holdsChunksFor), its
		// TAOV pilot must not get its own view-distance tickets back.
		boolean corridor = com.yourname.radaraddon.campaign.CampaignFlightRuntime.guarded(sl, shipId);
		boolean carried = corridor || (com.yourname.radaraddon.vs2.VsPhysics.tooFastForChunks(sl, shipId)
				&& !com.yourname.radaraddon.campaign.CampaignFlightRuntime.managed(sl, shipId));
		boolean ask = !carried || com.yourname.radaraddon.world.ChunkDemand.saved(sl, next.x, next.z, RADIUS + 2);
		if (old != null && (!ask || oldDim == null || oldDim != dimKey || old.x != next.x || old.z != next.z)) {
			try {
				sl.getChunkSource().removeRegionTicket(TICKET, old, RADIUS, old, true);
			} catch (Throwable ignored) {
			}
		}
		try {
			if (ask) sl.getChunkSource().addRegionTicket(TICKET, next, RADIUS, next, true);
			TICKETS.put(shipId, next);
			DIM.put(shipId, dimKey);
		} catch (Throwable ignored) {
		}
		if (corridor) {
			// VS already predicts this flight. Don't submit a second fan of terrain
			// or lead requests through disk lookups for an ungenerated route.
			dropLead(sl, shipId);
			dropTerrain(sl, shipId);
			LAST.remove(shipId);
			return;
		}
		lead(sl, shipId, x, z, here, carried);
		terrain(sl, shipId, x, z, carried);
	}

	/** Chebyshev distance between two chunks at most d. */
	static boolean near(ChunkPos a, ChunkPos b, int d) {
		return Math.abs(a.x - b.x) <= d && Math.abs(a.z - b.z) <= d;
	}

	/** Moves the lead ticket to where the hull will be LEAD_TICKS from now (velocity from the last two pulses). */
	private static void lead(ServerLevel sl, long shipId, double x, double z, ChunkPos here, boolean carried) {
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
		ChunkPos held = LEADS.get(shipId);
		if (held != null && near(held, next, SLACK)) next = held; // within a chunk of the ticket: keep it (see SLACK)
		if (carried && !com.yourname.radaraddon.world.ChunkDemand.saved(sl, next.x, next.z, RADIUS + 2)) { dropLead(sl, shipId); return; } // see pulse
		if (!next.equals(held)) dropLead(sl, shipId); // re-adding the same ticket only refreshes its 80-tick lifespan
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
	private static void terrain(ServerLevel sl, long shipId, double x, double z, boolean carried) {
		long now = sl.getGameTime();
		Long at = TERRAIN_AT.put(shipId, now);
		if (at != null && at == now) return; // several callers pulse in one tick
		if (TERRAIN_AT.size() > 1024) TERRAIN_AT.entrySet().removeIf(e -> {
			if (now - e.getValue() <= 1200 && e.getValue() <= now) return false;
			long id = e.getKey();
			HELD.remove(id); VEL.remove(id);
			return true;
		});
		if (now != budgetTick) { budgetTick = now; budgetUsed = 0; }
		double[] v = VEL.get(shipId);
		if (v != null && (now - (long) v[2] > 40 || now < (long) v[2])) v = null;
		long[] want = AiTerrainChunks.select(x, z, v == null ? 0 : v[0], v == null ? 0 : v[1], AiTerrainChunks.MAX);
		Set<Long> had = HELD.getOrDefault(shipId, Set.of());
		Set<Long> held = new HashSet<>(want.length * 2);
		for (long p : want) {
			if (carried && !com.yourname.radaraddon.world.ChunkDemand.saved(sl, AiTerrainChunks.x(p), AiTerrainChunks.z(p), TERRAIN_R + 2)) continue; // see pulse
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
	}

	private static void dropTerrain(ServerLevel sl, long shipId) {
		Set<Long> held = HELD.remove(shipId);
		VEL.remove(shipId);
		TERRAIN_AT.remove(shipId);
		if (held == null || sl == null) return;
		for (long p : held) {
			ChunkPos c = new ChunkPos(p);
			try {
				sl.getChunkSource().removeRegionTicket(TERRAIN_TICKET, c, TERRAIN_R, c, true);
			} catch (Throwable ignored) {
			}
		}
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

	/**
	 * The manager's level. PERF-PHYS 11-06: this used to be {@code getMethod("getLevel")} only, which finds nothing under the SRG
	 * names Forge runs Minecraft with (BlockEntity.getLevel = m_58904_). levelOf returned null in the shipped jar, so the campaign
	 * test in keepFromManager was always false: a campaign hull no pilot of ours touched (warships) kept TAOV's 550-block expire
	 * range and was pooled OUT_OF_RANGE right after its 1800-block spawn, then rebuilt, pooled again... (ships 182/159/184/214/215).
	 */
	static Object levelOf(Object be) {
		if (be instanceof net.minecraft.world.level.block.entity.BlockEntity b) return b.getLevel(); // compiled call: reobf maps it
		return SrgInvoke.first(be, "getLevel", "m_58904_");
	}

	/** Why keepFromManager last kept or let go of a hull (pool log line, PERF-PHYS). Bounded; diagnostics only. */
	private static final ConcurrentHashMap<Long, String> KEEP_NOTE = new ConcurrentHashMap<>();

	static void note(long id, String why) {
		if (id == 0L) return;
		if (KEEP_NOTE.size() > 1024) KEEP_NOTE.clear();
		KEEP_NOTE.put(id, why);
	}

	/** Last keepFromManager verdict for this hull: campaign / owned / not_ours / no_level / error:X, or "never" (hook never ran). */
	public static String lastKeep(long id) {
		String s = KEEP_NOTE.get(id);
		return s == null ? "never" : s;
	}

	/**
	 * Campaign heartbeat (CampaignBodies.bind / update): puts TAOV's AI managers on this hull on the long expire range directly,
	 * not only through the hasPlayersAround hook. Ours by definition (a campaign member), so SP-1 holds.
	 */
	public static void keepCampaign(ServerLevel sl, Object ship, long id) {
		if (sl == null || ship == null || id <= 0L) return;
		bumpManagers(ship);
		noteOurs(sl, id); // the hook's own verdict (KEEP_NOTE) is left alone: the pool log line wants that one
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
