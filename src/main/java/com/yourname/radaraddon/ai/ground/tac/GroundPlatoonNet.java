package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 L5 "排内共享": the tracks a platoon of 2–4 tanks shares. Each member {@link #report}s its own fixes after its sense tick; a member
 * that has no own fix on a target {@link #merge}s the freshest shared one as a {@code shared} track (position to drive toward, never a
 * firing permission: a shot needs the member's own line of sight). Also carries who is engaging what, for the flank rule. One instance
 * per platoon, held by the owner of the platoon (GV-5); pure, top-level class.
 */
public final class GroundPlatoonNet {
	public final GroundBounds bounds = new GroundBounds();
	public static final int SLOTS = 16;
	/** GV-21 P3: an own fix this fresh (ticks) is not overwritten by a mate's. */
	public static final int OWN_FRESH = 20;
	final long[] id = new long[SLOTS];
	final int[] kind = new int[SLOTS];
	final String[] binding = new String[SLOTS];
	final double[] x = new double[SLOTS], y = new double[SLOTS], z = new double[SLOTS], vx = new double[SLOTS], vy = new double[SLOTS], vz = new double[SLOTS], radius = new double[SLOTS];
	final long[] seen = new long[SLOTS], still = new long[SLOTS];
	final int[] reporter = new int[SLOTS];
	/** Per member (index 0..3): target id it engages (0 = none) and its position. */
	public final long[] engaging = new long[4];
	public final double[] memberX = new double[4], memberZ = new double[4];
	/** GV-21 P3: each member's chosen firing spot (NaN = none): mates keep clear of it. */
	public final double[] spotX = {Double.NaN, Double.NaN, Double.NaN, Double.NaN}, spotZ = {Double.NaN, Double.NaN, Double.NaN, Double.NaN};
	public int members;
	/** GV-21 P3: hulls members saw destroyed (ring of KILLS) and when (MIN = empty slot). */
	public static final int KILLS = 8;
	public final long[] killedId = new long[KILLS], killedTick = new long[KILLS];
	int killedNext;

	public GroundPlatoonNet() {
		for (int i = 0; i < SLOTS; i++) seen[i] = Long.MIN_VALUE;
		for (int i = 0; i < KILLS; i++) killedTick[i] = Long.MIN_VALUE;
	}

	/** Publish one member's own fixes (tracks with lastSeen within {@code ttl}). */
	public void report(int member, GroundMemory m, long now, int ttl) {
		for (GroundTrack t : m.tracks) {
			if (!t.used || t.shared || t.lastSeen == Long.MIN_VALUE || now - t.lastSeen > ttl) continue;
			if (stale(t.id, t.lastSeen)) continue;   // GV-21 P3: a fix older than a mate's report of its destruction
			int slot = -1, free = -1, oldest = 0;
			for (int i = 0; i < SLOTS; i++) {
				if (seen[i] != Long.MIN_VALUE && id[i] == t.id) {
					slot = i;
					break;
				}
				if (seen[i] == Long.MIN_VALUE && free < 0) free = i;
				if (seen[i] < seen[oldest]) oldest = i;
			}
			if (slot < 0) slot = free >= 0 ? free : oldest;
			if (seen[slot] != Long.MIN_VALUE && id[slot] == t.id && seen[slot] >= t.lastSeen) continue;
			id[slot] = t.id;
			kind[slot] = t.kind;
			binding[slot] = t.binding;
			x[slot] = t.x;
			y[slot] = t.y;
			z[slot] = t.z;
			vx[slot] = t.vx;
			vy[slot] = t.vy;
			vz[slot] = t.vz;
			radius[slot] = t.radius;
			seen[slot] = t.lastSeen;
			still[slot] = t.stillSince;
			reporter[slot] = member;
		}
		if (member >= 0 && member < 4) {
			spotX[member] = m.firePosX;
			spotZ[member] = m.firePosZ;
			engaging[member] = m.mode == GroundMode.ENGAGE || m.mode == GroundMode.SCOOT || m.mode == GroundMode.FLANK || m.mode == GroundMode.HOLD ? m.targetId : 0;
		}
	}

	/** GV-21 P3: a member saw {@code id} destroyed at {@code tick} (its shared fix is dropped from the net). */
	public void killed(long id, long tick) {
		if (tick == Long.MIN_VALUE) return;
		for (int i = 0; i < KILLS; i++) {
			if (killedTick[i] != Long.MIN_VALUE && killedId[i] == id) {
				if (tick > killedTick[i]) killedTick[i] = tick;
				forgetSlot(id);
				return;
			}
		}
		killedId[killedNext] = id;
		killedTick[killedNext] = tick;
		killedNext = (killedNext + 1) % KILLS;
		forgetSlot(id);
	}

	/** GV-21 P3: a fix of {@code id} at {@code lastSeen} that a destruction report came after. */
	private boolean stale(long id, long lastSeen) {
		for (int i = 0; i < KILLS; i++) if (killedTick[i] != Long.MIN_VALUE && killedId[i] == id && lastSeen <= killedTick[i]) return true;
		return false;
	}

	private void forgetSlot(long id) {
		for (int i = 0; i < SLOTS; i++) if (seen[i] != Long.MIN_VALUE && this.id[i] == id) seen[i] = Long.MIN_VALUE;
	}

	/** GV-21 P3: {@code id} was reported destroyed within {@code ttl} ticks and no own fix of it came after that. */
	public boolean isKilled(long id, long lastSeen, long now, int ttl) {
		for (int i = 0; i < KILLS; i++) {
			if (killedTick[i] != Long.MIN_VALUE && killedId[i] == id && now - killedTick[i] <= ttl && lastSeen <= killedTick[i]) return true;
		}
		return false;
	}

	/**
	 * GV-21 P3: drop the tracks of hulls a mate saw destroyed - unless this member saw it after the report (a wrong call: it had hidden in
	 * smoke); count of tracks dropped.
	 */
	public int forgetKilled(GroundMemory m, long now, int ttl) {
		int n = 0;
		for (GroundTrack t : m.tracks) {
			if (!t.used || !isKilled(t.id, t.lastSeen, now, ttl)) continue;
			t.clear();
			if (m.targetId == t.id) m.targetId = 0;
			n++;
		}
		return n;
	}

	/** Pull the shared fixes a member lacks (or has older) into its memory as shared tracks. */
	public void merge(int member, GroundMemory m, long now, int ttl) {
		for (int i = 0; i < SLOTS; i++) {
			if (seen[i] == Long.MIN_VALUE || now - seen[i] > ttl || reporter[i] == member || stale(id[i], seen[i])) continue;
			GroundTrack t = m.track(id[i]);
			if (t == null) {
				t = m.allocate(id[i], now);
				t.kind = kind[i];
				t.radius = radius[i];
				t.shared = true;
			} else if (!t.shared && (t.lastSeen >= seen[i] || now - t.lastSeen <= OWN_FRESH)) {
				// GV-21 P3: nor over an own fix of the last second - a mate's fix a tick fresher turned the gun's own track "shared" and the hull it
				// destroyed in the smoke was never judged destroyed (bench grp3v3_urban_s4: the wreck searched 48 s by the platoon)
				continue;
			} else if (t.lastSeen >= seen[i]) {
				continue;
			}
			t.binding = binding[i];
			t.x = x[i];
			t.y = y[i];
			t.z = z[i];
			t.vx = vx[i];
			t.vy = vy[i];
			t.vz = vz[i];
			t.lastSeen = seen[i];
			t.stillSince = still[i];
			t.shared = true;
			t.sharedTick = now;   // GV-21 P3
			// a shared fix says nothing about this member's own line of sight
		}
	}

	/** Position of a member (for the fratricide lane and station spacing). */
	public void position(int member, double px, double pz) {
		if (member >= 0 && member < 4) {
			memberX[member] = px;
			memberZ[member] = pz;
			if (member + 1 > members) members = member + 1;
		}
	}

	/** How many members engage {@code targetId} (excluding {@code self}). */
	public int engagedBy(long targetId, int self) {
		int n = 0;
		for (int i = 0; i < 4; i++) if (i != self && engaging[i] != 0 && engaging[i] == targetId) n++;
		return n;
	}

	/**
	 * GV-21 P3: {@code n} live members this tick (ranks 0..n−1, re-ranked when one is lost): the engagements of the ranks past them are
	 * forgotten (a destroyed member's target stayed "engaged" for good: engagedBy counted a dead mate).
	 */
	public void trim(int n) {
		for (int i = Math.max(0, n); i < 4; i++) {
			engaging[i] = 0;
			spotX[i] = Double.NaN;
		}
		if (members > n) members = Math.max(0, n);
	}

	public void clear() {
		bounds.clear();
		java.util.Arrays.fill(binding, null);
		for (int i = 0; i < SLOTS; i++) seen[i] = Long.MIN_VALUE;
		for (int i = 0; i < KILLS; i++) killedTick[i] = Long.MIN_VALUE;
		for (int i = 0; i < 4; i++) {
			engaging[i] = 0;
			spotX[i] = Double.NaN;
		}
		members = 0;
	}
}
