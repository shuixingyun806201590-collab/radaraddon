package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.bread.cannon.CountermeasureLauncherOps;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.deadlystrike.DsFireGate;
import com.yourname.radaraddon.eo.OpticalAiLaunches;
import com.yourname.radaraddon.eo.OpticalWeaponService;
import com.yourname.radaraddon.eo.WeaponLaunchContext;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.radar.SearchEchoQuality;
import com.yourname.radaraddon.strike.StrikeInterceptOps;
import com.yourname.radaraddon.vs2.ShipScanResult;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * BVR 飞控/开火状态机。顶层类，BE 与无脑蓝图鬼 tick 共用，勿写内部 record。
 */
public final class BvrAirPilot {

	public static final int SCAN_INTERVAL = 20;
	public static final int WARM_TICKS = 18;
	public static final int BREAK_TICKS = 44;
	public static final int CHAFF_SCAN = 40;
	public static final int BREAK_IGNORE = 70;
	public static final double MIN_RANGE = 80.0;
	public static final double MAX_RANGE = BvrRadarGate.SCAN_RANGE;
	public static final double INBOUND_RANGE = 220.0;
	public static final int MAG_SIZE = 4;
	/** 每发间隔由回波门限决定，不再固定 10 秒。 */
	public static final int COOL_TICKS = BvrRadarGate.SLOW_TICKS;

	private BvrAirPhase phase = BvrAirPhase.SEEK;
	private int tickCounter = 0;
	private int warmLeft = 0;
	private int breakLeft = 0;
	private int chaffScanLeft = 0;
	private int breakIgnoreLeft = 0;
	private int shotCount = 0;
	private int roundsLeft = BvrRadarGate.ROUNDS;
	private int coolNeed = BvrRadarGate.SLOW_TICKS;
	private BvrRadarShot gate = BvrRadarShot.NONE;
	private int coolLeft = 0;
	private int stableTicks = 0;
	private boolean pursuitCmd;
	private boolean pursuitFlown;
	private int offsetLeft;
	private boolean offsetDone;
	private boolean breakFlipped;
	private int laneDeg;
	private boolean laneClimb;
	private boolean laneBlocked;
	private boolean jammed;
	private boolean tailExtend;
	private int tailLeft;
	private int blockTicks;
	private int clockLeft;
	private double clockFrom;
	private int dryTicks;
	private int noseDownTicks;
	private int shiftStep;
	private boolean shiftOn;
	private double shiftX;
	private double shiftY;
	private double shiftZ;
	private double shiftFrom;
	private double shiftNeed;
	private int shiftAge;
	private double shiftRange0;
	private long targetShipId = 0L;
	private double tx;
	private double ty;
	private double tz;
	private int breakSign = 1;
	private final List<BlockPos> chaffPos = new ArrayList<>();

	public void tick(ServerLevel sl, BlockPos worldPosition, Object ship, long myId) {
		if (sl == null || worldPosition == null || myId == 0L) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		tickCounter++;
		refreshAimPos(sl);
		refreshGate(sl, worldPosition);
		drive(sl, ship, worldPosition, myId);
		if (phase != BvrAirPhase.BREAK && phase != BvrAirPhase.WATCH && hasInbound(sl, worldPosition, myId)) {
			enterBreak(myId);
		}
		if (tickCounter % 4 == 0) {
			pulseLock(sl, worldPosition, myId, phase == BvrAirPhase.WARM || phase == BvrAirPhase.FIRE);
		}
		if (phase == BvrAirPhase.SEEK) tickSeek(sl, worldPosition, myId);
		else if (phase == BvrAirPhase.WARM) tickWarm(sl, worldPosition, myId);
		else if (phase == BvrAirPhase.FIRE) tickFire(sl, worldPosition, myId);
		else if (phase == BvrAirPhase.BREAK) tickBreak(sl, worldPosition, myId);
		else if (phase == BvrAirPhase.WATCH) tickWatch(sl, worldPosition, myId);
		else if (phase == BvrAirPhase.COOL) tickCool(sl, worldPosition, myId);
		else phase = BvrAirPhase.SEEK;
	}

