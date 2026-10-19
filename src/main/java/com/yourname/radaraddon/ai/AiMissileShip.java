package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.airborne.PendingPgBind;
import com.yourname.radaraddon.bread.entity.GroundmissiletansheEntity;
import com.yourname.radaraddon.bread.entity.SmokelauncherammogoEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.deadlystrike.DsLaunchContext;
import com.yourname.radaraddon.deadlystrike.learn.DsLearnGuide;
import com.yourname.radaraddon.deadlystrike.learn.DsLearnPilot;
import com.yourname.radaraddon.deadlystrike.learn.DsLearnTrace;
import com.yourname.radaraddon.deadlystrike.DsMissileShipAirframe;
import com.yourname.radaraddon.deadlystrike.DsPolicyStore;
import com.yourname.radaraddon.munition.VlsFlight;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * xgetl 导弹船：300–2000m 齐射 3 枚 groundmissile_1（间隔 1s，轮冷 30s），
 * 导弹和烟雾均由真实挂载库存授权；拒绝生成不计发射。每个世界独立管理轮次。
 */
public final class AiMissileShip {

	public static final double MSL_MIN = 300.0;
	public static final double MSL_IDEAL = 1000.0;
	public static final double MSL_MAX = 2000.0;
	public static final double SMOKE_MIN = 100.0;
	public static final double SMOKE_MAX = 300.0;
	public static final int SALVO = 3;
	public static final int GAP = 20;
	public static final int MSL_COOL = 600;
	public static final int SMOKE_COUNT = 10;
	public static final int SMOKE_COOL = 600;
	public static final int SMOKE_BURSTS = 5;
	public static final int SMOKE_LONG = 6000;

	private static final Map<ServerLevel, ConcurrentHashMap<Long, AiMissileShipMem>> WORLDS = new java.util.IdentityHashMap<>();
    private static ConcurrentHashMap<Long, AiMissileShipMem> memory(ServerLevel level) {
        return WORLDS.computeIfAbsent(level, unused -> new ConcurrentHashMap<>());
    }

	private AiMissileShip() {
	}

	public static void tickLevel(ServerLevel level) {
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		long now = level.getGameTime();
		int n = 0;
		int ai = 0;
		int hit = 0;
		int cache = VsShipCache.all(level).size();
		String sample = "";
		for (VsShipCache.CachedShip ship : VsShipCache.all(level)) {
			if (ship == null || ship.id() <= 0L) {
				continue;
			}
			if (!AiCombatMass.isTaovAi(ship.id())) {
				continue;
			}
			ai++;
			if (ai <= 3) {
				Object vs0 = VS2ReflectionHelper.getLoadedShipById(level, ship.id());
				if (vs0 == null) {
					vs0 = VS2ReflectionHelper.getShipById(level, ship.id());
				}
				if (!sample.isEmpty()) {
					sample += ";";
				}
				sample += ship.id() + ":"
						+ AiMissileDbg.esc(DsPolicyStore.hostName(ship.id()))
						+ "/" + AiMissileDbg.esc(DsPolicyStore.hostSlug(ship.id()))
						+ "/" + AiMissileDbg.esc(VS2ReflectionHelper.getShipSlug(vs0));
			}
			if (!DsMissileShipAirframe.around(level, ship)) {
				continue;
			}
			hit++;
			if (n++ >= 16) {
				break;
			}
			tickOne(level, ship, now);
		}
		if (now % 80L == 0L) {
		}
		if (now % 200L == 0L) {
			prune(level, now);
		}
	}

