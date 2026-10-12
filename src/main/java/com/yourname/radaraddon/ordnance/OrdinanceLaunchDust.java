package com.yourname.radaraddon.ordnance;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.init.ModParticles;
import com.yourname.radaraddon.vs2.PhysicsLoadGovernor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 弹道导弹离架扬尘：棕色 {@code rotor_dust} 盘 + 喷管白烟从垫子中心往外扩（垂发 NEWSMOKE_4 大贴图）。
 */
public final class OrdinanceLaunchDust {

	private static final double VIEW = 256.0 * 256.0;
	private static final int BURST_N = 110;
	private static final int LINGER_N = 36;
	private static final int WALK_DOWN = 6;

	private OrdinanceLaunchDust() {}

	public static void burst(ServerLevel sl, Vec3 pad) {
		spray(sl, pad, BURST_N, 11.0, 1.15, 1.0F);
	}

	public static void tickPad(Level level, CompoundTag nbt, int age) {
		if (!(level instanceof ServerLevel sl) || nbt == null) {
			return;
		}
		if (age > OrdinanceBallisticFlight.IGNITE_TICKS && !PhysicsLoadGovernor.allowDust()) {
			return;
		}
		if ((age & 1) != 0) {
			return;
		}
		Vec3 pad = new Vec3(nbt.getDouble(OrdinanceBallisticFlight.NBT_OX),
				nbt.getDouble(OrdinanceBallisticFlight.NBT_OY),
				nbt.getDouble(OrdinanceBallisticFlight.NBT_OZ));
		if (!Double.isFinite(pad.x) || !Double.isFinite(pad.z) || !Double.isFinite(pad.y)) {
			return;
		}
		float fade;
		if (age <= OrdinanceBallisticFlight.IGNITE_TICKS) {
			fade = 1.0F;
		} else {
			int crawl = Math.max(1, OrdinanceBallisticFlight.RAIL_TICKS);
			fade = 1.0F - Mth.clamp((age - OrdinanceBallisticFlight.IGNITE_TICKS) / (float) crawl, 0.0F, 1.0F);
		}
		spray(sl, pad, LINGER_N, 7.5 + 3.0 * fade, 0.70 + 0.40 * fade, 0.50F + 0.50F * fade);
	}

	private static void spray(ServerLevel sl, Vec3 pad, int count, double discR, double blow, float strength) {
		if (sl == null || pad == null || count <= 0 || strength < 0.08F) {
			return;
		}
		int gx = Mth.floor(pad.x);
		int gz = Mth.floor(pad.z);
		if (!sl.hasChunk(gx >> 4, gz >> 4)) {
			return;
		}
		double groundY = findPadY(sl, pad);
		double cy;
		if (pad.y - groundY >= 0.0 && pad.y - groundY <= 3.2) {
			cy = groundY + 0.08;
		} else {
			cy = pad.y;
		}
		var rand = sl.random;
		int n = Mth.clamp((int) (count * (0.70 + 0.30 * strength)), 10, 120);
		SimpleParticleType dust = ModParticles.ROTOR_DUST.get();
		SimpleParticleType sand = ModParticles.ROTOR_SAND.get();
		for (int i = 0; i < n; i++) {
			double angle = rand.nextDouble() * Mth.TWO_PI;
			double r = Math.sqrt(rand.nextDouble()) * discR;
			double px = pad.x + Math.cos(angle) * r;
			double pz = pad.z + Math.sin(angle) * r;
			double speed = blow * (0.45 + rand.nextDouble() * 0.85) * strength;
			double vx = Math.cos(angle) * speed;
			double vz = Math.sin(angle) * speed;
			double vy = 0.012 + rand.nextDouble() * 0.045 * strength;
			send(sl, dust, px, cy, pz, vx, vy, vz);
			if ((i % 3) == 0) {
				send(sl, sand, px, cy, pz, vx * 1.15, vy * 0.35, vz * 1.15);
			}
		}
		exhaustFromCenter(sl, pad.x, cy, pad.z, strength);
	}

	/**
	 * NEWSMOKE_4 速度会再乘 0.05，所以这里用垂发量级的径向速度，从垫子中间往外扬，落到棕色尘盘上。
	 */
	private static void exhaustFromCenter(ServerLevel sl, double x, double y, double z, float strength) {
		var smoke = MianbaosModernwarfareModParticleTypes.NEWSMOKE_4.get();
		var fire = MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_4.get();
		if (smoke == null) {
			return;
		}
		var rand = sl.random;
		int clouds = Mth.clamp((int) (10.0F * strength), 4, 18);
		for (int i = 0; i < clouds; i++) {
			double angle = rand.nextDouble() * Mth.TWO_PI;
			double spd = (7.0 + rand.nextDouble() * 9.0) * strength;
			double vx = Math.cos(angle) * spd;
			double vz = Math.sin(angle) * spd;
			double vy = (2.0 + rand.nextDouble() * 5.0) * strength;
			send(sl, smoke, x, y + 0.12, z, vx, vy, vz);
		}
		if (fire != null && strength > 0.35F) {
			send(sl, fire, x, y + 0.35, z, 0.0, 0.0, 0.0);
		}
	}

	private static void send(ServerLevel sl, SimpleParticleType type, double x, double y, double z,
			double vx, double vy, double vz) {
		if (type == null) {
			return;
		}
		for (ServerPlayer player : sl.players()) {
			if (player.distanceToSqr(x, y, z) > VIEW) {
				continue;
			}
			sl.sendParticles(player, type, true, x, y, z, 0, vx, vy, vz, 1.0);
		}
	}

	/** 只从垫子往下走几格；不用世界高度图（船下海面会把尘喷到半空/海底）。 */
	private static double findPadY(Level level, Vec3 tail) {
		int gx = Mth.floor(tail.x);
		int gz = Mth.floor(tail.z);
		int startY = Math.min(Mth.floor(tail.y), level.getMaxBuildHeight() - 1);
		int minY = Math.max(level.getMinBuildHeight(), startY - WALK_DOWN);
		for (int y = startY; y >= minY; y--) {
			BlockPos p = new BlockPos(gx, y, gz);
			BlockState st = level.getBlockState(p);
			if (st.isAir()) {
				continue;
			}
			if (st.getCollisionShape(level, p).isEmpty() && st.getFluidState().isEmpty()) {
				continue;
			}
			return y + 1.0;
		}
		return tail.y;
	}
}
