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
import java.util.List;
import java.util.function.Predicate;

/**
 * 频道锁定：同一游戏刻只扫一遍已加载生物，按频道挑最近的。
 * 不再对每发导弹做数公里 {@code getEntities}。
 */
public final class ChannelLivingLookup {

	private static int levelId;
	private static long gameTime = Long.MIN_VALUE;
	private static final List<Entity> HOLDERS = new ArrayList<>();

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
		refresh(sl);
		Entity best = null;
		double bestD = Double.MAX_VALUE;
		for (int i = 0, n = HOLDERS.size(); i < n; i++) {
			Entity e = HOLDERS.get(i);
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

	private static void refresh(ServerLevel sl) {
		long gt = sl.getGameTime();
		int id = System.identityHashCode(sl);
		if (gt == gameTime && id == levelId) {
			return;
		}
		gameTime = gt;
		levelId = id;
		HOLDERS.clear();
		for (Entity e : sl.getAllEntities()) {
			if (!(e instanceof LivingEntity) || !e.isAlive()) {
				continue;
			}
			String ch = e.getPersistentData().getString("channel");
			if (ch == null || ch.isEmpty()) {
				continue;
			}
			HOLDERS.add(e);
		}
	}
}
