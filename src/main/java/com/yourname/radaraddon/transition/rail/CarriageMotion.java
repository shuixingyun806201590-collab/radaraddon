package com.yourname.radaraddon.transition.rail;

import com.yourname.radaraddon.crane.rig.CraneRigMath;

/**
 * CVBG-RAIL-1 §3.3 / §3.8 / §3.12: one server tick of a carriage on its rail - {@link CarriageDynamics#step}, then the
 * leading faces swept against the world ({@link CarriageSweep}; the path's own rails never block), then the rail's ends
 * ({@link RailPath#endAt}: a buffer or a truncated end stops, an open end releases). World queries come in through {@link World}; carriages on the same path are the entity's
 * (intervals, {@link CarriageSweep#carriageContact}). u is the world coordinate along the rail axis. Pure; top-level
 * class.
 */
public final class CarriageMotion {

	public enum Event {
		NONE,
		/** Ran into a solid / unloaded block. */
		HIT,
		/** Reached a buffer or a truncated end. */
		STOP,
		/** Ran off an open end: turn back into a ship. */
		RELEASE
	}

	/** What the carriage may run into. */
	public interface World {
		/** Solid (has collision) or unloaded at block (x, y, z); the path's own rails are excluded by the caller here. */
		boolean blocked(int x, int y, int z);
	}

	/** One tick's outcome: new u, v, the event and the speed at the impact (0 if none; for the sound). */
	public record Result(double u, double v, Event event, double impact) {}

	private CarriageMotion() {}

	/**
	 * An open end whose release may not be tried now (a refused try cools down, a rolled-back one waits for a click:
	 * {@link ReleaseRetry}): the end holds like a buffer - the anchor at the margin, standing still.
	 */
	public static Result holdAtEnd(RailPath path, Result r) {
		double u = Math.max(path.uMin() - RailPath.END_MARGIN, Math.min(path.uMax() + RailPath.END_MARGIN, r.u()));
		return new Result(u, 0.0, Event.STOP, r.impact());
	}

	/**
	 * Two carriages on one line meet now (§3.12, design check M2): their intervals [min, max] along the rail are at most
	 * {@code eps} apart and they close in. The smaller entity id resolves the collision for both.
	 */
	public static boolean meeting(double min, double max, double v, double otherMin, double otherMax, double otherV, double eps) {
		if (otherMin >= max - eps && otherMin - max <= eps) {
			return v > otherV;                        // the other is ahead (+u)
		}
		if (otherMax <= min + eps && min - otherMax <= eps) {
			return otherV > v;                        // the other is behind
		}
		return false;
	}

	/** Carriage-local unit direction of travel toward +u ({@code sign} = 1) or -u (-1) for quarter turn k. */
	public static int[] localDir(int k, int axis, int sign) {
		double[] q = RailPose.yaw(k);
		double[] inv = {q[0], -q[1], -q[2], -q[3]};
		double[] d = CraneRigMath.rotate(inv, axis == 0 ? sign : 0, 0, axis == 2 ? sign : 0);
		return new int[] {(int) Math.round(d[0]), 0, (int) Math.round(d[2])};
	}

	/** World centre of local cell (lx, ly, lz) with the anchor at path position u. */
	public static double[] world(RailPath path, int k, double u, double lx, double ly, double lz) {
		double[] q = RailPose.onRail(k, path.axis, path.slope(u));
		double[] e = RailPose.entityOnRail(path.point(u), q);
		return RailPose.carriageWorld(e, q, lx, ly, lz);
	}

	/**
	 * Extents of the cells relative to the anchor at yaw k (pitch ignored), each cell ± 0.5: {alongMin, alongMax,
	 * acrossMin, acrossMax, yMin, yMax} - along / across the rail axis, y up.
	 */
	public static double[] extents(int[][] cells, int k, int axis) {
		double[] q = RailPose.yaw(k);
		double[] out = {Double.MAX_VALUE, -Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE};
		for (int[] c : cells) {
			double[] r = CraneRigMath.rotate(q, c[0], c[1], c[2]);
			double along = axis == 0 ? r[0] : r[2], across = axis == 0 ? r[2] : r[0];
			out[0] = Math.min(out[0], along - 0.5);
			out[1] = Math.max(out[1], along + 0.5);
			out[2] = Math.min(out[2], across - 0.5);
			out[3] = Math.max(out[3], across + 0.5);
			out[4] = Math.min(out[4], r[1] - 0.5);
			out[5] = Math.max(out[5], r[1] + 0.5);
		}
		return out;
	}

	/**
	 * One tick. {@code cells} = carriage-local cells (anchor = 0,0,0); {@code drives} / {@code vTarget} / {@code push}
	 * as {@link CarriageDynamics#step}.
	 */
	public static Result tick(RailPath path, int k, int[][] cells, double u, double v, double m, int drives, double vTarget, double push,
			World world) {
		double[] sc = CarriageDynamics.sinCos(path.slope(u));
		double[] r = CarriageDynamics.step(u, v, m, sc[0], sc[1], drives, vTarget, push);
		double u1 = r[0], v1 = r[1], impact = 0.0;
		Event ev = Event.NONE;
		if (u1 != u) {
			int[] dir = localDir(k, path.axis, u1 > u ? 1 : -1);
			int[][] lead = CarriageSweep.leading(cells, dir);
			CarriageSweep.Pose pose = (uu, lx, ly, lz) -> world(path, k, uu, lx, ly, lz);
			CarriageSweep.Solid solid = (x, y, z) -> !path.isRailBlock(x, y, z) && world.blocked(x, y, z);
			double uc = CarriageSweep.contact(u, u1, lead, dir, pose, solid);
			if (uc != u1) {
				impact = Math.abs(v1);
				v1 = CarriageDynamics.impact(v1);
				u1 = uc;
				ev = Event.HIT;
			}
		}
		RailPath.End end = path.endAt(u1);
		if (end == RailPath.End.RELEASE) {
			return new Result(u1, v1, Event.RELEASE, impact);
		}
		if (end == RailPath.End.STOP) {
			impact = Math.max(impact, Math.abs(v1));
			v1 = CarriageDynamics.impact(v1);
			u1 = path.clampToStops(u1);
			ev = Event.STOP;
		}
		return new Result(u1, v1, ev, impact);
	}
}
