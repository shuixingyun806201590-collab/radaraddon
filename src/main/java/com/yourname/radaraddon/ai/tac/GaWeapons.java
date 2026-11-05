package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.ai.BvrShotWindow;
import com.yourname.radaraddon.airborne.PendingPgBind;
import com.yourname.radaraddon.bread.cannon.RocketpodOps;
import com.yourname.radaraddon.bread.entity.HighresistancebombtansheEntity;
import com.yourname.radaraddon.bread.entity.Jdam2TansheEntity;
import com.yourname.radaraddon.bread.entity.MissiletansheEntity;
import com.yourname.radaraddon.bread.entity.NuclearbombtansheEntity;
import com.yourname.radaraddon.bread.entity.RocketstanshewuEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.deadlystrike.DsLaunchContext;
import com.yourname.radaraddon.fleet.FleetLaunch;
import com.yourname.radaraddon.fleet.FleetRound;
import com.yourname.radaraddon.munitions.AiNukeTag;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * The ground-attack AI's virtual weapons (GA-1; user 10-25 "虚空弹", rockets unlimited): racks and pods on the hull are never used.
 * AGM: the virtual laser-guided round the helicopters fire (AiHeliAgmLegacy.spawn's entity, tags and guidance, guided at the ship; that
 * class must stay a verbatim pre-10-18 copy, so the launch is repeated here). Rockets: the rocket pod's own
 * projectile (RocketpodOps.spawnRocket's entity, damage and default 8-tick fuse), spawned outside the hull beside the nose, top speed
 * raised by our own speed (the salvo never sets itself off: MunitionAirburst.sameLauncher, by the launch ship the stamp records).
 * Gun and flares: TacWeapons. Top-level class.
 */
final class GaWeapons {
	private static final ResourceLocation ROCKET_SOUND = new ResourceLocation("radaraddon", "rocket_launcher");
	private static final ResourceLocation AGM_SOUND = new ResourceLocation("radaraddon", "missile_launcher");
	/** High-drag bombs hang this far either side of the centre line (GaPlanner's sim: BOMB_WING). */
	static final double WING_OFF = 3.0;

	private GaWeapons() {
	}

	/** One AGM at the VS hull from in front of the nose (AiHeliAgmLegacy.spawn); false when the hull is behind us or nothing spawned. */
	static boolean agm(ServerLevel sl, Object ship, long myId, GaTarget t) {
		if (t == null || t.shipId <= 0L) return false;
		long tgtId = t.shipId;
		double tx = t.pos.x, ty = t.pos.y, tz = t.pos.z;
		BlockPos brain = TacSense.brainPos(ship);
		Vec3 center = VS2ReflectionHelper.getShipPos(ship);
		if (center == null) return false;
		Vec3 nose = VS2ReflectionHelper.getShipNose(ship);
		if (nose == null) nose = VS2ReflectionHelper.getShipForward(ship);
		nose = nose == null || nose.lengthSqr() < 1.0e-8 ? new Vec3(0, 0, 1) : nose.normalize();
		double hx = tx - center.x, hz = tz - center.z, horiz = Math.hypot(hx, hz), nh = Math.hypot(nose.x, nose.z);
		if (horiz > 1.0 && nh > 1.0e-4 && (nose.x * hx + nose.z * hz) / (nh * horiz) < 0.0) return false;
		double along = 10.0;
		AABB box = VS2ReflectionHelper.getShipAABB(ship);
		if (box != null) along = Math.abs(nose.x) * box.getXsize() * 0.5 + Math.abs(nose.y) * box.getYsize() * 0.5 + Math.abs(nose.z) * box.getZsize() * 0.5 + 8.0;
		Vec3 spawn = VS2ReflectionHelper.ejectOutsideShipWorld(sl, center.add(nose.scale(along)), nose);
		spawn = spawn == null ? center.add(nose.scale(along)) : spawn.add(nose.scale(2.0));
		Vec3 d = new Vec3(tx - spawn.x, ty - spawn.y, tz - spawn.z);
		if (d.length() < 1.0e-3) return false;
		d = d.normalize();
		if (d.y < -0.35) {
			double h = Math.hypot(d.x, d.z), k = h > 1.0e-4 ? Math.sqrt(Math.max(1.0e-6, 1.0 - 0.35 * 0.35)) / h : 0;
			d = new Vec3(d.x * k, -0.35, d.z * k);
		}
		DsLaunchContext.begin(tgtId, false);
		try {
			Projectile missile = McreatorArrow.of(new MissiletansheEntity(MianbaosModernwarfareModEntities.MISSILETANSHE.get(), sl), 20, 5);
			missile.setPos(spawn.x, spawn.y, spawn.z);
			missile.shoot(d.x, d.y, d.z, 2.8f, 0.0f);
			BvrShotWindow.lookAlong(missile, d);
			if (missile instanceof AbstractArrow arrow) {
				arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
				arrow.setNoGravity(true);
			}
			CompoundTag nbt = missile.getPersistentData();
			nbt.putBoolean("ai_controlled", true);
			nbt.putLong("ai_target_ship", tgtId);
			nbt.putLong("target_ship", tgtId);
			nbt.putLong("radaraddon_host_ship", myId);
			nbt.putString("radaraddon_guidance", "PROPORTIONAL");
			nbt.putBoolean("radaraddon_guided", true);
			nbt.putBoolean("radaraddon_gps_only", true);
			nbt.putFloat(TaovHeBlast.NBT_AI_HE, TaovHeBlast.AGM1_POWER);
			nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", true);
			nbt.putBoolean("\u9501\u5B9A\u6A21\u5F0D", false);
			nbt.putDouble("target_x", tx);
			nbt.putDouble("target_y", ty);
			nbt.putDouble("target_z", tz);
			nbt.putDouble("x_target", tx);
			nbt.putDouble("y_target", ty);
			nbt.putDouble("z_target", tz);
			if (brain != null) RackVsLaunch.stampShipVelocityBeforeSpawn(missile, sl, brain);
			sl.addFreshEntity(missile);
			missile.setDeltaMovement(d.x * 2.8, d.y * 2.8, d.z * 2.8);
			DsLaunchContext.stampIfPending(missile);
			PendingPgBind.onSpawned(missile);
			MissileGuidanceSystem.register(missile, tgtId);
			var sound = ForgeRegistries.SOUND_EVENTS.getValue(AGM_SOUND);
			if (sound != null) sl.playSound(null, spawn.x, spawn.y, spawn.z, sound, SoundSource.BLOCKS, 4.5f, 0.85f);
			return true;
		} catch (Throwable ignored) {
			return false;
		} finally {
			DsLaunchContext.end();
		}
	}

	/**
	 * One S-25O heavy rocket (jh17-s25) on the strike point from beside the nose: the fleet's own round and launch (FleetLaunch: entity,
	 * muzzle speed, launch-ship stamp and inertia, fuze), so it flies S25OPhysics like a rack-launched one. JH-1: laid from its real muzzle
	 * with our velocity there on its S25OPhysics flight (GaBallistics.S25), its fuze height over the point, the target's motion led; the old
	 * line to GaPlanner.heavyLead from the hull centre left out our velocity across the line and the fuze (sim: up to ~40 m short).
	 */
	static boolean heavy(ServerLevel sl, Object ship, Vec3 own, Vec3 nose, Vec3 strike, Vec3 tvel, int side) {
		if (own == null || strike == null) return false;
		Vec3 n = nose == null || nose.lengthSqr() < 1.0e-8 ? new Vec3(0, 0, 1) : nose.normalize();
		Vec3 at = muzzle(sl, ship, own, n, side);
		Vec3 dir = laid(GaBallistics.S25, ship, at, strike.add(0, GaBallistics.S25_FUZE, 0), tvel);
		BlockPos brain = TacSense.brainPos(ship);
		Projectile round = FleetLaunch.create(sl, FleetRound.S25O);
		return dir != null && brain != null && round != null && FleetLaunch.spawn(sl, round, brain, at, dir);
	}

	/**
	 * JH-1: the launch direction (unit) that flies a {@code kind} round (GaBallistics) from {@code at} onto {@code strike}, the target's motion
	 * {@code tvel} (m/s) led over its flight, with this hull's velocity at {@code at} (VsPhysics.pointVelocity: what the launch stamp adds);
	 * the straight line when no flight reaches it.
	 */
	static Vec3 laid(int kind, Object ship, Vec3 at, Vec3 strike, Vec3 tvel) {
		if (at == null || strike == null) return null;
		Vec3 carrier = kind == GaBallistics.GUN ? Vec3.ZERO : VsPhysics.pointVelocity(ship, at);
		TacV d = GaBallistics.solve(kind, TacSense.v(at), TacSense.v(carrier), TacSense.v(strike), tvel == null ? TacV.ZERO : TacSense.v(tvel), null);
		if (d != null) return new Vec3(d.x, d.y, d.z);
		Vec3 line = strike.subtract(at);
		return line.lengthSqr() < 1.0e-6 ? null : line.normalize();
	}

	/**
	 * JH-1: the direction the virtual nose gun's rounds should leave (AiNoseGun.lay) to land on {@code strike}, led by {@code tvel}, from where
	 * AiNoseGun spawns them; null when that is more than {@code cone} rad off the nose (the gun stays quiet: never a shot far off the nose).
	 * The old gun fired down the nose: inside its 8 degree gate a nose 2-3 degrees off put the rounds 50-70 m long or short in a shallow dive.
	 */
	static Vec3 gunLay(Object ship, Vec3 nose, Vec3 strike, Vec3 tvel, double cone) {
		Vec3 n = nose == null || nose.lengthSqr() < 1.0e-8 ? null : nose.normalize();
		Vec3 at = n == null ? null : gunMuzzle(ship, n);
		Vec3 dir = at == null ? null : laid(GaBallistics.GUN, ship, at, strike, tvel);
		if (dir == null) return null;
		return Math.acos(Math.max(-1, Math.min(1, dir.dot(n)))) <= cone ? dir : null;
	}

	/** Where AiNoseGun.fireCounted spawns its rounds: past the hull's box along the nose. */
	static Vec3 gunMuzzle(Object ship, Vec3 n) {
		Vec3 center = VS2ReflectionHelper.getRawPositionInWorld(ship);
		if (center == null) center = VS2ReflectionHelper.getShipPos(ship);
		if (center == null) return null;
		AABB box = VS2ReflectionHelper.getShipAABB(ship);
		double half = 8.0;
		if (box != null) half = Math.max(4.0, Math.abs(n.x) * box.getXsize() * 0.5 + Math.abs(n.y) * box.getYsize() * 0.5 + Math.abs(n.z) * box.getZsize() * 0.5);
		Vec3 spawn = center.add(n.scale(half + 2.5));
		if (box != null) {
			AABB own = box.inflate(1.0);
			for (int i = 0; i < 24 && own.contains(spawn); i++) spawn = spawn.add(n.scale(1.2));
		}
		return spawn;
	}

	/** Outside the hull beside the nose, side -1 / +1 a wing. */
	static Vec3 muzzle(ServerLevel sl, Object ship, Vec3 own, Vec3 n, int side) {
		double along = 10.0;
		AABB box = VS2ReflectionHelper.getShipAABB(ship);
		if (box != null) along = Math.abs(n.x) * box.getXsize() * 0.5 + Math.abs(n.y) * box.getYsize() * 0.5 + Math.abs(n.z) * box.getZsize() * 0.5 + 6.0;
		Vec3 right = new Vec3(-n.z, 0, n.x);
		right = right.lengthSqr() < 1.0e-6 ? new Vec3(1, 0, 0) : right.normalize();
		Vec3 at = own.add(n.scale(along)).add(right.scale(2.5 * side));
		Vec3 clear = VS2ReflectionHelper.ejectOutsideShipWorld(sl, at, n);
		return clear != null ? clear.add(n) : at;
	}

	/**
	 * One virtual JDAM (GA-5): the AI JDAM the legacy fire gate's spawnJdam2 drops (Jdam2 entity, JDAM2 power, GPS coordinate mode, flight
	 * budget, PendingPgBind), from under the hull with our velocity (RackVsLaunch.tagBombDrop without a rack: the launch-ship stamp
	 * and inertia), so the toss throws it; JdamGpsSteer flies it to the GPS point (GaPilot moves the point while it tracks). Null when
	 * nothing spawned.
	 */
	static Projectile jdam(ServerLevel sl, Object ship, Vec3 aim) {
		BlockPos brain = TacSense.brainPos(ship);
		Vec3 center = VS2ReflectionHelper.getShipPos(ship);
		if (brain == null || center == null || aim == null) return null;
		Vec3 at = bombOrigin(ship, null, 0);
		if (at == null) return null;
		try {
			Projectile bomb = McreatorArrow.of(new Jdam2TansheEntity(MianbaosModernwarfareModEntities.JDAM_2_TANSHE.get(), sl), 20, 5);
			bomb.setPos(at.x, at.y, at.z);
			RackVsLaunch.tagBombDrop(bomb, sl, brain, null);
			CompoundTag nbt = bomb.getPersistentData();
			nbt.putBoolean("ai_controlled", true);
			nbt.putFloat(TaovHeBlast.NBT_AI_HE, TaovHeBlast.JDAM2_POWER);
			com.yourname.radaraddon.airborne.AirbornePgBoard.applyGps(bomb, aim);
			nbt.putBoolean("radaraddon_gps_only", true);
			if (!sl.addFreshEntity(bomb)) return null;
			PendingPgBind.onSpawned(bomb);
			return bomb;
		} catch (Throwable ignored) {
			return null;
		}
	}

	/** The same physical point used below for virtual high-drag/JDAM drops. */
	static Vec3 bombOrigin(Object ship, Vec3 nose, int side) {
		Vec3 center = VsPhysics.worldPos(ship);
		if (center == null) return null;
		Vec3 right = nose == null ? Vec3.ZERO : new Vec3(-nose.z, 0, nose.x);
		right = right.lengthSqr() < 1e-6 ? new Vec3(1,0,0) : right.normalize();
		AABB box = VS2ReflectionHelper.getShipAABB(ship);
		Vec3 at = center.add(right.scale(WING_OFF * side));
		return new Vec3(at.x, (box == null ? center.y - 4 : box.minY) - 2, at.z);
	}

	/**
	 * One virtual high-drag bomb (GA-6): the high-resistance bomb entity (its own blast, BombAero flies it as BombDrag.HIGH), from under
	 * the wing, side -1 / +1 = left / right WING_OFF m off the centre line, with our velocity (RackVsLaunch.tagBombDrop without a rack).
	 */
	static boolean bomb(ServerLevel sl, Object ship, Vec3 nose, int side) {
		BlockPos brain = TacSense.brainPos(ship);
		Vec3 center = VS2ReflectionHelper.getShipPos(ship);
		if (brain == null || center == null) return false;
		Vec3 at = bombOrigin(ship, nose, side);
		if (at == null) return false;
		try {
			Projectile bomb = McreatorArrow.of(new HighresistancebombtansheEntity(MianbaosModernwarfareModEntities.HIGHRESISTANCEBOMBTANSHE.get(), sl), 20, 5);
			bomb.setPos(at.x, at.y, at.z);
			RackVsLaunch.tagBombDrop(bomb, sl, brain, null);
			CompoundTag nbt = bomb.getPersistentData();
			nbt.putBoolean("ai_controlled", true);
			nbt.putFloat(TaovHeBlast.NBT_AI_HE, TaovHeBlast.HIGHRES_POWER);
			return sl.addFreshEntity(bomb);
		} catch (Throwable ignored) {
			return false;
		}
	}

	/**
	 * GA-8 (jh17-cbu, user 11-05 "投放CBU集束炸弹 大概投放8枚 500kg"): one virtual 500 kg cluster canister (the KG cluster mark the racks
	 * carry, KgBombType.CLUSTER500: its own airburst after ClusterSubOps.AIRBURST_TICKS, 16 bomblets in its square) from under the wing on
	 * {@code side}, with our velocity, the way {@link #bomb} lets go a high-drag bomb. No rack: no drop fuse, so it opens on its 30th tick
	 * (GaPlanner.clusterImpact). False when nothing spawned.
	 */
	static boolean cluster(ServerLevel sl, Object ship, Vec3 nose, int side) {
		BlockPos brain = TacSense.brainPos(ship);
		Vec3 center = VS2ReflectionHelper.getShipPos(ship);
		if (brain == null || center == null) return false;
		Vec3 at = bombOrigin(ship, nose, side);
		if (at == null) return false;
		try {
			AbstractArrow canister = com.yourname.radaraddon.munitions.kg.KgBombRegistry.create(com.yourname.radaraddon.munitions.kg.KgBombType.CLUSTER500, sl);
			if (canister == null) return false;
			Projectile round = McreatorArrow.of(canister, 20, 5);
			round.setPos(at.x, at.y, at.z);
			RackVsLaunch.tagBombDrop(round, sl, brain, null);
			CompoundTag nbt = round.getPersistentData();
			nbt.putBoolean("ai_controlled", true);
			nbt.putFloat(TaovHeBlast.NBT_AI_HE, com.yourname.radaraddon.munitions.kg.KgBombType.CLUSTER500.power());
			return sl.addFreshEntity(round);
		} catch (Throwable ignored) {
			return false;
		}
	}

	/**
	 * The one virtual nuclear bomb (GA-7): the rack's own nuclear bomb entity (its blast, BombAero LOW), from under the hull with our velocity
	 * (RackVsLaunch.tagBombDrop without a rack: the toss throws it), marked as the AI's (AiNukeTag: no announcement, no player credited, no
	 * TAOV settlement), and as aimed at a campaign node when {@code node} (then it strikes the campaign). Null when nothing spawned.
	 */
	static Projectile nuke(ServerLevel sl, Object ship, boolean node) {
		BlockPos brain = TacSense.brainPos(ship);
		Vec3 center = VS2ReflectionHelper.getShipPos(ship);
		if (brain == null || center == null) return null;
		AABB box = VS2ReflectionHelper.getShipAABB(ship);
		Vec3 at = new Vec3(center.x, (box == null ? center.y - 4 : box.minY) - 2.0, center.z);
		try {
			Projectile bomb = McreatorArrow.of(new NuclearbombtansheEntity(MianbaosModernwarfareModEntities.NUCLEARBOMBTANSHE.get(), sl), 20, 5);
			bomb.setPos(at.x, at.y, at.z);
			RackVsLaunch.tagBombDrop(bomb, sl, brain, null);
			CompoundTag nbt = bomb.getPersistentData();
			nbt.putBoolean("ai_controlled", true);
			nbt.putBoolean(AiNukeTag.AI, true);
			if (node) nbt.putBoolean(AiNukeTag.NODE, true);
			return sl.addFreshEntity(bomb) ? bomb : null;
		} catch (Throwable ignored) {
			return null;
		}
	}

	/** One pod rocket at the aim point from beside the nose (side -1 / +1 alternates the wing). */
	static boolean rocket(ServerLevel sl, Object ship, Vec3 own, Vec3 nose, Vec3 aim, int side) {
		if (own == null || aim == null) return false;
		Vec3 n = nose == null || nose.lengthSqr() < 1.0e-8 ? new Vec3(0, 0, 1) : nose.normalize();
		Vec3 dir = aim.subtract(own);
		dir = dir.lengthSqr() < 1.0e-6 ? n : dir.normalize();
		return podRocket(sl, ship, muzzle(sl, ship, own, n, side), dir, side);
	}

	/**
	 * JH-1 (the ground-attack AI): one pod rocket laid on the strike point itself from its real muzzle (GaBallistics.POD: our velocity there,
	 * the motor, the drag and the fall after burnout, the target's motion led). rocket() above keeps the old straight line from the hull centre
	 * through GaPlanner.rocketLaunch for the helicopters.
	 */
	static boolean rocketAt(ServerLevel sl, Object ship, Vec3 own, Vec3 nose, Vec3 strike, Vec3 tvel, int side) {
		if (own == null || strike == null) return false;
		Vec3 n = nose == null || nose.lengthSqr() < 1.0e-8 ? new Vec3(0, 0, 1) : nose.normalize();
		Vec3 at = muzzle(sl, ship, own, n, side);
		Vec3 dir = laid(GaBallistics.POD, ship, at, strike, tvel);
		return dir != null && podRocket(sl, ship, at, dir, side);
	}

	static boolean podRocket(ServerLevel sl, Object ship, Vec3 at, Vec3 dir, int side) {
		RocketstanshewuEntity r = new RocketstanshewuEntity(MianbaosModernwarfareModEntities.ROCKETSTANSHEWU.get(), sl);
		r.setBaseDamage(16);
		r.setKnockback(4);
		r.setSilent(true);
		r.setNoGravity(true);
		r.pickup = AbstractArrow.Pickup.DISALLOWED;
		r.setPos(at.x, at.y, at.z);
		r.getPersistentData().putInt(BreadMissileVsSafety.NBT_ARM_TICKS, 8);
		r.shoot(dir.x, dir.y, dir.z, RocketpodOps.LIGHT_SPEED, 0.5F);
		BlockPos brain = TacSense.brainPos(ship);
		if (brain != null) RackVsLaunch.stampShipVelocityBeforeSpawn(r, sl, brain, false);
		// Top speed = the pod's own + the aircraft's (as MissileDynamics does for missiles): with the plain cap the stream flew at the
		// cap whatever our speed, 3 ticks apart was ~6 m, and one rocket's blast set off the next (10-25). Also what rocketLead assumes.
		r.getPersistentData().putFloat(RocketpodOps.NBT_MOTOR_CAP, RocketpodOps.LIGHT_MOTOR_CAP + (float) BreadMissileVsSafety.launchSpeedStackBpt(r));
		if (!sl.addFreshEntity(r)) return false;
		var sound = side > 0 ? ForgeRegistries.SOUND_EVENTS.getValue(ROCKET_SOUND) : null;
		if (sound != null) sl.playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, 5.0F, 0.8F);
		return true;
	}
}
