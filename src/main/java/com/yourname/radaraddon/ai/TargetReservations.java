package com.yourname.radaraddon.ai;

import java.util.ArrayList;
import java.util.HashMap;

/** 按队伍限制同时追同一目标的飞机数。到期、脱离、机毁都会放掉。 */
public final class TargetReservations {
	private static final HashMap<String, HashMap<Long, HashMap<Long, ArrayList<Slot>>>> WORLDS = new HashMap<>();

	private TargetReservations() {
	}

	public static boolean tryReserve(String world, long team, long target, long ship, long tick, boolean large) {
		if (world == null || team == 0L || target <= 0L || ship <= 0L) return false;
		HashMap<Long, ArrayList<Slot>> targets = team(world, team);
		ArrayList<Slot> slots = targets.get(target);
		if (slots == null) {
			slots = new ArrayList<>();
			targets.put(target, slots);
		}
		dropExpired(slots, tick);
		for (int i = 0; i < slots.size(); i++) {
			Slot slot = slots.get(i);
			if (slot.ship == ship) {
				slot.until = tick + TacticalConfig.RESERVE_TICKS;
				return true;
			}
		}
		int cap = large ? TacticalConfig.LARGE_CAP : TacticalConfig.SMALL_CAP;
		if (slots.size() >= cap) return false;
		dropShip(targets, ship);
		Slot slot = new Slot();
		slot.ship = ship;
		slot.until = tick + TacticalConfig.RESERVE_TICKS;
		slots.add(slot);
		return true;
	}

	public static void releaseShip(String world, long ship) {
		if (world == null || ship <= 0L) return;
		HashMap<Long, HashMap<Long, ArrayList<Slot>>> teams = WORLDS.get(world);
		if (teams == null) return;
		for (HashMap<Long, ArrayList<Slot>> targets : teams.values()) dropShip(targets, ship);
	}

	public static void releaseTarget(String world, long target) {
		if (world == null || target <= 0L) return;
		HashMap<Long, HashMap<Long, ArrayList<Slot>>> teams = WORLDS.get(world);
		if (teams == null) return;
		for (HashMap<Long, ArrayList<Slot>> targets : teams.values()) targets.remove(target);
	}

	public static int holders(String world, long team, long target, long tick) {
		if (world == null) return 0;
		HashMap<Long, HashMap<Long, ArrayList<Slot>>> teams = WORLDS.get(world);
		if (teams == null) return 0;
		HashMap<Long, ArrayList<Slot>> targets = teams.get(team);
		if (targets == null) return 0;
		ArrayList<Slot> slots = targets.get(target);
		if (slots == null) return 0;
		dropExpired(slots, tick);
		return slots.size();
	}

	public static void clearWorld(String world) {
		if (world != null) WORLDS.remove(world);
	}

	public static void clearAll() {
		WORLDS.clear();
	}

	private static HashMap<Long, ArrayList<Slot>> team(String world, long team) {
		HashMap<Long, HashMap<Long, ArrayList<Slot>>> teams = WORLDS.get(world);
		if (teams == null) {
			teams = new HashMap<>();
			WORLDS.put(world, teams);
		}
		HashMap<Long, ArrayList<Slot>> targets = teams.get(team);
		if (targets == null) {
			targets = new HashMap<>();
			teams.put(team, targets);
		}
		return targets;
	}

	private static void dropShip(HashMap<Long, ArrayList<Slot>> targets, long ship) {
		for (ArrayList<Slot> slots : targets.values()) {
			for (int i = slots.size() - 1; i >= 0; i--) {
				if (slots.get(i).ship == ship) slots.remove(i);
			}
		}
	}

	private static void dropExpired(ArrayList<Slot> slots, long tick) {
		for (int i = slots.size() - 1; i >= 0; i--) {
			if (slots.get(i).until <= tick) slots.remove(i);
		}
	}

	private static final class Slot {
		private long ship;
		private long until;
	}
}
