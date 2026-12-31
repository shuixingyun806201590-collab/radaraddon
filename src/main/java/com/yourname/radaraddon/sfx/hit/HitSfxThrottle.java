package com.yourname.radaraddon.sfx.hit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SFX-HIT-1 per-level, per-tick merger (server thread only). Same (kind, material, calibre, 2-block cell) in one tick = one
 * event with a count; at most {@link #MAX_EVENTS_PER_TICK} events per tick, the least important dropped first.
 */
public final class HitSfxThrottle {
	public static final int MAX_EVENTS_PER_TICK = 48;

	private final Map<String, HitSfxEvent> tick = new LinkedHashMap<>();
	private final int max;

	public HitSfxThrottle() { this(MAX_EVENTS_PER_TICK); }

	public HitSfxThrottle(int max) { this.max = Math.max(1, max); }

	static String key(HitSfxEvent e) {
		return e.kind.ordinal() + "|" + e.material.ordinal() + "|" + e.caliber.ordinal() + "|" + e.taggedOrigin() + "|"
				+ (long) Math.floor(e.x / 2.0) + "|" + (long) Math.floor(e.y / 2.0) + "|" + (long) Math.floor(e.z / 2.0);
	}

	public void add(HitSfxEvent e) {
		if (e == null) return;
		HitSfxEvent prev = tick.putIfAbsent(key(e), e);
		if (prev != null) prev.count = Math.min(255, prev.count + e.count);
	}

	public int pending() { return tick.size(); }

	/** This tick's events (most important first, at most max), and empties the merger. */
	public List<HitSfxEvent> drain() {
		List<HitSfxEvent> all = new ArrayList<>(tick.values());
		tick.clear();
		all.sort(Comparator.comparingInt(HitSfxEvent::priority).reversed());
		return all.size() > max ? new ArrayList<>(all.subList(0, max)) : all;
	}

	public void clear() { tick.clear(); }
}
