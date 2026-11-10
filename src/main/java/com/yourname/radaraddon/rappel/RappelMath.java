package com.yourname.radaraddon.rappel;

/**
 * RP-1 (user 11-10 "做一个直升机的绳降"): the pure math of a rappel rope - a rope hung straight down (world) from a
 * rappel anchor on a helicopter (or anything), as long as the ground / deck below allows, climbed through the crane rope
 * climb (RIG-9) with a fast slide: let go of the keys and the player slides down at {@link #SPEED}; sneak brakes (vanilla
 * ladder hold); forward / jump climbs. Plain doubles (offline tests run it through javac). Top-level class.
 */
public final class RappelMath {
	private RappelMath() {}

	/** Longest rope (blocks); shorter than this is never hung (nothing to climb). */
	public static final double MAX_LENGTH = 48.0, MIN_LENGTH = 1.0;
	/** The rope starts this far under the anchor's bottom face (clear of the anchor's own shape). */
	public static final double START_DOWN = 0.05;
	/** Sliding down, blocks a tick (7 blocks/s); vanilla ladder physics already slides LADDER a tick of it. */
	public static final double SPEED = 0.35, LADDER = 0.15;
	/** Server: a player near a rappel rope counts as on it while not falling faster than this a tick (crane: 0.2). */
	public static final double DROP = 0.5;
	/** At the rope's end the feet hang at most this far under it (the hands on the last bit of rope). */
	public static final double HANG = 1.6;
	/** The rope's length is re-cast this often (ticks) on each side. */
	public static final int RECAST_TICKS = 4;

	/**
	 * The rope's length from the downward ray: {@code hit} the distance to the first ground / deck under the start
	 * (NaN or infinite: none within the ray); 0 below {@link #MIN_LENGTH} (no rope).
	 */
	public static double length(double hit) {
		double l = Double.isFinite(hit) ? Math.min(Math.max(hit, 0.0), MAX_LENGTH) : MAX_LENGTH;
		return l < MIN_LENGTH ? 0.0 : l;
	}

	/**
	 * Extra downward move this tick (>= 0) on top of the vanilla ladder slide: none while braking (sneak), climbing
	 * (forward / jump) or standing; otherwise {@code SPEED - LADDER}, never taking the feet lower than {@link #HANG}
	 * under the rope's bottom (the vanilla slide included).
	 */
	public static double extraDrop(boolean sneak, boolean climb, boolean onGround, double feetY, double bottomY) {
		if (sneak || climb || onGround) {
			return 0.0;
		}
		double room = feetY - (bottomY - HANG) - LADDER;
		return Math.max(0.0, Math.min(SPEED - LADDER, room));
	}

	/** How far up the feet go to hang at the rope's end (>= 0): feet lower than {@link #HANG} under its bottom. */
	public static double hangLift(double feetY, double bottomY) {
		return Math.max(0.0, bottomY - HANG - feetY);
	}

	/**
	 * Where the player at {@code pos} (feet) goes when the rope moves from a0..b0 to a1..b1 (top a, bottom b, world) and
	 * the helicopter turns by {@code dYaw} (MC degrees): the point held keeps its distance from the TOP (the anchor; the
	 * bottom moves with the ground under a flying helicopter), at most the new length; the player's horizontal offset
	 * from it turns with the helicopter. Returns the displacement {dx, dy, dz}.
	 */
	public static double[] followTop(double[] a0, double[] b0, double[] a1, double[] b1, double[] pos, double dYaw) {
		double[] d0 = sub(b0, a0);
		double l0 = Math.sqrt(dot(d0, d0));
		double s0 = l0 < 1e-9 ? 0.0 : Math.max(0.0, Math.min(l0, dot(sub(pos, a0), d0) / l0));
		double[] q0 = l0 < 1e-9 ? a0.clone() : add(a0, scale(d0, s0 / l0));
		double[] d1 = sub(b1, a1);
		double l1 = Math.sqrt(dot(d1, d1));
		double s1 = Math.min(s0, l1);
		double[] q1 = l1 < 1e-9 ? a1.clone() : add(a1, scale(d1, s1 / l1));
		double r = Math.toRadians(dYaw), c = Math.cos(r), s = Math.sin(r);
		double ox = pos[0] - q0[0], oz = pos[2] - q0[2];
		double rx = ox * c - oz * s, rz = ox * s + oz * c;
		return new double[] {q1[0] + rx - pos[0], q1[1] - q0[1], q1[2] + rz - pos[2]};
	}

	private static double[] sub(double[] a, double[] b) {
		return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
	}

	private static double[] add(double[] a, double[] b) {
		return new double[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
	}

	private static double[] scale(double[] a, double k) {
		return new double[] {a[0] * k, a[1] * k, a[2] * k};
	}

	private static double dot(double[] a, double[] b) {
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}
}
