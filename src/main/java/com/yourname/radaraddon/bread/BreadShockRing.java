package com.yourname.radaraddon.bread;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;

import java.util.ArrayList;
import java.util.List;

/**
 * 小爆炸 / 中爆炸冲击波。贴图沿用已有面包帧，只补喷发。
 * 陆地是 {@code explosionblast} 环；水中是 {@code waterexplosionblast} 环加水花。
 */
public final class BreadShockRing {
	private static final int STEPS = 72;
	private static final double STEP = 0.08727;
	private static final double HEAR = 512.0;

	private BreadShockRing() {
	}

	public static void at(LevelAccessor world, double x, double y, double z, Entity src, boolean small) {
		if (!(world instanceof ServerLevel level) || level.isClientSide()) return;
		if (wet(world, x, y, z, src)) {
			water(level, x, y, z, small);
		} else {
			land(level, x, y, z, small);
		}
	}

	private static void land(ServerLevel level, double x, double y, double z, boolean small) {
		SimpleParticleType type = MianbaosModernwarfareModParticleTypes.EXPLOSIONBLAST.get();
		double radius = small ? 3.0 : 5.0;
		double lift = small ? 3.0 : 5.0;
		double pushA = small ? 2.4 : 4.0;
		double pushB = small ? 2.7 : 4.5;
		ring(level, type, x, y, z, radius, lift, pushA, 0.9, pushB, 1.0);
	}

	private static void water(ServerLevel level, double x, double y, double z, boolean small) {
		SimpleParticleType ringType = MianbaosModernwarfareModParticleTypes.WATEREXPLOSIONBLAST.get();
		double pushA = small ? 2.0 : 3.0;
		double pushB = small ? 2.5 : 3.5;
		ring(level, ringType, x, y, z, 2.0, 5.0, pushA, 0.9, pushB, 1.0);
		SimpleParticleType splashA = MianbaosModernwarfareModParticleTypes.WATEREXPLOSION_1.get();
		SimpleParticleType splashB = MianbaosModernwarfareModParticleTypes.WATEREXPLOSION_2.get();
		double speedA = small ? 0.75 : 1.0;
		double speedB = small ? 0.5 : 0.8;
		int n = small ? 5 : 8;
		RandomSource rng = level.random;
		List<ServerPlayer> near = near(level, x, y, z);
		for (int i = 0; i < n; i++) {
			double px = x + (rng.nextDouble() * 2.0 - 1.0) * 8.0;
			double py = y + rng.nextInt(11) - 5;
			double pz = z + (rng.nextDouble() * 2.0 - 1.0) * 8.0;
			send(near, splashA, px, py, pz, 0, 0.5, 0, speedA);
			send(near, splashB, px, py, pz, 0, 0.5, 0, speedB);
		}
	}

	private static void ring(ServerLevel level, SimpleParticleType type, double x, double y, double z,
	                         double radius, double lift, double pushA, double speedA, double pushB, double speedB) {
		if (type == null) return;
		List<ServerPlayer> near = near(level, x, y, z);
		if (near.isEmpty()) return;
		RandomSource rng = level.random;
		double angle = 0;
		for (int i = 0; i < STEPS; i++) {
			double cos = Math.cos(angle);
			double sin = Math.sin(angle);
			double px = x + cos * radius;
			double py = y + 1 + rng.nextInt(2);
			double pz = z + sin * radius;
			send(near, type, px, py + lift, pz, cos * pushA, 0, sin * pushA, speedA);
			send(near, type, px, py, pz, cos * pushB, 0, sin * pushB, speedB);
			angle += STEP;
		}
	}

	private static List<ServerPlayer> near(ServerLevel level, double x, double y, double z) {
		double r2 = HEAR * HEAR;
		List<ServerPlayer> out = new ArrayList<>();
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(x, y, z) <= r2) out.add(player);
		}
		return out;
	}

	/** count 0：客户端把偏移乘速度当成速度，和面包的 force 粒子命令一致。 */
	private static void send(List<ServerPlayer> near, SimpleParticleType type,
	                         double x, double y, double z, double vx, double vy, double vz, double speed) {
		if (type == null || near.isEmpty()) return;
		ClientboundLevelParticlesPacket pkt = new ClientboundLevelParticlesPacket(
				type, true, x, y, z, (float) vx, (float) vy, (float) vz, (float) speed, 0);
		for (int i = 0; i < near.size(); i++) {
			near.get(i).connection.send(pkt);
		}
	}

	private static boolean wet(LevelAccessor world, double x, double y, double z, Entity src) {
		if (src != null && src.isInWater()) return true;
		return world.getFluidState(BlockPos.containing(x, y, z)).is(FluidTags.WATER);
	}
}
