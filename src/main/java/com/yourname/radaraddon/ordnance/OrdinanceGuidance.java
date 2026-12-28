package com.yourname.radaraddon.ordnance;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.aps.ApsInterceptorGuidance;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.combat.NavalTargets;
import com.yourname.radaraddon.guidance.LaserIlluminationIndex;
import com.yourname.radaraddon.guidance.LaserIlluminationSnap;
import com.yourname.radaraddon.guidance.LaserSpotGuidance;
import com.yourname.radaraddon.guidance.SeekerBrain;
import com.yourname.radaraddon.guidance.aam.AamSeekerLogic;
import com.yourname.radaraddon.guidance.aam.CountermeasureCloud;
import com.yourname.radaraddon.guidance.aam.DecoyCloudIndex;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 制导/对抗叠在 CIC/FCR 弹道外壳上，不另开主循环。
 */
public final class OrdinanceGuidance {

	public static final String NBT_HOLD = "ord_hold_aim";
	public static final String NBT_ECM_AMMO = "ord_ecm_ammo";
	public static final String NBT_ECM_CD = "ord_ecm_cd";
	private static final int ECM_AMMO = 40;
	private static final int ECM_BURST = 8;
	private static final int ECM_INTERVAL = 18;
	/** 反导进这个距离才抛，避免 16km 外锁死就把 40 发打光。 */
	private static final double ECM_DUMP_M = 900.0;
	private static final double ECM_WEAVE = 0.38;
	private static final double ARH_CONE = 18.0;

	private OrdinanceGuidance() {}

	public static OrdinanceKind guideOf(OrdinanceMissileEntity missile) {
		if (missile == null) {
			return null;
		}
		byte g = missile.getPersistentData().getByte(OrdinanceBallisticFlight.NBT_GUIDE);
		if (g < 0) {
			return null;
		}
		OrdinanceKind k = OrdinanceKind.fromCode(g & 0xFF);
		if (k == OrdinanceKind.ECM) {
			return null;
		}
		return k.isSeeker() ? k.asGuidance() : null;
	}

	public static boolean ecmOf(OrdinanceMissileEntity missile) {
		return missile != null && missile.getPersistentData().getBoolean(OrdinanceBallisticFlight.NBT_ECM);
	}

	/** @return true 若本 tick 已接管转向（激光 MITL） */
	public static boolean beforeSteer(OrdinanceMissileEntity missile, CompoundTag nbt) {
		nbt.putBoolean(NBT_HOLD, false);
		OrdinanceKind guide = guideOf(missile);
		long prior = nbt.getLong("target_ship");
		if (guide == OrdinanceKind.GUIDE_ARH && prior != 0 && missile.level() instanceof ServerLevel sl
				&& !NavalTargets.allowedArh(sl, missile, prior)) {
			com.yourname.radaraddon.MissileGuidanceSystem.dropMovingAim(missile);
		}
		if (SeekerBrain.enabled()) {
			if (guide == OrdinanceKind.GUIDE_LASER) {
				return tryLaser(missile, nbt);
			}
			if (guide == OrdinanceKind.GUIDE_SARH || guide == OrdinanceKind.GUIDE_ARH) {
				SeekerBrain.evalOrdinance(missile, nbt);
			}
			return false;
		}
		if (guide == OrdinanceKind.GUIDE_SARH) {
			long sid = nbt.getLong("target_ship");
			if (sid != 0L && missile.level() instanceof ServerLevel sl
					&& !AamSeekerLogic.isStillIlluminated(sl, sid, missile)) {
				nbt.putBoolean(NBT_HOLD, true);
			}
		} else if (guide == OrdinanceKind.GUIDE_ARH) {
			tryArh(missile, nbt);
		} else if (guide == OrdinanceKind.GUIDE_LASER) {
			return tryLaser(missile, nbt);
		}
		return false;
	}