	private void tickSeek(ServerLevel sl, BlockPos worldPosition, long myId) {
		if (roundsLeft <= 0) return;
		if (tickCounter % SCAN_INTERVAL != 0) return;
		BvrAirAim aim = pickAim(sl, worldPosition, myId);
		if (aim.isEmpty() || TacticalWing.claim(sl, myId, aim.shipId) == 0L) return;
		adopt(aim);
		phase = BvrAirPhase.WARM;
		warmLeft = WARM_TICKS;
		pulseLock(sl, worldPosition, myId, true);
	}

	private void tickWarm(ServerLevel sl, BlockPos worldPosition, long myId) {
		if ((tickCounter % SCAN_INTERVAL) == 0 && !AiMissileTargeting.shipHasPlayer(sl, targetShipId)) {
			BvrAirAim occ = pickAim(sl, worldPosition, myId);
			if (!occ.isEmpty() && occ.shipId != targetShipId && AiMissileTargeting.shipHasPlayer(sl, occ.shipId)
					&& TacticalWing.claim(sl, myId, occ.shipId) != 0L) {
				adopt(occ);
				stableTicks = 0;
				pursuitCmd = false;
				warmLeft = WARM_TICKS;
			}
		}
		if (!lockStillGood(sl, worldPosition, myId)) {
			abort(sl, worldPosition, false);
			return;
		}
		double horiz = horizToTarget(sl, worldPosition);
		if (shiftOn
				|| tailExtend || tailLeft > 0
				|| horiz < FighterAirPilot.MISSILE_MIN || horiz > FighterAirPilot.MISSILE_MAX
				|| laneBlocked || jammed) {
			stableTicks = 0;
			pursuitCmd = false;
			return;
		}
		if (offsetLeft > 0) {
			offsetLeft--;
			stableTicks = 0;
			pursuitCmd = false;
			return;
		}
		if (!offsetDone && beaming(sl, worldPosition)) {
			offsetDone = true;
			offsetLeft = 20;
			stableTicks = 0;
			pursuitCmd = false;
			return;
		}
		if (!beaming(sl, worldPosition)) offsetDone = false;
		stableTicks = BvrShotWindow.step(stableTicks, pursuitFlown && noseOn(sl, worldPosition));
		if (stableTicks >= BvrShotWindow.FAR_STABLE) {
			phase = BvrAirPhase.FIRE;
		}
	}

	private void tickFire(ServerLevel sl, BlockPos worldPosition, long myId) {
		if (!lockStillGood(sl, worldPosition, myId)) {
			abort(sl, worldPosition, false);
			return;
		}
		double horiz = horizToTarget(sl, worldPosition);
		if (shiftOn
				|| tailExtend || tailLeft > 0
				|| horiz < FighterAirPilot.MISSILE_MIN || horiz > FighterAirPilot.MISSILE_MAX
				|| laneBlocked || jammed || !noseOn(sl, worldPosition)) {
			stableTicks = 0;
			phase = BvrAirPhase.WARM;
			warmLeft = 8;
			return;
		}
		if (roundsLeft <= 0) {
			abort(sl, worldPosition, false);
			return;
		}
		if (!fireShot(sl, worldPosition)) {
			return;
		}
		stableTicks = 0;
		pulseLock(sl, worldPosition, myId, false);
		shotCount++;
		roundsLeft--;
		dryTicks = 0;
		noseDownTicks = 0;
		coolNeed = gate.coolTicks;
		if (roundsLeft <= 0) {
			refreshChaff(sl, worldPosition);
			fireChaff(sl);
			abort(sl, worldPosition, false);
			return;
		}
		enterCool(sl, worldPosition, myId);
	}

	private void tickBreak(ServerLevel sl, BlockPos worldPosition, long myId) {
		refreshChaff(sl, worldPosition);
		fireChaff(sl);
		if (breakLeft > 0) breakLeft--;
		if (breakLeft > 0) return;
		if (!breakFlipped && hasInbound(sl, worldPosition, myId)) {
			breakFlipped = true;
			breakSign = -breakSign;
			breakLeft = BREAK_TICKS;
			return;
		}
		breakFlipped = false;
		phase = BvrAirPhase.WATCH;
		breakIgnoreLeft = BREAK_IGNORE;
	}

