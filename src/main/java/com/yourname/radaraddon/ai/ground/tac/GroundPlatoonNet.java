package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 L5 "排内共享": the tracks a platoon of 2–4 tanks shares. Each member {@link #report}s its own fixes after its sense tick; a member
 * that has no own fix on a target {@link #merge}s the freshest shared one as a {@code shared} track (position to drive toward, never a
 * firing permission: a shot needs the member's own line of sight). Also carries who is engaging what, for the flank rule. One instance
 * per platoon, held by the owner of the platoon (GV-5); pure, top-level class.
 */
public final class GroundPlatoonNet {
	public static final int SLOTS = 16;
	final long[] id = new long[SLOTS];
	final int[] kind = new int[SLOTS];
	final double[] x = new double[SLOTS], y = new double[SLOTS], z = new double[SLOTS], vx = new double[SLOTS], vy = new double[SLOTS], vz = new double[SLOTS], radius = new double[SLOTS];
	final long[] seen = new long[SLOTS], still = new long[SLOTS];
	final int[] reporter = new int[SLOTS];
	/** Per member (index 0..3): target id it engages (0 = none) and its position. */
	public final long[] engaging = new long[4];
	public final double[] memberX = new double[4], memberZ = new double[4];
	public int members;

	public GroundPlatoonNet() {
		for (int i = 0; i < SLOTS; i++) seen[i] = Long.MIN_VALUE;
	}

	/** Publish one member's own fixes (tracks with lastSeen within {@code ttl}). */
	public void report(int member, GroundMemory m, long now, int ttl) {
		for (GroundTrack t : m.tracks) {
			if (!t.used || t.shared || t.lastSeen == Long.MIN_VALUE || now - t.lastSeen > ttl) continue;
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
			engaging[member] = m.mode == GroundMode.ENGAGE || m.mode == GroundMode.SCOOT || m.mode == GroundMode.FLANK || m.mode == GroundMode.HOLD ? m.targetId : 0;
		}
	}

	/** Pull the shared fixes a member lacks (or has older) into its memory as shared tracks. */
	public void merge(int member, GroundMemory m, long now, int ttl) {
		for (int i = 0; i < SLOTS; i++) {
			if (seen[i] == Long.MIN_VALUE || now - seen[i] > ttl || reporter[i] == member) continue;
			GroundTrack t = m.track(id[i]);
			if (t == null) {
				t = m.allocate(id[i], now);
				t.kind = kind[i];
				t.radius = radius[i];
				t.shared = true;
			} else if (!t.shared && t.lastSeen >= seen[i]) {
				continue;
			} else if (t.lastSeen >= seen[i]) {
				continue;
			}
			t.x = x[i];
			t.y = y[i];
			t.z = z[i];
			t.vx = vx[i];
			t.vy = vy[i];
			t.vz = vz[i];
			t.lastSeen = seen[i];
			t.stillSince = still[i];
			t.shared = true;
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

	public void clear() {
		for (int i = 0; i < SLOTS; i++) seen[i] = Long.MIN_VALUE;
		for (int i = 0; i < 4; i++) engaging[i] = 0;
		members = 0;
	}
}
