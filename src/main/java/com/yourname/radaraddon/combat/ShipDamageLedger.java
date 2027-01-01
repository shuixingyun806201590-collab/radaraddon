package com.yourname.radaraddon.combat;

import java.util.HashMap;

/**
 * 按世界记住最近的船体损伤。同一 tick、同一目标、攻击者和种类合并成一条。
 * 不持有 Minecraft 对象，心跳末尾再由 {@link ShipDamageEvents} 取出并发送。
 */
public final class ShipDamageLedger {
	public static final int MAX_POSTS = 64;
	public static final int MAX_LOST = 32;
	public static final long ATTACKER_WINDOW = 600L;
	private static final int HISTORY = 128;
	private static final Object LOCK = new Object();
	private static final HashMap<String, ShipDamageBook> WORLDS = new HashMap<>();

	private ShipDamageLedger() {
	}

	public static void note(String world, long tick, long target, long attacker, String playerId,
			String sourceType, ShipDamageKind kind, double amount) {
		note(world, tick, target, attacker, playerId, sourceType, kind, amount, false);
	}

	static void note(String world, long tick, long target, long attacker, String playerId,
			String sourceType, ShipDamageKind kind, double amount, boolean airframeSettled) {
		if (world == null || target <= 0L || kind == null || !Double.isFinite(amount) || amount < 0.0) return;
		if (amount == 0.0 && kind != ShipDamageKind.SINK) return;
		synchronized (LOCK) {
			ShipDamageBook book = book(world);
			roll(book, tick);
			if (kind == ShipDamageKind.SINK) rememberSink(book, target, tick);
			if (kind == ShipDamageKind.MASS_FRACTION && amount > 0.0) rememberMass(book, target, amount, tick);
			if (attacker > 0L) rememberAttacker(book, target, attacker, tick);
			int slot = find(book, target, attacker, kind);
			if (slot >= 0) {
				book.amount[slot] += amount;
				if (!airframeSettled) book.airframeAmount[slot] += amount;
				if (book.player[slot].isEmpty() && playerId != null && !playerId.isEmpty()) book.player[slot] = playerId;
				if (book.type[slot].isEmpty() && sourceType != null && !sourceType.isEmpty()) book.type[slot] = sourceType;
				return;
			}
			if (book.n >= MAX_POSTS) {
				book.overflow++;
				return;
			}
			int i = book.n++;
			book.target[i] = target;
			book.attacker[i] = attacker;
			book.amount[i] = amount;
			book.airframeAmount[i] = airframeSettled ? 0 : amount;
			book.kind[i] = kind.ordinal();
			book.player[i] = playerId == null ? "" : playerId;
			book.type[i] = sourceType == null ? "" : sourceType;
		}
	}

	public static boolean lost(String world, long tick, long target, ShipLostReason reason) {
		if (world == null || target <= 0L) return false;
		if (reason == null) reason = ShipLostReason.UNKNOWN;
		synchronized (LOCK) {
			ShipDamageBook book = book(world);
			roll(book, tick);
			if ((reason == ShipLostReason.DISCARDED || reason == ShipLostReason.UNKNOWN) && sunkRecently(book, target, tick)) {
				return false;
			}
			long attacker = lastAttackerLocked(book, target, tick);
			int slot = findLost(book, target);
			if (slot >= 0) {
				if (book.lostAttacker[slot] <= 0L && attacker > 0L) book.lostAttacker[slot] = attacker;
				if (reason.rank() <= ShipLostReason.byOrdinal(book.lostReason[slot]).rank()) return false;
				book.lostReason[slot] = reason.ordinal();
				return true;
			}
			if (book.lostN >= MAX_LOST) {
				book.overflow++;
				return false;
			}
			int i = book.lostN++;
			book.lostTarget[i] = target;
			book.lostReason[i] = reason.ordinal();
			book.lostAttacker[i] = attacker;
			return true;
		}
	}

	public static double amount(String world, long target, long attacker, ShipDamageKind kind) {
		if (world == null || kind == null) return 0.0;
		synchronized (LOCK) {
			ShipDamageBook book = WORLDS.get(world);
			if (book == null) return 0.0;
			int slot = find(book, target, attacker, kind);
			return slot < 0 ? 0.0 : book.amount[slot];
		}
	}

	public static int pending(String world) {
		synchronized (LOCK) {
			ShipDamageBook book = WORLDS.get(world);
			return book == null ? 0 : book.n;
		}
	}

	public static int overflow(String world) {
		synchronized (LOCK) {
			ShipDamageBook book = WORLDS.get(world);
			return book == null ? 0 : book.overflow;
		}
	}

	public static int lostCount(String world) {
		synchronized (LOCK) {
			ShipDamageBook book = WORLDS.get(world);
			return book == null ? 0 : book.lostN;
		}
	}

	public static ShipLostReason lostReason(String world, long target) {
		synchronized (LOCK) {
			ShipDamageBook book = WORLDS.get(world);
			if (book == null) return null;
			int slot = findLost(book, target);
			return slot < 0 ? null : ShipLostReason.byOrdinal(book.lostReason[slot]);
		}
	}

