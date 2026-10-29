package com.yourname.radaraddon.ai.ship;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.verr1.taov.mixinduck.ICannonAccess;
import com.yourname.radaraddon.firecontrol.MunitionLoadout;
import com.yourname.radaraddon.firecontrol.MunitionProbe;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountInterfaceBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * One real gun of a hull the ship AI flies (SH-3, user 10-29 "火炮用船上真实的 CBC 炮"), seen through TAOV's cannon duck
 * {@code ICannonAccess}: a CBC cannon mount (TAOV mixes the duck into CannonMountBlockEntity; a TAOV "structure turret" is such a mount
 * with a cannon_companion bearing shell that only follows its yaw), or our ordinance_tel (implements the duck; its CBC cannon rides the
 * turret, TK-005). Laid as TAOV's own cannon controller lays a mount (CannonControllerBlockEntity.tickRotation: speed = clamp(-ROT_SPEED *
 * error / SMOOTH, +-ROT_SPEED) into the mount's CBC yaw / pitch interfaces, yaw less the hull's own yaw rate, pitch sign by the mount's
 * initial direction); a tel takes the angles straight (its own servo slews). What is in the breech is read from the mounted cannon
 * (MunitionProbe.probeFromPoce: powder charge in blocks/tick, the shell's gravity and drag, the muzzle); nothing is loaded by the AI (user
 * 10-29: "炮里没弹就不打；能自动装填的用其机构，不凭空造弹"). Fired with the 15 then 0 redstone pulse TAOV uses (taov$fire). Top-level class.
 */
public final class ShipGunAccess {
	public static final int KIND_MOUNT = 1, KIND_TURRET = 2, KIND_TEL = 3;
	static final long PROBE_EVERY = 10;
	/** TAOV CannonControllerBlockEntity defaults: rotationSpeed 100, smoothAngle 20. */
	static final double ROT_SPEED = 100, SMOOTH = 20, PITCH_MIN = -85, PITCH_MAX = 85, MIN_RELOAD_S = 1.0;

	final ICannonAccess gun;
	public final BlockPos pos;
	public final int kind;
	MunitionLoadout load;
	/** Tick of the last breech reading; -1 = read on the next tick (never subtract from Long.MIN_VALUE: it overflows). */
	private long probedAt = -1;
	double cmdYaw = Double.NaN, cmdPitch = Double.NaN;
	long lastFire = -100000;
	private boolean driving;
	public String why = "";
	/** Shots taken while not laid on the command (ShipGuns never asks for one; counted for the tests). */
	public int firedUnlaid;

	ShipGunAccess(ICannonAccess gun, BlockPos pos, int kind) {
		this.gun = gun;
		this.pos = pos.immutable();
		this.kind = kind;
	}

	public String kindLabel() {
		return kind == KIND_TEL ? "转台" : kind == KIND_TURRET ? "结构炮塔" : "炮座";
	}

	boolean gone() {
		return gun.taov$isRemoved();
	}

	boolean assembled() {
		return !gun.taov$isRemoved() && gun.taov$isAssembled() && gun.taov$canAutoControl();
	}

	/** The CBC cannon contraption this gun fires: the mount's own, or the first one riding the turret's levels. */
	PitchOrientedContraptionEntity cannon() {
		if (kind != KIND_TEL) {
			PitchOrientedContraptionEntity p = gun.taov$getContraption();
			return p != null && p.isAlive() && p.getContraption() instanceof MountedBigCannonContraption ? p : null;
		}
		if (!(gun instanceof OrdinanceTelBlockEntity tel)) return null;
		AbstractContraptionEntity moved = tel.moved();
		if (moved == null || !moved.isAlive()) return null;
		for (AbstractContraptionEntity level : OrdinanceTelNestOps.tree(moved)) {
			for (Entity e : level.getPassengers()) {
				if (e instanceof PitchOrientedContraptionEntity p && p.isAlive() && p.getContraption() instanceof MountedBigCannonContraption) return p;
			}
		}
		return null;
	}

