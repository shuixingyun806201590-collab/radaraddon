package com.yourname.radaraddon.parachute;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * PC-7 (PL-021 R13, Fable code r1 #1/#2): which jump lights each cable's drop run has turned green itself, as keys
 * (JumpLightAuto makes them from level and block). A light is on while any run lit it; a run puts out exactly what it lit,
 * whether those lights are loaded now or not. Pure (offline tests through javac). Top-level class.
 */
public final class JumpLightBook {
	private final Map<String, Set<String>> byCable = new HashMap<>();
	private final Map<String, Integer> lit = new HashMap<>();

	/** {@code cable}'s run lights {@code lights} (what it lit before is put out first); the lights to read again. */
	public Set<String> light(String cable, Collection<String> lights) {
		Set<String> changed = new HashSet<>(putOut(cable));
		Set<String> mine = new HashSet<>(lights);
		if (!mine.isEmpty()) {
			byCable.put(cable, mine);
			for (String l : mine) {
				lit.merge(l, 1, Integer::sum);
			}
		}
		changed.addAll(mine);
		return changed;
	}

	/** {@code cable}'s run puts out what it lit; the lights to read again. */
	public Set<String> putOut(String cable) {
		Set<String> mine = byCable.remove(cable);
		if (mine == null) {
			return Set.of();
		}
		for (String l : mine) {
			lit.computeIfPresent(l, (k, n) -> n > 1 ? n - 1 : null);
		}
		return mine;
	}

	public boolean on(String light) {
		return lit.containsKey(light);
	}

	/** Forget every run (the server stops); every light any of them lit, to read again. */
	public Set<String> clear() {
		Set<String> all = new HashSet<>(lit.keySet());
		byCable.clear();
		lit.clear();
		return all;
	}
}
