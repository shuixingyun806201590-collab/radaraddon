package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vehicle.catapult.CatapultLink;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;

/**
 * EM-1 P2：哪架飞机挂在哪条弹射器上（飞机船 id → {@link CatapultLink}）。顶层类，线程安全。
 * 控制台（主线程）挂钩时登记、弹射结束 / 脱钩时摘除；飞机的 {@link VsWheelInducer}（物理线程）每步查一次。
 * 一架飞机同时只能挂一条弹射器。
 */
public final class CatapultLinks {
	private static final ConcurrentHashMap<Long, CatapultLink> BY_AIRCRAFT = new ConcurrentHashMap<>();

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

	/** 关服清空：单人重进别的存档时船 id 会重复，旧关联不能挂到新飞机上。 */
	public static void clear() {
		BY_AIRCRAFT.clear();
	}
}
