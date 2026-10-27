package com.yourname.radaraddon.vehicle.catapult;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * 控制台绑定模式（服务端主线程）：玩家在控制台界面点"绑定轨道"后 30 s 内，空手右键任一弹射轨道段（母舰已组装也行，
 * 点到的是船坞坐标）就把那条轨道绑到这台控制台上。顶层类。
 */
public final class EmalsBindMode {
	public static final long WINDOW_TICKS = 20 * 30;
	private static final Map<UUID, EmalsBindPending> PENDING = new HashMap<>();

	private EmalsBindMode() {}

	public static void start(UUID player, ResourceKey<Level> dim, BlockPos controller, long gameTime) {
		PENDING.put(player, new EmalsBindPending(dim, controller.immutable(), gameTime + WINDOW_TICKS));
	}

	/** 取走这个玩家的待绑定（过期 / 换了维度返回 null）。 */
	@Nullable
	public static BlockPos take(UUID player, ResourceKey<Level> dim, long gameTime) {
		EmalsBindPending p = PENDING.remove(player);
		return p == null || gameTime > p.expires() || !p.dim().equals(dim) ? null : p.controller();
	}

	public static boolean pending(UUID player, long gameTime) {
		EmalsBindPending p = PENDING.get(player);
		return p != null && gameTime <= p.expires();
	}

	public static void clear() { PENDING.clear(); }
}
