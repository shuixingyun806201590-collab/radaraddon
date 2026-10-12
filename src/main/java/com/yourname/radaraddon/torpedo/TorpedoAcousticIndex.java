package com.yourname.radaraddon.torpedo;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 在途鱼雷给声纳 PPI 用的轻量索引。飞行体自己上报，声纳只读，不扫实体列表。
 */
public final class TorpedoAcousticIndex {
	/** 负 ID 段，避免和真实 VS 船 ID / 潜望镜标定撞车。 */
	public static final long CONTACT_BASE = -920000L;

	private static final ConcurrentHashMap<ResourceKey<Level>, ConcurrentHashMap<Integer, TorpedoWakeSnap>> LIVE =
			new ConcurrentHashMap<>();

	private TorpedoAcousticIndex() {}

	public static long contactId(int entityId) {
		return CONTACT_BASE - (entityId & 0x7fffffff);
	}

	public static boolean isContact(long shipId) {
		return shipId <= CONTACT_BASE && shipId > CONTACT_BASE - 0x80000000L;
	}

	public static void publish(@Nullable Entity torpedo, long launchShip) {
		if (torpedo == null || torpedo.level().isClientSide()) return;
		if (!(torpedo.level() instanceof ServerLevel sl)) return;
		ConcurrentHashMap<Integer, TorpedoWakeSnap> live =
				LIVE.computeIfAbsent(sl.dimension(), k -> new ConcurrentHashMap<>());
		live.put(torpedo.getId(), new TorpedoWakeSnap(
				torpedo.getId(), launchShip,
				torpedo.getX(), torpedo.getY(), torpedo.getZ(),
				sl.getGameTime()));
		if (live.size() > 256) {
			long now = sl.getGameTime();
			live.entrySet().removeIf(e -> now - e.getValue().tick > 40L);
		}
	}

	public static void drop(@Nullable Entity torpedo) {
		if (torpedo == null || !(torpedo.level() instanceof ServerLevel sl)) return;
		ConcurrentHashMap<Integer, TorpedoWakeSnap> live = LIVE.get(sl.dimension());
		if (live == null) return;
		live.remove(torpedo.getId());
		if (live.isEmpty()) LIVE.remove(sl.dimension(), live);
	}

	public static void clearDimension(ResourceKey<Level> dimension) {
		if (dimension != null) LIVE.remove(dimension);
	}

	public static List<TorpedoWakeSnap> near(ServerLevel level, Vec3 origin, double range) {
		List<TorpedoWakeSnap> out = new ArrayList<>();
		if (level == null || origin == null || range <= 0.0) return out;
		ConcurrentHashMap<Integer, TorpedoWakeSnap> live = LIVE.get(level.dimension());
		if (live == null) return out;
		long now = level.getGameTime();
		double r2 = range * range;
		live.entrySet().removeIf(e -> {
			long age = now - e.getValue().tick;
			return age < 0L || age > 40L;
		});
		for (TorpedoWakeSnap snap : live.values()) {
			long age = now - snap.tick;
			if (age < 0L || age > 12L) continue;
			double dx = snap.x - origin.x;
			double dy = snap.y - origin.y;
			double dz = snap.z - origin.z;
			if (dx * dx + dy * dy + dz * dz > r2) continue;
			out.add(snap);
		}
		return out;
	}
}
