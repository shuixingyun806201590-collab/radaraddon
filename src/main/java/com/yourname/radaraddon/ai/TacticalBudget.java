package com.yourname.radaraddon.ai;

import java.util.HashMap;

/** 全队评估超过 0.5 毫秒后，改为每 4 tick 评估一次。 */
public final class TacticalBudget {
	private static final HashMap<String, Book> WORLDS = new HashMap<>();

	private TacticalBudget() {
	}

	public static boolean allow(String world, long tick) {
		if (world == null) return true;
		Book book = WORLDS.get(world);
		return book == null || tick >= book.next;
	}

	public static void note(String world, long tick, long elapsedNanos) {
		if (world == null || elapsedNanos < 0L) return;
		Book book = WORLDS.get(world);
		if (book == null) {
			book = new Book();
			WORLDS.put(world, book);
		}
		if (book.tick != tick) {
			book.tick = tick;
			book.used = 0L;
		}
		book.used += elapsedNanos;
		if (book.used > TacticalConfig.BUDGET_NANOS) book.next = tick + TacticalConfig.SLOW_EVERY;
	}

	public static void clearWorld(String world) {
		if (world != null) WORLDS.remove(world);
	}

	public static void clearAll() {
		WORLDS.clear();
	}

	private static final class Book {
		private long tick = Long.MIN_VALUE;
		private long used;
		private long next;
	}
}