	private static void prune(ServerLevel level, long now) {
		Iterator<Map.Entry<Long, AiMissileShipMem>> it = memory(level).entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Long, AiMissileShipMem> e = it.next();
			AiMissileShipMem m = e.getValue();
			// now < lastSeen：换存档后 gameTime 变小，旧条目也要清
			if (m == null || now < m.lastSeen || now - m.lastSeen > 200L) {
				// Each missile ship used to keep its slot forever; 64 leaks silenced every fighter's gun.
				if (m != null) DsLearnPilot.retire(m.learnLease, now);
				it.remove();
			}
		}
	}

	public static void clearAll() {
		for (var world : WORLDS.keySet().toArray(ServerLevel[]::new)) clearWorld(world);
    }

    public static void clearWorld(ServerLevel level) {
        var removed = WORLDS.remove(level);
        if (removed != null) for (var owner : removed.values()) DsLearnPilot.retire(owner.learnLease, level.getGameTime());
	}

	private static void tickOne(ServerLevel level, VsShipCache.CachedShip ship, long now) {
		long id = ship.id();
        if (com.yourname.radaraddon.deadlystrike.v2.DsStagingGate.blocks(id)) return;
        if (com.yourname.radaraddon.deadlystrike.DsJointTasks.owns(level, id)) return;
        if (com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.engaged(id)) {
			return;
		}
		AiMissileShipMem mem = memory(level).computeIfAbsent(id, k -> new AiMissileShipMem());
		if (mem.tickAt == now) {
			return;
		}
		mem.tickAt = now;
		mem.lastSeen = now;
		if (mem.mslCool > 0) {
			mem.mslCool--;
		}
		if (mem.salvoGap > 0) {
			mem.salvoGap--;
		}
		if (mem.smokeCool > 0) {
			mem.smokeCool--;
		}
		if (mem.smokeLong > 0) {
			mem.smokeLong--;
			if (mem.smokeLong == 0) {
				mem.smokeUsed = 0;
			}
		}
		Vec3 origin = ship.pos();
		if (origin == null) {
			return;
		}
		BlockPos hint = hintPos(level, id, origin);
		Object vs = VS2ReflectionHelper.getLoadedShipById(level, id);
		if (vs == null) {
			vs = VS2ReflectionHelper.getShipById(level, id);
		}
		AiFarKeep.touch(level, vs, id, hint);
		ServerPlayer smokePl = nearestHostilePlayer(level, id, origin);
		double smokeH = smokePl == null ? -1.0 : hypot(origin, smokePl.position());
		if (mem.smokeLong == 0 && mem.smokeCool == 0 && smokePl != null
				&& smokeH >= SMOKE_MIN && smokeH <= SMOKE_MAX) {
			int nSmoke = throwSmoke(level, ship, origin, smokePl.position());
			if (nSmoke > 0) mem.smokeUsed++;
			mem.smokeCool = nSmoke > 0 ? SMOKE_COOL : 20;
			if (mem.smokeUsed >= SMOKE_BURSTS) {
				mem.smokeLong = SMOKE_LONG;
				mem.smokeUsed = 0;
			}
		}

		long tgt = mem.tgtId;
		double horiz = horizToShip(level, origin, tgt);
		if (mem.salvoLeft == 0 && mem.mslCool == 0) {
			long ideal = AiMissileTargeting.pickBvrShip(level, hint, id, MSL_IDEAL, MSL_MAX);
			tgt = ideal != 0L ? ideal : AiMissileTargeting.pickBvrShip(level, hint, id, MSL_MIN, MSL_MAX);
			horiz = horizToShip(level, origin, tgt);
			if (tgt != 0L && horiz >= MSL_MIN && horiz <= MSL_MAX) {
				mem.tgtId = tgt;
				mem.salvoLeft = SALVO;
				mem.salvoGap = 0;
			}
		}
		if (now % 40L == 0L) {
		}

		if (mem.salvoLeft <= 0) {
			return;
		}
		AiLockWarnServer.pulse(level, hint, id, mem.tgtId, mem.salvoLeft * GAP + mem.salvoGap,
				SALVO * GAP, true);
		mem.warned = true;
		if (mem.salvoGap != 0) {
			return;
		}
		if (mem.tgtId == 0L || !stillInWindow(level, hint, id, mem.tgtId, origin, 250.0, 2200.0)) {
			mem.salvoLeft = 0;
			mem.mslCool = MSL_COOL;
			endWarn(level, hint, id);
			return;
		}
		int idx = SALVO - mem.salvoLeft;
		boolean ok = fireOne(level, ship, origin, hint, mem.tgtId, idx);
		if (!ok) {
			mem.launchFails++;
			if (mem.launchFails >= 3) {
				mem.salvoLeft = 0;
				mem.mslCool = MSL_COOL;
				endWarn(level, hint, id);
			}
			return;
		}
		mem.launchFails = 0;
		mem.salvoLeft--;
		if (mem.salvoLeft > 0) {
			mem.salvoGap = GAP;
		} else {
			mem.mslCool = MSL_COOL;
			endWarn(level, hint, id);
		}
	}

	private static void endWarn(ServerLevel level, BlockPos hint, long id) {
		AiMissileShipMem mem = memory(level).get(id);
		if (mem == null || !mem.warned) {
			return;
		}
		AiLockWarnServer.pulse(level, hint, id, mem.tgtId, 0, SALVO * GAP, false);
		mem.warned = false;
	}

	/**
	 * DsFireGate 由此坐标反查所属船，必须是船坞（shipyard）坐标。没有 DS 控制台时 hostPos 为空，
	 * 用真实挂架的船坞坐标；世界坐标只作最后回退（查不到船 → 不开火，而不是凭空生成）。
	 */
	private static BlockPos hintPos(ServerLevel level, long shipId, Vec3 origin) {
		BlockPos host = DsPolicyStore.hostPos(shipId);
		if (host != null) {
			return host;
		}
		for (com.yourname.radaraddon.deadlystrike.DsWeaponSlot slot
				: com.yourname.radaraddon.deadlystrike.DsLoadoutScan.of(level, shipId).slots) {
			if (slot.pos != null) return slot.pos;
		}
		return BlockPos.containing(origin.x, origin.y, origin.z);
	}

	private static boolean stillInWindow(ServerLevel level, BlockPos hint, long myId, long tgt,
										 Vec3 origin, double min, double max) {
		if (!AiMissileTargeting.stillLegalBvr(level, hint, myId, tgt, min * 0.5, max * 1.1)) {
			return false;
		}
		double h = horizToShip(level, origin, tgt);
		return h >= min && h <= max;
	}

	private static double horizToShip(ServerLevel level, Vec3 origin, long tgt) {
		if (origin == null || tgt <= 0L) {
			return -1.0;
		}
		Vec3 p = VsShipCache.get(level, tgt).map(VsShipCache.CachedShip::pos).orElse(null);
		if (p == null) {
			Object ship = VS2ReflectionHelper.getShipById(level, tgt);
			p = ship == null ? null : VS2ReflectionHelper.getShipPos(ship);
		}
		return p == null ? -1.0 : hypot(origin, p);
	}

	private static double hypot(Vec3 a, Vec3 b) {
		double dx = a.x - b.x;
		double dz = a.z - b.z;
		return Math.hypot(dx, dz);
	}

	private static ServerPlayer nearestHostilePlayer(ServerLevel level, long myId, Vec3 origin) {
		ServerPlayer best = null;
		double bestD = Double.MAX_VALUE;
		for (ServerPlayer p : level.players()) {
			if (p == null || !p.isAlive() || p.isSpectator()) {
				continue;
			}
			if (p instanceof FakePlayer || FarCoordEntityGuard.isForgeFakePlayer(p)) {
				continue;
			}
			if (TaovAllyIff.isFriendlyPlayer(level, myId, p)) {
				continue;
			}
			double h = hypot(origin, p.position());
			if (h < bestD) {
				bestD = h;
				best = p;
			}
		}
		return best;
	}

	private static boolean fireOne(ServerLevel level, VsShipCache.CachedShip ship, Vec3 origin,
            BlockPos hint, long target, int salvoIdx) {
        boolean fired = com.yourname.radaraddon.deadlystrike.DsFireGate.trySurfaceMissile(level, hint, target);
        AiMissileShipMem owner = memory(level).get(ship.id());
        if (owner != null) owner.learnLease = DsLearnPilot.lease(level, ship.id());
        return fired;
    }

    private static int throwSmoke(ServerLevel level, VsShipCache.CachedShip ship, Vec3 origin, Vec3 player) {
        boolean fired = com.yourname.radaraddon.deadlystrike.DsFireGate.trySmoke(level, hintPos(level, ship.id(), origin));
        AiMissileShipMem owner = memory(level).get(ship.id());
        if (owner != null) owner.learnLease = DsLearnPilot.lease(level, ship.id());
        return fired ? 1 : 0;
    }
}
