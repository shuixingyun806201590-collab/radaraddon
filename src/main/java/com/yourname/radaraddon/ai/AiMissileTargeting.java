package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.blueprint.BlueprintIO;
import com.yourname.radaraddon.JammingRegistry;
import com.yourname.radaraddon.arena.ArenaAiTargeting;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.strike.StrikeInterceptOps;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * AI 导弹索敌：对齐 TAOV 劈里啪啦蹦蹦蹦的敌我（同岛 / NORMAL 不互射 / 雇佣友军），
 * 竞技场走 {@link ArenaAiTargeting}。不接入 TAOV {@code IAIWeapon}。
 */
public final class AiMissileTargeting {

	private static final String TAOV = "taov_core";

	private static boolean resolved;
	private static boolean present;
	private static Method poolIsInPool;
	private static Field poolField;
	private static Method networkGet;
	private static Method attachedData;
	private static Method bbGet;
	private static Object aiInfoAddr;
	private static Field targetingTypeField;
	private static Field hasBelongingField;
	private static Field factionField;
	private static Field hiredField;

	private AiMissileTargeting() {}

	public static long pickNearest(ServerLevel level, BlockPos launcherPos, long myShipId,
								   double minRange, double maxRange) {
		if (level == null || launcherPos == null) return 0L;
		Vec3 origin = VsShipCache.getRadarWorldPos(level, launcherPos);
		Object selfShip = VS2ReflectionHelper.getShipManagingPos(level, launcherPos);

		if (ArenaAiTargeting.shouldOverride(myShipId, selfShip)) {
			@SuppressWarnings("rawtypes")
			List ships = enemyShips(level, myShipId, selfShip, origin, maxRange);
			return claimedNearest(level, myShipId, ships, origin, minRange, maxRange, false);
		}

		SelfSnap self = selfSnap(level, myShipId);
		if (self.artillerySupport) return 0L;

		Object nearest = null;
		double best = Double.MAX_VALUE;
		for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
			long id = VS2ReflectionHelper.getShipId(ship);
			if (!isLegal(level, myShipId, id, origin, minRange, maxRange, self)) continue;
			Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
			if (pos == null) continue;
			double d = pos.distanceTo(origin);
			if (d < best) {
				best = d;
				nearest = ship;
			}
		}
		return nearest == null ? 0L : VS2ReflectionHelper.getShipId(nearest);
	}

	/** BVR：同队/IFF/同势力不打；可打敌方野 AI 船。 */
	public static long pickBvrShip(ServerLevel level, BlockPos launcherPos, long myShipId,
								   double minRange, double maxRange) {
		if (level == null || launcherPos == null) return 0L;
		Vec3 origin = VsShipCache.getRadarWorldPos(level, launcherPos);
		Object selfShip = VS2ReflectionHelper.getShipManagingPos(level, launcherPos);

		if (ArenaAiTargeting.shouldOverride(myShipId, selfShip)) {
			@SuppressWarnings("rawtypes")
			List ships = enemyShips(level, myShipId, selfShip, origin, maxRange);
			long occupied = nearestOccupied(level, ships, origin, minRange);
			if (occupied != 0L && TacticalWing.claim(level, myShipId, occupied) == occupied) return occupied;
			return claimedNearest(level, myShipId, ships, origin, minRange, maxRange, true);
		}

		SelfSnap self = selfSnap(level, myShipId);
		if (self.artillerySupport) return 0L;

		long occupied = nearestOccupiedLegal(level, myShipId, origin, minRange, maxRange, self);
		if (occupied != 0L) return occupied;

		long focus = StrikeInterceptOps.focusTarget(myShipId);
		if (focus > 0L && isLegalBvr(level, myShipId, focus, origin, 0.0, StrikeInterceptOps.FOCUS_RANGE, self)) {
			return focus;
		}

		Object nearest = null;
		double best = Double.MAX_VALUE;
		for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
			long id = VS2ReflectionHelper.getShipId(ship);
			if (!isLegalBvr(level, myShipId, id, origin, minRange, maxRange, self)) continue;
			Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
			if (pos == null) continue;
			double d = pos.distanceTo(origin);
			if (d < best) {
				best = d;
				nearest = ship;
			}
		}
		return nearest == null ? 0L : VS2ReflectionHelper.getShipId(nearest);
	}

	public static boolean shipHasPlayer(ServerLevel level, long shipId) {
		if (level == null || shipId <= 0L) return false;
		Object ship = VS2ReflectionHelper.getShipById(level, shipId);
		return BlueprintIO.hasPlayerOnShip(level, ship);
	}

	private static long nearestOccupiedLegal(ServerLevel level, long myShipId, Vec3 origin,
											 double minRange, double maxRange, SelfSnap self) {
		if (origin == null) return 0L;
		long bestId = 0L;
		double best = Double.MAX_VALUE;
		for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
			long id = VS2ReflectionHelper.getShipId(ship);
			if (!isLegalBvr(level, myShipId, id, origin, minRange, maxRange, self)) continue;
			if (!BlueprintIO.hasPlayerOnShip(level, ship)) continue;
			Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
			if (pos == null) continue;
			double d = pos.distanceTo(origin);
			if (d < best) {
				best = d;
				bestId = id;
			}
		}
		return bestId;
	}

	@SuppressWarnings("rawtypes")
	private static long nearestOccupied(ServerLevel level, List ships, Vec3 origin, double minRange) {
		if (level == null || ships == null || origin == null) return 0L;
		long bestId = 0L;
		double best = Double.MAX_VALUE;
		for (Object ship : ships) {
			if (ship == null) continue;
			if (!BlueprintIO.hasPlayerOnShip(level, ship)) continue;
			Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
			if (pos == null) continue;
			double d = pos.distanceTo(origin);
			if (d < minRange) continue;
			if (d < best) {
				best = d;
				bestId = VS2ReflectionHelper.getShipId(ship);
			}
		}
		return bestId;
	}

	public static boolean stillLegalBvr(ServerLevel level, BlockPos launcherPos, long myShipId, long targetId,
										double minRange, double maxRange) {
		if (targetId <= 0L) return false;
		Vec3 origin = VsShipCache.getRadarWorldPos(level, launcherPos);
		Object selfShip = VS2ReflectionHelper.getShipManagingPos(level, launcherPos);
		if (ArenaAiTargeting.shouldOverride(myShipId, selfShip)) {
			if (!inRange(level, origin, targetId, minRange, maxRange)) return false;
			if (JammingRegistry.isJamming(level, targetId, origin, maxRange)) return false;
			if (IffRegistry.isFriend(level, myShipId, targetId)) return false;
			if (TaovAllyIff.isSameTeamOrAlly(level, myShipId, targetId)) return false;
			return contact(level, myShipId, selfShip, targetId);
		}
		SelfSnap self = selfSnap(level, myShipId);
		if (self.artillerySupport) return false;
		return isLegalBvr(level, myShipId, targetId, origin, minRange, maxRange, self);
	}

	@Nullable
	public static ServerPlayer pickBvrPlayer(ServerLevel level, BlockPos launcherPos, long myShipId,
											 double minRange, double maxRange) {
		if (level == null || launcherPos == null) return null;
		Vec3 origin = VsShipCache.getRadarWorldPos(level, launcherPos);
		Object selfShip = VS2ReflectionHelper.getShipManagingPos(level, launcherPos);
		ServerPlayer best = null;
		double bestD = Double.MAX_VALUE;
		if (ArenaAiTargeting.shouldOverride(myShipId, selfShip)) {
			@SuppressWarnings("rawtypes")
			List players = ArenaAiTargeting.collectEnemyPlayers(level, myShipId, selfShip, origin, maxRange);
			for (Object o : players) {
				if (!(o instanceof ServerPlayer p)) continue;
				if (!isLegalBvrPlayer(level, origin, myShipId, p, minRange, maxRange)) continue;
				double d = p.position().distanceTo(origin);
				if (d < bestD) {
					bestD = d;
					best = p;
				}
			}
			return best;
		}
		for (ServerPlayer p : level.players()) {
			if (!isLegalBvrPlayer(level, origin, myShipId, p, minRange, maxRange)) continue;
			double d = p.position().distanceTo(origin);
			if (d < bestD) {
				bestD = d;
				best = p;
			}
		}
		return best;
	}

	public static boolean stillLegalBvrPlayer(ServerLevel level, BlockPos launcherPos, long myShipId,
											  ServerPlayer player, double minRange, double maxRange) {
		if (player == null) return false;
		Vec3 origin = VsShipCache.getRadarWorldPos(level, launcherPos);
		return isLegalBvrPlayer(level, origin, myShipId, player, minRange, maxRange,
				com.yourname.radaraddon.campaign.CampaignIntel.playerPos(player));
	}

	public static boolean stillLegal(ServerLevel level, BlockPos launcherPos, long myShipId, long targetId,
									 double minRange, double maxRange) {
		if (targetId <= 0L) return false;
		Vec3 origin = VsShipCache.getRadarWorldPos(level, launcherPos);
		Object selfShip = VS2ReflectionHelper.getShipManagingPos(level, launcherPos);
		if (ArenaAiTargeting.shouldOverride(myShipId, selfShip)) {
			if (!inRange(level, origin, targetId, minRange, maxRange)) return false;
			if (JammingRegistry.isJamming(level, targetId, origin, maxRange)) return false;
			return contact(level, myShipId, selfShip, targetId);
		}
		SelfSnap self = selfSnap(level, myShipId);
		if (self.artillerySupport) return false;
		return isLegal(level, myShipId, targetId, origin, minRange, maxRange, self);
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static List enemyShips(ServerLevel level, long myShipId, Object selfShip, Vec3 origin, double maxRange) {
		String world = TacticalWing.world(level);
		long team = TacticalWing.team(level, myShipId);
		long tick = level.getGameTime();
		if (!TeamContactTable.ready(world, team, tick)) {
			List built = ArenaAiTargeting.collectEnemyShips(level, myShipId, selfShip, null, TacticalConfig.CONTACT_RANGE);
			long[] ids = new long[built.size()];
			int n = 0;
			for (Object ship : built) {
				long id = VS2ReflectionHelper.getShipId(ship);
				if (id > 0L) ids[n++] = id;
			}
			if (n != ids.length) {
				long[] trimmed = new long[n];
				System.arraycopy(ids, 0, trimmed, 0, n);
				ids = trimmed;
			}
			TeamContactTable.store(world, team, tick, ids);
		}
		long[] ids = TeamContactTable.ids(world, team, tick);
		List out = new ArrayList();
		for (long id : ids) {
			if (origin != null && !inRange(level, origin, id, 0.0, maxRange)) continue;
			Object ship = VS2ReflectionHelper.getShipById(level, id);
			if (ship != null) out.add(ship);
		}
		return out;
	}

	private static boolean contact(ServerLevel level, long myShipId, Object selfShip, long targetId) {
		String world = TacticalWing.world(level);
		long team = TacticalWing.team(level, myShipId);
		long tick = level.getGameTime();
		if (!TeamContactTable.ready(world, team, tick)) {
			enemyShips(level, myShipId, selfShip, null, TacticalConfig.CONTACT_RANGE);
		}
		return TeamContactTable.contains(world, team, tick, targetId);
	}

	@SuppressWarnings("rawtypes")
	private static long claimedNearest(ServerLevel level, long myShipId, List ships, Vec3 origin,
			double minRange, double maxRange, boolean bvr) {
		List left = ships;
		for (int n = 0; n < 8 && left != null && !left.isEmpty(); n++) {
			long id = bvr
					? nearestBvrFromList(level, myShipId, left, origin, minRange, maxRange)
					: nearestFromList(level, left, origin, minRange, maxRange);
			if (id == 0L) return 0L;
			if (TacticalWing.claim(level, myShipId, id) == id) return id;
			List next = new ArrayList();
			for (Object ship : left) {
				if (VS2ReflectionHelper.getShipId(ship) != id) next.add(ship);
			}
			left = next;
		}
		return 0L;
	}

	@SuppressWarnings("rawtypes")
	private static long nearestFromList(ServerLevel level, List ships, Vec3 origin, double minRange, double maxRange) {
		Object nearest = null;
		double best = Double.MAX_VALUE;
		for (Object ship : ships) {
			long id = VS2ReflectionHelper.getShipId(ship);
			if (id <= 0L) continue;
			Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
			if (pos == null) continue;
			double d = pos.distanceTo(origin);
			if (d < minRange || d > maxRange) continue;
			if (JammingRegistry.isJamming(level, id, origin, maxRange)) continue;
			if (d < best) {
				best = d;
				nearest = ship;
			}
		}
		return nearest == null ? 0L : VS2ReflectionHelper.getShipId(nearest);
	}

	@SuppressWarnings("rawtypes")
	private static long nearestBvrFromList(ServerLevel level, long myShipId, List ships, Vec3 origin,
										   double minRange, double maxRange) {
		SelfSnap self = selfSnap(level, myShipId);
		Object nearest = null;
		double best = Double.MAX_VALUE;
		for (Object ship : ships) {
			long id = VS2ReflectionHelper.getShipId(ship);
			if (!isLegalBvr(level, myShipId, id, origin, minRange, maxRange, self)) continue;
			Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
			if (pos == null) continue;
			double d = pos.distanceTo(origin);
			if (d < best) {
				best = d;
				nearest = ship;
			}
		}
		return nearest == null ? 0L : VS2ReflectionHelper.getShipId(nearest);
	}

	private static boolean isLegalBvr(ServerLevel level, long myShipId, long otherId, Vec3 origin,
									  double minRange, double maxRange, SelfSnap self) {
		if (otherId <= 0L || otherId == myShipId) return false;
        if(!com.yourname.radaraddon.campaign.CampaignBodies.permits(level,myShipId,otherId))return false;
		if (!inRange(level, origin, otherId, minRange, maxRange)) return false;
		if (JammingRegistry.isJamming(level, otherId, origin, maxRange)) return false;
		if (isInPool(otherId)) return false;
		if (AiFeud.active(level, myShipId, otherId)) return true; // /radar_ai feud (user 10-25): past IFF, team and TAOV faction
		if (IffRegistry.isFriend(level, myShipId, otherId)) return false;
		if (TaovAllyIff.isSameTeamOrAlly(level, myShipId, otherId)) return false;
		if (self.hasBoard) {
			TargetSnap other = targetSnap(level, otherId);
			if (self.hasBelonging && other.hasBelonging && self.faction == other.faction) return false;
		}
		return true;
	}

	private static boolean isLegalBvrPlayer(ServerLevel level, Vec3 origin, long myShipId, ServerPlayer player,
											double minRange, double maxRange) {
		return player != null && isLegalBvrPlayer(level, origin, myShipId, player, minRange, maxRange, player.position());
	}

	private static boolean isLegalBvrPlayer(ServerLevel level, Vec3 origin, long myShipId, ServerPlayer player,
											double minRange, double maxRange, Vec3 position) {
		if (player == null || origin == null) return false;
        if(com.yourname.radaraddon.campaign.CampaignBodies.member(level,myShipId))return false;
		if (player instanceof FakePlayer) return false;
		if (!player.isAlive() || player.isSpectator() || player.isRemoved() || com.yourname.radaraddon.campaign.FilmMode.hidden(player)) return false;
		if (player.level() != level) return false;
		double d = position.distanceTo(origin);
		if (d < minRange || d > maxRange) return false;
		if (TaovAllyIff.isFriendlyPlayer(level, myShipId, player)) return false;
		return true;
	}

	private static boolean isLegal(ServerLevel level, long myShipId, long otherId, Vec3 origin,
								   double minRange, double maxRange, SelfSnap self) {
		if (otherId <= 0L || otherId == myShipId) return false;
        if(!com.yourname.radaraddon.campaign.CampaignBodies.permits(level,myShipId,otherId))return false;
		if (!inRange(level, origin, otherId, minRange, maxRange)) return false;
		if (JammingRegistry.isJamming(level, otherId, origin, maxRange)) return false;
		if (isInPool(otherId)) return false;
		if (IffRegistry.isFriend(level, myShipId, otherId)) return false;
		if (TaovAllyIff.isAlly(level, myShipId, otherId)) return false;
		if (self.hasBoard) {
			TargetSnap other = targetSnap(level, otherId);
			if (self.hasBelonging && other.hasBelonging && self.faction == other.faction) return false;
			if (self.normalHunt) {
				if (AiCombatMass.isTaovAi(otherId) && !other.hired) return false;
			}
		}
		return true;
	}

	private static boolean inRange(ServerLevel level, Vec3 origin, long shipId, double minRange, double maxRange) {
		var opt = VsShipCache.get(level, shipId);
		Vec3 pos = opt.isPresent() ? opt.get().pos() : null;
		if (pos == null) {
			Object ship = VS2ReflectionHelper.getShipById(level, shipId);
			pos = ship == null ? null : VS2ReflectionHelper.getShipPos(ship);
		}
		if (pos == null) return false;
		double d = pos.distanceTo(origin);
		return d >= minRange && d <= maxRange;
	}

	private static boolean isInPool(long shipId) {
		if (!ensure() || shipId <= 0L) return false;
		try {
			Object mgr = poolField.get(null);
			if (mgr == null) return false;
			Object r = poolIsInPool.invoke(mgr, shipId);
			return r instanceof Boolean b && b;
		} catch (Throwable ignored) {
			return false;
		}
	}

	private static SelfSnap selfSnap(ServerLevel level, long shipId) {
		Object info = blackboard(level, shipId);
		if (info == null) return SelfSnap.NONE;
		try {
			Object type = targetingTypeField.get(info);
			String name = type == null ? "" : type.toString();
			boolean artillery = "ARTILLERY_SUPPORT".equals(name);
			boolean normal = name.isEmpty() || "NORMAL".equals(name);
			boolean belonging = hasBelongingField.getBoolean(info);
			long faction = factionField.getLong(info);
			return new SelfSnap(true, artillery, normal, belonging, faction);
		} catch (Throwable ignored) {
			return SelfSnap.NONE;
		}
	}

	private static TargetSnap targetSnap(ServerLevel level, long shipId) {
		Object info = blackboard(level, shipId);
		if (info == null) return TargetSnap.NONE;
		try {
			boolean hired = hiredField.getBoolean(info);
			boolean belonging = hasBelongingField.getBoolean(info);
			long faction = factionField.getLong(info);
			return new TargetSnap(hired, belonging, faction);
		} catch (Throwable ignored) {
			return TargetSnap.NONE;
		}
	}

	@Nullable
	private static Object blackboard(ServerLevel level, long shipId) {
		if (!ensure() || level == null || shipId <= 0L) return null;
		try {
			Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
			if (ship == null) {
				ship = VS2ReflectionHelper.asLoadedServerShip(VS2ReflectionHelper.getShipById(level, shipId));
			}
			if (ship == null) return null;
			Object net = networkGet.invoke(null, ship);
			if (net == null) return null;
			Object bb = attachedData.invoke(net);
			return bbGet.invoke(bb, aiInfoAddr);
		} catch (Throwable ignored) {
			return null;
		}
	}

	private static synchronized boolean ensure() {
		if (resolved) return present;
		resolved = true;
		if (!ModList.get().isLoaded(TAOV)) {
			present = false;
			return false;
		}
		try {
			Class<?> server = Class.forName("com.verr1.taov.unstable.AIServer");
			Class<?> pool = Class.forName("com.verr1.taov.unstable.management.AIPool");
			poolField = server.getField("MANAGER");
			poolIsInPool = pool.getMethod("isInPool", long.class);

			Class<?> netClz = Class.forName("com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork");
			Class<?> bbClz = Class.forName("com.verr1.taov.unstable.ai.core.Blackboard");
			Class<?> addrClz = Class.forName("com.verr1.taov.unstable.ai.core.Address");
			Class<?> vehicleBb = Class.forName("com.verr1.taov.foundation.data.battles.AIVehicleBlackboard");
			Class<?> serverShip = Class.forName("org.valkyrienskies.core.api.ships.ServerShip");

			networkGet = netClz.getMethod("get", serverShip);
			attachedData = netClz.getMethod("getAttachedData");
			bbGet = bbClz.getMethod("get", addrClz);
			aiInfoAddr = Class.forName("com.verr1.taov.util.TaovAISpawningUtils").getField("AI_INFO").get(null);

			targetingTypeField = vehicleBb.getField("targetingType");
			hasBelongingField = vehicleBb.getField("hasBelonging");
			factionField = vehicleBb.getField("faction");
			hiredField = vehicleBb.getField("hired");
			present = true;
		} catch (Throwable t) {
			present = false;
		}
		return present;
	}

	private record SelfSnap(boolean hasBoard, boolean artillerySupport, boolean normalHunt, boolean hasBelonging, long faction) {
		static final SelfSnap NONE = new SelfSnap(false, false, false, false, 0L);
	}

	private record TargetSnap(boolean hired, boolean hasBelonging, long faction) {
		static final TargetSnap NONE = new TargetSnap(false, false, 0L);
	}
}