	private void tickWatch(ServerLevel sl, BlockPos worldPosition, long myId) {
		refreshChaff(sl, worldPosition);
		if (breakIgnoreLeft > 0) breakIgnoreLeft--;
		if (breakIgnoreLeft <= 0 && hasInbound(sl, worldPosition, myId)) {
			enterBreak(myId);
			return;
		}
		if (!lockStillGood(sl, worldPosition, myId)) {
			BvrAirAim aim = pickAim(sl, worldPosition, myId);
			if (aim.isEmpty() || TacticalWing.claim(sl, myId, aim.shipId) == 0L) {
				abort(sl, worldPosition, false);
				return;
			}
			adopt(aim);
		}
		double horiz = horizToTarget(sl, worldPosition);
		stableTicks = 0;
		pursuitCmd = false;
		phase = BvrAirPhase.WARM;
		warmLeft = horiz <= gate.rMax ? 8 : WARM_TICKS;
		pulseLock(sl, worldPosition, myId, true);
	}

	private void tickCool(ServerLevel sl, BlockPos worldPosition, long myId) {
		refreshChaff(sl, worldPosition);
		if (hasInbound(sl, worldPosition, myId)) {
			fireChaff(sl);
		}
		if (coolLeft > 0) coolLeft--;
		if (coolLeft > 0) return;
		if (roundsLeft <= 0) {
			abort(sl, worldPosition, false);
			return;
		}
		if (lockStillGood(sl, worldPosition, myId)) {
			double horiz = horizToTarget(sl, worldPosition);
			stableTicks = 0;
			pursuitCmd = false;
			phase = BvrAirPhase.WARM;
			warmLeft = horiz <= gate.rMax ? 8 : WARM_TICKS;
			pulseLock(sl, worldPosition, myId, true);
			return;
		}
		abort(sl, worldPosition, false);
	}

	private BvrAirAim pickAim(ServerLevel sl, BlockPos worldPosition, long myId) {
		long shipId = AiMissileTargeting.pickBvrShip(sl, worldPosition, myId, MIN_RANGE, MAX_RANGE);
		if (shipId == 0L) return BvrAirAim.NONE;
		Vec3 sPos = shipWorld(sl, shipId);
		if (sPos == null) return BvrAirAim.NONE;
		return BvrAirAim.ofShip(shipId, sPos);
	}

	private void adopt(BvrAirAim aim) {
		targetShipId = aim.shipId;
		tx = aim.x;
		ty = aim.y;
		tz = aim.z;
		offsetDone = false;
		offsetLeft = 0;
		tailExtend = false;
		tailLeft = 0;
		blockTicks = 0;
		clockLeft = 0;
		shiftOn = false;
		dryTicks = 0;
		noseDownTicks = 0;
	}

	private boolean lockStillGood(ServerLevel sl, BlockPos worldPosition, long myId) {
		if (targetShipId == 0L) return false;
		long focus = StrikeInterceptOps.focusTarget(myId);
		if (focus > 0L && focus != targetShipId) return false;
		double min = focus == targetShipId && focus > 0L ? 0.0 : MIN_RANGE;
		double max = focus == targetShipId && focus > 0L ? StrikeInterceptOps.FOCUS_RANGE : MAX_RANGE;
		if (!AiMissileTargeting.stillLegalBvr(sl, worldPosition, myId, targetShipId, min, max)) {
			return false;
		}
		refreshAimPos(sl);
		return true;
	}

	private void refreshAimPos(ServerLevel sl) {
		if (targetShipId == 0L) return;
		Vec3 p = shipWorld(sl, targetShipId);
		if (p != null) {
			tx = p.x;
			ty = p.y;
			tz = p.z;
		}
	}

