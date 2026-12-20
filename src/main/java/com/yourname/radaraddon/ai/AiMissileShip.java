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

	/** MS-ID 11-06: TAOV took this hull back into its pool; its missile-ship memory and learning lease go with it (MissileShipReset). */
	public static void forget(long shipId) {
		for (var e : new java.util.ArrayList<>(WORLDS.entrySet())) { // server thread (TAOV's discard), like tickLevel
			AiMissileShipMem m = e.getValue().remove(shipId);
			if (m != null) DsLearnPilot.retire(m.learnLease, e.getKey().getGameTime());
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
        if (com.yourname.radaraddon.ai.ship.ShipDriver.flies(id)) return; // SH-1: the ship AI fires its own virtual rounds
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
		AiFarKeep.touch(level, vs, id, hint, false); // a TAOV hull: tickets only, TAOV's own lifecycle (SP-1)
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
			if (p == null || !p.isAlive() || p.isSpectator() || com.yourname.radaraddon.campaign.FilmMode.hidden(p)) {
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

	/** Before 10-18 (8eb16ce7^ fireOne, verbatim but for the per-world memory): the ship's own groundmissile_1, no VLS cell needed. */
	private static boolean fireOneLegacy(ServerLevel level, VsShipCache.CachedShip ship, Vec3 origin,
								   BlockPos hint, long tgtId, int salvoIdx) {
		Object vs = VS2ReflectionHelper.getLoadedShipById(level, ship.id());
		if (vs == null) {
			vs = VS2ReflectionHelper.getShipById(level, ship.id());
		}
		Vec3 tgt = VsShipCache.get(level, tgtId).map(VsShipCache.CachedShip::pos).orElse(null);
		if (tgt == null) {
			Object tship = VS2ReflectionHelper.getShipById(level, tgtId);
			tgt = tship == null ? null : VS2ReflectionHelper.getShipPos(tship);
		}
		if (origin == null || tgt == null) {
			return false;
		}
		AABB box = vs == null ? null : VS2ReflectionHelper.getShipAABB(vs);
		double top = box != null ? box.maxY + 2.0 : origin.y + 8.0;
		Vec3 to = new Vec3(tgt.x - origin.x, 0.0, tgt.z - origin.z);
		if (to.lengthSqr() < 1.0e-8) {
			to = new Vec3(0.0, 0.0, 1.0);
		} else {
			to = to.normalize();
		}
		Vec3 right = new Vec3(-to.z, 0.0, to.x);
		Vec3 want = new Vec3(origin.x, top, origin.z)
				.add(right.scale((salvoIdx - 1) * 3.0))
				.add(to.scale(2.0));
		Vec3 up = new Vec3(0.0, 1.0, 0.0);
		Vec3 spawn = VS2ReflectionHelper.ejectOutsideShipWorld(level, want, up);
		Vec3 dir = up.add(to.scale(0.22)).normalize();
		long shot = 0L;
		boolean added = false;
		DsLaunchContext.begin(tgtId, false);
		try {
			Projectile spawned = McreatorArrow.of(
					new GroundmissiletansheEntity(MianbaosModernwarfareModEntities.GROUNDMISSILETANSHE.get(), level),
					5, 1);
			spawned.setPos(spawn.x, spawn.y, spawn.z);
			spawned.shoot(dir.x, dir.y, dir.z, 2.0f, 0.0f);
			BvrShotWindow.lookAlong(spawned, dir);
			if (spawned instanceof AbstractArrow arrow) {
				arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
				arrow.setNoGravity(true);
			}
			CompoundTag nbt = spawned.getPersistentData();
			nbt.putBoolean("ai_controlled", true);
			nbt.putLong("ai_target_ship", tgtId);
			nbt.putLong("target_ship", tgtId);
			nbt.putLong("radaraddon_host_ship", ship.id());
			nbt.putString("radaraddon_guidance", "PROPORTIONAL");
			nbt.putBoolean("radaraddon_guided", true);
			nbt.putFloat(TaovHeBlast.NBT_AI_HE, TaovHeBlast.VLS_POWER);
			nbt.putBoolean("\u9501\u5B9A\u6A21\u5F0D", true);
			nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", false);
			nbt.putInt(VlsFlight.NBT_FUEL, 100);
			nbt.putDouble(VlsFlight.NBT_MAX_FLY, CombatRangeConfig.VLS_HE_FLY);
			nbt.putDouble("target_x", tgt.x);
			nbt.putDouble("target_y", tgt.y);
			nbt.putDouble("target_z", tgt.z);
			nbt.putDouble("x_target", tgt.x);
			nbt.putDouble("y_target", tgt.y);
			nbt.putDouble("z_target", tgt.z);
			RackVsLaunch.stampShipVelocityBeforeSpawn(spawned, level, hint);
			var lease = DsLearnPilot.lease(level, ship.id());
			if (lease == null) {
				lease = DsLearnPilot.attach(level, ship.id(), level.getGameTime());
				AiMissileShipMem owner = memory(level).get(ship.id());
				if (lease != null && owner != null) owner.learnLease = lease;
			}
			shot = DsLearnGuide.reserve(lease, level.getGameTime(), DsLearnGuide.PROPORTIONAL, tgtId, "xgetl-vls", ship.id(), origin.distanceTo(tgt));
			added = level.addFreshEntity(spawned);
			if (!added) {
				DsLearnGuide.abandon(shot);
				return false;
			}
			if (shot > 0L && DsLearnGuide.confirm(shot, spawned.getUUID())) {
				com.yourname.radaraddon.deadlystrike.DsLearnHits.stamp(spawned, shot);
			}
			DsLaunchContext.stampIfPending(spawned);
			var owned = DsLearnTrace.of(lease);
			int generation = owned == null ? 0 : owned.generation;
			if (shot <= 0L || DsLearnGuide.support(shot, DsLearnGuide.PROPORTIONAL, tgtId, ship.id(), generation, level.getGameTime())) {
				MissileGuidanceSystem.register(spawned, tgtId);
			}
			PendingPgBind.onSpawned(spawned);
			VlsFlight.leaveTube(spawned, new RackLaunchSpawn(spawn.x, spawn.y, spawn.z, dir.x, dir.y, dir.z));
			level.playSound(null, spawn.x, spawn.y, spawn.z,
					MianbaosModernwarfareModSounds.MISSILELAUNCH.get(), SoundSource.NEUTRAL, 12.0f, 0.8f);
			return true;
		} catch (Throwable t) {
			if (!added) DsLearnGuide.abandon(shot);
			return added;
		} finally {
			DsLaunchContext.end();
		}
	}

	/** Before 10-18 (8eb16ce7^ throwSmoke, verbatim but for hintPos(level, …)): ten smoke grenades fanned at the player. */
	private static int throwSmokeLegacy(ServerLevel level, VsShipCache.CachedShip ship, Vec3 origin, Vec3 player) {
		Object vs = VS2ReflectionHelper.getLoadedShipById(level, ship.id());
		if (vs == null) {
			vs = VS2ReflectionHelper.getShipById(level, ship.id());
		}
		AABB box = vs == null ? null : VS2ReflectionHelper.getShipAABB(vs);
		double hull = 24.0;
		if (box != null) {
			hull = Math.max(box.getXsize(), box.getZsize());
		} else {
			hull = Math.max(ship.dx(), ship.dz());
		}
		double horiz = hypot(origin, player);
		if (horiz < 8.0) {
			horiz = 8.0;
		}
		Vec3 to = new Vec3(player.x - origin.x, 0.0, player.z - origin.z).normalize();
		double spread = Math.atan2(hull * 0.45, horiz);
		if (spread < Math.toRadians(10.0)) {
			spread = Math.toRadians(10.0);
		}
		if (spread > Math.toRadians(42.0)) {
			spread = Math.toRadians(42.0);
		}
		double top = box != null ? box.maxY + 1.5 : origin.y + 6.0;
		Vec3 deck = VS2ReflectionHelper.ejectOutsideShipWorld(level,
				new Vec3(origin.x, top, origin.z).add(to.scale(2.0)), to.add(0.0, 0.45, 0.0));
		float speed = (float) Math.max(2.4, Math.min(5.2, 0.22 * Math.sqrt(horiz)));
		int life = Math.max(40, Math.min(100, (int) (horiz / (speed * 0.72)) + 12));
		int n = 0;
		BlockPos hint = hintPos(level, ship.id(), origin);
		level.playSound(null, deck.x, deck.y, deck.z,
				MianbaosModernwarfareModSounds.SMOKELAUNCHER.get(), SoundSource.BLOCKS, 4.0f, 1.0f);
		for (int i = 0; i < SMOKE_COUNT; i++) {
			double t = SMOKE_COUNT == 1 ? 0.0 : (i / (double) (SMOKE_COUNT - 1)) * 2.0 - 1.0;
			double yaw = t * spread;
			double cos = Math.cos(yaw);
			double sin = Math.sin(yaw);
			double fx = to.x * cos - to.z * sin;
			double fz = to.x * sin + to.z * cos;
			double pitch = 0.32 + horiz / 900.0;
			Vec3 dir = new Vec3(fx, pitch, fz).normalize();
			try {
				AbstractArrow grenade = new SmokelauncherammogoEntity(
						MianbaosModernwarfareModEntities.SMOKELAUNCHERAMMOGO.get(), level);
				grenade.setBaseDamage(0);
				grenade.setKnockback(0);
				grenade.setSilent(true);
				grenade.pickup = AbstractArrow.Pickup.DISALLOWED;
				grenade.setPos(deck.x, deck.y, deck.z);
				grenade.shoot(dir.x, dir.y, dir.z, speed, 0.8f);
				if (dir.lengthSqr() > 1.0e-8) {
					AamDropSafe.setLaunchDir(grenade, dir);
				}
				grenade.getPersistentData().putInt("ai_smoke_life", life);
				BreadMissileVsSafety.rememberLaunchContextAt(grenade, hint);
				BreadMissileVsSafety.applyLaunchInertiaNow(grenade);
				level.addFreshEntity(grenade);
				n++;
			} catch (Throwable ignored) {
			}
		}
		return n;
	}

	private static boolean fireOne(ServerLevel level, VsShipCache.CachedShip ship, Vec3 origin,
            BlockPos hint, long target, int salvoIdx) {
        if (AiWeaponMode.legacyVirtual(level, ship.id())) return fireOneLegacy(level, ship, origin, hint, target, salvoIdx);
        boolean fired = com.yourname.radaraddon.deadlystrike.DsFireGate.trySurfaceMissile(level, hint, target);
        AiMissileShipMem owner = memory(level).get(ship.id());
        if (owner != null) owner.learnLease = DsLearnPilot.lease(level, ship.id());
        return fired;
    }

    private static int throwSmoke(ServerLevel level, VsShipCache.CachedShip ship, Vec3 origin, Vec3 player) {
        if (AiWeaponMode.legacyVirtual(level, ship.id())) return throwSmokeLegacy(level, ship, origin, player);
        boolean fired = com.yourname.radaraddon.deadlystrike.DsFireGate.trySmoke(level, hintPos(level, ship.id(), origin));
        AiMissileShipMem owner = memory(level).get(ship.id());
        if (owner != null) owner.learnLease = DsLearnPilot.lease(level, ship.id());
        return fired ? 1 : 0;
    }
}
