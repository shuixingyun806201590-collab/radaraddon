package com.yourname.radaraddon.wreck;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.phys.AABB;

import java.util.List;

/** 玩家靠近残骸时在旁边放一小群鱼，走远就清掉。顶层类。 */
public final class AiWreckFish {

	static final String TAG = "radaraddon_wreck_fish";
	private static final double NEAR = 32.0 * 32.0;
	private static final double FAR = 48.0 * 48.0;
	private static final EntityType<?>[] KINDS = {
			EntityType.COD, EntityType.SALMON, EntityType.TROPICAL_FISH, EntityType.PUFFERFISH
	};

	private AiWreckFish() {}

	public static void tick(MinecraftServer server) {
		if (server == null) return;
		long now = server.overworld().getGameTime();
		if ((now % 10L) != 0L) return;
		AiWreckSavedData data = AiWreckSavedData.get(server);
		boolean dirty = false;
		for (AiWreckSite site : data.sites) {
			if (site.pos.isEmpty()) continue;
			ServerLevel level = AiWreckOps.levelOf(server, site.dim);
			if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) continue;
			if (now >= site.expireGameTime) {
				dismiss(level, site);
				continue;
			}
			if (site.fishToken == 0) {
				site.fishToken = 1 + level.getRandom().nextInt(1_000_000_000);
				dirty = true;
			}
			if (site.fishWant == 0) site.fishWant = 10 + level.getRandom().nextInt(7);
			ensureAnchor(site);
			if (!site.anchorReady) continue;
			if (!playerWithin(level, site, FAR)) {
				dismiss(level, site);
			} else if (playerWithin(level, site, NEAR)) {
				fill(level, site);
			}
		}
		if (dirty) data.setDirty();
	}

	public static void dismiss(ServerLevel level, AiWreckSite site) {
		if (level == null || site == null || site.fishToken == 0) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		ensureAnchor(site);
		if (!site.anchorReady) return;
		for (WaterAnimal fish : school(level, site)) fish.discard();
	}

	public static void dismissNear(ServerLevel level, BlockPos focus, int radius) {
		if (level == null || focus == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		AABB box = new AABB(focus).inflate(radius, 24, radius);
		for (WaterAnimal fish : level.getEntitiesOfClass(WaterAnimal.class, box,
				entity -> entity.getPersistentData().contains(TAG))) {
			fish.discard();
		}
	}

	private static void fill(ServerLevel level, AiWreckSite site) {
		int have = school(level, site).size();
		int need = site.fishWant - have;
		if (need <= 0) return;
		RandomSource random = level.getRandom();
		int guard = 0;
		while (need > 0 && guard < site.fishWant * 6) {
			guard++;
			if (spawnOne(level, site, random)) need--;
		}
	}

	private static boolean spawnOne(ServerLevel level, AiWreckSite site, RandomSource random) {
		int dist = 6 + random.nextInt(9);
		double ang = random.nextDouble() * Math.PI * 2.0;
		int x = (int) Math.floor(site.anchorX + Math.cos(ang) * dist);
		int z = (int) Math.floor(site.anchorZ + Math.sin(ang) * dist);
		int top = (int) Math.floor(site.anchorY) + 4;
		int bot = (int) Math.floor(site.anchorY) - 8;
		for (int y = top; y >= bot; y--) {
			BlockPos pos = new BlockPos(x, y, z);
			if (!level.isLoaded(pos)) return false;
			if (site.index.get(pos.asLong()) >= 0) continue;
			if (!level.getFluidState(pos).is(FluidTags.WATER)) continue;
			EntityType<?> kind = KINDS[random.nextInt(KINDS.length)];
			Entity entity = kind.create(level);
			if (!(entity instanceof WaterAnimal fish)) return false;
			fish.moveTo(x + 0.5, y, z + 0.5, random.nextFloat() * 360.0f, 0.0f);
			fish.getPersistentData().putInt(TAG, site.fishToken);
			fish.setPersistenceRequired();
			level.addFreshEntity(fish);
			return true;
		}
		return false;
	}

	private static List<WaterAnimal> school(ServerLevel level, AiWreckSite site) {
		AABB box = new AABB(site.anchorX - 24, site.anchorY - 16, site.anchorZ - 24,
				site.anchorX + 24, site.anchorY + 16, site.anchorZ + 24);
		return level.getEntitiesOfClass(WaterAnimal.class, box,
				fish -> fish.getPersistentData().getInt(TAG) == site.fishToken);
	}

	private static boolean playerWithin(ServerLevel level, AiWreckSite site, double range2) {
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) continue;
			double dx = player.getX() - site.anchorX;
			double dy = player.getY() - site.anchorY;
			double dz = player.getZ() - site.anchorZ;
			if (dx * dx + dy * dy + dz * dz <= range2) return true;
		}
		return false;
	}

	private static void ensureAnchor(AiWreckSite site) {
		if (site.placing) site.anchorReady = false;
		if (site.anchorReady || site.pos.isEmpty()) return;
		double sx = 0;
		double sy = 0;
		double sz = 0;
		int n = site.pos.size();
		int step = Math.max(1, n / 256);
		int count = 0;
		for (int i = 0; i < n; i += step) {
			long packed = site.pos.getLong(i);
			sx += BlockPos.getX(packed);
			sy += BlockPos.getY(packed);
			sz += BlockPos.getZ(packed);
			count++;
		}
		if (count == 0) return;
		site.anchorX = sx / count + 0.5;
		site.anchorY = sy / count;
		site.anchorZ = sz / count + 0.5;
		site.anchorReady = true;
	}
}