	private void abort(ServerLevel sl, BlockPos worldPosition, boolean keepTrack) {
		pulseLock(sl, worldPosition, myShipId(sl, worldPosition), false);
		phase = BvrAirPhase.SEEK;
		warmLeft = 0;
		breakLeft = 0;
		coolLeft = 0;
		targetShipId = 0L;
		stableTicks = 0;
		pursuitCmd = false;
		offsetLeft = 0;
		offsetDone = false;
		breakFlipped = false;
		if (!keepTrack) {
			RadarRegistry.unregisterTracking(sl, worldPosition);
		}
	}

	private void enterBreak(long myId) {
		phase = BvrAirPhase.BREAK;
		stableTicks = 0;
		pursuitCmd = false;
		breakLeft = BREAK_TICKS;
		breakFlipped = false;
		tailExtend = false;
		tailLeft = 0;
		offsetLeft = 0;
		breakSign = ((int) (myId ^ targetShipId) & 1) == 0 ? 1 : -1;
	}

	private void enterCool(ServerLevel sl, BlockPos worldPosition, long myId) {
		phase = BvrAirPhase.COOL;
		coolLeft = coolNeed > 0 ? coolNeed : COOL_TICKS;
		breakSign = ((int) (myId ^ targetShipId) & 1) == 0 ? 1 : -1;
		refreshChaff(sl, worldPosition);
		fireChaff(sl);
	}