	/** Read-only dump for /radar_diag shipdamage. Does not roll or drain. */
	public static String describe(String world, long target, long now) {
		if (world == null || target <= 0L) return "ship " + target + " none";
		synchronized (LOCK) {
			ShipDamageBook book = WORLDS.get(world);
			if (book == null) return "ship " + target + " none";
			StringBuilder text = new StringBuilder();
			text.append("ship ").append(target);
			int rows = 0;
			for (int i = 0; i < book.n; i++) {
				if (book.target[i] != target) continue;
				rows++;
				text.append(" kind=").append(ShipDamageKind.values()[book.kind[i]].name());
				text.append(" amount=").append(book.amount[i]);
				text.append(" attacker=").append(book.attacker[i]);
			}
			if (rows == 0) text.append(" kind=none amount=0");
			text.append(" attacker=").append(lastAttackerLocked(book, target, now));
			int slot = findLost(book, target);
			ShipLostReason reason = slot < 0 ? null : ShipLostReason.byOrdinal(book.lostReason[slot]);
			if (reason == null && sunkRecently(book, target, now)) reason = ShipLostReason.SUNK;
			text.append(" lost=").append(reason == null ? "none" : reason.name());
			return text.toString();
		}
	}

	public static double recentMass(String world, long target, long now) {
		if (world == null || target <= 0L) return 0.0;
		synchronized (LOCK) {
			ShipDamageBook book = WORLDS.get(world);
			return book == null ? 0.0 : recentMassLocked(book, target, now);
		}
	}

	/** Running sum of posted fractions, clamped to 0–1. The 600-tick window does not clear it, and block counts are not included. */
	public static double damageRatio(String world, long target, long now) {
		if (world == null || target <= 0L) return 0.0;
		synchronized (LOCK) {
			ShipDamageBook book = WORLDS.get(world);
			if (book == null) return 0.0;
			Double sum = book.fraction.get(target);
			if (sum == null || !Double.isFinite(sum) || sum <= 0.0) return 0.0;
			return Math.min(1.0, sum);
		}
	}

	public static long lastAttacker(String world, long target, long now) {
		synchronized (LOCK) {
			ShipDamageBook book = WORLDS.get(world);
			return book == null ? 0L : lastAttackerLocked(book, target, now);
		}
	}

	public static ShipDamageNote[] drainDamage(String world) {
		synchronized (LOCK) {
			ShipDamageBook book = WORLDS.get(world);
			if (book == null || book.n == 0) return new ShipDamageNote[0];
			ShipDamageNote[] out = new ShipDamageNote[book.n];
			for (int i = 0; i < book.n; i++) {
				out[i] = new ShipDamageNote(book.tick, book.target[i], book.attacker[i], book.player[i],
						book.type[i], ShipDamageKind.values()[book.kind[i]], book.amount[i], book.airframeAmount[i]);
			}
			book.n = 0;
			return out;
		}
	}

	public static ShipLostNote[] drainLost(String world) {
		synchronized (LOCK) {
			ShipDamageBook book = WORLDS.get(world);
			if (book == null || book.lostN == 0) return new ShipLostNote[0];
			ShipLostNote[] out = new ShipLostNote[book.lostN];
			for (int i = 0; i < book.lostN; i++) {
				out[i] = new ShipLostNote(book.tick, book.lostTarget[i],
						ShipLostReason.byOrdinal(book.lostReason[i]), book.lostAttacker[i]);
			}
			book.lostN = 0;
			return out;
		}
	}

	public static void clearWorld(String world) {
		if (world == null) return;
		synchronized (LOCK) {
			WORLDS.remove(world);
		}
	}

	public static void clearAll() {
		synchronized (LOCK) {
			WORLDS.clear();
		}
	}

	private static ShipDamageBook book(String world) {
		ShipDamageBook book = WORLDS.get(world);
		if (book == null) {
			book = new ShipDamageBook();
			WORLDS.put(world, book);
		}
		return book;
	}

	private static void roll(ShipDamageBook book, long tick) {
		if (book.tick == tick) return;
		book.tick = tick;
		book.n = 0;
		book.overflow = 0;
		int kept = 0;
		for (int i = 0; i < book.lostN; i++) {
			if (ShipLostReason.byOrdinal(book.lostReason[i]) != ShipLostReason.SUNK) continue;
			book.lostTarget[kept] = book.lostTarget[i];
			book.lostReason[kept] = book.lostReason[i];
			book.lostAttacker[kept] = book.lostAttacker[i];
			kept++;
		}
		book.lostN = kept;
	}

	private static int find(ShipDamageBook book, long target, long attacker, ShipDamageKind kind) {
		int ordinal = kind.ordinal();
		for (int i = 0; i < book.n; i++) {
			if (book.target[i] == target && book.attacker[i] == attacker && book.kind[i] == ordinal) return i;
		}
		return -1;
	}

	private static int findLost(ShipDamageBook book, long target) {
		for (int i = 0; i < book.lostN; i++) {
			if (book.lostTarget[i] == target) return i;
		}
		return -1;
	}

