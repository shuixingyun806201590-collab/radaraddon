package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crane.rig.CraneRigServo;
import com.yourname.radaraddon.vs2.VsPhysics;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * LIMB-10 (user 11-18 「装上了机械爪 此时自动识别成非移动模块也就是机械触手」): one tentacle's controller (server, on its base
 * block entity, not saved: a restarted server finds the tentacle as it was left, holding its angles). Orders: aim the claw's
 * grip point at a world point (optionally pointing along a direction), go back to the pose it was built in, open or close
 * the claw. Every server tick while it has an order: the target into the limb's own frame (a ship's: its shipyard, the
 * ship's pose now), {@link LimbTentacleIK} from the last solution, the joints driven there (LimbBaseBlockEntity#coreDrive,
 * at the order's speed) and the angles with the claw sent to the clients (LimbJointsPacket). Top-level class.
 */
public final class LimbTentacle {
	/** The claw opens / closes this much a tick (0..1: about 0.4 s). */
	public static final float CLAW_STEP = 0.125F;
	/** Joint speeds (deg/s): moving to a point; a strike (LIMB-10 B: slam, fling, sting). */
	public static final double SPEED = 150.0, SPEED_FAST = 540.0;
	/** Orders. */
	public static final int NONE = 0, AIM = 1, REST = 2;

	private int mode = NONE;
	@Nullable
	private Vec3 target, approach;
	private double speed = SPEED;
	private float clawWant, claw;
	@Nullable
	private double[] values;
	private double residual = Double.NaN;
	@Nullable
	private Vec3 grip;

	/** Aim the grip point at world point {@code at}; with {@code dir} (world, any length; null: any) the claw pointing that way. */
	public void aim(Vec3 at, @Nullable Vec3 dir, double degPerSec) {
		mode = AIM;
		target = at;
		approach = dir == null || dir.lengthSqr() < 1.0e-9 ? null : dir.normalize();
		speed = degPerSec;
	}

	/** Back to the pose it was built in (every joint at 0). */
	public void rest() {
		mode = REST;
		target = null;
		approach = null;
		speed = SPEED;
	}

	/** Open ({@code true}) or close the claw. */
	public void claw(boolean open) {
		clawWant = open ? 1.0F : 0.0F;
	}

	public int mode() {
		return mode;
	}

	/** How far the claw is open now (0 closed .. 1 open). */
	public float clawNow() {
		return claw;
	}

	/** The last aim's distance from the target (blocks; NaN: not aiming). */
	public double residual() {
		return residual;
	}

	/** The claw's grip point now (world; the joints as they are), null before the first tick. */
	@Nullable
	public Vec3 grip() {
		return grip;
	}

	/** The world point aimed at (null: none). */
	@Nullable
	public Vec3 target() {
		return target;
	}

	/** One server tick (LimbBaseBlockEntity#tick, before the joints follow): solve, drive, tell the clients. */
	void tick(ServerLevel level, LimbBaseBlockEntity be, CraneRigServo s) {
		int[][] h = be.hinges();
		int[] cell = be.footCell();
		if (h.length == 0 || cell == null) {
			return;
		}
		BlockPos pos = be.getBlockPos();
		int f2 = be.facing().get2DDataValue();
		double[] gripRest = LimbTentacleIK.gripRest(f2, cell);
		Object ship = VsPhysics.shipAt(level, pos);
		claw += Math.max(-CLAW_STEP, Math.min(CLAW_STEP, clawWant - claw));
		grip = toWorld(ship, pos, LimbTentacleIK.forward(f2, h, s.values(), gripRest, null, null));
		if (mode == NONE) {
			return;
		}
		if (values == null || values.length != 2 * h.length) {
			values = s.values().clone();
		}
		if (mode == AIM && target != null) {
			Vec3 local = ship == null ? target : VsPhysics.pointToLocal(ship, target, false);
			Vec3 dir = approach == null ? null : ship == null ? approach : VsPhysics.directionToLocal(ship, approach, false);
			if (local == null) {
				return;   // the ship's pose not readable this tick: hold
			}
			double[] t = {local.x - pos.getX(), local.y - pos.getY(), local.z - pos.getZ()};
			double[] a = dir == null || dir.lengthSqr() < 1.0e-9 ? null : new double[] {dir.normalize().x, dir.normalize().y, dir.normalize().z};
			residual = LimbTentacleIK.solve(f2, h, gripRest, values, t, a);
		} else if (mode == REST) {
			java.util.Arrays.fill(values, 0.0);
			residual = Double.NaN;
		}
		be.coreSpeed(speed);
		be.coreDrive(values, level.getGameTime() + LimbCoreWalker.HOLD_TICKS);
		LimbJointsPacket.send(level, pos, new long[] {pos.asLong()}, new double[][] {values}, new float[] {clawWant});
	}

	/** A point of the limb's frame (relative to the base block's corner) in the world. */
	@Nullable
	static Vec3 toWorld(@Nullable Object ship, BlockPos base, double[] p) {
		Vec3 local = new Vec3(base.getX() + p[0], base.getY() + p[1], base.getZ() + p[2]);
		return ship == null ? local : VsPhysics.pointToWorld(ship, local, false);
	}
}
