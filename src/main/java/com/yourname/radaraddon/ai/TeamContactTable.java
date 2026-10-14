package com.yourname.radaraddon.ai;

import java.util.HashMap;

/** 每队每 tick 只收下一次敌舰名单，后面的飞机只查这份名单。 */
public final class TeamContactTable {
	private static final HashMap<String, HashMap<Long, Book>> WORLDS = new HashMap<>();

	private TeamContactTable() {
	}

	public static boolean ready(String world, long team, long tick) {
		Book book = book(world, team, false);
		return book != null && book.tick == tick && book.ids != null;
	}

	public static void store(String world, long team, long tick, long[] ids) {
		if (world == null || team == 0L || ready(world, team, tick)) return;
		Book book = book(world, team, true);
		book.tick = tick;
		book.ids = ids == null ? new long[0] : ids.clone();
		book.builds++;
	}

	public static long[] ids(String world, long team, long tick) {
		Book book = book(world, team, false);
		if (book == null || book.tick != tick || book.ids == null) return new long[0];
		return book.ids.clone();
	}

	public static boolean contains(String world, long team, long tick, long id) {
		Book book = book(world, team, false);
		if (book == null || book.tick != tick || book.ids == null) return false;
		for (long have : book.ids) {
			if (have == id) return true;
		}
		return false;
	}

	public static int builds(String world, long team) {
		Book book = book(world, team, false);
		return book == null ? 0 : book.builds;
	}

	public static void clearWorld(String world) {
		if (world != null) WORLDS.remove(world);
	}

	public static void clearAll() {
		WORLDS.clear();
	}

	private static Book book(String world, long team, boolean create) {
		if (world == null) return null;
		HashMap<Long, Book> teams = WORLDS.get(world);
		if (teams == null) {
			if (!create) return null;
			teams = new HashMap<>();
			WORLDS.put(world, teams);
		}
		Book book = teams.get(team);
		if (book == null && create) {
			book = new Book();
			teams.put(team, book);
		}
		return book;
	}

	private static final class Book {
		private long tick = Long.MIN_VALUE;
		private long[] ids;
		private int builds;
	}
}
