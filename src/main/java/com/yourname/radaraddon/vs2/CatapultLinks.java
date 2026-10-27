package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vehicle.catapult.CatapultLink;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;

/**
 * EM-1 P2：哪架飞机挂在哪条弹射器上（飞机船 id → {@link CatapultLink}）。顶层类，线程安全。
 * 弹射器本体（轨道起点段，主线程）挂钩时登记、弹射结束 / 脱钩时摘除；飞机的 {@link VsWheelInducer}（物理线程）每步查一次。
 * 一架飞机同时只能挂一条弹射器。
 */
public final class CatapultLinks {
	private static final ConcurrentHashMap<Long, CatapultLink> BY_AIRCRAFT = new ConcurrentHashMap<>();
	/** 前轮在挂钩区里、还没挂上的飞机 → 那条弹射器（2 tick 没续登记视为离开）。HUD 据此显示 HOOK 钮、执行挂钩 / 换档。 */
	private static final ConcurrentHashMap<Long, CatapultZone> ZONE = new ConcurrentHashMap<>();
	private static final long ZONE_FRESH_TICKS = 2;

	private CatapultLinks() {}

	/** 登记；这架飞机已挂在别的弹射器上返回 false。 */
	public static boolean attach(long aircraftId, CatapultLink link) {
		if (aircraftId <= 0 || link == null) return false;
		CatapultLink prev = BY_AIRCRAFT.putIfAbsent(aircraftId, link);
		return prev == null || prev == link;
	}

	public static void detach(long aircraftId, CatapultLink link) {
		if (link != null) BY_AIRCRAFT.remove(aircraftId, link);
	}

	@Nullable
	public static CatapultLink get(long aircraftId) {
		return aircraftId > 0 ? BY_AIRCRAFT.get(aircraftId) : null;
	}

	/** 弹射器本体每 tick 登记：这架飞机的前轮在我的挂钩区里。 */
	public static void offerZone(long aircraftId, CatapultLink link, long gameTime) {
		if (aircraftId > 0 && link != null) ZONE.put(aircraftId, new CatapultZone(link, gameTime));
	}

	/** 这架飞机此刻在哪条弹射器的挂钩区里；没有 / 过期返回 null。 */
	@Nullable
	public static CatapultLink zone(long aircraftId, long gameTime) {
		CatapultZone z = aircraftId > 0 ? ZONE.get(aircraftId) : null;
		if (z == null) return null;
		if (Math.abs(gameTime - z.gameTime()) > ZONE_FRESH_TICKS) {
			ZONE.remove(aircraftId, z);
			return null;
		}
		return z.link();
	}

	/** 关服清空：单人重进别的存档时船 id 会重复，旧关联不能挂到新飞机上。 */
	public static void clear() {
		BY_AIRCRAFT.clear();
		ZONE.clear();
	}
}
