package com.yourname.radaraddon.vs2;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Main thread -> physics thread hand-off for crane loads (LIFT-2): per lifted craft, the latest rope link of every hook
 * holding it and the latest pseudo-contact. Entries older than {@link #STALE_NANOS} are ignored (a crane that stopped
 * ticking - unloaded, disassembled - lets go). Same pattern as DeckRegistry. Server.
 */
public final class CraneLoadRegistry {
	private CraneLoadRegistry() {}

	/**
	 * A rope link older than this lets go (the crane stopped ticking: unloaded, disassembled). Server lag spikes of 2 s
	 * and more are common in big packs (11-03 log: 2-11 s behind); 250 ms dropped the load on every spike.
	 */
	public static final long STALE_NANOS = 3_000_000_000L;
	/** Pseudo-contact is a fresh sample or nothing. */
	public static final long CONTACT_STALE_NANOS = 250_000_000L;

	private static final Map<Long, Map<UUID, CraneLoadLink>> LINKS = new ConcurrentHashMap<>();
	private static final Map<Long, CraneLoadContact> CONTACTS = new ConcurrentHashMap<>();
	/** Probe: per craft, what its inducer's last step saw (CraneLoadStep D_* slots) + [DIAG_LEN] nanos, [+1] calls, [+2] static, [+3] |F| applied, [+4] Fy. */
	private static final Map<Long, double[]> DIAG = new ConcurrentHashMap<>();
	public static final int P_NANOS = CraneLoadStep.DIAG_LEN, P_CALLS = P_NANOS + 1, P_STATIC = P_NANOS + 2, P_FORCE = P_NANOS + 3,
			P_FY = P_NANOS + 4, PROBE_LEN = P_NANOS + 5;

	/** Physics thread: the craft's inducer ran (a copy is kept). */
	public static void probe(long craftId, double[] row) {
		if (craftId > 0 && row != null) {
			DIAG.put(craftId, row.clone());
		}
	}

	/** Main thread: the last probe row of a craft, or null if its inducer never ran. */
	public static double[] probeOf(long craftId) {
		return DIAG.get(craftId);
	}

	public static void publish(long craftId, UUID hook, CraneLoadLink link) {
		if (craftId > 0 && hook != null && link != null) {
			LINKS.computeIfAbsent(craftId, k -> new ConcurrentHashMap<>()).put(hook, link);
		}
	}

	/** A hook let go of a craft (or of everything: {@code craftId} &lt;= 0). */
	public static void withdraw(long craftId, UUID hook) {
		if (craftId > 0) {
			Map<UUID, CraneLoadLink> m = LINKS.get(craftId);
			if (m != null) {
				m.remove(hook);
			}
			return;
		}
		for (Map<UUID, CraneLoadLink> m : LINKS.values()) {
			m.remove(hook);
		}
	}

	public static Map<UUID, CraneLoadLink> links(long craftId) {
		Map<UUID, CraneLoadLink> m = LINKS.get(craftId);
		return m == null ? Map.of() : m;
	}

	public static void contact(long craftId, CraneLoadContact c) {
		if (craftId <= 0) {
			return;
		}
		if (c == null || c.blocks <= 0) {
			CONTACTS.remove(craftId);
		} else {
			CONTACTS.put(craftId, c);
		}
	}

	public static CraneLoadContact contactOf(long craftId, long nowNanos) {
		CraneLoadContact c = CONTACTS.get(craftId);
		return c == null || nowNanos - c.nanos > CONTACT_STALE_NANOS ? null : c;
	}

	public static boolean fresh(CraneLoadLink link, long nowNanos) {
		return link != null && nowNanos - link.nanos <= STALE_NANOS;
	}

	public static void clear() {
		LINKS.clear();
		CONTACTS.clear();
		DIAG.clear();
	}
}
