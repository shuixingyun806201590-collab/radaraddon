package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.destruction.BlastWorldPoint;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * 集束开罐 + 延迟 HE，不刷 AbstractArrow（会 VS 卡 tick / Forge CNF）。
 * World-space children wait for their level's actual game tick; no TickTask pseudo-delay.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClusterSubOps {

	private static final int COUNT = 6;
	/** Entity ticks before a rack canister opens in the air (CCIP-1 reads it for the burst point). */
	public static final int AIRBURST_TICKS = 30;
	private static final Map<ServerLevel, PriorityQueue<ClusterSubDetonation>> PENDING = new IdentityHashMap<>();

	private ClusterSubOps() {}

	public static void scatter(LevelAccessor world, double x, double y, double z) {
		scatter(world, x, y, z, COUNT);
	}

	public static void scatter(LevelAccessor world, double x, double y, double z, int count) {
		scatter(world, x, y, z, count, true);
	}

	private static void scatter(LevelAccessor world, double x, double y, double z, int count, boolean blocksAllowed) {
		if (!(world instanceof ServerLevel sl) || sl.isClientSide()) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		MinecraftServer server = sl.getServer();
		if (server == null) {
			return;
		}
		if (!server.isSameThread()) throw new IllegalStateException("Cluster scatter requires server thread");
		// Block-hit callers pass shipyard cells. Convert BEFORE offsets: crossing a claim edge
		// must not turn a child into a world-space burst 28 million blocks away.
		Vec3 center = BlastWorldPoint.worldOrNull(sl, new Vec3(x, y, z));
		if (center == null) return;
		PriorityQueue<ClusterSubDetonation> queue = PENDING.get(sl);
		if (queue == null) {
			queue = new PriorityQueue<>();
			PENDING.put(sl, queue);
		}
		int n = Mth.clamp(count, 1, 16);
		RandomSource rng = sl.getRandom();
		long now = sl.getGameTime();
		for (int i = 0; i < n; i++) {
			double ox = center.x + (rng.nextDouble() - 0.5) * 12.0;
			double oy = center.y + rng.nextDouble() * 1.4;
			double oz = center.z + (rng.nextDouble() - 0.5) * 12.0;
			long when = now + 7 + rng.nextInt(12);
			queue.add(new ClusterSubDetonation(when, ox, oy, oz, blocksAllowed));
		}
	}

	@SubscribeEvent
	public static void tick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END || event.getServer() == null) return;
		for (ServerLevel level : new ArrayList<>(PENDING.keySet())) {
			if (event.getServer().getLevel(level.dimension()) != level) {
				PENDING.remove(level);
				continue;
			}
			PriorityQueue<ClusterSubDetonation> queue = PENDING.get(level);
			long now = level.getGameTime();
			while (queue != null && PENDING.get(level) == queue
					&& event.getServer().getLevel(level.dimension()) == level
					&& !queue.isEmpty() && queue.peek().tick <= now) {
				// Remove before submitting, so event callbacks cannot execute the same child twice.
				ClusterSubDetonation child = queue.poll();
				detonate(level, child.x, child.y, child.z, child.blocksAllowed);
			}
			if (queue != null && queue.isEmpty()) PENDING.remove(level);
		}
	}

	@SubscribeEvent public static void unload(LevelEvent.Unload event) { PENDING.remove(event.getLevel()); }
	@SubscribeEvent public static void stop(ServerStoppedEvent event) { PENDING.clear(); }

	/** 挂架集束罐：飞 1.5s 再开。 */
	public static void tickAirburst(LevelAccessor world, double x, double y, double z, Entity src) {
		if (src == null || world == null || world.isClientSide()) {
			return;
		}
		if (BombDropSafe.blockDetonation(src)) {
			return;
		}
		CompoundTag nbt = src.getPersistentData();
		if (nbt.getBoolean("cluster_done")) {
			return;
		}
		nbt.putInt("cl_t", nbt.getInt("cl_t") + 1);
		if (nbt.getInt("cl_t") < AIRBURST_TICKS) {
			return;
		}
		openCanister(world, x, y, z, src, TaovHeBlast.bombHe(src), COUNT);
	}

	public static void openCanister(LevelAccessor world, double x, double y, double z, Entity src) {
		float he = src != null ? TaovHeBlast.bombHe(src) : TaovHeBlast.CLUSTER_POWER;
		openCanister(world, x, y, z, src, he, COUNT);
	}

	public static void openCanister(LevelAccessor world, double x, double y, double z, Entity src,
			float he, int bombs) {
		if (!(world instanceof ServerLevel sl) || sl.isClientSide()) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(src)) {
			return;
		}
		Vec3 center = BlastWorldPoint.worldOrNull(sl, new Vec3(x, y, z));
		if (center == null) return;
		if (src != null) {
			if (BombDropSafe.blockDetonation(src)) {
				return;
			}
			if (src.getPersistentData().getBoolean("cluster_done")) {
				return;
			}
			src.getPersistentData().putBoolean("cluster_done", true);
		}
		float power = Mth.clamp(he, TaovHeBlast.LITTLE_BOMB_POWER, TaovHeBlast.MAX_SHELL_POWER);
		// Capture before the parent is discarded: null-source children keep their own IDs,
		// while a parent's explicit no-grief flag can never become permission to break blocks.
		boolean blocksAllowed = com.yourname.radaraddon.radionet.MiluStrikeOps.mayBreak(src);
		if (!com.yourname.radaraddon.destruction.WeaponDestruction.withEntityDamage(sl, src, center.x, center.y, center.z, power, blocksAllowed)) return;
		WeaponSpectacle.from(world, center.x, center.y, center.z, src);
		com.yourname.radaraddon.bread.procedures.BreadBoomSounds.heavyBomb(world, center.x, center.y, center.z);
		AiCombatMass.onBurst(world, center.x, center.y, center.z, power, src);
		TaovHeBlast.splashNearbyShips(sl, src, center, power, null);
		TaovHeBlast.craterForHe(sl, center.x, center.y, center.z, power);
		scatter(sl, center.x, center.y, center.z, bombs, blocksAllowed);
		if (src != null && !src.level().isClientSide() && src.isAlive()) {
			src.discard();
		}
	}

	static void detonate(ServerLevel sl, double x, double y, double z) {
		detonate(sl, x, y, z, true);
	}

	private static void detonate(ServerLevel sl, double x, double y, double z, boolean blocksAllowed) {
		if (sl == null || sl.isClientSide() || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
			return;
		}
		if (!sl.isLoaded(BlockPos.containing(x, y, z))) {
			return;
		}
		float he = TaovHeBlast.LITTLE_BOMB_POWER;
		if (!com.yourname.radaraddon.destruction.WeaponDestruction.withEntityDamage(sl, null, x, y, z, he, blocksAllowed)) return;
		WeaponSpectacle.broadcast(sl, x, y, z, WeaponSpectacle.SMALL, he);
		AiCombatMass.onBurst(sl, x, y, z, he, null);
		TaovHeBlast.craterForHe(sl, x, y, z, he);
	}

}
