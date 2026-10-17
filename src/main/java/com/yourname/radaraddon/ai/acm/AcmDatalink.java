package com.yourname.radaraddon.ai.acm;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Team datalink: each ACM aircraft shares only what its OWN sensors saw (visual / own radar), and
 * teammates read it back as datalink observations. Nothing from other ships' brains or targets, and
 * nothing crosses teams. Keyed by world + team key (TacticalWing.team). Pure.
 */
public final class AcmDatalink {
	public static final long MAX_AGE = 60L;
	private static final Map<String, Map<Long, Map<Long, AcmDatalinkEntry>>> WORLDS = new ConcurrentHashMap<>();

	private AcmDatalink() {
	}

	public static void publish(String world, long team, long self, long tick, List<AcmContact> contacts) {
		if (world == null || team == 0L || self == 0L) return;
		List<AcmContact> own = new ArrayList<>();
		if (contacts != null) {
			for (AcmContact c : contacts) {
				if (c != null && (c.visual || c.radarTrack) && c.shipId != self) own.add(c);
			}
		}
		// get/put instead of computeIfAbsent lambdas: this runs on the 20 Hz tick path.
		Map<Long, Map<Long, AcmDatalinkEntry>> teams = WORLDS.get(world);
		if (teams == null) {
			teams = new ConcurrentHashMap<>();
			WORLDS.put(world, teams);
		}
		Map<Long, AcmDatalinkEntry> mates = teams.get(team);
		if (mates == null) {
			mates = new ConcurrentHashMap<>();
			teams.put(team, mates);
		}
		mates.put(self, new AcmDatalinkEntry(self, tick, own));
	}

	/** Teammates' shared contacts as observations (never this aircraft's own entry). */
	public static List<AcmObservation> collect(String world, long team, long self, long now) {
		List<AcmObservation> out = new ArrayList<>();
		if (world == null || team == 0L) return out;
		Map<Long, Map<Long, AcmDatalinkEntry>> teams = WORLDS.get(world);
		Map<Long, AcmDatalinkEntry> mates = teams == null ? null : teams.get(team);
		if (mates == null) return out;
		Iterator<Map.Entry<Long, AcmDatalinkEntry>> it = mates.entrySet().iterator();
		while (it.hasNext()) {
			AcmDatalinkEntry e = it.next().getValue();
			if (now - e.tick > MAX_AGE || e.tick > now + 5L) {
				it.remove();
				continue;
			}
			if (e.publisher == self) continue;
			for (AcmContact c : e.contacts) {
				if (c.shipId == self) continue;
				out.add(new AcmObservation(c.shipId, c.x, c.y, c.z, c.vx, c.vy, c.vz,
						Double.NaN, Double.NaN, Double.NaN, Math.max(15.0, c.uncertainty * 1.5),
						AcmObservation.DATALINK, e.tick));
			}
		}
		return out;
	}

	public static void forget(long self) {
		for (Map<Long, Map<Long, AcmDatalinkEntry>> teams : WORLDS.values()) {
			for (Map<Long, AcmDatalinkEntry> mates : teams.values()) mates.remove(self);
		}
	}

	public static void clearAll() {
		WORLDS.clear();
	}
}
