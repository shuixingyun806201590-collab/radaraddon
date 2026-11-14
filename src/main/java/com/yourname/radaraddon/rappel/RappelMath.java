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
	 * RP-1 r2: a server tick's movement packets can be many client ticks (a lag spike), all applied before the server
	 * player's tick resets the fall: a player counted on a rope this many server ticks ago or less takes no fall damage.
	 */
	public static final int GRACE_TICKS = 10;
	/**
	 * RP-1 r2: the client draws a ship a few ticks behind the newest transform it got (VS render interpolation, not
	 * measured: 2-3 ticks assumed), each one-way trip rounds up on its own, and network jitter: this many ticks on top of
	 * the round trip.
	 */
	public static final int INTERP_TICKS = 7;

	/**
	 * RP-1 r2: how many server ticks back the server looks for the rope a player is on ({@link RappelTrail}): the
	 * player's round trip ({@code latencyMs}, ServerPlayer.latency) in ticks, rounded up, plus {@link #INTERP_TICKS};
	 * at most {@link RappelTrail#TICKS} (a round trip over 1.6 s).
	 */
	public static int trailTicks(int latencyMs) {
		int rtt = (int) Math.ceil(Math.max(0, latencyMs) / 50.0);
		return Math.min(RappelTrail.TICKS, rtt + INTERP_TICKS);
	}

	/** RP-1 r2: no fall damage for a player counted on a rope at server tick {@code lastOnRope} (Long.MIN_VALUE: never). */
	public static boolean forgiveFall(long now, long lastOnRope) {
		return lastOnRope != Long.MIN_VALUE && now - lastOnRope <= GRACE_TICKS && now >= lastOnRope;
	}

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

	/**
	 * RP-1 r3 (user 11-14 "我玩家在顶端时无法W向前走上飞机只能挂在那"): climbing off at the top. The anchor hangs under
	 * a beam outside the door, so at the rope's top the head meets the anchor while the feet are still about a block under
	 * the door sill, and the rope pulled the player back to its line (HOLD) - forward only pushed into the hull. Now, with
	 * the head within {@link #TOP_NEAR} of the rope's top (or above it), forward held and something to climb onto just
	 * ahead (the client probes {@link #TOP_AHEAD} past the body, terrain and ships), the player may leave the rope's line
	 * by up to {@link #TOP_REACH}: still on the rope (vanilla ladder climbing), they press against the hull, rise past the
	 * anchor under the beam and step onto the deck. The grip opens only over something to stand on ({@link #topRelease}: on
	 * the ground, or a floor within {@link #TOP_FLOOR} under the feet, off the line) - never short of the deck - and past
	 * {@link #TOP_REACH} the player is held there ({@link #topHold}). Elsewhere, as before.
	 */
	public static final double TOP_NEAR = 0.6, TOP_REACH = 2.0, TOP_AHEAD = 1.7, TOP_FLOOR = 0.6;   // a deck up to ~2 blocks from the rope

	/** The head ({@code headY}) at or near the rope's top ({@code topY}: the anchor's underside). */
	public static boolean atTop(double headY, double topY) {
		return headY >= topY - TOP_NEAR;
	}

	/** Climbing off at the top this tick: forward held, at the top, something ahead to climb onto. */
	public static boolean topOut(boolean forward, double headY, double topY, boolean somethingAhead) {
		return forward && somethingAhead && atTop(headY, topY);
	}

	/** Climbing off: let go - standing, or a floor within TOP_FLOOR under the feet - once off the rope's line. */
	public static boolean topRelease(boolean onGround, boolean floorUnder, double off) {
		return (onGround || floorUnder) && off > com.yourname.radaraddon.crane.CraneRopeClimbMath.HOLD;
	}

	/** Climbing off: the move pulling an offset (ox, oz) from the rope's line back to at most TOP_REACH: {dx, dz}. */
	public static double[] topHold(double ox, double oz) {
		double l = Math.sqrt(ox * ox + oz * oz);
		if (l <= TOP_REACH || l < 1e-9) {
			return new double[] {0.0, 0.0};
		}
		double k = TOP_REACH / l - 1.0;
		return new double[] {ox * k, oz * k};
	}

	/** How far from the rope's line the grip holds: CraneRopeClimbMath.LET_GO, or {@link #TOP_REACH} + 0.2 at the top. */
	public static double letGo(double headY, double topY) {
		return atTop(headY, topY) ? TOP_REACH + 0.2 : com.yourname.radaraddon.crane.CraneRopeClimbMath.LET_GO;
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