	public static void afterSteer(OrdinanceMissileEntity missile, CompoundTag nbt) {
		if (!ecmOf(missile) || !(missile.level() instanceof ServerLevel sl)) {
			return;
		}
		int age = nbt.getInt(OrdinanceBallisticFlight.NBT_AGE);
		Vec3 vel = missile.getDeltaMovement();
		boolean inbound = inboundAps(sl, missile);
		double remain = 1.0e9;
		if (nbt.contains("target_x") || nbt.contains("x_target")) {
			double tx = nbt.contains("target_x") ? nbt.getDouble("target_x") : nbt.getDouble("x_target");
			double tz = nbt.contains("target_z") ? nbt.getDouble("target_z") : nbt.getDouble("z_target");
			remain = Math.hypot(tx - missile.getX(), tz - missile.getZ());
		}
		boolean terminal = remain < 1100.0;
		boolean weave = inbound || remain < 900.0;
		if (weave && remain > 120.0 && vel.lengthSqr() > 1.0e-6) {
			Vec3 side = vel.cross(new Vec3(0.0, 1.0, 0.0));
			if (side.lengthSqr() < 1.0e-8) {
				side = vel.cross(new Vec3(1.0, 0.0, 0.0));
			}
			if (side.lengthSqr() > 1.0e-8) {
				side = side.normalize();
				double spd = vel.length();
				double s = Math.sin(age * 0.21) * ECM_WEAVE;
				double z = Math.sin(age * 0.11 + 1.2) * ECM_WEAVE * 0.55;
				if (vel.y < -1.2) {
					z = 0.0;
				} else {
					z = terrainSafeVertical(sl, missile, vel, z);
				}
				Vec3 next = vel.add(side.scale(s)).add(0.0, z, 0.0);
				if (next.lengthSqr() > 1.0e-8) {
					missile.setDeltaMovement(next.normalize().scale(spd));
				}
			}
		}
		if (!(inbound || terminal) || remain < 40.0) {
			return;
		}
		dumpBurst(sl, missile, nbt, age);
	}

	private static void dumpBurst(ServerLevel sl, OrdinanceMissileEntity missile, CompoundTag nbt, int age) {
		if (!nbt.contains(NBT_ECM_AMMO)) {
			nbt.putInt(NBT_ECM_AMMO, ECM_AMMO);
		}
		int ammo = nbt.getInt(NBT_ECM_AMMO);
		if (ammo <= 0) {
			return;
		}
		if (nbt.contains(NBT_ECM_CD) && age - nbt.getInt(NBT_ECM_CD) < ECM_INTERVAL) {
			return;
		}
		int n = Math.min(ECM_BURST, ammo);
		Vec3 vel = missile.getDeltaMovement();
		Vec3 fwd = vel.lengthSqr() > 1.0e-6 ? vel.normalize() : new Vec3(0.0, 0.0, 1.0);
		Vec3 right = fwd.cross(new Vec3(0.0, 1.0, 0.0));
		if (right.lengthSqr() < 1.0e-8) {
			right = fwd.cross(new Vec3(1.0, 0.0, 0.0));
		}
		right = right.normalize();
		Vec3 up = right.cross(fwd).normalize();
		long sid = BreadMissileVsSafety.launchShipId(missile);
		int half = Math.max(1, n / 2);
		for (int i = 0; i < n; i++) {
			boolean left = i < half;
			int slot = left ? i : i - half;
			double side = left ? -1.0 : 1.0;
			double lat = side * (10.0 + slot * 2.4 + sl.random.nextDouble() * 0.8);
			Vec3 offset = right.scale(lat)
					.add(fwd.scale(-1.2 - slot * 0.35))
					.add(up.scale((sl.random.nextDouble() - 0.5) * 2.4));
			Vec3 kick = right.scale(side * (2.8 + slot * 0.35))
					.add(fwd.scale(-0.45 + sl.random.nextDouble() * 0.25))
					.add(up.scale((sl.random.nextDouble() - 0.5) * 1.1));
			double ks = Math.max(0.8, kick.length());
			Vec3 kn = kick.scale(1.0 / ks);
			Vec3 at = new Vec3(missile.getX() + offset.x, missile.getY() + offset.y, missile.getZ() + offset.z);
			Vec3 dv = vel.add(DecoyCloudIndex.shootVel(sl, kn, (float) ks, 2.5F));
			DecoyCloudIndex.spawn(sl, at, dv, CountermeasureCloud.TYPE_BOTH, sid);
		}
		nbt.putInt(NBT_ECM_AMMO, ammo - n);
		nbt.putInt(NBT_ECM_CD, age);
		sl.playSound(null, missile.getX(), missile.getY(), missile.getZ(),
				MianbaosModernwarfareModSounds.COUNTERMEASURE_LAUNCHER.get(),
				SoundSource.WEATHER, 6.0F, 0.85F);
	}

	/** 上下 S 下压前看前方 heightmap，避免织进山脊。 */
	private static double terrainSafeVertical(ServerLevel sl, OrdinanceMissileEntity missile, Vec3 vel, double z) {
		double hx = vel.x;
		double hz = vel.z;
		double horiz = Math.hypot(hx, hz);
		if (horiz < 1.0e-4) {
			return Math.max(0.0, z);
		}
		hx /= horiz;
		hz /= horiz;
		double y = missile.getY();
		double peak = y - 80.0;
		double[] look = {24.0, 48.0, 88.0, 140.0};
		for (double d : look) {
			peak = Math.max(peak, groundY(sl, missile.getX() + hx * d, missile.getZ() + hz * d, y - 40.0));
		}
		double floor = peak + 16.0;
		if (y + z < floor) {
			return Math.max(0.12, floor - y) * 0.08;
		}
		if (y < floor + 10.0 && z < 0.0) {
			return 0.0;
		}
		return z;
	}

