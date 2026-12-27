package com.yourname.radaraddon.ai.tac;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Who flies with whom (GF-1; user 10-27: "ai机会主动寻找当前控制区里面附近1500格内为大类的飞机组成攻击编队（如果附近确实没有的话还是单机执行
 * 任务 但如果执行完攻击一次后附近找到了符合型号的大类飞机就主动一起编队", "补位继续"). Pure bookkeeping: no Minecraft types, no randomness;
 * mirrored in tools/ai/tac_viewer.html (block ga_flight) and checked by tools/ai/test_ga_flight.py. On every {@link #update}:
 * <ol>
 * <li>Members gone, or incompatible with their lead, leave; a wingman more than BREAK_RANGE m from its lead for BREAK_TIME s
 * leaves. A lead that is gone hands the flight to the next in rank (the flight assembles again). A flight of one is no flight.</li>
 * <li>Each free aircraft flying alone (by ship id) joins the nearest flight of its family and zone whose lead is free, has room (MAX) and is
 * within JOIN_RANGE m; else it forms a flight with the nearest other free lone aircraft of its family and zone within JOIN_RANGE m, the
 * lower ship id leading. "Free" = not in the middle of a pass (GaFlight.busy): a lone aircraft finishes its pass first.</li>
 * <li>Only after those assignments, a free high-drag bomber may lead one friendly strafing aircraft in the same zone. This
 * pair stays closed: a third aircraft flying the bomber's slots would cross the diver's track.</li>
 * </ol>
 * Every change to a flight restarts its assembly clock ({@link #assembleSince}) and clears {@link #ready}; GaDriver also restarts it while
 * the lead is in a run, and marks it ready once the wingmen are in their slots.
 */
public final class GaFlightBook {
	public static final double JOIN_RANGE = 1500, BREAK_RANGE = 3000, BREAK_TIME = 30;
	public static final int MAX = 4;
	/** Lead id -> members in rank order (the lead first). */
	private final Map<Long, ArrayList<Long>> flights = new LinkedHashMap<>();
	private final Map<Long, Double> assemble = new HashMap<>();
	private final Map<Long, Double> far = new HashMap<>();
	/** Leads whose wingmen have been in their slots since the last change or run: the hold stays off until the next run (no flicker). */
	private final Map<Long, Boolean> ready = new HashMap<>();

	private static boolean strikePair(GaFlightMember bomber, GaFlightMember diver) {
		return bomber.family == GaFlight.BOMB && diver.family == GaFlight.DIVE
				&& !bomber.strikeTeam.isBlank() && bomber.strikeTeam.equals(diver.strikeTeam) && bomber.zone.equals(diver.zone);
	}

	public void update(double t, List<GaFlightMember> now) {
		Map<Long, GaFlightMember> by = new HashMap<>();
		for (GaFlightMember m : now) by.put(m.id, m);
		Map<Long, ArrayList<Long>> next = new LinkedHashMap<>();
		for (Map.Entry<Long, ArrayList<Long>> e : flights.entrySet()) {
			long oldLead = e.getKey();
			ArrayList<Long> left = new ArrayList<>();
			for (long id : e.getValue()) {
				GaFlightMember m = by.get(id);
				if (m == null || m.family == GaFlight.NONE) {
					far.remove(id);
					continue;
				}
				if (!left.isEmpty()) {
					GaFlightMember lead = by.get(left.get(0));
					if (!m.zone.equals(lead.zone) || m.family != lead.family && !(e.getValue().size() == 2 && strikePair(lead, m))) {
						far.remove(id);
						continue;
					}
					if (m.pos.sub(lead.pos).len() > BREAK_RANGE) {
						Double since = far.get(id);
						if (since == null) far.put(id, t);
						else if (t - since >= BREAK_TIME) {
							far.remove(id);
							continue;
						}
					} else far.remove(id);
				} else far.remove(id);
				left.add(id);
			}
			boolean wasReady = ready.containsKey(oldLead);
			ready.remove(oldLead);
			if (left.size() < 2) {
				for (long id : left) far.remove(id);
				assemble.remove(oldLead);
				continue;
			}
			long lead = left.get(0);
			double since = assemble.getOrDefault(oldLead, t);
			assemble.remove(oldLead);
			boolean same = lead == oldLead && left.size() == e.getValue().size();
			assemble.put(lead, same ? since : t);
			if (same && wasReady) ready.put(lead, true);
			next.put(lead, left);
		}
		flights.clear();
		flights.putAll(next);
		List<GaFlightMember> alone = new ArrayList<>();
		for (GaFlightMember m : now) {
			if (m.family == GaFlight.NONE || !m.free || leadOf(m.id) != 0) continue;
			int at = alone.size(); // by ship id (no comparator object on the tick path)
			while (at > 0 && alone.get(at - 1).id > m.id) at--;
			alone.add(at, m);
		}
		for (GaFlightMember s : alone) {
			if (leadOf(s.id) != 0) continue;
			long bestLead = 0;
			double best = JOIN_RANGE;
			for (Map.Entry<Long, ArrayList<Long>> e : flights.entrySet()) {
				GaFlightMember lead = by.get(e.getKey());
				if (lead == null || !lead.free || e.getValue().size() >= MAX || lead.family != s.family || !lead.zone.equals(s.zone)) continue;
				if (by.get(e.getValue().get(1)).family != lead.family) continue;
				double d = lead.pos.sub(s.pos).len();
				if (d <= best) {
					best = d;
					bestLead = lead.id;
				}
			}
			if (bestLead != 0) {
				flights.get(bestLead).add(s.id);
				assemble.put(bestLead, t);
				ready.remove(bestLead);
				continue;
			}
			GaFlightMember mate = null;
			best = JOIN_RANGE;
			for (GaFlightMember o : alone) {
				if (o.id == s.id || leadOf(o.id) != 0 || o.family != s.family || !o.zone.equals(s.zone)) continue;
				double d = o.pos.sub(s.pos).len();
				if (d <= best) {
					best = d;
					mate = o;
				}
			}
			if (mate == null) continue;
			ArrayList<Long> f = new ArrayList<>();
			f.add(Math.min(s.id, mate.id));
			f.add(Math.max(s.id, mate.id));
			flights.put(f.get(0), f);
			assemble.put(f.get(0), t);
		}
		// The faster, boosted bomber flies first so it never overtakes a diving wingman.
		for (GaFlightMember bomber : alone) {
			if (bomber.family != GaFlight.BOMB || bomber.strikeTeam.isBlank() || leadOf(bomber.id) != 0) continue;
			GaFlightMember mate = null;
			double best = JOIN_RANGE;
			for (GaFlightMember diver : alone) {
				if (!strikePair(bomber, diver) || leadOf(diver.id) != 0) continue;
				double d = diver.pos.sub(bomber.pos).len();
				if (d <= best) {
					best = d;
					mate = diver;
				}
			}
			if (mate != null) {
				ArrayList<Long> pair = new ArrayList<>(2);
				pair.add(bomber.id);
				pair.add(mate.id);
				flights.put(bomber.id, pair);
				assemble.put(bomber.id, t);
			}
		}
	}

	/** The lead of the flight this ship is in, or 0 when it flies alone. */
	public long leadOf(long id) {
		for (Map.Entry<Long, ArrayList<Long>> e : flights.entrySet()) if (e.getValue().contains(id)) return e.getKey();
		return 0;
	}

	/** Rank in its flight (lead 0), or -1 when alone. */
	public int rankOf(long id) {
		for (ArrayList<Long> f : flights.values()) {
			int i = f.indexOf(id);
			if (i >= 0) return i;
		}
		return -1;
	}

	/** Members of the flight led by {@code lead}, in rank order (empty when it leads none). */
	public List<Long> members(long lead) {
		ArrayList<Long> f = flights.get(lead);
		return f == null ? List.of() : List.copyOf(f);
	}

	/** Leads of every flight, in the order they were formed. */
	public List<Long> leads() {
		return List.copyOf(flights.keySet());
	}

	/** When this flight last changed or last left a run (its lead's assembly clock). */
	public double assembleSince(long lead) {
		return assemble.getOrDefault(lead, 0.0);
	}

	/** Restart the assembly clock and clear ready (GaDriver, while the lead is in a run: after it, the wingmen get ASSEMBLE_MAX s to rejoin). */
	public void assembled(long lead, double t) {
		if (!flights.containsKey(lead)) return;
		assemble.put(lead, t);
		ready.remove(lead);
	}

	/** The wingmen were all in their slots (GaDriver): the lead attacks, and the hold stays off until the next run or member change. */
	public void markReady(long lead) {
		if (flights.containsKey(lead)) ready.put(lead, true);
	}

	public boolean ready(long lead) {
		return ready.containsKey(lead);
	}

	public void clear() {
		flights.clear();
		assemble.clear();
		far.clear();
		ready.clear();
	}

	/** Retired incarnation: reassemble only its flight; unrelated flights retain readiness. */
	public void forget(long id) {
		long lead = leadOf(id);
		ArrayList<Long> members = flights.remove(lead);
		if (members != null) for (long member : members) far.remove(member);
		far.remove(id);
		assemble.remove(lead);
		ready.remove(lead);
	}
}