	private void drive(ServerLevel sl, Object ship, BlockPos worldPosition, long myId) {
		Vec3 own = origin(sl, worldPosition);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) nose = VS2ReflectionHelper.getShipForward(ship);
		int sign = coolWeaveSign();
		double hold = 800.0;
		double horiz = horizToTarget(sl, worldPosition);
		refreshLane(sl, own);
		jammed = AiGunStrafe.missilesBlind(sl, own, myId, targetShipId);
		pursuitFlown = pursuitCmd;
		int coolElapsed = coolNeed - coolLeft;
		if (coolElapsed < 0) coolElapsed = 0;
		int shape = 0;
		boolean gun = targetShipId != 0L && horiz <= FighterAirPilot.GUN_RANGE && phase != BvrAirPhase.BREAK;
		if (gun) {
			shape = 5;
		} else if (phase != BvrAirPhase.BREAK && targetShipId != 0L && horiz > FighterAirPilot.GUN_RANGE) {
			if (tailExtend) {
				if (horiz >= FighterAirPilot.TAIL_OUT) tailExtend = false;
				else shape = 6;
			} else if (tailLeft > 0) {
				tailLeft--;
				shape = 7;
			} else if (phase == BvrAirPhase.WARM || phase == BvrAirPhase.FIRE || phase == BvrAirPhase.COOL) {
				Vec3 tvel = targetVel(sl);
				if (AiTailRead.behind(own, nose, new Vec3(tx, ty, tz), tvel, horiz)) {
					int style = Math.floorMod(myId, 3);
					Vec3 ownVel = ship == null ? Vec3.ZERO : VS2ReflectionHelper.getShipVelocity(ship);
					if (style == 1 || AiTailRead.slower(ownVel, tvel)) {
						tailExtend = true;
						shape = 6;
					} else {
						tailLeft = 80;
						shape = 7;
					}
				}
			}
		}
		if (shape == 0) {
			if (laneBlocked && targetShipId != 0L && horiz >= FighterAirPilot.MISSILE_MIN
					&& phase != BvrAirPhase.BREAK) {
				shape = 3;
				if (laneDeg == 0) laneDeg = 50 * (breakSign >= 0 ? 1 : -1);
			} else if (offsetLeft > 0) shape = 2;
			else if (phase == BvrAirPhase.COOL && coolElapsed < 40) shape = 1;
		}
		boolean settle = shape == 0 && !jammed && !laneBlocked && targetShipId != 0L
				&& horiz >= FighterAirPilot.MISSILE_MIN && horiz <= FighterAirPilot.MISSILE_MAX
				&& (phase == BvrAirPhase.WARM || phase == BvrAirPhase.FIRE);
		boolean low = AiAltitude.low(sl, own, nose);
		if (!gun && phase != BvrAirPhase.BREAK) {
			noteShift(sl, own, nose, horiz, low, laneBlocked);
		}
		if (shiftOn) {
			settle = false;
		} else if (low && !gun && shape != 6) {
			shape = 4;
			settle = false;
		}
		pursuitCmd = settle;
		BvrAirPhase steer = settle ? BvrAirPhase.FIRE : phase;
		double ax = tx;
		double ay = ty;
		double az = tz;
		int fly = shape;
		if (shiftOn && !gun) {
			ax = shiftX;
			ay = shiftY;
			az = shiftZ;
			fly = 4;
			settle = false;
		}
		Vec3 dir = BvrAirSteer.aim(sl, own, nose, steer, ax, ay, az, sign, hold, fly, laneDeg);
		double spd = BvrAirSteer.speed(phase);
		if (shape == 6) spd = BvrAirSteer.BREAK_SPEED;
		TaovAirFlightBridge.tickTakeover(sl, ship, dir.x, dir.y, dir.z, spd);
		if (gun && tickCounter % 10 == 0) {
			AABB yard = ship == null ? null : VS2ReflectionHelper.getShipyardAABB(ship);
			AiGunStrafe.fire(sl, yard, new Vec3(tx, ty, tz));
		}
	}

	private void noteShift(ServerLevel sl, Vec3 own, Vec3 nose, double horiz, boolean low, boolean blocked) {
		if (own == null || targetShipId == 0L) return;
		if (shiftOn) {
			shiftAge++;
			double nowR = Math.hypot(own.x - tx, own.z - tz);
			if (AiAttackShift.arrived(own, shiftX, shiftZ, shiftFrom, tx, tz, shiftNeed)
					|| AiAttackShift.giveUp(shiftAge, nowR, shiftRange0)) {
				shiftOn = false;
				stableTicks = 0;
				pursuitCmd = false;
				phase = BvrAirPhase.WARM;
				warmLeft = 8;
			}
			return;
		}
		boolean trying = phase == BvrAirPhase.WARM || phase == BvrAirPhase.FIRE;
		if (trying && nose != null && nose.y < -0.15) noseDownTicks++;
		else noseDownTicks = 0;
		boolean band = horiz >= FighterAirPilot.MISSILE_MIN && horiz <= FighterAirPilot.MISSILE_MAX && !low && trying;
		if (band) dryTicks++;
		else dryTicks = 0;
		if (blocked && !low && trying) blockTicks++;
		else blockTicks = 0;
		boolean want = noseDownTicks >= AiAttackShift.NOSE_DOWN_TICKS
				|| (band && dryTicks >= AiAttackShift.DRY_TICKS)
				|| blockTicks >= 100;
		if (!want) return;
		if (!AiAttackShift.roll(sl.getRandom()) || !beginShift(sl, own)) {
			dryTicks = 0;
			noseDownTicks = 0;
			blockTicks = 0;
		}
	}

	private boolean beginShift(ServerLevel sl, Vec3 own) {
		if (own == null || sl == null) return false;
		double horizNow = Math.hypot(own.x - tx, own.z - tz);
		if (horizNow > 1300.0) return false;
		double deg = AiAttackShift.rollDeg(sl.getRandom());
		if (deg < 12.0) return false;
		breakSign = -breakSign;
		double cruise = own.y;
		if (cruise < BvrAirSteer.MIN_FLOOR + BvrAirSteer.CRUISE_ABOVE) {
			cruise = BvrAirSteer.MIN_FLOOR + BvrAirSteer.CRUISE_ABOVE;
		}
		Vec3 spot = AiAttackShift.point(own, tx, tz, cruise, deg, breakSign);
		shiftX = spot.x;
		shiftY = spot.y;
		shiftZ = spot.z;
		shiftFrom = AiAttackLane.bearing(own.x, own.z, tx, tz);
		shiftNeed = deg;
		shiftAge = 0;
		shiftRange0 = horizNow;
		shiftOn = true;
		dryTicks = 0;
		noseDownTicks = 0;
		blockTicks = 0;
		clockLeft = 0;
		stableTicks = 0;
		pursuitCmd = false;
		return true;
	}

	private void refreshLane(ServerLevel sl, Vec3 own) {
		if (own == null || targetShipId == 0L) {
			laneBlocked = false;
			return;
		}
		if ((tickCounter % SCAN_INTERVAL) != 1) return;
		AiAttackLane lane = AiAttackLane.choose(sl, own, new Vec3(tx, ty, tz));
		laneBlocked = lane.blocked;
		laneClimb = lane.climb;
		laneDeg = lane.deg;
	}

	private Vec3 targetVel(ServerLevel sl) {
		if (targetShipId == 0L) return Vec3.ZERO;
		var opt = VsShipCache.get(sl, targetShipId);
		if (opt.isPresent() && opt.get().vel() != null) return opt.get().vel();
		return Vec3.ZERO;
	}

	private int coolWeaveSign() {
		if (phase != BvrAirPhase.COOL) return breakSign;
		int elapsed = coolNeed - coolLeft;
		if (elapsed < 0) elapsed = 0;
		int slice = elapsed / 36;
		if ((slice & 1) != 0) return -breakSign;
		return breakSign;
	}

	private void refreshGate(ServerLevel sl, BlockPos worldPosition) {
		if (targetShipId == 0L) {
			gate = BvrRadarShot.NONE;
			return;
		}
		gate = BvrRadarGate.of(sl, origin(sl, worldPosition), targetShipId);
	}

	private double horizToTarget(ServerLevel sl, BlockPos worldPosition) {
		Vec3 own = origin(sl, worldPosition);
		return Math.hypot(tx - own.x, tz - own.z);
	}

	private boolean noseOn(ServerLevel sl, BlockPos worldPosition) {
		Vec3 own = origin(sl, worldPosition);
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) nose = VS2ReflectionHelper.getShipForward(ship);
		return BvrShotWindow.noseOn(own, nose, new Vec3(tx, ty, tz));
	}

	private boolean beaming(ServerLevel sl, BlockPos worldPosition) {
		if (targetShipId == 0L) return false;
		Vec3 own = origin(sl, worldPosition);
		Vec3 vel = Vec3.ZERO;
		var opt = VsShipCache.get(sl, targetShipId);
		if (opt.isPresent() && opt.get().vel() != null) vel = opt.get().vel();
		double dist = horizToTarget(sl, worldPosition);
		ShipScanResult ship = new ShipScanResult(targetShipId, new Vec3(tx, ty, tz), vel, 8, 4, 16, dist);
		return SearchEchoQuality.of(own, ship, sl, RadarBand.X, Math.max(gate.rMax, dist)).beam();
	}

	private boolean fireShot(ServerLevel sl, BlockPos worldPosition) {
		Vec3 radarPos = origin(sl, worldPosition);
		Vec3 targetPos = new Vec3(tx, ty, tz);
		Object ownShip = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		Vec3 nose = ownShip == null ? null : VS2ReflectionHelper.getShipNose(ownShip);
		if (nose == null && ownShip != null) nose = VS2ReflectionHelper.getShipForward(ownShip);
		if (!BvrShotWindow.noseOn(radarPos, nose, targetPos)) return false;
		if (!AiMissilePath.clear(sl, radarPos, targetPos)) {
			stableTicks = 0;
			phase = BvrAirPhase.WARM;
			return false;
		}
		if (DsFireGate.tryAirRack(sl, worldPosition, targetShipId, false)) {
			return true;
		}
		AABB tgtBox = null;
		if (targetShipId != 0L) {
			Object tShip = VS2ReflectionHelper.getShipById(sl, targetShipId);
			tgtBox = tShip == null ? null : VS2ReflectionHelper.getShipAABB(tShip);
		}
		double horiz = Math.hypot(targetPos.x - radarPos.x, targetPos.z - radarPos.z);
		boolean air = BvrAirShot.airTarget(radarPos.y, targetPos.y, tgtBox);
		ResourceLocation id = BvrAirShot.entityId(air, horiz);
		Vec3 dir = BvrShotWindow.launchDir(radarPos, targetPos);
		Vec3 spawnPos = radarPos.add(dir.scale(6.0));
		WeaponLaunchContext optical = null;
		if (BvrAirShot.AGM.equals(id)) {
			// A radar cue only starts capture; the physical aircraft nose bounds the imaging head.
			optical = OpticalAiLaunches.request(sl, worldPosition, spawnPos, nose, targetShipId);
			if (optical == null) return false;
		}
		EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
		if (type == null) return false;
		Entity missile = type.create(sl);
		if (missile == null) return false;

		missile.setPos(spawnPos);
		missile.setDeltaMovement(dir.scale(3.0));
		BvrShotWindow.lookAlong(missile, dir);

		CompoundTag nbt = missile.getPersistentData();
		nbt.putBoolean("ai_controlled", true);
		if (targetShipId != 0L) {
			nbt.putLong("ai_target_ship", targetShipId);
			nbt.putLong("target_ship", targetShipId);
		}
		AiMissileKind mode = BvrAirShot.AGM.equals(id) ? AiMissileKind.AGM2 : AiMissileKind.FAR2;
		nbt.putInt("ai_missile_mode", mode.id());
		nbt.putString("radaraddon_guidance", BvrAirShot.guidance(id));
		AamKind seeker = BvrAirShot.seeker(id);
		if (seeker.isAam()) seeker.tag(missile);
		nbt.putFloat(TaovHeBlast.NBT_AI_HE, BvrAirShot.he(id));
		nbt.putDouble("target_x", targetPos.x);
		nbt.putDouble("target_y", targetPos.y);
		nbt.putDouble("target_z", targetPos.z);
		nbt.putDouble("x_target", targetPos.x);
		nbt.putDouble("y_target", targetPos.y);
		nbt.putDouble("z_target", targetPos.z);
		nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", true);
		nbt.putBoolean("\u9501\u5B9A\u6A21\u5F0D", false);

		RackVsLaunch.stampShipVelocityBeforeSpawn(missile, sl, worldPosition);
		if (optical != null && !OpticalWeaponService.bindObservedAgm(missile, optical)) return false;
		if (!sl.addFreshEntity(missile)) return false;
		if (optical != null) OpticalAiLaunches.consumed(sl, worldPosition);
		return true;
	}

	private void refreshChaff(ServerLevel sl, BlockPos worldPosition) {
		if (chaffScanLeft > 0) {
			chaffScanLeft--;
			return;
		}
		chaffScanLeft = CHAFF_SCAN;
		chaffPos.clear();
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		if (ship == null) return;
		AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
		if (yard == null) return;
		BvrAirChaffScan.collect(sl, yard, chaffPos);
	}

	private void fireChaff(ServerLevel sl) {
		for (BlockPos p : chaffPos) {
			CountermeasureLauncherOps.tryFireCommanded(sl, p);
		}
	}

	private boolean hasInbound(ServerLevel sl, BlockPos worldPosition, long myId) {
		Vec3 own = origin(sl, worldPosition);
		AABB box;
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		AABB world = ship == null ? null : VS2ReflectionHelper.getShipAABB(ship);
		if (world != null) {
			box = world.inflate(INBOUND_RANGE);
		} else {
			box = new AABB(own.x - INBOUND_RANGE, own.y - INBOUND_RANGE, own.z - INBOUND_RANGE,
					own.x + INBOUND_RANGE, own.y + INBOUND_RANGE, own.z + INBOUND_RANGE);
		}
		List<Entity> list = VS2ReflectionHelper.getEntitiesSafe(sl, box, null);
		for (Entity e : list) {
			if (e == null || !e.isAlive()) continue;
			if (IncomingMunitionFilter.ignoreForWarnAndAps(sl, myId, own, e)) continue;
			long launch = IncomingMunitionFilter.resolveLaunchShip(sl, e);
			if (launch != 0L && TaovAllyIff.isSameTeamOrAlly(sl, myId, launch)) continue;
			AamKind kind = AamKind.fromEntity(e);
			if (!kind.isAam() && !AamKind.isAamClassName(e.getClass().getName())) continue;
			Vec3 vel = e.getDeltaMovement();
			if (vel.lengthSqr() > 1.0e-8) {
				Vec3 toUs = own.subtract(e.position());
				if (toUs.lengthSqr() > 1.0e-8 && vel.normalize().dot(toUs.normalize()) < 0.12) continue;
			}
			return true;
		}
		return false;
	}

	private void pulseLock(ServerLevel sl, BlockPos worldPosition, long myId, boolean active) {
		long warnShip = targetShipId;
		Vec3 fallback = null;
		if (warnShip == 0L) {
			if (tx != 0.0 || ty != 0.0 || tz != 0.0) {
				fallback = new Vec3(tx, ty, tz);
			} else {
				if (!active) RadarRegistry.unregisterTracking(sl, worldPosition);
				return;
			}
		}
		int left;
		int total = WARM_TICKS;
		if (!active) {
			left = 0;
		} else if (warnShip != 0L && horizToTarget(sl, worldPosition) > gate.rMax) {
			left = WARM_TICKS;
			total = WARM_TICKS * 2;
		} else {
			left = Math.max(1, warmLeft);
		}
		AiLockWarnServer.pulse(sl, worldPosition, myId, warnShip, fallback, left, total, active);
	}

	private static Vec3 origin(ServerLevel sl, BlockPos worldPosition) {
		return VsShipCache.getRadarWorldPos(sl, worldPosition);
	}

	private static Vec3 shipWorld(ServerLevel sl, long shipId) {
		var opt = VsShipCache.get(sl, shipId);
		if (opt.isPresent()) return opt.get().pos();
		Object ship = VS2ReflectionHelper.getShipById(sl, shipId);
		return ship == null ? null : VS2ReflectionHelper.getShipPos(ship);
	}

	private static long myShipId(ServerLevel sl, BlockPos worldPosition) {
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
		return ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
	}

	public void onRemoved(ServerLevel sl, BlockPos worldPosition) {
		if (sl != null && worldPosition != null) {
			RadarRegistry.unregisterTracking(sl, worldPosition);
		}
	}

	public void save(CompoundTag tag) {
		if (tag == null) return;
		tag.putString("bvr_phase", phase.name());
		tag.putInt("bvr_shots", shotCount);
		tag.putInt("bvr_left", roundsLeft);
		tag.putInt("bvr_cool", coolLeft);
		tag.putInt("bvr_warm", warmLeft);
		tag.putInt("bvr_break", breakLeft);
		tag.putInt("bvr_sign", breakSign);
		tag.putLong("bvr_tgt", targetShipId);
		tag.putDouble("bvr_tx", tx);
		tag.putDouble("bvr_ty", ty);
		tag.putDouble("bvr_tz", tz);
	}

	public void load(CompoundTag tag) {
		if (tag == null) return;
		phase = parsePhase(tag.getString("bvr_phase"));
		shotCount = Math.max(0, tag.getInt("bvr_shots"));
		if (tag.contains("bvr_left")) {
			roundsLeft = Math.max(0, Math.min(BvrRadarGate.ROUNDS, tag.getInt("bvr_left")));
		} else {
			roundsLeft = BvrRadarGate.ROUNDS;
		}
		coolLeft = Math.max(0, tag.getInt("bvr_cool"));
		warmLeft = Math.max(0, tag.getInt("bvr_warm"));
		breakLeft = Math.max(0, tag.getInt("bvr_break"));
		breakSign = tag.getInt("bvr_sign") < 0 ? -1 : 1;
		targetShipId = tag.getLong("bvr_tgt");
		tx = tag.getDouble("bvr_tx");
		ty = tag.getDouble("bvr_ty");
		tz = tag.getDouble("bvr_tz");
	}

	private static BvrAirPhase parsePhase(String name) {
		if (name == null || name.isEmpty()) return BvrAirPhase.SEEK;
		if ("WARM".equals(name)) return BvrAirPhase.WARM;
		if ("FIRE".equals(name)) return BvrAirPhase.FIRE;
		if ("BREAK".equals(name)) return BvrAirPhase.BREAK;
		if ("WATCH".equals(name)) return BvrAirPhase.WATCH;
		if ("COOL".equals(name)) return BvrAirPhase.COOL;
		return BvrAirPhase.SEEK;
	}
}
