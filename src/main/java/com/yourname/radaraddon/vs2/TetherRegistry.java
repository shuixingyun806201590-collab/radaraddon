package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;

/**
 * GRP-1 / TK-021 main thread &lt;-&gt; physics thread hand-off for ropes between ships (thread-safe, top-level):
 * <ul>
 *   <li>links, by the ship that computes them, then rope id; a link the main thread stopped publishing lets go after
 *       {@link #LINK_STALE_NANOS};</li>
 *   <li>every roped ship's own snapshot WITH its inverse inertia (TK-021 fact 10: the deck snapshots have none), unused
 *       after {@link #BODY_STALE_NANOS};</li>
 *   <li>reactions posted to the other ship, drained by its own inducer (at most one physics step late);</li>
 *   <li>per-rope reports for the winch and the debug list.</li>
 * </ul>
 * Not {@code DeckRegistry}: its snapshots lack inertia and its deck inducer drops reactions on a static ship.
 */
public final class TetherRegistry {
	private TetherRegistry() {}

	/** Server lag spikes of 2 s are common (CraneLoadRegistry): a shorter expiry drops the rope on every spike. */
	public static final long LINK_STALE_NANOS = 3_000_000_000L;
	public static final long BODY_STALE_NANOS = 250_000_000L;
	/** A ship the main thread has not touched for this long has no rope: its inducer returns before reading the body. */
	public static final long ACTIVE_NANOS = 3_000_000_000L;
	/** Reactions waiting longer than this between two drains are dropped, not applied as one batch. */
	public static final long REACTION_GAP_NANOS = 100_000_000L;

	private static final Map<Long, Map<Long, TetherLink>> LINKS = new ConcurrentHashMap<>();
	private static final Map<Long, DeckSnapshot> BODIES = new ConcurrentHashMap<>();
	private static final Map<Long, double[]> REACTIONS = new ConcurrentHashMap<>();
	private static final Map<Long, TetherReport> REPORTS = new ConcurrentHashMap<>();
	/** Rope id -> the one ship whose map holds its link (a rope is never computed by both ends). */
	private static final Map<Long, Long> OWNER = new ConcurrentHashMap<>();
	private static final Map<Long, Long> ACTIVE = new ConcurrentHashMap<>();
	private static final Map<Long, Long> DRAINED = new ConcurrentHashMap<>();

	/** Main thread: the rope's link, on its computing ship only (an entry left under another ship is removed first). */
	public static void publish(TetherLink link) {
		if (link == null || link.computeShip <= 0) return;
		Long prev = OWNER.put(link.id, link.computeShip);
		if (prev != null && prev != link.computeShip) withdraw(prev, link.id);
		LINKS.computeIfAbsent(link.computeShip, k -> new ConcurrentHashMap<>()).put(link.id, link);
	}

	public static void withdraw(long computeShip, long id) {
		Map<Long, TetherLink> m = computeShip > 0 ? LINKS.get(computeShip) : null;
		if (m != null) m.remove(id);
		OWNER.remove(id, computeShip);
	}

	/** A rope is gone: its link (on any ship) and its report. */
	public static void forgetRope(long id) {
		for (Map<Long, TetherLink> m : LINKS.values()) m.remove(id);
		OWNER.remove(id);
		REPORTS.remove(id);
	}

	/** Main thread, every tick, for each ship at a rope end. */
	public static void touch(long ship, long now) {
		if (ship > 0) ACTIVE.put(ship, now);
	}

	/** Physics thread: does this ship still take part in a rope (else its inducer returns at once)? */
	public static boolean active(long ship, long now) {
		Long t = ship > 0 ? ACTIVE.get(ship) : null;
		return t != null && now - t <= ACTIVE_NANOS;
	}

	public static Map<Long, TetherLink> links(long ship) {
		Map<Long, TetherLink> m = LINKS.get(ship);
		return m == null ? Map.of() : m;
	}

	public static boolean fresh(@Nullable TetherLink link, long now) {
		return link != null && now - link.nanos <= LINK_STALE_NANOS;
	}

	public static void publishBody(long ship, WheelBodyState state, long nanos) {
		if (ship > 0 && state != null) BODIES.put(ship, new DeckSnapshot(state, nanos));
	}

	/** A ship's own fresh snapshot, or null (never a shipyard point taken as world). */
	@Nullable
	public static WheelBodyState body(long ship, long now) {
		DeckSnapshot s = ship > 0 ? BODIES.get(ship) : null;
		return s == null || now - s.nanos() > BODY_STALE_NANOS ? null : s.state();
	}

	/** Force on {@code ship} (world) at {@code point}; torque about its snapshot's centre of mass. Dropped without a snapshot. */
	public static void addReaction(long ship, WheelVec force, WheelVec point, long now) {
		DeckSnapshot s = ship > 0 ? BODIES.get(ship) : null;
		if (s == null || force == null || point == null || !force.finite() || !point.finite()) return;
		WheelVec torque = point.sub(s.state().com()).cross(force);
		DRAINED.putIfAbsent(ship, now);
		double[] acc = REACTIONS.computeIfAbsent(ship, k -> new double[6]);
		synchronized (acc) {
			acc[0] += force.x; acc[1] += force.y; acc[2] += force.z;
			acc[3] += torque.x; acc[4] += torque.y; acc[5] += torque.z;
		}
	}

	/**
	 * Takes the reactions posted to {@code ship} {fx,fy,fz,tx,ty,tz}; null if none, or if the last drain was more than
	 * {@link #REACTION_GAP_NANOS} ago (the ship was not stepped: a batch applied at once would kick it).
	 */
	@Nullable
	public static double[] drainReaction(long ship, long now) {
		Long last = DRAINED.put(ship, now);
		double[] acc = REACTIONS.get(ship);
		if (acc == null) return null;
		double[] out;
		synchronized (acc) {
			out = acc.clone();
			java.util.Arrays.fill(acc, 0.0);
		}
		return last != null && now - last > REACTION_GAP_NANOS ? null : out;
	}

	public static void report(long id, TetherReport r) {
		if (r != null) REPORTS.put(id, r);
	}

	@Nullable
	public static TetherReport reportOf(long id) {
		return REPORTS.get(id);
	}

	/** A ship was deleted / pooled / unloaded: its links, snapshot and pending reactions. */
	public static void forgetShip(long ship) {
		Map<Long, TetherLink> m = LINKS.remove(ship);
		if (m != null) for (Long id : m.keySet()) OWNER.remove(id, ship);
		BODIES.remove(ship);
		REACTIONS.remove(ship);
		ACTIVE.remove(ship);
		DRAINED.remove(ship);
	}

	/** Server stop (ship ids repeat across saves). */
	public static void clear() {
		LINKS.clear();
		BODIES.clear();
		REACTIONS.clear();
		REPORTS.clear();
		OWNER.clear();
		ACTIVE.clear();
		DRAINED.clear();
	}
}
