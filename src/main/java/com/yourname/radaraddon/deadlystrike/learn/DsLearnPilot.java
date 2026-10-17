package com.yourname.radaraddon.deadlystrike.learn;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.IntSupplier;

/** Explicit world lifecycle and revocable pilot leases. All mutations and firing share one lock. */
public final class DsLearnPilot {
	private static final Map<Object, DsLearnSession> SESSIONS = new IdentityHashMap<>();
	private DsLearnPilot() {}

    /** Opaque runtime fence for queued actuators; never persisted or exposed as a policy observation. */
    public static synchronized Object worldEpoch(Object world) { return SESSIONS.get(world); }

	/** Called only by the server world-load event, never by a shot. */
	public static synchronized void open(Object world) {
		if (world != null) SESSIONS.computeIfAbsent(world, key -> new DsLearnSession());
	}

	public static synchronized void close(Object world) {
		DsLearnSession session = SESSIONS.remove(world);
		if (session != null) {
			for (DsLearnLease lease : session.active.values()) {
				DsGameTrainAdapter.unload(lease, session.tick);
				revoke(lease);
			}
			session.active.clear();
			session.retired.clear();
		}
        DsLearnTrace.close(world);
	}

	public static synchronized void closeAll() {
		for (Object world : SESSIONS.keySet().toArray()) close(world);
	}

	/** Settlement must finish even after the last pilot has stopped polling its gun. */
	public static synchronized void tick(Object world, long tick) {
		DsLearnSession session = SESSIONS.get(world);
		if (session != null && advance(session, tick)) {
			DsLearnTrace.advance(world, tick);
			DsLearnTrace.flush(world, tick);
		}
	}

	public static synchronized DsLearnLease lease(Object world, long shipId) {
		DsLearnSession session = SESSIONS.get(world);
		if (session == null || shipId <= 0L) return null;
		return session.active.get(shipId);
	}

	/** One owner per ship. Reattachment after retirement requires a later tick and a new lease. */
	public static synchronized DsLearnLease attach(Object world, long shipId, long tick) {
		DsLearnSession session = SESSIONS.get(world);
		if (shipId <= 0 || session == null || !advance(session, tick)
				|| session.active.containsKey(shipId) || session.retired.containsKey(shipId)
				|| session.active.size() >= DsLearnBudget.MAX_VEHICLES) return null;
		DsLearnLease lease = new DsLearnLease(world, session, shipId);
		session.active.put(shipId, lease);
		return lease;
	}

	public static synchronized void retire(DsLearnLease lease, long tick) {
		if (!current(lease)) return;
		DsLearnSession session = lease.session;
		long barrier = Math.max(session.tick, tick);
		advance(session, barrier);
		session.retired.merge(lease.shipId, barrier, Math::max);
		session.active.remove(lease.shipId);
		DsGameTrainAdapter.unload(lease, barrier);
		revoke(lease);
	}

	/** -1 means no launch; zero means the launcher ran but no entity was admitted. */
	public static synchronized int nose(DsLearnLease lease, long tick, boolean lost, boolean threatened,
			boolean closing, boolean aligned, boolean ammo, double range, double leadSeconds, IntSupplier launch) {
		if (!current(lease) || launch == null || !advance(lease.session, tick)) return -1;
		DsLearnTrace.advance(lease.world, tick);
		DsLearnObs obs = new DsLearnObs(lost, threatened, closing, aligned, ammo, range, leadSeconds);
		if (!DsLearnShot.legal(leadSeconds)) {
			DsGameTrainAdapter.refused(lease, tick, obs);
			return -1;
		}
		boolean gun = DsLearnMask.gun(aligned, ammo, range);
		DsRuleDecision decision = lease.schedule.decide(lease.shipId, tick, 1, lost, threatened, closing,
				gun, aligned, ammo, DsLearnRange.encode(range));
		if (decision == null || !decision.fresh || decision.action != DsRuleAction.GUN) {
			DsGameTrainAdapter.held(lease, tick, obs, decision);
			return -1;
		}
		int spawned = 0;
		DsLearnTrace.openReceipt(lease, tick, obs, decision);
		boolean ran = false;
		try {
			spawned = Math.max(0, launch.getAsInt());
			ran = true;
		} finally {
			if (!ran || DsLearnTrace.pendingReceipt() > 0) spawned = DsLearnTrace.closeReceipt(ran ? spawned : -1);
			else {
				DsLearnTrace.discardReceipt();
				DsGameTrainAdapter.fired(lease, tick, obs, decision, spawned);
				spawned = Math.max(0, spawned);
			}
		}
		return spawned;
	}

	private static boolean advance(DsLearnSession session, long tick) {
		if (tick < 0 || tick < session.tick) return false;
		if (tick > session.tick) {
			session.retired.entrySet().removeIf(entry -> entry.getValue() < tick);
			session.tick = tick;
		}
		return true;
	}

	private static boolean current(DsLearnLease lease) {
		return lease != null && lease.live && SESSIONS.get(lease.world) == lease.session
				&& lease.session.active.get(lease.shipId) == lease;
	}

	public static synchronized boolean owns(DsLearnLease lease, Object world, long shipId) {
		return current(lease) && lease.world == world && lease.shipId == shipId;
	}

	private static void revoke(DsLearnLease lease) {
		lease.live = false;
		lease.schedule.close();
	}
}
