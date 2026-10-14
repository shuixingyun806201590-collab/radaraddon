package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;

/**
 * 集束开罐 + 延迟 HE，不刷 AbstractArrow（会 VS 卡 tick / Forge CNF）。
 * 禁止内部类、lambda。
 */
public final class ClusterSubOps {

	private static final int COUNT = 6;
	private static final int AIRBURST_TICKS = 30;

	private ClusterSubOps() {}

	public static void scatter(LevelAccessor world, double x, double y, double z) {
		scatter(world, x, y, z, COUNT);
	}

	public static void scatter(LevelAccessor world, double x, double y, double z, int count) {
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
		int n = Mth.clamp(count, 1, 16);
		RandomSource rng = sl.getRandom();
		int now = server.getTickCount();
		for (int i = 0; i < n; i++) {
			double ox = x + (rng.nextDouble() - 0.5) * 12.0;
			double oy = y + rng.nextDouble() * 1.4;
			double oz = z + (rng.nextDouble() - 0.5) * 12.0;
			int when = now + 7 + rng.nextInt(12);
			server.tell(new TickTask(when, new ClusterSubPop(sl, ox, oy, oz)));
		}
	}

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
		if (!com.yourname.radaraddon.destruction.WeaponDestruction.withEntityDamage(sl, src, x, y, z, power)) return;
		WeaponSpectacle.from(world, x, y, z, src);
		com.yourname.radaraddon.bread.procedures.BreadBoomSounds.heavyBomb(world, x, y, z);
		AiCombatMass.onBurst(world, x, y, z, power, src);
		TaovHeBlast.splashNearbyShips(sl, src, new Vec3(x, y, z), power, null);
		TaovHeBlast.craterForHe(sl, x, y, z, power);
		scatter(sl, x, y, z, bombs);
		if (src != null && !src.level().isClientSide() && src.isAlive()) {
			src.discard();
		}
	}

	static void detonate(ServerLevel sl, double x, double y, double z) {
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
		if (!com.yourname.radaraddon.destruction.WeaponDestruction.withEntityDamage(sl, null, x, y, z, he)) return;
		WeaponSpectacle.broadcast(sl, x, y, z, WeaponSpectacle.SMALL, he);
		AiCombatMass.onBurst(sl, x, y, z, he, null);
		TaovHeBlast.craterForHe(sl, x, y, z, he);
	}

}
