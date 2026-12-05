package com.yourname.radaraddon.strike;

import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnitList;
import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.unstable.management.AISpawnResult;
import com.verr1.taov.util.TaovAISpawningUtils;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 战区拦截：必须航向对准战区、持续靠近、且已进入交战距离才刷。
 * 刷在玩家与战区之间的近处（不拦远路）。只刷 AI 飞机，一波两架；不刷海上船。导弹机全图最多 1。
 * 仇恨优先锁靠近速度最快的玩家船。
 */
public final class StrikeInterceptOps {

	public static final String TEAM = "radaraddon_strike";
	public static final double APPROACH_MIN = 64.0;
	public static final double APPROACH_MAX = 5000.0;
	public static final double ENGAGE_DIST = 880.0;
	public static final double FOOT_DIST = 520.0;
	public static final double COMMIT_DIST = 220.0;
	public static final double ALIGN_MIN = 0.72;
	public static final double PASS_MAX = 240.0;
	public static final int CLOSE_TICKS = 200;
	public static final int AIR_WAVES = 2;
	public static final int AIR_PER_WAVE = 2;
	public static final int MISSILE_CAP = 1;
	public static final int WAVE_COOLDOWN = 90 * 20;
	public static final int GLOBAL_CAP = 2;
	public static final int DRAIN_GAP = 20;
	public static final double AIR_ALONG = 96.0;
	public static final double FACE_MIN = 48.0;
	public static final double FOCUS_RANGE = 8000.0;
	/** 已经压在圈上轰炸时不再刷拦截，避免圈里堆 VS 船把物理帧打穿。 */
	public static final double ON_STATION_PAD = 80.0;

	private static final Map<UUID, Approach> APPROACH = new ConcurrentHashMap<>();
	private static final Map<UUID, Waves> WAVES = new ConcurrentHashMap<>();
	private static final Map<Long, Long> FOCUS = new ConcurrentHashMap<>();
	private static final Set<Long> MISSILES = ConcurrentHashMap.newKeySet();
	private static final Map<Long, Long> BORN_AT = new ConcurrentHashMap<>();
	private static final ArrayDeque<StrikeInterceptJob> QUEUE = new ArrayDeque<>();
	private static final Map<UUID, Long> PLAYER_SHIP = new HashMap<>();
	private static final Map<UUID, Vec3> PLAYER_VEL = new HashMap<>();

	private static long playerPulse = Long.MIN_VALUE;
	private static long drainAt = Long.MIN_VALUE;
	private static boolean drained;
	private static long poolAt = Long.MIN_VALUE;
	private static final List<AIVehicleUnit> POOL_GUN = new ArrayList<>();
	private static final List<AIVehicleUnit> POOL_MSL = new ArrayList<>();

	private StrikeInterceptOps() {}

	public static void resetForZone() {
		APPROACH.clear();
		WAVES.clear();
		FOCUS.clear();
		MISSILES.clear();
		BORN_AT.clear();
		QUEUE.clear();
	}

	public static long focusTarget(long interceptorId) {
		if (interceptorId <= 0L) return 0L;
		Long v = FOCUS.get(interceptorId);
		return v == null ? 0L : v;
	}

	public static boolean isInterceptor(long shipId) {
		return shipId > 0L && FOCUS.containsKey(shipId);
	}

	public static void tick(ServerLevel sl, StrikeZoneSavedData data, StrikeZoneState zone) {
		if (data == null || zone == null || !data.enabled || !taov()) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		pulsePlayers(sl);
		pruneZone(sl, zone);
		long now = sl.getGameTime();
		if (now % 20 == 0) {
			for (Long id : zone.interceptIds)
				if (id != null) com.yourname.radaraddon.ai.distant.CombatRetention.refresh(sl, id);
		}
		ServerPlayer ready = null;
		double readyRate = Double.NEGATIVE_INFINITY;
		long focusShip = 0L;
		double focusRate = Double.NEGATIVE_INFINITY;
		for (ServerPlayer p : sl.players()) {
			if (p == null || p.isSpectator()) continue;
			boolean ok = updateClosing(sl, p, zone);
			Approach a = APPROACH.get(waveKey(p.getUUID(), zone.id));
			if (a != null && a.shipId > 0L && a.closeRate > focusRate) {
				focusRate = a.closeRate;
				focusShip = a.shipId;
			}
			if (!ok) continue;
			if (!canWave(p.getUUID(), zone.id, sl.getGameTime())) continue;
			double rate = a == null ? 0.0 : a.closeRate;
			if (ready == null || rate > readyRate) {
				ready = p;
				readyRate = rate;
			}
		}
		if (focusShip > 0L && focusRate > 0.02) {
			for (Long id : zone.interceptIds) {
				if (id != null && id > 0L) FOCUS.put(id, focusShip);
			}
		}
		if (QUEUE.isEmpty()) tryStartWave(sl, data, zone, ready, focusShip);
		drainOne(sl, data);
	}