	private static double groundY(ServerLevel sl, double x, double z, double fallback) {
		int ix = Mth.floor(x);
		int iz = Mth.floor(z);
		if (!sl.hasChunk(ix >> 4, iz >> 4)) {
			return fallback;
		}
		int h = sl.getHeight(Heightmap.Types.MOTION_BLOCKING, ix, iz);
		if (h <= sl.getMinBuildHeight() + 1) {
			return fallback;
		}
		return h;
	}

	private static boolean inboundAps(ServerLevel sl, OrdinanceMissileEntity missile) {
		if (sl == null || missile == null) {
			return false;
		}
		for (var snap : ActiveMissileIndex.query(sl, missile.position(), ECM_DUMP_M)) {
			Entity e = com.yourname.radaraddon.ActiveMissileIndex.resolve(sl, snap.id());
			if (isIncomingAps(e, missile)) {
				return true;
			}
		}
		int age = missile.getPersistentData().getInt(OrdinanceBallisticFlight.NBT_AGE);
		if ((age & 3) != 0) {
			return false;
		}
		// 拦截弹被 RWR 当成 clutter 不进索引。禁止 getEntities(missile, …)：
		// VS 会把查询实体拖进船坞，弹道导弹飞过船体时三步退两步。
		AABB box = missile.getBoundingBox().inflate(ECM_DUMP_M);
		for (Entity e : sl.getEntities((Entity) null, box, ApsInterceptorGuidance::isInterceptor)) {
			if (isIncomingAps(e, missile)) {
				return true;
			}
		}
		return false;
	}

	private static boolean isIncomingAps(Entity e, OrdinanceMissileEntity missile) {
		if (e == null || e == missile || !e.isAlive() || !ApsInterceptorGuidance.isInterceptor(e)) {
			return false;
		}
		return e.distanceTo(missile) <= ECM_DUMP_M;
	}

	private static void tryArh(OrdinanceMissileEntity missile, CompoundTag nbt) {
		if (!(missile.level() instanceof ServerLevel sl)) {
			return;
		}
		Vec3 origin = new Vec3(nbt.getDouble(OrdinanceBallisticFlight.NBT_OX),
				nbt.getDouble(OrdinanceBallisticFlight.NBT_OY),
				nbt.getDouble(OrdinanceBallisticFlight.NBT_OZ));
		if (missile.position().distanceTo(origin) < CombatRangeConfig.FAR_AAM_ACTIVE_AFTER) {
			return;
		}
		Vec3 dir = missile.getDeltaMovement();
		if (dir.lengthSqr() < 1.0e-8) {
			dir = OrdinanceBallisticFlight.launchDir(missile);
		}
		dir = dir.normalize();
		long skip = BreadMissileVsSafety.launchShipId(missile);
		double best = 22000.0 * 22000.0;
		long pick = 0L;
		Vec3 pickPos = null;
		for (VsShipCache.CachedShip ship : VsShipCache.queryAround(sl, missile.position(), 22000.0, Double.NEGATIVE_INFINITY)) {
			if (ship == null || ship.id() <= 0L || ship.id() == skip || ship.pos() == null) {
				continue;
			}
			Vec3 to = ship.pos().subtract(missile.position());
			double d2 = to.lengthSqr();
			if (d2 < 1.0 || d2 > best) {
				continue;
			}
			double ang = Math.toDegrees(Math.acos(Mth.clamp(dir.dot(to.normalize()), -1.0, 1.0)));
			if (ang > ARH_CONE || !NavalTargets.allowedArh(sl, missile, ship.id())) {
				continue;
			}
			best = d2;
			pick = ship.id();
			pickPos = ship.pos();
		}
		if (pick != 0L && pickPos != null) {
			nbt.putLong("target_ship", pick);
			nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", true);
			nbt.putDouble("target_x", pickPos.x);
			nbt.putDouble("target_y", pickPos.y);
			nbt.putDouble("target_z", pickPos.z);
		}
	}

	private static boolean tryLaser(OrdinanceMissileEntity missile, CompoundTag nbt) {
		LaserIlluminationSnap snap = LaserIlluminationIndex.pick(missile.level(), missile, false);
		if (snap != null && snap.aim != null) {
			nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", true);
			nbt.putDouble("target_x", snap.aim.x);
			nbt.putDouble("target_y", snap.aim.y);
			nbt.putDouble("target_z", snap.aim.z);
			nbt.putDouble("x_target", snap.aim.x);
			nbt.putDouble("y_target", snap.aim.y);
			nbt.putDouble("z_target", snap.aim.z);
			LaserSpotGuidance.applyIllum(missile, snap.aim);
		}
		return false;
	}
}
