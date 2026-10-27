package com.yourname.radaraddon.vehicle.arrest;

import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;

/**
 * 甲板上菲涅尔透镜的朝向（顶层类，服务端主线程）：透镜朝着来机 = 舰尾方向；阻拦索按它从舰尾往前编号（1 号最靠后）。
 * 键 = 甲板船 id（世界地面按维度键）；透镜方块实体每秒续一次，2 s 没续视为没有。关服清空。
 */
public final class LandingLensIndex {
	private static final ConcurrentHashMap<Long, LandingLensEntry> BY_DECK = new ConcurrentHashMap<>();
	private static final long FRESH_TICKS = 40;

	private LandingLensIndex() {}

	public static void put(long deckKey, Direction facing, long gameTime) {
		BY_DECK.put(deckKey, new LandingLensEntry(facing, gameTime));
	}

	/** 这块甲板上透镜朝向（= 舰尾方向）；没有返回 null。 */
	@Nullable
	public static Direction aft(long deckKey, long gameTime) {
		LandingLensEntry e = BY_DECK.get(deckKey);
		if (e == null) return null;
		if (gameTime - e.gameTime() > FRESH_TICKS) {
			BY_DECK.remove(deckKey, e);
			return null;
		}
		return e.facing();
	}

	public static void clear() { BY_DECK.clear(); }
}
