package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.vs2.VsGrabInducer;
import com.yourname.radaraddon.vs2.VsGrabSpec;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * LIMB-PHYS path B (card 2026-11-23-limb-phys-vs-grab §10; {@code -Dradaraddon.limbPhys=join}, default off): a tentacle on a
 * ship that holds another ship holds it through the holding ship's VsGrabInducer - a spring-damper between the claw and
 * the held point, solved each physics substep on both ships, equal and opposite. The main thread publishes each tick
 * (VsGrabSpec): the claw point (at most {@link #STEP_MAX} on a tick) and its speed against the hull, the held point, the
 * rope's length - the real distance when it took hold, down to {@link #SLACK} over {@link #RAMP_TICKS} - and the force cap
 * (min(the HANG rope's cap, the lighter ship × {@link #CAP_ACCEL}), shared by every tentacle on that ship). The arm waits
 * for its load ({@link #pace}: card §12-1). It lets go ({@link Result#BROKEN}) after {@link #BREAK_TICKS} ticks stretched
 * over {@link #BREAK_OVER} and not closing in (not in the first {@link #GRACE_TICKS}), or either ship over
 * {@link #BREAK_SPEED} / {@link #BREAK_SPIN}. No renewal for 2 s: the physics drops it. Not on the own ship, not from the ground (the old HANG
 * there). Server thread; nothing saved. Top-level class.
 */
public final class LimbTentacleJoin {
	public static final boolean ON = "join".equalsIgnoreCase(System.getProperty("radaraddon.limbPhys", ""));
	public static final double SLACK = 0.2, STEP_MAX = 0.5, CAP_ACCEL = 40.0, BREAK_OVER = 3.0, BREAK_SPEED = 60.0, BREAK_SPIN = 6.0;
	/** Card §12-1: stretched up to PACE_FREE the arm moves freely, slower to PACE_STOP, past it its claw's aim stands. */
	public static final double PACE_FREE = 0.5, PACE_STOP = 2.0;
	public static final int RAMP_TICKS = 10, BREAK_TICKS = 20, GRACE_TICKS = 20;
	private static final double G = 9.81;

	/** What a tick's hold came to. */
	public enum Result { HELD, NOT_MINE, BROKEN }

	private static final class Hold {
		final long holder, target;
		final long start;
		final double from;
		Vec3 claw;
		int over;
		double stretch, lastStretch = Double.NaN;
		boolean capSaid;

		Hold(long holder, long target, long start, double from, Vec3 claw) {
			this.holder = holder;
			this.target = target;
			this.start = start;
			this.from = from;
			this.claw = claw;
		}
	}

	private static final Map<ServerLevel, Map<Long, Hold>> HOLDS = new WeakHashMap<>();

	private LimbTentacleJoin() {}

	/**
	 * The tentacle at {@code base} on {@code own} holds {@code target} at {@code heldLocal} (its shipyard) with its claw at
	 * {@code clawLocal} (own's shipyard); {@code clawWorld} / {@code heldWorld} the same points in the world now.
	 */
	static Result hold(ServerLevel level, BlockPos base, Object own, Vec3 clawLocal, Vec3 clawWorld, Object target, Vec3 heldLocal, Vec3 heldWorld) {
		long a = VsPhysics.shipId(own), b = VsPhysics.shipId(target);
		VsGrabInducer ind = a == b || a <= 0L || b <= 0L ? null : VsPhysics.grabController(own);
		if (ind == null) {
			release(level, base);
			return Result.NOT_MINE;
		}
		Map<Long, Hold> m = HOLDS.computeIfAbsent(level, l -> new HashMap<>());
		long key = base.asLong(), now = level.getGameTime();
		Hold h = m.get(key);
		if (h != null && (h.holder != a || h.target != b)) {
			release(level, base);
			h = null;
		}
		if (h == null) {
			h = new Hold(a, b, now, Math.max(SLACK, clawWorld.distanceTo(heldWorld)), clawLocal);
			m.put(key, h);
		}
		// the hold's own checks on the last physics step: stretched too long, either ship too fast
		double[] last = ind.last(key);
		if (last != null) {
			double st = last[0] - length(h, now);
			// over BREAK_OVER and not closing in (a shrinking stretch is the load coming: wait), not in the first GRACE_TICKS
			boolean closing = Double.isFinite(h.lastStretch) && st < h.lastStretch - 0.01;
			h.over = now - h.start >= GRACE_TICKS && st > BREAK_OVER && !closing ? h.over + 1 : 0;
			h.lastStretch = st;
			h.stretch = Math.max(0.0, st);
			if (h.over >= BREAK_TICKS || last[2] > BREAK_SPEED || last[4] > BREAK_SPEED || last[3] > BREAK_SPIN || last[5] > BREAK_SPIN) {
				com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[LIMB-PHYS] hold at {} let go: distance {} (rope {}), speeds {} / {} m/s, spins {} / {} rad/s",
						base.toShortString(), last[0], length(h, now), last[2], last[4], last[3], last[5]);
				release(level, base);
				return Result.BROKEN;
			}
		}
		// the claw at most STEP_MAX a tick (a jump of the arm is spread over ticks), its speed against the hull
		Vec3 step = clawLocal.subtract(h.claw);
		Vec3 claw = step.length() > STEP_MAX ? h.claw.add(step.normalize().scale(STEP_MAX)) : clawLocal;
		Vec3 v = claw.subtract(h.claw).scale(20.0);
		h.claw = claw;
		int share = 0;
		for (Hold o : m.values()) {
			share += o.target == b ? 1 : 0;
		}
		double ma = VsPhysics.inertiaMassOrNaN(own), mb = VsPhysics.inertiaMassOrNaN(target);
		double lighter = Double.isFinite(ma) && Double.isFinite(mb) ? Math.min(ma, mb) : Double.isFinite(mb) ? mb : 1.0e4;
		// card §12-2: min(the HANG rope's cap - LimbTentacleAnchor LIFT_LIGHTER of the held one's weight when it is the lighter,
		// PAIR_HEAVIER when the heavier -, the lighter × CAP_ACCEL); which one binds said once per hold
		double hang = Double.isFinite(mb) ? (Double.isFinite(ma) && mb > ma ? LimbTentacleAnchor.PAIR_HEAVIER : LimbTentacleAnchor.LIFT_LIGHTER) * mb * G : Double.POSITIVE_INFINITY;
		double own40 = lighter * CAP_ACCEL;
		double cap = Math.min(hang, own40) / Math.max(1, share);
		if (!h.capSaid) {
			h.capSaid = true;
			com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[LIMB-PHYS] hold at {} cap {} N: HANG {} N, lighter x {} = {} N ({} binds), masses {} / {} kg, share {}",
					base.toShortString(), Math.round(cap), Math.round(hang), CAP_ACCEL, Math.round(own40), hang < own40 ? "HANG" : "mass", Math.round(ma), Math.round(mb), share);
		}
		ind.put(key, new VsGrabSpec(b, claw.x, claw.y, claw.z, v.x, v.y, v.z, heldLocal.x, heldLocal.y, heldLocal.z, length(h, now), cap, System.nanoTime()));
		return Result.HELD;
	}

	/**
	 * Card §12-1: the share of its speed the claw's aim may move at for the hold at {@code base} - 1 while stretched up to
	 * {@link #PACE_FREE}, down to 0 at {@link #PACE_STOP} and past it (the aim waits for the load); 1 with no hold.
	 */
	static double pace(ServerLevel level, BlockPos base) {
		Map<Long, Hold> m = HOLDS.get(level);
		Hold h = m == null ? null : m.get(base.asLong());
		if (h == null) {
			return 1.0;
		}
		return Math.max(0.0, Math.min(1.0, (PACE_STOP - h.stretch) / (PACE_STOP - PACE_FREE)));
	}

	/** The rope's length now: from the distance when it took hold down to SLACK over RAMP_TICKS. */
	private static double length(Hold h, long now) {
		double k = Math.min(1.0, (now - h.start) / (double) RAMP_TICKS);
		return h.from + (SLACK - h.from) * k;
	}

	/** The tentacle at {@code base} holds nothing by this now. */
	static void release(ServerLevel level, BlockPos base) {
		Map<Long, Hold> m = HOLDS.get(level);
		Hold h = m == null ? null : m.remove(base.asLong());
		if (h != null) {
			VsGrabInducer ind = VsPhysics.grabController(VsPhysics.shipById(level, h.holder));
			if (ind != null) {
				ind.put(base.asLong(), null);
			}
		}
	}

	/** Holds now (tests). */
	public static int count() {
		int n = 0;
		for (Map<Long, Hold> m : HOLDS.values()) {
			n += m.size();
		}
		return n;
	}
}