	private static void rememberAttacker(ShipDamageBook book, long target, long attacker, long tick) {
		int i = (int) (book.hist % HISTORY);
		book.histTick[i] = tick;
		book.histTarget[i] = target;
		book.histAttacker[i] = attacker;
		book.hist++;
	}

	private static void rememberSink(ShipDamageBook book, long target, long tick) {
		int i = (int) (book.sinks % HISTORY);
		book.sinkTick[i] = tick;
		book.sinkTarget[i] = target;
		book.sinks++;
	}

	private static void rememberMass(ShipDamageBook book, long target, double amount, long tick) {
		int i = (int) (book.masses % HISTORY);
		book.massTick[i] = tick;
		book.massTarget[i] = target;
		book.massAmount[i] = amount;
		book.masses++;
		double next = book.fraction.getOrDefault(target, 0.0) + amount;
		if (!Double.isFinite(next) || next < 0.0) next = 0.0;
		book.fraction.put(target, Math.min(1.0, next));
	}

	private static double recentMassLocked(ShipDamageBook book, long target, long now) {
		double sum = 0.0;
		int seen = (int) Math.min(book.masses, HISTORY);
		for (int n = 0; n < seen; n++) {
			int i = (int) ((book.masses - 1 - n) % HISTORY);
			if (i < 0) i += HISTORY;
			if (book.massTarget[i] != target) continue;
			long tick = book.massTick[i];
			if (tick == Long.MIN_VALUE || now < tick || now - tick > ATTACKER_WINDOW) continue;
			sum += book.massAmount[i];
		}
		return sum;
	}

	/** Only count a confirmed loss of this deployment, not a previous user of a pooled hull. */
	public static boolean sunkSince(String world, long target, long since, long now) {
		synchronized (LOCK) {
			ShipDamageBook book = WORLDS.get(world);
			return book != null && sunkSince(book, target, since, now);
		}
	}

	private static boolean sunkRecently(ShipDamageBook book, long target, long now) {
		return sunkSince(book, target, Long.MIN_VALUE, now);
	}

	private static boolean sunkSince(ShipDamageBook book, long target, long since, long now) {
		int seen = (int) Math.min(book.sinks, HISTORY);
		for (int n = 0; n < seen; n++) {
			int i = (int) ((book.sinks - 1 - n) % HISTORY);
			if (i < 0) i += HISTORY;
			if (book.sinkTarget[i] != target) continue;
			long tick = book.sinkTick[i];
			if (tick != Long.MIN_VALUE && tick >= since && now >= tick) return true;
		}
		return false;
	}

	private static long lastAttackerLocked(ShipDamageBook book, long target, long now) {
		long bestTick = Long.MIN_VALUE;
		long best = 0L;
		int seen = (int) Math.min(book.hist, HISTORY);
		for (int n = 0; n < seen; n++) {
			int i = (int) ((book.hist - 1 - n) % HISTORY);
			if (i < 0) i += HISTORY;
			if (book.histTarget[i] != target || book.histAttacker[i] <= 0L) continue;
			long tick = book.histTick[i];
			if (tick == Long.MIN_VALUE || now < tick || now - tick > ATTACKER_WINDOW) continue;
			if (tick >= bestTick) {
				bestTick = tick;
				best = book.histAttacker[i];
			}
		}
		return best;
	}
}

final class ShipDamageBook {
	long tick = Long.MIN_VALUE;
	int n;
	int overflow;
	final long[] target = new long[ShipDamageLedger.MAX_POSTS];
	final long[] attacker = new long[ShipDamageLedger.MAX_POSTS];
	final double[] amount = new double[ShipDamageLedger.MAX_POSTS];
	final double[] airframeAmount = new double[ShipDamageLedger.MAX_POSTS];
	final int[] kind = new int[ShipDamageLedger.MAX_POSTS];
	final String[] player = new String[ShipDamageLedger.MAX_POSTS];
	final String[] type = new String[ShipDamageLedger.MAX_POSTS];
	int lostN;
	final long[] lostTarget = new long[ShipDamageLedger.MAX_LOST];
	final int[] lostReason = new int[ShipDamageLedger.MAX_LOST];
	final long[] lostAttacker = new long[ShipDamageLedger.MAX_LOST];
	long hist;
	final long[] histTick = empty();
	final long[] histTarget = new long[128];
	final long[] histAttacker = new long[128];
	long sinks;
	final long[] sinkTick = empty();
	final long[] sinkTarget = new long[128];
	long masses;
	final long[] massTick = empty();
	final long[] massTarget = new long[128];
	final double[] massAmount = new double[128];
	final HashMap<Long, Double> fraction = new HashMap<>();

	ShipDamageBook() {
		for (int i = 0; i < player.length; i++) {
			player[i] = "";
			type[i] = "";
		}
	}

	private static long[] empty() {
		long[] values = new long[128];
		java.util.Arrays.fill(values, Long.MIN_VALUE);
		return values;
	}
}