	private static void pulsePlayers(ServerLevel sl) {
		long now = sl.getGameTime();
		if (now == playerPulse) return;
		playerPulse = now;
		PLAYER_SHIP.clear();
		PLAYER_VEL.clear();
		for (ServerPlayer p : sl.players()) {
			if (p == null || p.isSpectator()) continue;
			Object ship = VS2ReflectionHelper.getShipManagingPos(sl, p.blockPosition());
			if (ship == null) continue;
			long id = VS2ReflectionHelper.getShipId(ship);
			if (id <= 0L) continue;
			PLAYER_SHIP.put(p.getUUID(), id);
			Vec3 vel = VS2ReflectionHelper.getShipVelocity(ship);
			if (vel != null) PLAYER_VEL.put(p.getUUID(), vel);
		}
	}

	private static void pruneZone(ServerLevel sl, StrikeZoneState zone) {
		if (VsShipCache.cachedCount(sl) <= 0) return;
		long now = sl.getGameTime();
		Iterator<Long> it = zone.interceptIds.iterator();
		boolean dirty = false;
		while (it.hasNext()) {
			Long id = it.next();
			if (id == null || id <= 0L) {
				it.remove();
				dirty = true;
				continue;
			}
			Long born = BORN_AT.get(id);
			if (born != null && now - born < 40L) continue;
			if (VsShipCache.exists(sl, id)) continue;
			it.remove();
			FOCUS.remove(id);
			MISSILES.remove(id);
			BORN_AT.remove(id);
			dirty = true;
		}
		if (dirty) {
			try {
				StrikeZoneSavedData.get(sl).setDirty();
			} catch (Throwable ignored) {}
		}
	}

	private static void drainOne(ServerLevel sl, StrikeZoneSavedData data) {
		long now = sl.getGameTime();
		if (now < drainAt + DRAIN_GAP) return;
		if (drainAt == now && drained) return;
		if (QUEUE.isEmpty()) return;
		StrikeInterceptJob peek = QUEUE.peekFirst();
		if (peek == null) return;
		if (!peek.air) {
			QUEUE.pollFirst();
			return;
		}
		StrikeZoneState zone = zoneOf(data, peek.zoneId);
		if (zone == null) {
			QUEUE.pollFirst();
			return;
		}
		if (!anyoneCommitted(sl, zone)) {
			dropZoneJobs(peek.zoneId);
			return;
		}
		if (liveCount(data) >= GLOBAL_CAP) {
			QUEUE.clear();
			return;
		}
		ServerPlayer live = pickCommitted(sl, zone);
		if (live != null) {
			peek.px = live.getX();
			peek.py = live.getY();
			peek.pz = live.getZ();
			if (peek.targetShipId <= 0L) {
				Long sid = PLAYER_SHIP.get(live.getUUID());
				if (sid != null) peek.targetShipId = sid;
			}
		}
		Vec3 pos = spawnPos(sl, peek);
		if (pos == null || !chunkReady(sl, pos.x, pos.z)) return;
		if (StrikeZoneOps.blocked(sl, pos.x, pos.z)) {
			QUEUE.pollFirst();
			return;
		}
		StrikeInterceptJob job = QUEUE.pollFirst();
		if (job == null) return;
		drainAt = now;
		drained = true;
		if (job.missile && liveMissiles() >= MISSILE_CAP) job.missile = false;
		spawnOne(sl, data, zone, job, pos);
	}

	private static void dropZoneJobs(int zoneId) {
		QUEUE.removeIf(j -> j == null || j.zoneId == zoneId);
	}

	private static ServerPlayer pickCommitted(ServerLevel sl, StrikeZoneState zone) {
		if (zone == null) return null;
		ServerPlayer best = null;
		double bestRate = Double.NEGATIVE_INFINITY;
		for (ServerPlayer p : sl.players()) {
			if (p == null || p.isSpectator()) continue;
			Approach a = APPROACH.get(waveKey(p.getUUID(), zone.id));
			if (a == null || a.ticks < CLOSE_TICKS / 2) continue;
			if (horiz(p.getX(), p.getZ(), zone.x, zone.z) > ENGAGE_DIST + 120.0) continue;
			if (best == null || a.closeRate > bestRate) {
				best = p;
				bestRate = a.closeRate;
			}
		}
		return best;
	}

