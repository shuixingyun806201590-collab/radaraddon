package com.yourname.radaraddon.sfx.hit;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;

/**
 * SFX-HIT-1 client playback gate (render thread only): at most {@link #MAX_PLAY_PER_TICK} sounds starting in any one tick (flybys included); the same
 * (kind, 4-block cell) plays at most once per {@link #CELL_QUIET_TICKS}+1 ticks; each round flies by a listener once
 * (table capped at {@link #FLYBY_CAP}, cleared on entity removal / world change / logout).
 */
public final class HitSfxClientGate {
	public static final int MAX_PLAY_PER_TICK = 16;
	public static final int CELL_QUIET_TICKS = 3;
	public static final int FLYBY_CAP = 512;

	private final Map<Long, Integer> playedAt = new HashMap<>();
	private final Map<String, Long> cells = new HashMap<>();
	private final LinkedHashSet<Integer> flown = new LinkedHashSet<>();

	/**
	 * @param playTick the tick the sound will start (receive tick + distance delay; flybys: now). The cap and the cell
	 *                 window count by that tick, so delayed hits cannot pile up above the cap when they start (review R4).
	 * @return true = play it (and count it)
	 */
	public boolean allowPlay(HitSfxKind kind, double x, double y, double z, long playTick) {
		if (playedAt.size() > 256) playedAt.keySet().removeIf(t -> t < playTick - 64);
		if (cells.size() > 4096) cells.entrySet().removeIf(e -> playTick - e.getValue() > CELL_QUIET_TICKS + 64);
		int n = playedAt.getOrDefault(playTick, 0);
		if (n >= MAX_PLAY_PER_TICK) return false;
		String k = kind.ordinal() + "|" + (long) Math.floor(x / 4.0) + "|" + (long) Math.floor(y / 4.0) + "|" + (long) Math.floor(z / 4.0);
		Long prev = cells.get(k);
		if (prev != null && Math.abs(playTick - prev) <= CELL_QUIET_TICKS) return false;
		cells.put(k, playTick);
		playedAt.put(playTick, n + 1);
		return true;
	}

	/** First pass of this round by this listener? */
	public boolean firstFlyby(int entityId) {
		if (flown.contains(entityId)) return false;
		flown.add(entityId);
		if (flown.size() > FLYBY_CAP) {
			Iterator<Integer> it = flown.iterator();
			it.next();
			it.remove();
		}
		return true;
	}

	public void forgetEntity(int entityId) { flown.remove(entityId); }

	public int flybyTableSize() { return flown.size(); }

	public void clear() {
		cells.clear();
		flown.clear();
		playedAt.clear();
	}
}
