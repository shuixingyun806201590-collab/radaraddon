package com.yourname.radaraddon.compat.taov;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * S0 single stick per TAOV hull (TK-006; GPT research 03c items 2/3, 05 section 2): which {@link TaovPilotOwner} steers each hull,
 * the pre-takeover {@link TaovFlightSnapshot}, and a short log. {@link TaovAirFlightBridge} asks it before muting TAOV and after each
 * write; this class only keeps the book (no Minecraft types, so the tests compile it alone). Server thread.
 * <ul>
 * <li>commit: after a write that reached ai_flight. The first commit opens the lease with the snapshot; another owner takes over
 * the same lease (hand-off, snapshot kept).</li>
 * <li>release: only the holder (or {@code null} = whoever holds it, the pre-S0 call) ends the lease; anyone else is refused and
 * logged, so a late release never undoes a newer holder.</li>
 * <li>expired: leases of an expiring owner not steered for {@link #LEASE_TICKS}; the caller gives those hulls back to TAOV.</li>
 * </ul>
 */
public final class TaovPilotAuthority {
	/** An expiring owner that has not steered for this long (ticks, 5 s) loses the hull. */
	public static final long LEASE_TICKS = 100;
	/** A refused write of the same reason is logged again after this many ticks. */
	static final long REPEAT_LOG = 200;
	/** Hand-offs between the same two owners logged at most once per this many ticks. */
	static final long HANDOFF_LOG = 100;
	static final int LOG_KEEP = 160;

	private static final Map<String, TaovPilotLease> LEASES = new HashMap<>();
	private static final Map<String, long[]> REFUSED_AT = new HashMap<>();
	private static final Map<String, String> REFUSED_WHY = new HashMap<>();
	private static final ArrayDeque<TaovPilotEvent> LOG = new ArrayDeque<>();

	private TaovPilotAuthority() {
	}

	static String key(String world, long shipId) {
		return world + "|" + shipId;
	}

	public static synchronized TaovPilotLease holder(String world, long shipId) {
		return LEASES.get(key(world, shipId));
	}

	/** True when we already hold this hull: its snapshot was taken, do not read TAOV's state again (it is ours now). */
	public static synchronized boolean held(String world, long shipId) {
		return LEASES.containsKey(key(world, shipId));
	}

	public static synchronized TaovPilotLease commit(String world, long shipId, TaovPilotOwner owner, long tick, TaovFlightSnapshot snapshot,
	                                                String mode) {
		String k = key(world, shipId);
		TaovPilotLease l = LEASES.get(k);
		if (l == null) {
			l = new TaovPilotLease(world, shipId, owner, tick, snapshot);
			LEASES.put(k, l);
			log(tick, world, shipId, owner, "接管", (mode == null || mode.isEmpty() ? "" : mode + "；")
					+ (snapshot == null ? "无快照" : "接管前 " + snapshot.describe()));
		} else if (l.owner != owner) {
			l.handoffs++;
			if (tick - l.handoffLogged >= HANDOFF_LOG) {
				l.handoffLogged = tick;
				log(tick, world, shipId, owner, "换手", "从 " + l.owner.label + "（累计 " + l.handoffs + " 次）");
			}
			l.owner = owner;
			l.sinceTick = tick;
		}
		l.lastTick = tick;
		l.writes++;
		l.mode = mode == null ? "" : mode;
		REFUSED_AT.remove(k);
		REFUSED_WHY.remove(k);
		return l;
	}

	/** A takeover that did not reach ai_flight: TAOV was left flying (not muted). Logged when the reason changes or every REPEAT_LOG. */
	public static synchronized void refused(String world, long shipId, TaovPilotOwner owner, long tick, String reason) {
		String k = key(world, shipId);
		String why = (owner == null ? "-" : owner.name()) + ":" + reason;
		long[] at = REFUSED_AT.get(k);
		if (at != null && why.equals(REFUSED_WHY.get(k)) && tick - at[0] < REPEAT_LOG) {
			return;
		}
		if (REFUSED_AT.size() > 512) {
			REFUSED_AT.clear();
			REFUSED_WHY.clear();
		}
		REFUSED_AT.put(k, new long[]{tick});
		REFUSED_WHY.put(k, why);
		log(tick, world, shipId, owner, "接管失败", reason + "（TAOV 原AI继续飞）");
	}

	/** The last refusal reason for this hull since its last good write, or null. */
	public static synchronized String lastRefusal(String world, long shipId) {
		return REFUSED_WHY.get(key(world, shipId));
	}

	/**
	 * Ends the lease when {@code owner} holds it (or owner is null). Returns the ended lease (its snapshot is what to put back), else
	 * null: nobody held it, or someone else does (refused, logged).
	 */
	public static synchronized TaovPilotLease release(String world, long shipId, TaovPilotOwner owner, long tick, String why) {
		String k = key(world, shipId);
		TaovPilotLease l = LEASES.get(k);
		if (l == null) {
			return null;
		}
		if (owner != null && l.owner != owner) {
			log(tick, world, shipId, owner, "拒绝交还", "持杆者是 " + l.owner.label);
			return null;
		}
		LEASES.remove(k);
		log(tick, world, shipId, l.owner, "交还", why);
		return l;
	}

	/** Removes and returns this world's leases of expiring owners not steered for LEASE_TICKS. */
	public static synchronized List<TaovPilotLease> expired(String world, long tick) {
		List<TaovPilotLease> out = new ArrayList<>();
		for (Iterator<TaovPilotLease> it = LEASES.values().iterator(); it.hasNext(); ) {
			TaovPilotLease l = it.next();
			if (!l.world.equals(world) || !l.owner.expires || tick - l.lastTick <= LEASE_TICKS) {
				continue;
			}
			it.remove();
			out.add(l);
			log(tick, world, l.shipId, l.owner, "超时交还", (tick - l.lastTick) + " 拍未驾驶");
		}
		return out;
	}

	/** Drops a lease without giving anything back (the hull is gone). */
	public static synchronized void forget(String world, long shipId, long tick, String why) {
		TaovPilotLease l = LEASES.remove(key(world, shipId));
		if (l != null) {
			log(tick, world, shipId, l.owner, "注销", why);
		}
	}

	public static synchronized List<TaovPilotLease> leases(String world) {
		List<TaovPilotLease> out = new ArrayList<>();
		for (TaovPilotLease l : LEASES.values()) {
			if (world == null || l.world.equals(world)) {
				out.add(l);
			}
		}
		out.sort((a, b) -> Long.compare(a.shipId, b.shipId));
		return out;
	}

	/** Newest last; shipId 0 = every hull. */
	public static synchronized List<TaovPilotEvent> recent(long shipId, int max) {
		List<TaovPilotEvent> out = new ArrayList<>();
		for (TaovPilotEvent e : LOG) {
			if (shipId == 0L || e.shipId == shipId) {
				out.add(e);
			}
		}
		return out.size() <= max ? out : new ArrayList<>(out.subList(out.size() - max, out.size()));
	}

	public static synchronized void clear() {
		LEASES.clear();
		REFUSED_AT.clear();
		REFUSED_WHY.clear();
		LOG.clear();
	}

	private static void log(long tick, String world, long shipId, TaovPilotOwner owner, String kind, String detail) {
		LOG.addLast(new TaovPilotEvent(tick, world, shipId, owner, kind, detail));
		while (LOG.size() > LOG_KEEP) {
			LOG.removeFirst();
		}
	}
}