	private static boolean anyoneCommitted(ServerLevel sl, StrikeZoneState zone) {
		return pickCommitted(sl, zone) != null;
	}

	private static boolean chunkReady(ServerLevel sl, double x, double z) {
		try {
			return sl.getChunkSource().getChunkNow(Mth.floor(x) >> 4, Mth.floor(z) >> 4) != null;
		} catch (Throwable t) {
			return false;
		}
	}

	private static StrikeZoneState zoneOf(StrikeZoneSavedData data, int id) {
		for (StrikeZoneState z : data.zones) {
			if (z != null && z.id == id) return z;
		}
		return null;
	}

	private static void tryStartWave(ServerLevel sl, StrikeZoneSavedData data, StrikeZoneState zone,
									 ServerPlayer pick, long focusShip) {
		int live = liveCount(data);
		if (live >= GLOBAL_CAP || pick == null) return;
		double dist = horiz(pick.getX(), pick.getZ(), zone.x, zone.z);
		if (dist <= zone.radius + ON_STATION_PAD) return;
		if (!canWave(pick.getUUID(), zone.id, sl.getGameTime())) return;
		long target = focusShip > 0L ? focusShip : PLAYER_SHIP.getOrDefault(pick.getUUID(), 0L);
		int room = GLOBAL_CAP - live;
		int n = Math.min(AIR_PER_WAVE, room);
		if (n <= 0) return;
		boolean wantMissile = liveMissiles() < MISSILE_CAP;
		for (int i = 0; i < n; i++) {
			StrikeInterceptJob job = new StrikeInterceptJob();
			job.zoneId = zone.id;
			job.air = true;
			job.missile = wantMissile && i == 0;
			job.slot = i == 0 ? 0 : 2;
			job.targetShipId = target;
			job.px = pick.getX();
			job.py = pick.getY();
			job.pz = pick.getZ();
			job.zx = zone.x;
			job.zz = zone.z;
			QUEUE.addLast(job);
		}
		markWave(pick.getUUID(), zone.id, sl.getGameTime());
	}

	private static int liveCount(StrikeZoneSavedData data) {
		int n = QUEUE.size();
		for (StrikeZoneState z : data.zones) {
			if (z != null) n += z.interceptIds.size();
		}
		return n;
	}

	private static int liveMissiles() {
		int n = MISSILES.size();
		for (StrikeInterceptJob job : QUEUE) {
			if (job != null && job.missile) n++;
		}
		return n;
	}

	public static void cleanup(ServerLevel sl, List<Long> ids) {
		if (ids != null) {
			for (Long id : ids) {
				if (id != null && id > 0L) {
					FOCUS.remove(id);
					MISSILES.remove(id);
					BORN_AT.remove(id);
					AiCombatMass.discardAi(sl, id);
				}
			}
		}
	}

	public static void cleanupAll(ServerLevel sl) {
		QUEUE.clear();
		discardTagged(sl);
		resetForZone();
	}

	private static boolean updateClosing(ServerLevel sl, ServerPlayer p, StrikeZoneState zone) {
		double dist = horiz(p.getX(), p.getZ(), zone.x, zone.z);
		Approach a = APPROACH.computeIfAbsent(waveKey(p.getUUID(), zone.id), k -> new Approach());
		if (dist < APPROACH_MIN || dist > APPROACH_MAX) {
			a.reset(p.getX(), p.getZ(), dist);
			return false;
		}
		if (!a.primed) {
			a.reset(p.getX(), p.getZ(), dist);
			a.primed = true;
			return false;
		}
		Vec3 shipVel = PLAYER_VEL.get(p.getUUID());
		double vx;
		double vz;
		if (shipVel != null) {
			vx = shipVel.x;
			vz = shipVel.z;
		} else {
			vx = p.getX() - a.x;
			vz = p.getZ() - a.z;
		}
		double tx = zone.x - p.getX();
		double tz = zone.z - p.getZ();
		double tlen = Math.sqrt(tx * tx + tz * tz);
		double approach = a.dist - dist;
		double closeRate = tlen < 1.0e-3 ? 0.0 : (vx * tx + vz * tz) / tlen;
		if (shipVel == null) closeRate = approach / 10.0;
		double speed = Math.sqrt(vx * vx + vz * vz);
		if (shipVel == null) speed = Math.sqrt((p.getX() - a.x) * (p.getX() - a.x) + (p.getZ() - a.z) * (p.getZ() - a.z)) / 10.0;
		double align = speed < 0.03 ? 0.0 : closeRate / speed;
		if (align > 1.0) align = 1.0;
		if (align < -1.0) align = -1.0;
		double miss = dist * Math.sqrt(Math.max(0.0, 1.0 - align * align));
		boolean onShip = PLAYER_SHIP.containsKey(p.getUUID());
		boolean lookOk = true;
		if (!onShip) {
			Vec3 look = p.getLookAngle();
			lookOk = tlen >= 1.0 && look.x * tx / tlen + look.z * tz / tlen > 0.35;
		}
		boolean toward = approach > 1.2 && closeRate > 0.06 && align >= ALIGN_MIN && miss <= PASS_MAX && lookOk;
		if (toward) {
			a.ticks += 10;
			a.closed += Math.max(0.0, approach);
		} else if (align < 0.25 || approach < -6.0 || miss > PASS_MAX * 1.6) {
			a.ticks = 0;
			a.closed *= 0.35;
		} else {
			a.ticks = Math.max(0, a.ticks - 8);
		}
		a.x = p.getX();
		a.z = p.getZ();
		a.dist = dist;
		a.closeRate = closeRate;
		Long sid = PLAYER_SHIP.get(p.getUUID());
		a.shipId = sid == null ? 0L : sid;
		if (!onShip && dist > FOOT_DIST) return false;
		if (dist > ENGAGE_DIST) return false;
		return a.ticks >= CLOSE_TICKS && a.closed >= COMMIT_DIST;
	}

