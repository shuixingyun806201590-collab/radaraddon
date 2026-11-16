package com.yourname.radaraddon.transition.rail;

import com.yourname.radaraddon.crane.rig.CraneRigMath;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

	/** What one drive node of the path says this tick (§3.12, gate-3 round 3 M3). */
	public enum DriveState {
		/** A plain rail, or a drive block with no shaft (all its face neighbours loaded). */
		NONE,
		/** A drive block with a shaft. */
		SHAFT,
		/** Cannot tell: the node's chunk, or one of its face neighbours' chunks, is not loaded. */
		UNKNOWN
	}

	/** Reads the drive nodes (by path index) this tick. */
	public interface DriveProbe {
		DriveState state(int node);

		/** Shaft RPM of a {@link DriveState#SHAFT} node. */
		float rpm(int node);
	}

	/** The path's drive this tick: shafted drive blocks, their target speed, and whether any drive node is unknown. */
	public record DriveRead(int drives, double vTarget, boolean unknown) {}

	/**
	 * Every drive node read now - not the path's flags, which a re-scan writes up to {@link RailPath} re-scan period
	 * later (gate-3 round 3: a brake whose chunk just unloaded must hold from that very tick). Several shafts: the larger
	 * |RPM| wins, equal magnitudes the larger value (same rule as CraneRigDrive.pick).
	 */
	public static DriveRead readDrives(RailPath path, DriveProbe probe) {
		int drives = 0;
		float rpm = 0.0F;
		boolean unknown = false;
		for (int i = 0; i < path.nodes(); i++) {
			if (!path.isDrive(i)) {
				continue;
			}
			DriveState s = probe.state(i);
			if (s == DriveState.UNKNOWN) {
				unknown = true;
			} else if (s == DriveState.SHAFT) {
				drives++;
				float r = probe.rpm(i);
				float ar = Math.abs(rpm), ab = Math.abs(r);
				rpm = ar != ab ? (ar > ab ? rpm : r) : Math.max(rpm, r);
			}
		}
		return new DriveRead(drives, drives > 0 ? CarriageDynamics.driveSpeed(rpm) : 0.0, unknown);
	}

	/** Two carriages closer than this along the rail are touching (§3.12). */
	public static final double MEET_EPS = 1.0e-3;

	/**
	 * A carriage's cells with their leading face points per travel direction and their along extents per yaw, computed
	 * once (gate-3 review H1; RAIL-2 §3.2).
	 */
	public static final class Leads {
		final int[][] cells;
		private final Map<Integer, double[][]> faces = new HashMap<>();
		private final Map<Integer, double[]> spans = new HashMap<>();

		public Leads(int[][] cells) {
			this.cells = cells;
		}

		double[][] faces(int[] dir) {
			return faces.computeIfAbsent(dir[0] * 9 + dir[1] * 3 + dir[2],
					key -> CarriageSweep.faces(CarriageSweep.leading(cells, dir), dir));
		}

		/** {@link #along} at yaw k on an {@code axis} line. */
		public double[] along(int k, int axis) {
			return spans.computeIfAbsent(Math.floorMod(k, 4) * 4 + axis, key -> CarriageMotion.along(cells, k, axis));
		}
	}

	/** A carriage on one line for {@link #lineTick}: id, u, v, mass and its along extents [min, max] from the anchor. */
	public static final class Body {
		public final int id;
		public double u, v;
		public final double m, min, max;
		/** {@link #v} was set by another carriage's meeting this tick. */
		public boolean hit;

		public Body(int id, double u, double v, double m, double min, double max) {
			this.id = id;
			this.u = u;
			this.v = v;
			this.m = m;
			this.min = min;
			this.max = max;
		}
	}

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

	/**
	 * One carriage's tick with the others on its line (§3.12, gate-3 review M1): a meeting is resolved by the smaller id
	 * for both ({@link CarriageDynamics#collide}; the other's speed is set and {@link Body#hit} marked), then
	 * {@link #tick}, then the position is clamped at contact - the speed is kept, so the next meeting check settles it.
	 * {@code self.u} / {@code self.v} are not changed; the result carries them.
	 */
	public static Result lineTick(RailPath path, int k, Leads leads, Body self, List<Body> line, int drives, double vTarget, double push,
			World world) {
		return lineTick(path, k, leads, self, line, new DriveRead(drives, vTarget, false), push, world);
	}

	/** {@link #lineTick} with the drive as read this tick ({@link #readDrives}). */
	public static Result lineTick(RailPath path, int k, Leads leads, Body self, List<Body> line, DriveRead drive, double push,
			World world) {
		double impact = 0.0;
		double v = self.v;
		for (Body o : line) {
			if (self.id < o.id && meeting(self.u + self.min, self.u + self.max, v, o.u + o.min, o.u + o.max, o.v, MEET_EPS)) {
				double[] nv = CarriageDynamics.collide(self.m, v, o.m, o.v);
				impact = Math.max(impact, Math.abs(v - o.v));
				v = nv[0];
				o.v = nv[1];
				o.hit = true;
			}
		}
		Result r = tick(path, k, leads, self.u, v, self.m, drive, push, world);
		double u1 = r.u(), v1 = r.v();
		Event ev = r.event();
		for (Body o : line) {
			double uc = CarriageSweep.carriageContact(self.u, u1, self.min, self.max, o.u + o.min, o.u + o.max);
			if (uc != u1) {
				u1 = uc;
				if (ev == Event.NONE || ev == Event.RELEASE) {
					ev = path.endAt(u1) == RailPath.End.RELEASE ? Event.RELEASE : Event.HIT;
				}
				// stopped by it and still closing in: the smaller id settles it now, not only at the next tick's start - a
				// leader that keeps moving would never be within reach of that check (gate-3 recheck M1)
				boolean ahead = o.u > self.u;
				if (self.id < o.id && (ahead ? v1 > o.v : o.v > v1)) {
					double[] nv = CarriageDynamics.collide(self.m, v1, o.m, o.v);
					impact = Math.max(impact, Math.abs(v1 - o.v));
					v1 = nv[0];
					o.v = nv[1];
					o.hit = true;
				}
			}
		}
		return new Result(u1, v1, ev, Math.max(impact, r.impact()));
	}

	/** Carriage-local unit direction of travel toward +u ({@code sign} = 1) or -u (-1) for quarter turn k. */
	public static int[] localDir(int k, int axis, int sign) {
		double[] q = RailPose.yaw(k);
		double[] inv = {q[0], -q[1], -q[2], -q[3]};
		double[] d = CraneRigMath.rotate(inv, axis == 0 ? sign : 0, 0, axis == 2 ? sign : 0);
		return new int[] {(int) Math.round(d[0]), 0, (int) Math.round(d[2])};
	}

	/**
	 * The carriage's span along the rail from the anchor, {a, b} = {@link #extents} [0], [1] (each cell ± 0.5); a
	 * carriage with no cells (the client before the structure arrives) counts as its anchor cell, {-0.5, 0.5}.
	 */
	public static double[] along(int[][] cells, int k, int axis) {
		if (cells == null || cells.length == 0) {
			return new double[] {-0.5, 0.5};
		}
		double[] ex = extents(cells, k, axis);
		return new double[] {ex[0], ex[1]};
	}

	/**
	 * The carriage's pose with the anchor at u (RAIL-2 §3.2, card review B1): supported over its span [u + a, u + b]
	 * ({@link RailPath#support}). Returns {ex, ey, ez, qw, qx, qy, qz, pitch}: E, q as {@link RailPose}, and the pitch
	 * (rise per block) the dynamics use too.
	 */
	public static double[] pose(RailPath path, int k, double u, double a, double b) {
		double[] sp = path.support(u, a, b);
		double[] q = RailPose.onRail(k, path.axis, sp[0]);
		double[] top = path.axis == 0 ? new double[] {u, sp[1], path.lateral + 0.5} : new double[] {path.lateral + 0.5, sp[1], u};
		double[] e = RailPose.entityOnRail(top, q);
		return new double[] {e[0], e[1], e[2], q[0], q[1], q[2], q[3], sp[0]};
	}

	/** World centre of local cell (lx, ly, lz) with the anchor at path position u, the carriage spanning [a, b]. */
	public static double[] world(RailPath path, int k, double u, double a, double b, double lx, double ly, double lz) {
		double[] p = pose(path, k, u, a, b);
		return RailPose.carriageWorld(new double[] {p[0], p[1], p[2]}, new double[] {p[3], p[4], p[5], p[6]}, lx, ly, lz);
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
		return tick(path, k, new Leads(cells), u, v, m, drives, vTarget, push, world);
	}

	/** {@link #tick} with the leading faces cached in {@code leads}. */
	public static Result tick(RailPath path, int k, Leads leads, double u, double v, double m, int drives, double vTarget, double push,
			World world) {
		return tick(path, k, leads, u, v, m, new DriveRead(drives, vTarget, false), push, world);
	}

	/**
	 * {@link #tick} with the drive as read this tick. At rest, with no push and no shafted drive, a carriage whose
	 * drive state is unknown (a drive node or its shaft side not loaded) or whose line runs into an unloaded chunk does
	 * not start by itself - that is where its brake may be (gate-3 review M3; nothing is remembered: state read per path
	 * node vanishes with the path's truncation). The slope is the pitch of the carriage's support (RAIL-2 §3.2) and v the
	 * speed along it: u (horizontal) advances by v·cosθ·dt (card review M4).
	 */
	public static Result tick(RailPath path, int k, Leads leads, double u, double v, double m, DriveRead drive, double push,
			World world) {
		int drives = drive.drives();
		double vTarget = drive.vTarget();
		if (v == 0.0 && push == 0.0 && drives == 0 && (drive.unknown() || path.unloadedStart || path.unloadedEnd)) {
			return new Result(u, 0.0, Event.NONE, 0.0);
		}
		double[] ab = leads.along(k, path.axis);
		double a = ab[0], b = ab[1];
		double[] sc = CarriageDynamics.sinCos(path.support(u, a, b)[0]);
		double[] r = CarriageDynamics.step(u, v, m, sc[0], sc[1], drives, vTarget, push);
		double u1 = u + (r[0] - u) * sc[1], v1 = r[1], impact = 0.0;
		Event ev = Event.NONE;
		if (u1 != u) {
			int[] dir = localDir(k, path.axis, u1 > u ? 1 : -1);
			// the pose (q, E) is worked out once per position, not once per face point (gate-3 review H1)
			double[] memo = {Double.NaN, 0, 0, 0, 1, 0, 0, 0};
			CarriageSweep.Pose pose = (uu, lx, ly, lz) -> {
				if (uu != memo[0]) {
					double[] p = pose(path, k, uu, a, b);
					memo[0] = uu;
					System.arraycopy(p, 0, memo, 1, 7);
				}
				return RailPose.carriageWorld(new double[] {memo[1], memo[2], memo[3]}, new double[] {memo[4], memo[5], memo[6], memo[7]},
						lx, ly, lz);
			};
			CarriageSweep.Solid solid = (x, y, z) -> !path.isRailBlock(x, y, z) && world.blocked(x, y, z);
			double uc = CarriageSweep.contact(u, u1, leads.faces(dir), pose, solid);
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
