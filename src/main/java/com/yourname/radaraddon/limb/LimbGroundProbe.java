package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.vehicle.wheel.WheelLevelProbe;
import com.yourname.radaraddon.vs2.VsFootInducer;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * LIMB-3 R2, server main thread: one walking leg's ground this tick ({@link LimbGround}), sampled from the world's loaded
 * blocks ({@link WheelLevelProbe}: the top of the highest solid block of a column within reach) the way the offline
 * walker samples its height map ({@code tools/ai/test_limb_walk.py}, same points, same order):
 * <ul>
 *   <li>under the foot; where it lands with its foothold ({@link LimbLegControl#landingHeld}, below the hip by its height,
 *       the body's velocity until then); the highest ground within the foot's radius of each point of its path
 *       ({@link LimbAdapt#PATH_SAMPLES}); the footholds around the plain landing ({@link LimbAdapt#HOLD_SAMPLES});</li>
 *   <li>the reaches: from the hip along the leg (the body's down) to where the foot would rest on each, the ship as it is;</li>
 *   <li>the slope the body follows ({@link LimbAdapt#plane} over the ship's legs, {@link VsFootInducer#groundAlong}) and how
 *       far this hip hangs below the hips' centroid.</li>
 * </ul>
 * Columns are read once per tick per probe (a leg's samples share columns). Unloaded = NaN (the control treats it as flat).
 * Top-level class.
 */
public final class LimbGroundProbe {
	/** A column is searched from this far above the foot centre (a step, a log; a trunk reads as this high) down to this far below. */
	static final double UP = 3.0, DOWN = 5.0;
	/** The body's up below this (world y share) counts as this: the reaches stay finite on a steep tilt. */
	static final double UP_MIN = 0.3;

	private final WheelLevelProbe probe;
	private final Map<Long, Double> tops = new HashMap<>();
	private double yTop, yBottom;

	public LimbGroundProbe(ServerLevel level) {
		this.probe = new WheelLevelProbe(level);
	}

	/**
	 * Samples leg {@code leg} of the base at {@code base} (facing {@code facing2d}) on {@code ship} into {@code gr}; {@code g}
	 * its gait this tick (stride and hip yaw already steered), {@code ctl} its control (foothold, height), {@code foot} the
	 * foot centre (shipyard), {@code ramp} the walk's ramp, {@code secondsLeft} until the swing lands (0 standing),
	 * {@code hNom} the plan's height. Returns the ground this leg stands on (stance) or will land on (swing) for its spec;
	 * NaN = none (not a loaded ship / no ground).
	 */
	public double sample(Object ship, BlockPos base, int facing2d, LimbLeg leg, LimbGaitParams g, LimbLegControl ctl, double[] foot, double ramp,
			boolean swing, double secondsLeft, double hNom, @Nullable VsFootInducer feet, LimbGround gr) {
		return sample(ship, base, facing2d, leg, g, ctl, foot, ramp, swing, secondsLeft, hNom, feet, 0.0, gr);
	}

	/** R3c: as above with the body pitched {@code pitch} (slope per block forward, + nose up; LimbPose#slope) on the legs' plane. */
	public double sample(Object ship, BlockPos base, int facing2d, LimbLeg leg, LimbGaitParams g, LimbLegControl ctl, double[] foot, double ramp,
			boolean swing, double secondsLeft, double hNom, @Nullable VsFootInducer feet, double pitch, LimbGround gr) {
		gr.pitch = Double.isFinite(pitch) ? pitch : 0.0;
		Vec3 upW = VsPhysics.directionToWorld(ship, new Vec3(0, 1, 0), false);
		Vec3 fw = VsPhysics.pointToWorld(ship, new Vec3(foot[0], foot[1], foot[2]), false);
		if (upW == null || fw == null || !Double.isFinite(fw.y)) {
			clear(gr);
			return Double.NaN;
		}
		double upY = Math.max(UP_MIN, upW.y / Math.max(1.0e-9, upW.length()));
		yTop = fw.y + UP;
		yBottom = fw.y - DOWN;
		tops.clear();
		// Landing offsets already include the mounting angle. Sample them in the common walk frame.
		double[] f0 = LimbKinematics.rotateYaw(LimbKinematics.forward(facing2d), leg.mountYaw() - g.mountTurn());
		double fx = f0[0] * g.dir, fz = f0[2] * g.dir, rx = -fz, rz = fx;
		double hx = base.getX() + leg.hip[0], hy = base.getY() + leg.hip[1], hz = base.getZ() + leg.hip[2];
		Vec3 hw = VsPhysics.pointToWorld(ship, new Vec3(hx, hy, hz), false);
		Vec3 v = VsPhysics.linearVelocity(ship);
		if (hw == null) {
			clear(gr);
			return Double.NaN;
		}
		double gNow = top(fw.x, fw.z);
		double[] land = LimbLegControl.landing(g), lh = ctl.landingHeld(g, ramp, secondsLeft);   // R3f: turning on the spot, on its arc
		double hLand = Double.isFinite(ctl.height) ? ctl.height : hNom, lead = Math.max(0.0, secondsLeft);
		// R3: the foot out from under the hip (the ramp does not scale it); R3f: turning on the spot, where it lands on its arc
		double[] o = g.spinMax > 0.0 ? LimbLegControl.outAt(g, ramp, leg, secondsLeft) : LimbLegControl.outAt(g, ramp, leg);
		Vec3 lw = toWorld(ship, hx, hy, hz, fx, fz, rx, rz, lh[0] * ramp + o[0], lh[1] * ramp + o[1], -hLand);
		if (lw == null) {
			clear(gr);
			return Double.NaN;
		}
		double lx = lw.x + v.x * lead, lz = lw.z + v.z * lead;
		double gLand = top(lx, lz);
		// the footholds around the plain landing, along the foot's path
		for (int k = 0; k < LimbAdapt.HOLD_SAMPLES; k++) {
			double d = LimbAdapt.holdAt(k);
			Vec3 hb = toWorld(ship, hx, hy, hz, fx, fz, rx, rz, (land[0] + lh[2] * d) * ramp + o[0], (land[1] + lh[3] * d) * ramp + o[1], -hLand);
			gr.hold[k] = hb == null ? Double.NaN : top(hb.x + v.x * lead, hb.z + v.z * lead);
		}
		// the path: the highest ground within the foot's radius of each sample
		double pdx = lx - fw.x, pdz = lz - fw.z, plen = Math.hypot(pdx, pdz);
		double ux = plen > 1.0e-6 ? pdx / plen : 0.0, uz = plen > 1.0e-6 ? pdz / plen : 0.0;
		for (int k = 0; k < LimbAdapt.PATH_SAMPLES; k++) {
			double t = LimbAdapt.pathAt(k), sx = fw.x + pdx * t, sz = fw.z + pdz * t, gk = Double.NaN;
			for (int m = -2; m <= 2; m++) {
				for (int m2 = -1; m2 <= 1; m2++) {
					double c = top(sx + ux * m * 0.45 * LimbLeg.RADIUS - uz * m2 * 0.9 * LimbLeg.RADIUS,
							sz + uz * m * 0.45 * LimbLeg.RADIUS + ux * m2 * 0.9 * LimbLeg.RADIUS);
					gk = Double.isFinite(c) && !(c <= gk) ? c : gk;
				}
			}
			gr.path[k] = Double.isFinite(gk) ? (hw.y - gk - LimbLeg.RADIUS) / upY : Double.NaN;
		}
		// the slope the body follows, this hip against the hips' centroid
		double[][] ga = feet == null ? null : feet.groundAlong();
		double[] pl = ga == null || ga[0].length == 0 ? null : LimbAdapt.plane(ga[0], ga[1], ga[0].length, leg, LimbPose.planeSlope(gr.pitch));
		Vec3 cw = toWorld(ship, hx, hy, hz, fx, fz, rx, rz, -g.along, -g.side, 0.0);
		gr.slope = LimbAdapt.planeSlope(pl);
		gr.planeHip = LimbAdapt.planeAt(pl, LimbLegControl.footAlong(g), g.along);   // R3c: the levelling holds the hip to the pitch
		gr.ground(gNow, gLand).legs(LimbAdapt.planeRef(pl), LimbAdapt.planeAt(pl, LimbLegControl.footAlong(g)), LimbAdapt.planeDeep(pl), cw == null ? 0.0 : cw.y - hw.y);
		Vec3 yn = VsPhysics.pointToWorld(ship, new Vec3(foot[0], hy, foot[2]), false);
		Vec3 yl = toWorld(ship, hx, hy, hz, fx, fz, rx, rz, lh[0] * ramp + o[0], lh[1] * ramp + o[1], 0.0);
		gr.reach(yn == null ? Double.NaN : (yn.y - gNow - LimbLeg.RADIUS) / upY, yl == null ? Double.NaN : (yl.y - gLand - LimbLeg.RADIUS) / upY);
		return swing ? gLand : gNow;
	}

	/** World point of a walk-frame offset (forward, right, up) from the hip (shipyard). */
	@Nullable
	private static Vec3 toWorld(Object ship, double hx, double hy, double hz, double fx, double fz, double rx, double rz, double fwd, double right,
			double up) {
		return VsPhysics.pointToWorld(ship, new Vec3(hx + fx * fwd + rx * right, hy + up, hz + fz * fwd + rz * right), false);
	}

	/** Column top under world x / z (this tick's window), NaN = none / not loaded. */
	private double top(double x, double z) {
		if (!Double.isFinite(x) || !Double.isFinite(z)) {
			return Double.NaN;
		}
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		long key = BlockPos.asLong(bx, 0, bz);
		Double got = tops.get(key);
		if (got == null) {
			got = probe.top(bx + 0.5, bz + 0.5, yTop, yBottom);
			tops.put(key, got);
		}
		return got;
	}

	private static void clear(LimbGround gr) {
		gr.ground(Double.NaN, Double.NaN).legs(Double.NaN, Double.NaN, Double.NaN, 0.0).reach(Double.NaN, Double.NaN);
		gr.slope = 0.0;
		gr.planeHip = Double.NaN;
		java.util.Arrays.fill(gr.path, Double.NaN);
		java.util.Arrays.fill(gr.hold, Double.NaN);
	}
}
