package com.yourname.radaraddon.vehicle.wheel;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;

/**
 * GT-1 客户端：哪些部件已经由某个主动轮主块整条画（根格 → 主块）；部件自己的渲染器看到在表里就不再单独画。
 * 只在客户端填（主块客户端 tick 登记、移除时注销）；服务端从不读写。
 */
public final class GiantClientIndex {
	private static final Map<Long, Long> DRAWN_BY = new ConcurrentHashMap<>();

	private static int generation = 1;

	static int generation() { return generation; }

	public static void clear() {
		DRAWN_BY.clear();
		// Live masters survive resource reloads. They must republish even if the layout did not change.
		generation++;
	}

	private GiantClientIndex() {
	}

	public static void register(BlockPos master, GiantLayout layout) {
		long m = master.asLong();
		for (BlockPos r : layout.roots) DRAWN_BY.put(r.asLong(), m);
	}

	public static void unregister(BlockPos master) {
		long m = master.asLong();
		DRAWN_BY.values().removeIf(v -> v == m);
	}

	public static boolean drawn(BlockPos root) {
		return DRAWN_BY.containsKey(root.asLong());
	}

	/** GT-1 R1 这个根格由哪个主块画（扳手修理找主块）；没有 = null。 */
	@Nullable
	public static BlockPos master(BlockPos root) {
		Long m = DRAWN_BY.get(root.asLong());
		return m == null ? null : BlockPos.of(m);
	}
}
