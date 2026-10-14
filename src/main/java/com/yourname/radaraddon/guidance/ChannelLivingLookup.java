package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModMobEffects;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 频道锁定：同一游戏刻只扫一遍已加载生物，按频道挑最近的。
 * 不再对每发导弹做数公里 {@code getEntities}。
 */
public final class ChannelLivingLookup {

	// Per level: dimensions no longer evict each other's scan, and no entity outlives its level
	// (cleared by ChannelLivingLookupLifecycle on level unload / server stop). Server thread only.
	private static final Map<ServerLevel, List<Entity>> HOLDERS = new IdentityHashMap<>();
	private static final Map<ServerLevel, Long> SCANNED_AT = new IdentityHashMap<>();

	private ChannelLivingLookup() {}

	@Nullable
	public static Entity nearest(LevelAccessor level, Vec3 from, @Nullable Entity self, @Nullable String channel) {
		return nearest(level, from, self, channel, null);
	}

	@Nullable
	public static Entity nearest(LevelAccessor level, Vec3 from, @Nullable Entity self, @Nullable String channel,
			@Nullable Predicate<Entity> extra) {
		if (!(level instanceof ServerLevel sl) || from == null || channel == null || channel.isEmpty()) {
			return null;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return null;
		}
		List<Entity> holders = refresh(sl);
		Entity best = null;
		double bestD = Double.MAX_VALUE;
		for (int i = 0, n = holders.size(); i < n; i++) {
			Entity e = holders.get(i);
			if (e == null || e == self || !e.isAlive() || e.isRemoved()) {
				continue;
			}
			if (!channel.equals(e.getPersistentData().getString("channel"))) {
				continue;
			}
			if (e instanceof LivingEntity living
					&& living.hasEffect(MianbaosModernwarfareModMobEffects.JAMED.get())) {
				continue;
			}
			if (extra != null && !extra.test(e)) {
				continue;
			}
			double d = e.distanceToSqr(from);
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	private static List<Entity> refresh(ServerLevel sl) {
		long gt = sl.getGameTime();
		List<Entity> holders = HOLDERS.get(sl);
		if (holders == null) {
			holders = new ArrayList<>();
			HOLDERS.put(sl, holders);
		}
		Long scanned = SCANNED_AT.get(sl);
		if (scanned != null && scanned == gt) {
			return holders;
		}
		SCANNED_AT.put(sl, gt);
		holders.clear();
		for (Entity e : sl.getAllEntities()) {
			if (!(e instanceof LivingEntity) || !e.isAlive()) {
				continue;
			}
			String ch = e.getPersistentData().getString("channel");
			if (ch == null || ch.isEmpty()) {
				continue;
			}
			holders.add(e);
		}
		return holders;
	}

	/** Drops one level's cached entities (level unload). */
	static void forget(ServerLevel level) {
		HOLDERS.remove(level);
		SCANNED_AT.remove(level);
	}

	/** Drops every cached entity (server stopped). */
	static void clear() {
		HOLDERS.clear();
		SCANNED_AT.clear();
	}
}