	private static boolean canWave(UUID id, int zoneId, long now) {
		Waves w = WAVES.computeIfAbsent(waveKey(id, zoneId), k -> new Waves());
		if (now - w.lastTick < WAVE_COOLDOWN) return false;
		return w.air < AIR_WAVES;
	}

	private static void markWave(UUID id, int zoneId, long now) {
		Waves w = WAVES.computeIfAbsent(waveKey(id, zoneId), k -> new Waves());
		w.air++;
		w.lastTick = now;
	}

	private static UUID waveKey(UUID id, int zoneId) {
		return new UUID(id.getMostSignificantBits() ^ ((long) zoneId << 16), id.getLeastSignificantBits());
	}

	private static boolean spawnOne(ServerLevel sl, StrikeZoneSavedData data, StrikeZoneState zone,
									StrikeInterceptJob job, Vec3 pos) {
		if (pos == null) return false;
		AIVehicleUnit unit = pickUnit(job.air, job.missile);
		if (unit == null && job.missile) unit = pickUnit(true, false);
		if (unit == null) return false;
		boolean missile = job.air && isMissileUnit(unit);
		if (missile && liveMissiles() >= MISSILE_CAP) {
			unit = pickUnit(true, false);
			missile = false;
			if (unit == null) return false;
		}
		try {
			AIVehicleBlackboard bb = blackboard(unit);
			AISpawnResult r;
			com.yourname.radaraddon.compat.taov.TaovBuildScope.enter(sl); // 11-06: no neighbour shape updates / TAOV debug lines while it builds
			try {
				r = TaovAISpawningUtils.spawnVehicleFromUnit(unit, pos, sl, bb);
			} finally {
				com.yourname.radaraddon.compat.taov.TaovBuildScope.exit(sl);
			}
			if (r == null || r.id <= 0L) return false;
			if (r.status != AISpawnResult.Status.SUCCESS) return false;
			zone.rememberIntercept(r.id);
			if (job.targetShipId > 0L) FOCUS.put(r.id, job.targetShipId);
			BORN_AT.put(r.id, sl.getGameTime());
			if (missile) MISSILES.add(r.id);
			data.setDirty();
			return true;
		} catch (Throwable t) {
			return false;
		}
	}

	private static Vec3 spawnPos(ServerLevel sl, StrikeInterceptJob job) {
		double tx = job.zx - job.px;
		double tz = job.zz - job.pz;
		double len = Math.sqrt(tx * tx + tz * tz);
		if (len < 1.0) return null;
		tx /= len;
		tz /= len;
		double along = Math.min(AIR_ALONG, Math.max(FACE_MIN, len * 0.18));
		double side = (job.slot - 1) * 28.0;
		double x = job.px + tx * along - tz * side;
		double z = job.pz + tz * along + tx * side;
		if (horiz(x, z, job.px, job.pz) < FACE_MIN) {
			x = job.px + tx * FACE_MIN;
			z = job.pz + tz * FACE_MIN;
		}
		double y = Math.max(sl.getSeaLevel() + 72.0, job.py + 36.0);
		return new Vec3(x, y, z);
	}