	void probe(long now) {
		if (probedAt >= 0 && now - probedAt < PROBE_EVERY) return;
		probedAt = now;
		PitchOrientedContraptionEntity p = cannon();
		load = p == null ? null : MunitionProbe.probeFromPoce(pos, p);
	}

	/** A shell and powder in the breech (MunitionProbe's CBC reading: "CBC药<power>×<pieces> <shell> ..."; CBCMS reads count as loaded when not vacant). */
	boolean loaded() {
		if (load == null || !load.fromCbc() || MunitionProbe.isVacant(load) || !(load.charge() > 0)) return false;
		String lab = load.label();
		if (lab == null) return false;
		int at = lab.indexOf('×');
		if (at < 0) return true;
		int sp = lab.indexOf(' ', at);
		if (sp < 0) return false;
		String pieces = lab.substring(at + 1, sp);
		int next = lab.indexOf(' ', sp + 1);
		String shell = next < 0 ? lab.substring(sp + 1) : lab.substring(sp + 1, next);
		return !pieces.equals("0") && !shell.equals("?") && !shell.isEmpty();
	}

	public double cmdYaw() {
		return cmdYaw;
	}

	public double cmdPitch() {
		return cmdPitch;
	}

	public Vec3 muzzle(ServerLevel l) {
		if (load != null && load.muzzleHint() != null) return load.muzzleHint();
		return VsShipCache.getBlockWorldPos(l, pos).add(0, 2, 0);
	}

	/** Lay the gun on ship-frame TAOV angles (degrees) this tick; {@code omegaYDeg} is the hull's yaw rate (deg/s, world +Y). */
	void lay(double yaw, double pitch, double omegaYDeg) {
		pitch = Math.max(PITCH_MIN, Math.min(PITCH_MAX, pitch));
		cmdYaw = yaw;
		cmdPitch = pitch;
		driving = true;
		CannonMountInterfaceBlockEntity yawIf = gun.taov$getYawInterface(), pitchIf = gun.taov$getPitchInterface();
		if (yawIf == null || pitchIf == null) {
			// our ordinance_tel: its servo slews toward the angles
			gun.taov$setYaw((float) yaw);
			gun.taov$setPitch((float) pitch);
			return;
		}
		double yawSpeed = rate(yaw, gun.taov$getYaw()) - omegaYDeg;
		double pitchSpeed = rate(pitch, gun.taov$getPitch());
		Direction dir = gun.taov$getInitialDirection();
		boolean flag = dir != null && (dir.getAxisDirection() == Direction.AxisDirection.POSITIVE) == (dir.getAxis() == Direction.Axis.X);
		float sgn = flag ? -1.0F : 1.0F;
		yawIf.setSpeed((float) yawSpeed);
		pitchIf.setSpeed(sgn * (float) pitchSpeed);
	}

	/** Stop driving (once) when there is nothing to lay on. */
	void idle() {
		if (!driving) return;
		driving = false;
		cmdYaw = Double.NaN;
		cmdPitch = Double.NaN;
		CannonMountInterfaceBlockEntity yawIf = gun.taov$getYawInterface(), pitchIf = gun.taov$getPitchInterface();
		if (yawIf != null) yawIf.setSpeed(0);
		if (pitchIf != null) pitchIf.setSpeed(0);
	}

	public boolean onTarget() {
		return !Double.isNaN(cmdYaw) && ShipGunMath.onTarget(gun.taov$getYaw(), gun.taov$getPitch(), cmdYaw, cmdPitch, ShipGunMath.ON_TARGET_DEG);
	}

	double reloadS() {
		return Math.max(MIN_RELOAD_S, gun.taov$getReloadTime());
	}

	boolean fire(long now) {
		if (!onTarget()) firedUnlaid++;
		gun.taov$fire(15, true);
		gun.taov$fire(0, true);
		lastFire = now;
		probedAt = -1;
		return true;
	}

	static double rate(double target, double current) {
		double err = ShipGunMath.wrapDeg(target - current);
		double v = -ROT_SPEED * err / SMOOTH;
		return v > ROT_SPEED ? ROT_SPEED : v < -ROT_SPEED ? -ROT_SPEED : v;
	}
}
