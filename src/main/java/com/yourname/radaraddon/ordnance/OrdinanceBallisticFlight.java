package com.yourname.radaraddon.ordnance;

import com.yourname.radaraddon.flight.MissileTuning;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.MissileDynamics;
import com.yourname.radaraddon.MissileFlightProfile;
import com.yourname.radaraddon.MissileFlightProfiles;
import com.yourname.radaraddon.guidance.ProportionalNav;
import com.yourname.radaraddon.guidance.ProportionalNavCmd;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.ShipAimContact;
import com.yourname.radaraddon.vs2.ShipAimSelector;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 弹道导弹飞行：低空贴地 / 高空突防 / 火控雷达 SAM。
 * 高空走推力+重力，不把速度瞬拧到巡航值。超过 {@link #RANGE_M} 立刻关车；
 * 无目标或飞出包线 1.5 倍则自毁，不再靠「等下落」。
 */
public final class OrdinanceBallisticFlight {

	public static final String NBT_LX = "ord_lx";
	public static final String NBT_LY = "ord_ly";
	public static final String NBT_LZ = "ord_lz";
	public static final String NBT_AGE = "ord_age";
	public static final String NBT_OX = "ord_ox";
	public static final String NBT_OY = "ord_oy";
	public static final String NBT_OZ = "ord_oz";
	public static final String NBT_PF = "ord_pf";
	public static final String NBT_GD = "ord_gd";
	public static final String NBT_ENG = "ord_eng";
	public static final String NBT_COAST = "ord_cst";
	public static final String NBT_GY = "ord_gy";
	public static final String NBT_TVX = "ord_tvx";
	public static final String NBT_TVY = "ord_tvy";
	public static final String NBT_TVZ = "ord_tvz";
	public static final String NBT_HAS_TV = "ord_htv";
	public static final String NBT_FUEL = "ord_fuel";
	public static final String NBT_FUEL_LEFT = "ord_fuel_l";
	public static final String NBT_FUEL_Q = "ord_fuel_q";
	public static final String NBT_HE = "ord_he";
	public static final String NBT_RANGE = "ord_range";
	public static final String NBT_MID = "ord_mid";
	public static final String NBT_TERM = "ord_term";
	public static final String NBT_NOSE = "ord_nose";
	public static final String NBT_GUIDE = "ord_guide";
	static final String NBT_FIXED_POINT = "ord_fixed_point";
	public static final String NBT_ECM = "ord_ecm";
	public static final String NBT_HUNG = "ord_hung";
	public static final String NBT_ALBM_GO = "ord_ago";

	public static final double RANGE_M = 20000.0;
	public static final double HIGH_APO = 6000.0;
	public static final int BOOST_TICKS = 48;
	/** 点火先喷尘，弹体还坐在架上。 */
	public static final int IGNITE_TICKS = 16;
	/** 离架爬行约 2.3s。 */
	public static final int RAIL_TICKS = 46;
	public static final double RAIL_END_SPEED = 0.55;
	/** 离架+高空抬头都跟挂架轴，避免一离架 yaw 拧向目标像反着飞。SAM 离架后不锁这段。 */
	public static final int LOOK_RAIL_TICKS = IGNITE_TICKS + RAIL_TICKS + 20;
	/** 重型防空离架后抬头转目标，约 2s，不要一帧拧平。 */
	public static final int SAM_PITCH_OVER_TICKS = 40;
	/** 与 {@code SeekerGLimit.SAM_TURN_DEG} 同量级，模型跟航迹。 */
	public static final float SAM_LOOK_STEP = 5.5F;
	/** 机载高超：最短自由落体（约 1.4s）。 */
	public static final int ALBM_DROP_TICKS = 28;
	/** 机载高超：最晚点火。 */
	public static final int ALBM_DROP_MAX = 50;
	/** 离开发射点这么远就可以点火。 */
	public static final double ALBM_DROP_SEP = 16.0;

	public static int railUntil() {
		return IGNITE_TICKS + RAIL_TICKS;
	}

	public static int railUntil(@Nullable CompoundTag nbt) {
		if (nbt != null && OrdinanceFirePlan.isAlbm(nbt.getByte(NBT_PF))) {
			return 0;
		}
		if (nbt != null && nbt.getByte(NBT_PF) == OrdinanceFirePlan.PROF_SAM) {
			return IGNITE_TICKS;
		}
		return railUntil();
	}

	public static int airborneSafeTicks(@Nullable Entity e) {
		if (e != null && OrdinanceFirePlan.isAlbm(e.getPersistentData().getByte(NBT_PF))) {
			return ALBM_DROP_MAX + 8;
		}
		return railUntil() + 12;
	}

	public static final int LOFT_TICKS = 92;
	public static final int HIGH_LOFT_TICKS = 140;
	public static final int LIFE_TICKS = 18000;
	public static final int AGILITY_DECAY_TICKS = 12 * 20;
	/** Game scale (Mach 1 = 100 m/s). Authored BPT before the saved operator multiplier.
	 * At the default speed x2.5: low 90, auto 80, SAM 350, high 600/750/900 m/s.
	 * HIGH_DASH remains a compatibility constant; current flyHigh selects cruise or max.
	 * Ordinary HE/AP assemblies use OrdinanceModuleMap instead of these guided envelopes. */
	public static final double LOW_SPEED = 1.80;
	public static final double HIGH_CRUISE = 12.0;
	public static final double HIGH_DASH = 15.0;
	public static final double HIGH_MAX = 18.0;
	/** Game-only longitudinal retune: reaches the high-flight envelope against existing drag/turn loss. */
	public static final double HIGH_THRUST = 0.42;
	public static final double SAM_SPEED = 7.00;
	public static final double AUTO_SPEED = 1.60;
	public static final double BOOST_ACCEL = 0.10;
	public static final double GRAVITY = 0.035;
	public static final double PROXIMITY = 3.6;
	public static final double SAM_PROXIMITY = 6.4;
	/** 高空突防打陆地 GPS：水平近炸。原先 12 格三维球会在目标正上方约 10 格空爆。 */
	private static final double HIGH_GPS_XZ = 5.0;
	/** 高空突防打陆地 GPS：允许比落点高出的最大高度（碰地仍走方块命中）。 */
	private static final double HIGH_GPS_ABOVE = 2.5;
	public static final double LOW_TERMINAL = 40.0;
	public static final double HIGH_CLIMB_UP = 0.97;
	public static final double LOW_CLIMB_RATE = 14.0;
	public static final double LOW_DIVE_RATE = 2.4;
	private static final double LOW_AGL = 15.0;
	private static final double[] LOW_LOOK = {8, 16, 24, 32, 48, 64, 80, 96, 128, 160};

	private OrdinanceBallisticFlight() {}

	public static void tick(OrdinanceMissileEntity missile) {
		try {
			tickInner(missile);
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.error("[radaraddon] ordinance tick", t);
			if (missile != null && missile.isAlive() && !missile.level().isClientSide()) {
				missile.discard();
			}
		}
	}

	private static void tickInner(OrdinanceMissileEntity missile) {
		if (missile == null || !missile.isAlive()) {
			return;
		}
		Level level = missile.level();
		if (level.isClientSide()) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		if (!(level instanceof ServerLevel serverLevel)) {
			return;
		}
		missile.setNoGravity(true);
		BreadMissileVsSafety.clearInGround(missile);

		CompoundTag nbt = missile.getPersistentData();
		int age = nbt.getInt(NBT_AGE) + 1;
		nbt.putInt(NBT_AGE, age);
		if (!nbt.contains(NBT_OX)) {
			nbt.putDouble(NBT_OX, missile.getX());
			nbt.putDouble(NBT_OY, missile.getY());
			nbt.putDouble(NBT_OZ, missile.getZ());
		}

		if (age > LIFE_TICKS) {
			expire(missile);
			return;
		}

		double moved = Math.hypot(missile.getX() - missile.xo, missile.getZ() - missile.zo);
		moved = Math.max(moved, Math.abs(missile.getY() - missile.yo));
		byte profileEarly = nbt.getByte(NBT_PF);
		boolean albm = OrdinanceFirePlan.isAlbm(profileEarly);
		int rail = railUntil(nbt);
		if (age > rail && moved < 0.08) {
			nbt.putInt(NBT_HUNG, nbt.getInt(NBT_HUNG) + 1);
		} else {
			nbt.putInt(NBT_HUNG, 0);
		}
		if (age > 80 && nbt.getInt(NBT_HUNG) > 30) {
			expire(missile);
			return;
		}

		if (!albm && age <= rail) {
			rideRail(missile, nbt, age);
			OrdinanceLaunchDust.tickPad(level, nbt, age);
			OrdinanceGuidance.afterSteer(missile, nbt);
			alignLook(missile, true);
			OrdinanceFlightAudio.tick(missile);
			return;
		}

		if (albm && albmDropping(missile, nbt, age)) {
			dropAlbm(missile, nbt, age);
			OrdinanceGuidance.afterSteer(missile, nbt);
			alignLook(missile, false);
			OrdinanceFlightAudio.tick(missile);
			return;
		}
		if (albm && !nbt.contains(NBT_ALBM_GO)) {
			nbt.putInt(NBT_ALBM_GO, age);
		}

		int fly = albm
				? Math.max(0, age - Math.max(1, nbt.getInt(NBT_ALBM_GO)))
				: Math.max(0, age - rail);

		boolean engine = engineShouldRun(missile, nbt);
		nbt.putBoolean(NBT_ENG, engine);
		missile.setEngineLit(engine);

		Vec3 origin = new Vec3(nbt.getDouble(NBT_OX), nbt.getDouble(NBT_OY), nbt.getDouble(NBT_OZ));
		double range = OrdinanceBuild.rangeOf(nbt);
		double d3 = missile.position().distanceTo(origin);
		double dh = Math.hypot(missile.getX() - origin.x, missile.getZ() - origin.z);
		if (d3 > range && targetOf(nbt) == null) {
			expire(missile);
			return;
		}
		if (d3 > range * 1.5 || dh > range * 1.5) {
			expire(missile);
			return;
		}

		Vec3 prevTv = nbt.getBoolean(NBT_HAS_TV)
				? new Vec3(nbt.getDouble(NBT_TVX), nbt.getDouble(NBT_TVY), nbt.getDouble(NBT_TVZ))
				: null;
		boolean laserSteer = OrdinanceGuidance.beforeSteer(missile, nbt);
		OrdinanceKind liveGuide = OrdinanceGuidance.guideOf(missile);
		boolean seekerOwnsAim = liveGuide == OrdinanceKind.GUIDE_LASER
				|| (com.yourname.radaraddon.guidance.SeekerBrain.enabled()
				&& (liveGuide == OrdinanceKind.GUIDE_SARH || liveGuide == OrdinanceKind.GUIDE_ARH));
		byte profile = nbt.getByte(NBT_PF);
		boolean sam = profile == OrdinanceFirePlan.PROF_SAM;
		if (!nbt.getBoolean(OrdinanceGuidance.NBT_HOLD)
				&& (sam || nbt.getLong("target_ship") != 0L || !seekerOwnsAim)) {
			refreshMovingAim(missile, nbt);
		}

		Vec3 tgt = targetOf(nbt);
		long targetShip = nbt.getLong("target_ship");
		if (BreadMissileVsSafety.isArmed(missile)) {
			if (targetShip != 0L && ShipAimContact.placeAtDirectContact(serverLevel, missile, targetShip)) {
				if (ShipAimContact.isArmorPiercing(missile)) {
					com.yourname.radaraddon.munitions.EarthPenetratorOps.arm(missile);
					BreadMissileVsSafety.clearInGround(missile);
					return;
				}
				missile.detonate();
				return;
			}
			if (tgt != null && fly > BOOST_TICKS && OrdinanceWarhead.noseOf(missile).wantsProximityFuse()) {
				double prox = fuse(profile);
				double gate = prox + Math.max(8.0, missile.getDeltaMovement().length() * 2.0 + 2.0);
				boolean fire;
				if (liveGuide == OrdinanceKind.GUIDE_LASER) {
					fire = proximityShouldFire(missile, tgt, profile, nbt);
				} else if (targetShip != 0L) {
					boolean ap = ShipAimContact.isArmorPiercing(missile);
					boolean loaded = VS2ReflectionHelper.getLoadedShipById(serverLevel, targetShip) != null;
					fire = !ap && (loaded
							? missile.position().distanceTo(tgt) <= gate
							&& ShipAimContact.proximity(serverLevel, missile, targetShip, prox)
							: sweptNear(missile, tgt, prox));
				} else {
					fire = proximityShouldFire(missile, tgt, profile, nbt);
				}
				if (fire) {
					snapHighGpsBurst(missile, tgt, profile, nbt);
					missile.detonate();
					return;
				}
			}
		}

		boolean hold = nbt.getBoolean(OrdinanceGuidance.NBT_HOLD);
		if ((hold && !sam && tgt == null) || (!engine && !OrdinanceFirePlan.highLoft(profile))) {
			coast(missile, nbt);
			OrdinanceGuidance.afterSteer(missile, nbt);
			alignLook(missile, age <= LOOK_RAIL_TICKS && !albm);
			OrdinanceFlightAudio.tick(missile);
			return;
		}

		if (!laserSteer) {
			Vec3 launch = launchDir(missile);
			if (profile == OrdinanceFirePlan.PROF_SAM) {
				steerSam(missile, nbt, tgt, launch, fly, prevTv);
			} else if (profile == OrdinanceFirePlan.PROF_LOW) {
				steerLow(missile, nbt, tgt, launch, fly);
			} else if (OrdinanceFirePlan.highLoft(profile)) {
				steerHigh(missile, nbt, tgt, launch, fly, engine);
			} else {
				steerAuto(missile, tgt, launch, fly);
			}
		}
		if (engine) {
			burnFuel(missile, nbt, profile, age);
		}
		OrdinanceGuidance.afterSteer(missile, nbt);
		alignLook(missile, age <= LOOK_RAIL_TICKS);
		OrdinanceFlightAudio.tick(missile);
	}

	/**
	 * 客户端也要跑：AbstractArrow 每 tick 用速度 atan2 改 yaw，近垂直/叠舰速会抽。
	 * 离架段跟挂架轴；SAM 离架后按航迹限速转，不要锁垂直再一帧拧向目标。
	 */
	public static void alignLook(OrdinanceMissileEntity missile, boolean snapOld) {
		if (missile == null) {
			return;
		}
		CompoundTag nbt = missile.getPersistentData();
		int age = nbt.contains(NBT_AGE) ? nbt.getInt(NBT_AGE) : missile.tickCount;
		byte pf = nbt.getByte(NBT_PF);
		boolean sam = pf == OrdinanceFirePlan.PROF_SAM;
		boolean albm = OrdinanceFirePlan.isAlbm(pf);
		Vec3 launch = launchDir(missile);
		Vec3 vel = missile.getDeltaMovement();
		Vec3 dir;
		boolean lockLaunch = age <= railUntil(nbt) || (!sam && !albm && age <= LOOK_RAIL_TICKS);
		boolean snap = snapOld || lockLaunch;
		if (sam && age > railUntil(nbt)) {
			snap = false;
			lockLaunch = false;
		}
		if (albm) {
			lockLaunch = false;
			snap = snapOld;
		}
		if (lockLaunch && launch.lengthSqr() > 1.0e-8) {
			dir = launch;
			snap = true;
		} else if (vel.lengthSqr() > 1.0e-8) {
			dir = vel;
			if (!sam && !albm && launch.lengthSqr() > 1.0e-8 && age <= railUntil(nbt) + BOOST_TICKS
					&& dir.normalize().dot(launch) < 0.12) {
				dir = launch;
			}
		} else {
			dir = launch;
		}
		if (!sam && OrdinanceFirePlan.highLoft(pf) && launch.lengthSqr() > 1.0e-8 && vel.y > 0.02) {
			double len = dir.length();
			double horiz = len > 1.0e-8 ? Math.hypot(dir.x, dir.z) / len : 0.0;
			if (horiz < BreadMissileVsSafety.STEEP_HORIZ) {
				dir = launch;
				snap = true;
			}
		}
		if (!snap && sam) {
			missile.setYRot(missile.yRotO);
			missile.setXRot(missile.xRotO);
			dir = slewDir(missile, dir, SAM_LOOK_STEP);
		}
		BreadMissileVsSafety.alignLookToDir(missile, dir, snap);
	}

	private static Vec3 slewDir(OrdinanceMissileEntity missile, Vec3 want, float maxDeg) {
		if (want == null || want.lengthSqr() < 1.0e-8) {
			return want;
		}
		Vec3 n = want.normalize();
		double horiz = Math.hypot(n.x, n.z);
		float wantP = (float) Math.toDegrees(Math.atan2(n.y, horiz));
		float wantY = (float) Math.toDegrees(Math.atan2(n.x, n.z));
		if (!Float.isFinite(wantY)) {
			wantY = missile.getYRot();
		}
		float curP = missile.getXRot();
		float curY = missile.getYRot();
		float nextP = Mth.clamp(curP + Mth.clamp(Mth.wrapDegrees(wantP - curP), -maxDeg, maxDeg), -89.0F, 89.0F);
		float nextY = curY + Mth.clamp(Mth.wrapDegrees(wantY - curY), -maxDeg, maxDeg);
		double p = Math.toRadians(nextP);
		double y = Math.toRadians(nextY);
		double c = Math.cos(p);
		return new Vec3(Math.sin(y) * c, Math.sin(p), Math.cos(y) * c);
	}

	public static boolean engineOn(Entity e) {
		if (e == null) {
			return false;
		}
		if (e instanceof OrdinanceMissileEntity om) {
			return om.engineLit();
		}
		CompoundTag nbt = e.getPersistentData();
		if (nbt.contains(NBT_ENG)) {
			return nbt.getBoolean(NBT_ENG);
		}
		return true;
	}

	public static boolean boosting(Entity e) {
		if (e == null || !engineOn(e)) {
			return false;
		}
		CompoundTag nbt = e.getPersistentData();
		int age = nbt.getInt(NBT_AGE);
		if (OrdinanceFirePlan.isAlbm(nbt.getByte(NBT_PF))) {
			int go = nbt.contains(NBT_ALBM_GO) ? nbt.getInt(NBT_ALBM_GO) : ALBM_DROP_TICKS;
			return age <= go + BOOST_TICKS;
		}
		return age <= railUntil() + BOOST_TICKS;
	}

	/** 热发射离架：先点火喷尘，再相对发射架从 0 加速。 */
	private static void rideRail(OrdinanceMissileEntity missile, CompoundTag nbt, int age) {
		Vec3 axis = launchDir(missile);
		Vec3 ship = shipVelBpt(missile);
		double spd = 0.0;
		if (age > IGNITE_TICKS) {
			float u = Mth.clamp((age - IGNITE_TICKS) / (float) RAIL_TICKS, 0.0F, 1.0F);
			spd = railEndSpeed(missile) * u * u * u;
		}
		missile.setDeltaMovement(ship.add(axis.scale(spd)));
		missile.hasImpulse = true;
		missile.setNoGravity(true);
		missile.setEngineLit(true);
		nbt.putBoolean(NBT_ENG, true);
	}

	private static boolean albmDropping(OrdinanceMissileEntity missile, CompoundTag nbt, int age) {
		if (age < 16) {
			return true;
		}
		if (age >= ALBM_DROP_MAX) {
			return false;
		}
		double ox = nbt.getDouble(NBT_OX);
		double oy = nbt.getDouble(NBT_OY);
		double oz = nbt.getDouble(NBT_OZ);
		double sep = missile.position().distanceTo(new Vec3(ox, oy, oz));
		if (sep >= ALBM_DROP_SEP) {
			return false;
		}
		return age < ALBM_DROP_TICKS || sep < ALBM_DROP_SEP;
	}

	/** 机载高超：继承载机水平速度 + 重力下坠，发动机关。 */
	private static void dropAlbm(OrdinanceMissileEntity missile, CompoundTag nbt, int age) {
		Vec3 ship = shipVelBpt(missile);
		Vec3 axis = launchDir(missile);
		Vec3 horiz = new Vec3(axis.x, 0.0, axis.z);
		if (horiz.lengthSqr() > 1.0e-8) {
			horiz = horiz.normalize().scale(0.08);
		}
		Vec3 vel;
		if (age <= 4) {
			vel = new Vec3(ship.x, 0.0, ship.z).add(horiz).add(0.0, -0.12, 0.0);
		} else {
			vel = missile.getDeltaMovement();
			if (vel.lengthSqr() < 1.0e-8) {
				vel = new Vec3(ship.x, 0.0, ship.z).add(horiz);
			}
			vel = vel.add(0.0, -GRAVITY, 0.0);
			if (age < 10) {
				vel = vel.add(0.0, -0.14, 0.0);
			}
		}
		missile.setDeltaMovement(vel);
		missile.hasImpulse = true;
		missile.setNoGravity(true);
		missile.setEngineLit(false);
		nbt.putBoolean(NBT_ENG, false);
	}

	/** 离架位移约半弹长，长弹更慢更重。三次方ease-in。 */
	private static double railEndSpeed(OrdinanceMissileEntity missile) {
		int n = missile == null ? 8 : Math.max(3, missile.segmentCount());
		double leave = n * 0.52 + 1.15;
		return Mth.clamp(leave / (0.25 * RAIL_TICKS), 0.28, 1.15);
	}

	private static Vec3 shipVelBpt(OrdinanceMissileEntity missile) {
		if (missile == null || !(missile.level() instanceof ServerLevel sl)) {
			return Vec3.ZERO;
		}
		long sid = BreadMissileVsSafety.launchShipId(missile);
		if (sid == 0L) {
			return Vec3.ZERO;
		}
		Vec3 mps = VS2ReflectionHelper.getPointWorldVelocity(
				VS2ReflectionHelper.getShipById(sl, sid), missile.position());
		if (mps == null || mps.lengthSqr() < 1.0e-12) {
			mps = VsShipCache.get(sl, sid).map(VsShipCache.CachedShip::vel).orElse(Vec3.ZERO);
		}
		return mps.scale(1.0 / 20.0);
	}

	/** 离架时记下的平台速度（格/tick）。防空极速 = SAM 自身极速 + 此值，避免离轨后把舰速裁掉。 */
	private static double platformSpeedBpt(OrdinanceMissileEntity missile) {
		if (missile == null) return 0.0;
		CompoundTag nbt = missile.getPersistentData();
		if (nbt.contains(BreadMissileVsSafety.NBT_VS_SPD)) {
			return Math.max(0.0, nbt.getDouble(BreadMissileVsSafety.NBT_VS_SPD));
		}
		double spd = shipVelBpt(missile).length();
		nbt.putDouble(BreadMissileVsSafety.NBT_VS_SPD, spd);
		return spd;
	}

	private static boolean engineShouldRun(OrdinanceMissileEntity missile, CompoundTag nbt) {
		if (nbt.getInt(NBT_COAST) > 0) {
			return false;
		}
		if (nbt.getInt(NBT_FUEL_Q) > 0 && nbt.getInt(NBT_FUEL_LEFT) <= 0) {
			return false;
		}
		double ox = nbt.getDouble(NBT_OX);
		double oy = nbt.getDouble(NBT_OY);
		double oz = nbt.getDouble(NBT_OZ);
		double range = OrdinanceBuild.rangeOf(nbt);
		double dh = Math.hypot(missile.getX() - ox, missile.getZ() - oz);
		double d3 = missile.position().distanceTo(new Vec3(ox, oy, oz));
		return dh <= range && d3 <= range;
	}

	private static void burnFuel(OrdinanceMissileEntity missile, CompoundTag nbt, byte profile, int age) {
		if (nbt.getInt(NBT_FUEL_Q) <= 0) {
			return;
		}
		float mid = nbt.contains(NBT_MID) ? Math.max(0.25F, nbt.getFloat(NBT_MID)) : 1.0F;
		float term = nbt.contains(NBT_TERM) ? Math.max(0.25F, nbt.getFloat(NBT_TERM)) : 1.0F;
		boolean dive = false;
		if (OrdinanceFirePlan.highLoft(profile)) {
			Vec3 tgt = targetOf(nbt);
			if (tgt != null) {
				double remain = Math.hypot(tgt.x - missile.getX(), tgt.z - missile.getZ());
				double total = Math.hypot(tgt.x - nbt.getDouble(NBT_OX), tgt.z - nbt.getDouble(NBT_OZ));
				dive = remain < highDiveRemain(total, highApo(total));
			} else {
				dive = age > HIGH_LOFT_TICKS + 80;
			}
		}
		float accel = dive ? term : mid;
		double spd = Math.max(0.35, missile.getDeltaMovement().length());
		if (OrdinanceFirePlan.highLoft(profile)) {
			spd = Math.max(0.35, Math.hypot(missile.getDeltaMovement().x, missile.getDeltaMovement().z));
		}
		int burn = Math.max(1, (int) Math.round(spd / OrdinanceBuild.RANGE_PER_FUEL * accel));
		nbt.putInt(NBT_FUEL_LEFT, Math.max(0, nbt.getInt(NBT_FUEL_LEFT) - burn));
	}

	private static void expire(OrdinanceMissileEntity missile) {
		if (BreadMissileVsSafety.isArmed(missile)) {
			missile.detonate();
		} else if (!missile.level().isClientSide()) {
			missile.discard();
		}
	}

	private static double fuse(byte profile) {
		if (profile == OrdinanceFirePlan.PROF_SAM) {
			return SAM_PROXIMITY;
		}
		if (OrdinanceFirePlan.highLoft(profile)) {
			return 12.0;
		}
		return PROXIMITY;
	}

	private static boolean isHighGpsAim(byte profile, CompoundTag nbt) {
		return OrdinanceFirePlan.highLoft(profile) && nbt != null && nbt.getLong("target_ship") == 0L;
	}

	private static boolean proximityShouldFire(OrdinanceMissileEntity missile, Vec3 tgt, byte profile, CompoundTag nbt) {
		if (isHighGpsAim(profile, nbt)) {
			return sweptNearGround(missile, tgt, HIGH_GPS_XZ, HIGH_GPS_ABOVE);
		}
		return sweptNear(missile, tgt, fuse(profile));
	}

	/**
	 * 高空俯冲打陆地坐标：按水平距离+相对落点高度判定，避免 12 格三维近炸在目标正上方空爆。
	 * 高速扫掠仍保留，穿地时最近点会落到落点高度带内。
	 */
	private static boolean sweptNearGround(OrdinanceMissileEntity missile, Vec3 tgt, double xzR, double maxAbove) {
		if (missile == null || tgt == null || xzR <= 0) {
			return false;
		}
		Vec3 closest = closestOnSeg(missile, tgt);
		double dx = closest.x - tgt.x;
		double dz = closest.z - tgt.z;
		if (dx * dx + dz * dz > xzR * xzR) {
			return false;
		}
		double floorY = landFuseFloor(missile.level(), tgt);
		return closest.y <= floorY + maxAbove;
	}

	/** 地图点偏高时改贴当地地表，避免对着半空的 y 近炸。 */
	private static double landFuseFloor(Level level, Vec3 tgt) {
		double floor = tgt.y;
		if (!(level instanceof ServerLevel sl)) {
			return floor;
		}
		int ix = Mth.floor(tgt.x);
		int iz = Mth.floor(tgt.z);
		if (!sl.hasChunk(ix >> 4, iz >> 4)) {
			return floor;
		}
		int h = sl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ix, iz);
		int min = sl.getMinBuildHeight();
		if (h > min + 1 && h + 0.5 < tgt.y - 1.0) {
			return h;
		}
		return floor;
	}

	/** 高速过冲时把爆心拉回扫掠最近点 / 地表，避免在地下或仍偏高处炸。 */
	private static void snapHighGpsBurst(OrdinanceMissileEntity missile, Vec3 tgt, byte profile, CompoundTag nbt) {
		if (missile == null || tgt == null || !isHighGpsAim(profile, nbt)) {
			return;
		}
		Vec3 closest = closestOnSeg(missile, tgt);
		double floorY = landFuseFloor(missile.level(), tgt);
		double y = Mth.clamp(closest.y, floorY, floorY + HIGH_GPS_ABOVE);
		if (missile.level() instanceof ServerLevel sl) {
			int ix = Mth.floor(closest.x);
			int iz = Mth.floor(closest.z);
			if (sl.hasChunk(ix >> 4, iz >> 4)) {
				int h = sl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ix, iz);
				int min = sl.getMinBuildHeight();
				if (h > min + 1) {
					y = h;
				}
			}
		}
		missile.setPos(closest.x, y, closest.z);
	}

	private static Vec3 closestOnSeg(OrdinanceMissileEntity missile, Vec3 tgt) {
		Vec3 cur = missile.position();
		Vec3 prev = new Vec3(missile.xo, missile.yo, missile.zo);
		Vec3 d = cur.subtract(prev);
		double len2 = d.lengthSqr();
		if (len2 < 1.0e-8) {
			return cur;
		}
		double t = Mth.clamp(tgt.subtract(prev).dot(d) / len2, 0.0, 1.0);
		return prev.add(d.scale(t));
	}

	private static boolean sweptNear(OrdinanceMissileEntity missile, Vec3 tgt, double radius) {
		if (missile == null || tgt == null || radius <= 0) {
			return false;
		}
		double r2 = radius * radius;
		if (missile.position().distanceToSqr(tgt) <= r2) {
			return true;
		}
		return closestOnSeg(missile, tgt).distanceToSqr(tgt) <= r2;
	}

	private static void refreshMovingAim(OrdinanceMissileEntity missile, CompoundTag nbt) {
		long sid = nbt.getLong("target_ship");
		if (sid == 0L || !(missile.level() instanceof ServerLevel sl)) {
			return;
		}
		VsShipCache.CachedShip cached = VsShipCache.get(sl, sid).orElse(null);
		Vec3 p = cached != null ? cached.pos() : com.yourname.radaraddon.radar.RadarContactResolve.pos(sl, sid);
		if (p == null) {
			return;
		}
		p = ShipAimSelector.resolve(sl, missile, sid, p);
		nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", true);
		nbt.putDouble("target_x", p.x);
		nbt.putDouble("target_y", p.y);
		nbt.putDouble("target_z", p.z);
		nbt.putDouble("x_target", p.x);
		nbt.putDouble("y_target", p.y);
		nbt.putDouble("z_target", p.z);
		Vec3 vel = cached != null && cached.vel() != null ? cached.vel()
				: com.yourname.radaraddon.radar.RadarContactResolve.vel(sl, sid);
		vel = ShipAimSelector.pointVelocity(sl, missile, sid, vel);
		nbt.putDouble(NBT_TVX, vel.x);
		nbt.putDouble(NBT_TVY, vel.y);
		nbt.putDouble(NBT_TVZ, vel.z);
		nbt.putBoolean(NBT_HAS_TV, true);
	}

	private static void steerAuto(OrdinanceMissileEntity missile, @Nullable Vec3 tgt, Vec3 launch, int age) {
		boolean gps = tgt != null;
		Vec3 vel = missile.getDeltaMovement();
		if (age <= BOOST_TICKS) {
			// Motor adds speed below its envelope; inherited overspeed is removed only by existing drag.
			double spd = Math.max(vel.length(), Math.min(AUTO_SPEED * MissileTuning.get(missile).speed(),
					vel.length() + BOOST_ACCEL * MissileTuning.get(missile).acceleration()));
			Vec3 dir = vel.lengthSqr() > 1.0e-6 ? vel.normalize() : launch;
			if (gps && age > 18) {
				Vec3 loft = loftPoint(missile.position(), tgt, 0.32, 48.0, 220.0);
				dir = dir.lerp(loft.subtract(missile.position()).normalize(), 0.08).normalize();
			} else {
				dir = dir.lerp(launch, 0.22).normalize();
			}
			missile.setDeltaMovement(dir.scale(spd));
			return;
		}
		if (gps) {
			Vec3 aim;
			double horiz = Math.hypot(tgt.x - missile.getX(), tgt.z - missile.getZ());
			if (age < LOFT_TICKS || (missile.getY() < loftAlt(missile.getY(), tgt.y, horiz, 0.32, 48.0, 220.0) - 10.0 && horiz > 40.0)) {
				aim = loftPoint(missile.position(), tgt, 0.32, 48.0, 220.0);
			} else {
				aim = tgt;
			}
			steer(missile, aim.subtract(missile.position()), age < LOFT_TICKS ? 0.10 : 0.16, AUTO_SPEED * 0.92);
			return;
		}
		ballistic(missile, AUTO_SPEED * MissileTuning.get(missile).speed());
	}

	private static void steerLow(OrdinanceMissileEntity missile, CompoundTag nbt, @Nullable Vec3 tgt, Vec3 launch, int age) {
		Vec3 vel = missile.getDeltaMovement();
		if (age <= 18) {
			// Motor adds speed below its envelope; inherited overspeed is removed only by existing drag.
			double spd = Math.max(vel.length(), Math.min(LOW_SPEED * MissileTuning.get(missile).speed(),
					vel.length() + BOOST_ACCEL * 0.85 * MissileTuning.get(missile).acceleration()));
			Vec3 dir = vel.lengthSqr() > 1.0e-6 ? vel.normalize() : launch;
			dir = dir.lerp(launch, 0.28).normalize();
			missile.setDeltaMovement(dir.scale(spd));
			return;
		}
		Vec3 pos = missile.position();
		Vec3 horizDir;
		if (tgt != null) {
			horizDir = new Vec3(tgt.x - pos.x, 0.0, tgt.z - pos.z);
		} else {
			horizDir = new Vec3(vel.x, 0.0, vel.z);
			if (horizDir.lengthSqr() < 1.0e-6) {
				horizDir = new Vec3(launch.x, 0.0, launch.z);
			}
		}
		if (horizDir.lengthSqr() < 1.0e-8) {
			ballistic(missile, LOW_SPEED * MissileTuning.get(missile).speed());
			return;
		}
		double remain = horizDir.length();
		horizDir = horizDir.normalize();
		double cached = nbt.contains(NBT_GY) ? nbt.getDouble(NBT_GY) : pos.y;
		double lookY = lookAheadY(missile.level(), pos.x, pos.z, horizDir.x, horizDir.z, cached);
		double wantY = lookY;
		if (wantY > pos.y + 0.5) {
			wantY = Math.min(lookY, pos.y + LOW_CLIMB_RATE);
		} else if (wantY < pos.y - 0.5) {
			wantY = Math.max(lookY, pos.y - LOW_DIVE_RATE);
		}
		nbt.putDouble(NBT_GY, wantY);
		boolean terminal = tgt != null && remain < LOW_TERMINAL;
		Vec3 aim;
		if (terminal) {
			aim = tgt;
		} else {
			double look = remain > 80.0 ? 48.0 : Math.max(18.0, remain * 0.55);
			aim = pos.add(horizDir.scale(look)).add(0.0, wantY - pos.y, 0.0);
		}
		double err = wantY - pos.y;
		double turn = terminal ? 0.18 : (err > 12.0 ? 0.22 : 0.14);
		steer(missile, aim.subtract(pos), turn, LOW_SPEED);
	}

	private static void steerHigh(OrdinanceMissileEntity missile, CompoundTag nbt, @Nullable Vec3 tgt, Vec3 launch,
			int age, boolean thrustOn) {
		Vec3 pos = missile.position();
		Vec3 vel = missile.getDeltaMovement();
		double ox = nbt.contains(NBT_OX) ? nbt.getDouble(NBT_OX) : pos.x;
		double oz = nbt.contains(NBT_OZ) ? nbt.getDouble(NBT_OZ) : pos.z;
		double remain = tgt == null ? 1.0e9 : Math.hypot(tgt.x - pos.x, tgt.z - pos.z);
		double total = tgt == null ? remain : Math.hypot(tgt.x - ox, tgt.z - oz);
		double apo = highApo(total);
		boolean dive = tgt != null && remain < highDiveRemain(total, apo);

		Vec3 horiz;
		Vec3 launchH = new Vec3(launch.x, 0.0, launch.z);
		if (age <= 32 && launchH.lengthSqr() > 0.04) {
			horiz = launchH;
		} else if (tgt != null) {
			horiz = new Vec3(tgt.x - pos.x, 0.0, tgt.z - pos.z);
		} else {
			horiz = launchH;
		}
		if (horiz.lengthSqr() < 1.0e-8) {
			horiz = new Vec3(vel.x, 0.0, vel.z);
		}
		if (horiz.lengthSqr() < 1.0e-8) {
			horiz = new Vec3(0.0, 0.0, 1.0);
		}
		horiz = horiz.normalize();

		Vec3 want;
		double turn;
		boolean albm = OrdinanceFirePlan.isAlbm(nbt.getByte(NBT_PF));
		if (tgt == null) {
			double pitch = pos.y < apo - 30.0 ? Mth.lerp(Mth.clamp((float) (pos.y / apo), 0.0F, 1.0F), 80.0, 22.0) : 8.0;
			want = pitchDir(horiz, pitch);
			turn = 0.10;
		} else if (dive) {
			want = tgt.subtract(pos);
			turn = remain < 90.0 ? 0.16 : 0.08;
		} else if (albm && age <= BOOST_TICKS + 24) {
			want = pitchDir(horiz, 85.0);
			turn = 0.20;
		} else if (pos.y < apo - 24.0) {
			float frac = Mth.clamp((float) (pos.y / Math.max(80.0, apo)), 0.0F, 1.0F);
			want = pitchDir(horiz, Mth.lerp(frac, 80.0, 16.0));
			turn = age <= BOOST_TICKS ? 0.14 : 0.10;
		} else {
			want = new Vec3(tgt.x - pos.x, apo - pos.y, tgt.z - pos.z);
			turn = 0.08;
		}
		flyHigh(missile, nbt, want, turn, dive, thrustOn);
	}

	/** 远射顶到 {@link #HIGH_APO}；近了按水平距离压低，避免 2km 弹还爬 6000 再直砸。 */
	public static double highApo(double totalHoriz) {
		if (!Double.isFinite(totalHoriz) || totalHoriz < 1.0) {
			return HIGH_APO;
		}
		return Mth.clamp(totalHoriz * 0.38, 360.0, HIGH_APO);
	}

	/** 峡谷目标要压到末段再下，避免提前斜切撞山。水平剩 180～800 才压。 */
	public static double highDiveRemain(double totalHoriz, double apo) {
		double t = Double.isFinite(totalHoriz) ? Math.max(0.0, totalHoriz) : 0.0;
		return Mth.clamp(t * 0.12, 180.0, 800.0);
	}

	private static Vec3 pitchDir(Vec3 horiz, double pitchDeg) {
		Vec3 h = horiz == null || horiz.lengthSqr() < 1.0e-8 ? new Vec3(0.0, 0.0, 1.0) : horiz.normalize();
		double p = Math.toRadians(pitchDeg);
		return h.scale(Math.cos(p)).add(0.0, Math.sin(p), 0.0).normalize();
	}

	private static void flyHigh(OrdinanceMissileEntity missile, CompoundTag nbt, Vec3 want, double turn,
			boolean dive, boolean thrustOn) {
		if (want == null || want.lengthSqr() < 1.0e-8) {
			return;
		}
		Vec3 vel = missile.getDeltaMovement();
		double sp = vel.length();
		if (sp > 1.0e-6) {
			sp /= 0.99;
		}
		Vec3 dir = sp > 1.0e-6 ? vel.normalize() : want.normalize();
		Vec3 wantN = want.normalize();
		double usedTurn = turn;
		if (com.yourname.radaraddon.guidance.SeekerBrain.enabled()) {
			double ang = Math.toDegrees(Math.acos(Mth.clamp(dir.dot(wantN), -1.0, 1.0)));
			double gAllow = com.yourname.radaraddon.guidance.SeekerGLimit.gMaxOrdinanceHigh(missile, sp);
			double cmdDeg = Math.min(ang, com.yourname.radaraddon.guidance.SeekerGLimit.lerpToTurnDeg(turn));
			double gWant = com.yourname.radaraddon.guidance.SeekerGLimit.fromTurn(sp, Math.max(0.05, cmdDeg));
			double scale = gWant > 1.0e-6 ? Math.min(1.0, gAllow / gWant) : 1.0;
			usedTurn = turn * scale;
			com.yourname.radaraddon.guidance.SeekerBrain.markG(missile, scale < 0.999 && turn > 0.08);
		}
		Vec3 nextDir = dir.lerp(wantN, Mth.clamp((float) usedTurn, 0.03F, 0.28F)).normalize();
		float mid = nbt.contains(NBT_MID) ? Math.max(0.25F, nbt.getFloat(NBT_MID)) : 1.0F;
		float term = nbt.contains(NBT_TERM) ? Math.max(0.25F, nbt.getFloat(NBT_TERM)) : 1.0F;
		double thrust = thrustOn ? HIGH_THRUST * MissileTuning.get(missile).acceleration() * (dive ? term : mid) : 0.0;
		double cap = (dive ? HIGH_MAX : HIGH_CRUISE) * MissileTuning.get(missile).speed();
		MissileFlightProfile highProfile = MissileFlightProfiles.ordinanceHigh();
		double drag = MissileDynamics.effectiveDrag(missile,
				thrustOn ? MissileTuning.get(missile).linearDrag(highProfile.poweredDrag()) : highProfile.coastDrag());
		double used = Mth.clamp((float) (usedTurn / Math.max(0.03, turn)), 0.0F, 1.0F);
		double turnKeep = 1.0 - highProfile.turnEnergyLoss() * used * used;
		Vec3 next = nextDir.scale(Math.max(sp, 0.35) * drag * turnKeep)
				.add(nextDir.scale(thrust)).add(0.0, -GRAVITY, 0.0);
		double nsp = next.length();
		if (nsp > cap) {
			next = next.scale(cap / nsp);
		}
		missile.setDeltaMovement(next);
		missile.setNoGravity(true);
	}

	private static void steerSam(OrdinanceMissileEntity missile, CompoundTag nbt, @Nullable Vec3 tgt, Vec3 launch,
			int age, @Nullable Vec3 prevTv) {
		Vec3 vel = missile.getDeltaMovement();
		Vec3 along = vel.lengthSqr() > 1.0e-6 ? vel.normalize() : launch;
		if (launch.lengthSqr() > 1.0e-8 && along.dot(launch) < 0.12) {
			along = launch;
		}
		double ceiling = SAM_SPEED * MissileTuning.get(missile).speed() + platformSpeedBpt(missile);
		double spd = Math.min(ceiling, Math.max(0.35, vel.length() + BOOST_ACCEL * MissileTuning.get(missile).acceleration()));
		if (age <= SAM_PITCH_OVER_TICKS) {
			float u = Mth.clamp(age / (float) SAM_PITCH_OVER_TICKS, 0.0F, 1.0F);
			float turn = 0.04F + 0.05F * u * u;
			Vec3 want = along;
			if (tgt != null) {
				Vec3 to = tgt.subtract(missile.position());
				if (to.lengthSqr() > 1.0e-8) {
					Vec3 pop = to.normalize();
					if (pop.y < 0.12) {
						pop = new Vec3(pop.x, 0.12, pop.z).normalize();
					}
					want = pop;
				}
			} else if (Math.abs(launch.y) > 0.72) {
				Vec3 flat = new Vec3(launch.x, 0.0, launch.z);
				want = (flat.lengthSqr() < 1.0e-8 ? new Vec3(0.0, 0.18, 1.0) : flat.normalize().add(0.0, 0.18, 0.0))
						.normalize();
			} else if (launch.lengthSqr() > 1.0e-8) {
				want = launch;
			}
			steerSamKinematic(missile, want, spd, false);
			return;
		}
		if (tgt != null) {
			Vec3 pos = missile.position();
			Vec3 to = tgt.subtract(pos);
			boolean lead = nbt.getBoolean(NBT_GD);
			Vec3 tgtVel = nbt.getBoolean(NBT_HAS_TV)
					? new Vec3(nbt.getDouble(NBT_TVX), nbt.getDouble(NBT_TVY), nbt.getDouble(NBT_TVZ))
					: Vec3.ZERO;
			Vec3 hint = lead ? interceptHint(pos, vel, tgt, tgtVel) : null;
			ProportionalNavCmd cmd = ProportionalNav.compute(
					pos, vel, tgt, tgtVel, prevTv, lead, hint);
			if (com.yourname.radaraddon.guidance.SeekerBrain.enabled()) {
				double gMax = com.yourname.radaraddon.guidance.SeekerGLimit.gMaxOrdinanceSam(
						missile, vel.length(), to.length() <= 80.0);
				boolean sat = com.yourname.radaraddon.guidance.SeekerGLimit.saturated(cmd, gMax);
				cmd = com.yourname.radaraddon.guidance.SeekerGLimit.clamp(cmd, vel.length(), gMax);
				com.yourname.radaraddon.guidance.SeekerBrain.markG(missile, sat);
			}
			Vec3 want = cmd.desiredDir();
			if (want == null || want.lengthSqr() < 1.0e-8) {
				want = to;
			}
			steerSamKinematic(missile, want, ceiling, to.length() <= 80.0);
			return;
		}
		ballistic(missile, ceiling);
	}

	private static Vec3 interceptHint(Vec3 pos, Vec3 velBpt, Vec3 tgt, Vec3 tgtVelMps) {
		double dist = pos.distanceTo(tgt);
		double closing = Math.max(8.0, velBpt.length() * 20.0);
		double t = Mth.clamp(dist / closing, 0.0, 8.0);
		return tgt.add(tgtVelMps.scale(t));
	}

	private static void coast(OrdinanceMissileEntity missile, CompoundTag nbt) {
		int c = nbt.getInt(NBT_COAST) + 1;
		nbt.putInt(NBT_COAST, c);
		Vec3 vel = missile.getDeltaMovement();
		double sp = vel.length();
		if (sp < 1.0e-6) {
			missile.setDeltaMovement(new Vec3(0.0, -GRAVITY, 0.0));
			if (c > 40) {
				expire(missile);
			}
			return;
		}
		double drag = c < 40 ? 0.997 : 0.991;
		double next = sp * drag;
		double u = Math.min(1.0, c / (double) AGILITY_DECAY_TICKS);
		double ease = u * u * (3.0 - 2.0 * u);
		Vec3 fall = vel.normalize().scale(next).add(0.0, -GRAVITY * (0.35 + 0.65 * ease), 0.0);
		missile.setDeltaMovement(fall);
		missile.setNoGravity(false);
		if (next < 0.08 && c > 40) {
			expire(missile);
		}
	}

	private static void ballistic(OrdinanceMissileEntity missile, double cap) {
		Vec3 next = missile.getDeltaMovement().add(0.0, -GRAVITY, 0.0);
		next = new Vec3(next.x * 0.997, next.y, next.z * 0.997);
		double spd = next.length();
		if (spd > cap) {
			next = next.scale(cap / spd);
		}
		missile.setDeltaMovement(next);
	}

	public static Vec3 launchDir(Entity e) {
		CompoundTag nbt = e.getPersistentData();
		Vec3 d = new Vec3(nbt.getDouble(NBT_LX), nbt.getDouble(NBT_LY), nbt.getDouble(NBT_LZ));
		if (d.lengthSqr() < 1.0e-8) {
			Vec3 v = e.getDeltaMovement();
			return v.lengthSqr() > 1.0e-8 ? v.normalize() : new Vec3(0.0, 1.0, 0.0);
		}
		return d.normalize();
	}

	public static Vec3 nozzle(OrdinanceMissileEntity missile) {
		if (missile == null) {
			return Vec3.ZERO;
		}
		Vec3 axis = launchDir(missile);
		double half = Math.max(1.0, missile.segmentCount() * 0.5);
		return missile.position().subtract(axis.scale(half));
	}

	@Nullable
	private static Vec3 targetOf(CompoundTag nbt) {
		if (!nbt.getBoolean("\u5750\u6807\u6A21\u5F0F") && nbt.getLong("target_ship") == 0L) {
			if (!nbt.contains("target_x") && !nbt.contains("x_target")) {
				return null;
			}
		}
		double x = nbt.contains("target_x") ? nbt.getDouble("target_x") : nbt.getDouble("x_target");
		double y = nbt.contains("target_y") ? nbt.getDouble("target_y") : nbt.getDouble("y_target");
		double z = nbt.contains("target_z") ? nbt.getDouble("target_z") : nbt.getDouble("z_target");
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
			return null;
		}
		if (x * x + z * z < 1.0 && Math.abs(y) < 1.0 && !nbt.getBoolean(NBT_FIXED_POINT)) {
			return null;
		}
		return new Vec3(x, y, z);
	}

	private static double loftAlt(double y, double ty, double horiz, double k, double min, double max) {
		return Math.max(y, ty) + Mth.clamp(horiz * k, min, max);
	}

	private static Vec3 loftPoint(Vec3 pos, Vec3 tgt, double k, double min, double max) {
		double horiz = Math.hypot(tgt.x - pos.x, tgt.z - pos.z);
		double ly = loftAlt(pos.y, tgt.y, horiz, k, min, max);
		return new Vec3(
				pos.x + (tgt.x - pos.x) * 0.40,
				ly,
				pos.z + (tgt.z - pos.z) * 0.40);
	}

	private static void steer(Entity e, Vec3 want, double turn, double speedTarget) {
		steer(e, want, turn, speedTarget, 0.18);
	}

	private static void steer(Entity e, Vec3 want, double turn, double speedTarget, double accel) {
		if (want.lengthSqr() < 1.0e-8) {
			return;
		}
		Vec3 vel = e.getDeltaMovement();
		double spd = Math.max(vel.length(), 0.35);
		Vec3 dir = vel.lengthSqr() > 1.0e-8 ? vel.normalize() : want.normalize();
		Vec3 wantN = want.normalize();
		double angle = Math.acos(Mth.clamp(dir.dot(wantN), -1.0, 1.0));
		double used = Math.min(1.0, angle / Math.max(0.01, Math.toRadians(18.0)));
		Vec3 next = dir.lerp(wantN, Mth.clamp((float) turn, 0.02F, 0.45F)).normalize();
		// Cruise thrust must not become an active brake on inherited platform momentum.
		double spd2 = Math.max(spd, Mth.lerp(MissileTuning.get(e).isDefault() ? Mth.clamp((float) accel, 0.08F, 0.55F)
                : Math.min(1, Mth.clamp((float) accel, 0.08F, 0.55F) * MissileTuning.get(e).acceleration() / MissileTuning.get(e).speed()),
                spd, speedTarget * MissileTuning.get(e).speed()));
		spd2 *= MissileDynamics.effectiveDrag(e, MissileTuning.get(e).linearDrag(0.9994)) * (1.0 - 0.025 * used * used);
		e.setDeltaMovement(next.scale(spd2));
	}

	private static void steerSamKinematic(OrdinanceMissileEntity missile, Vec3 want,
			double speedTarget, boolean terminal) {
		if (missile == null || want == null || want.lengthSqr() < 1.0e-8) return;
		com.yourname.radaraddon.flight.FlightPublisher.steerNow(
				missile, want, MissileFlightProfiles.ordinanceSam(), terminal, speedTarget / MissileTuning.get(missile).speed());
	}

	/** 低空贴地：只用已加载 chunk 的 heightmap。逻辑留在本类，避免 tick 里再解析别的顶层类被 Forge CNF。 */
	private static double lookAheadY(Level level, double x, double z, double dx, double dz, double fallback) {
		double yHere = followY(level, x, z, fallback);
		double peak = yHere;
		double prev = yHere;
		for (double d : LOW_LOOK) {
			double y = followY(level, x + dx * d, z + dz * d, prev);
			if (y > prev + 3.0) {
				double extra = Math.min(56.0, (y - prev) * (0.45 + d / 140.0));
				y += extra;
			}
			peak = Math.max(peak, y);
			prev = y;
		}
		return peak;
	}

	private static double followY(Level level, double x, double z, double fallback) {
		if (!(level instanceof ServerLevel sl)) {
			return fallback;
		}
		int ix = Mth.floor(x);
		int iz = Mth.floor(z);
		if (!sl.hasChunk(ix >> 4, iz >> 4)) {
			return fallback;
		}
		int h = sl.getHeight(Heightmap.Types.MOTION_BLOCKING, ix, iz);
		int min = sl.getMinBuildHeight();
		if (h <= min + 1) {
			return fallback;
		}
		return h + LOW_AGL;
	}
}