	private static AIVehicleUnit pickUnit(boolean air, boolean missile) {
		if (!air) return null;
		refreshPools();
		List<AIVehicleUnit> pool = missile ? POOL_MSL : POOL_GUN;
		if (pool.isEmpty() && missile) pool = POOL_GUN;
		if (pool.isEmpty()) return null;
		return TaovAISpawningUtils.selectVehicleFromPool(pool);
	}

	private static void refreshPools() {
		long now = System.currentTimeMillis();
		if (now - poolAt < 10_000L && (!POOL_GUN.isEmpty() || !POOL_MSL.isEmpty())) return;
		poolAt = now;
		POOL_GUN.clear();
		POOL_MSL.clear();
		for (String cat : new String[]{
				AIVehicleUnitList.COMMON_AIRCRAFT,
				AIVehicleUnitList.RAIDS,
				"taov_core:riot",
				"taov_core:common_island"
		}) {
			try {
				List<AIVehicleUnit> raw = AIVehicleUnitList.get(cat);
				if (raw == null) continue;
				for (AIVehicleUnit u : TaovAISpawningUtils.filterVehiclesFromType(raw, TaovAISpawningUtils.AIRCRAFT)) {
					if (u == null) continue;
					if (isMissileUnit(u)) POOL_MSL.add(u);
					else POOL_GUN.add(u);
				}
			} catch (Throwable ignored) {}
		}
	}

	private static boolean isMissileUnit(AIVehicleUnit unit) {
		if (unit == null) return false;
		return isMissileName(unit.name);
	}

	private static boolean isMissileName(String name) {
		if (name == null || name.isEmpty()) return false;
		String n = name.toLowerCase();
		return n.contains("krwqm") || n.contains("noxes");
	}

	private static AIVehicleBlackboard blackboard(AIVehicleUnit unit) {
		AIVehicleBlackboard bb = AIVehicleBlackboard.getDefault();
		bb.namespace = unit.namespace;
		bb.name = unit.name;
		bb.type = unit.vehicleType;
		bb.profession = unit.profession;
		bb.strength = unit.strengthReference;
		bb.generateDistance = 1800;
		bb.team = TEAM;
		bb.targetingType = AITargetingTypes.NORMAL;
		bb.isInBattle = true;
		bb.isFriendly = false;
		bb.dropLoots = true;
		bb.maxTime = -1;
		return bb;
	}

	private static void discardTagged(ServerLevel sl) {
		if (!taov()) return;
		try {
			for (Object ship : VS2ReflectionHelper.getAllShips(sl)) {
				if (ship == null) continue;
				Object board = blackboardOf(ship);
				if (board == null) continue;
				String team;
				try {
					Object t = board.getClass().getField("team").get(board);
					team = t == null ? "" : t.toString();
				} catch (Throwable ignored) {
					continue;
				}
				if (!TEAM.equals(team)) continue;
				AiCombatMass.discardAi(sl, VS2ReflectionHelper.getShipId(ship));
			}
		} catch (Throwable ignored) {}
	}

	private static Object blackboardOf(Object ship) {
		try {
			Class<?> netClz = Class.forName("com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork");
			Object net = netClz.getMethod("get", Class.forName("org.valkyrienskies.core.api.ships.ServerShip")).invoke(null, ship);
			if (net == null) return null;
			Object attached = net.getClass().getMethod("getAttachedData").invoke(net);
			Object addr = Class.forName("com.verr1.taov.util.TaovAISpawningUtils").getField("AI_INFO").get(null);
			return attached.getClass().getMethod("get", addr.getClass()).invoke(attached, addr);
		} catch (Throwable t) {
			return null;
		}
	}

	private static boolean taov() {
		try {
			return ModList.get() != null && ModList.get().isLoaded("taov_core");
		} catch (Throwable t) {
			return false;
		}
	}

	private static double horiz(double x0, double z0, double x1, double z1) {
		double dx = x0 - x1;
		double dz = z0 - z1;
		return Math.sqrt(dx * dx + dz * dz);
	}

	private static final class Approach {
		double x;
		double z;
		double dist = Double.POSITIVE_INFINITY;
		int ticks;
		double closeRate;
		double closed;
		long shipId;
		boolean primed;

		void reset(double x, double z, double dist) {
			this.x = x;
			this.z = z;
			this.dist = dist;
			this.ticks = 0;
			this.closeRate = 0.0;
			this.closed = 0.0;
			this.shipId = 0L;
			this.primed = false;
		}
	}

	private static final class Waves {
		int air;
		long lastTick;
	}
}
