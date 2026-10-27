package com.yourname.radaraddon.vs2;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.world.level.Level;

/**
 * EM-1 P2：按"脚下是哪块甲板"分组的可挂钩前起落架（主线程专用，顶层类）。
 * <p>
 * 前起落架站在船上时键 = 甲板船 id（全局唯一）；站在世界地面上时键 = {@link #worldKey}（按维度，负数）。
 * 弹射器本体只查自己那块甲板的候选，不扫全世界的船。2 tick 没续登记的候选视为离开。
 */
public final class CatapultHookIndex {
	private static final long FRESH_TICKS = 2;
	private static final Map<Long, List<CatapultHookCandidate>> BY_DECK = new HashMap<>();
	private static long lastPrune = Long.MIN_VALUE;

	private CatapultHookIndex() {}

	/** 世界地面（陆上弹射器）的分组键：按维度，负数，不会和船 id 撞。 */
	public static long worldKey(Level level) {
		return -1L - (level.dimension().location().hashCode() & 0x7fffffffL);
	}

	/** 前起落架每 tick 登记（同一架飞机的同一只前起落架覆盖旧的）。 */
	public static void offer(long deckKey, CatapultHookCandidate c) {
		if (c == null) return;
		List<CatapultHookCandidate> list = BY_DECK.computeIfAbsent(deckKey, k -> new ArrayList<>(2));
		list.removeIf(o -> o.aircraftId() == c.aircraftId() && o.noseKey() == c.noseKey());
		list.add(c);
		if (c.gameTime() - lastPrune > 200) prune(c.gameTime());
	}

	/** 这块甲板上当前（2 tick 内）登记的候选。 */
	public static List<CatapultHookCandidate> on(long deckKey, long gameTime) {
		List<CatapultHookCandidate> list = BY_DECK.get(deckKey);
		if (list == null) return List.of();
		list.removeIf(o -> gameTime - o.gameTime() > FRESH_TICKS || o.gameTime() > gameTime + FRESH_TICKS);
		return list.isEmpty() ? List.of() : List.copyOf(list);
	}

	/** 某只前起落架这 2 tick 内是否还登记着（挂钩后用来判断飞机还在不在）。 */
	public static boolean present(long deckKey, long aircraftId, long noseKey, long gameTime) {
		for (CatapultHookCandidate c : on(deckKey, gameTime)) {
			if (c.aircraftId() == aircraftId && c.noseKey() == noseKey) return true;
		}
		return false;
	}

	private static void prune(long gameTime) {
		lastPrune = gameTime;
		Iterator<Map.Entry<Long, List<CatapultHookCandidate>>> it = BY_DECK.entrySet().iterator();
		while (it.hasNext()) {
			List<CatapultHookCandidate> list = it.next().getValue();
			list.removeIf(o -> Math.abs(gameTime - o.gameTime()) > FRESH_TICKS);
			if (list.isEmpty()) it.remove();
		}
	}

	/** 关服时清空（避免跨存档残留 inducer 引用）。 */
	public static void clear() {
		BY_DECK.clear();
		lastPrune = Long.MIN_VALUE;
	}
}
