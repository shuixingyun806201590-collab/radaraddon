package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vehicle.arrest.ArrestLink;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.annotation.Nullable;

/**
 * AG-1：在用的阻拦索（顶层类，线程安全）。主滑轮座（阻拦机，主线程）配好对后登记、拆掉 / 配对变了注销；
 * 飞机的 {@link VsWheelInducer}（物理线程）每步遍历全部阻拦索判钩（索不多，几根到十几根）。陆上阻拦索按维度世界键区分。
 * 写时复制：物理线程遍历拿到的是快照，不会和主线程登记冲突。
 */
public final class ArrestRegistry {
	private static final CopyOnWriteArrayList<ArrestLink> LINKS = new CopyOnWriteArrayList<>();

	private ArrestRegistry() {}

	public static void register(ArrestLink link) {
		if (link != null) LINKS.addIfAbsent(link);
	}

	/** 注销并作废（物理线程手里的旧引用不再判钩、钩住中立即松脱）。 */
	public static void unregister(ArrestLink link) {
		if (link == null) return;
		LINKS.remove(link);
		link.kill();
	}

	public static List<ArrestLink> all() {
		return LINKS;
	}

	/** 这架飞机正钩着的阻拦索；没有返回 null。 */
	@Nullable
	public static ArrestLink engagedFor(long aircraftId) {
		if (aircraftId <= 0) return null;
		for (ArrestLink l : LINKS) {
			if (l.aircraftId() == aircraftId && l.engaged()) return l;
		}
		return null;
	}

	/** 关服清空：单人换存档时船 id 会重复。 */
	public static void clear() {
		for (ArrestLink l : LINKS) l.kill();
		LINKS.clear();
	}
}
