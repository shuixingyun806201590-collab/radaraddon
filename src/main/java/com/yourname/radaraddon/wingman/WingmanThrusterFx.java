package com.yourname.radaraddon.wingman;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Constructor;

/**
 * 僚机上的 createpropulsion 推进器羽流。组装件 BE 不会走世界 tick，必须自己在机体世界坐标喷。
 * 顶层类，禁止塞进 Entity / EventBus。
 */
public final class WingmanThrusterFx {

	private static volatile boolean tried;
	private static volatile ParticleOptions plume;

	private WingmanThrusterFx() {}

	public static void pulse(LoyalWingmanEntity wm, BlockPos local, BlockEntity be, BlockState state) {
		if (wm == null || wm.level() == null || !wm.level().isClientSide) return;
		Level level = wm.level();
		if (state == null && be != null) state = be.getBlockState();
		if (state == null) return;
		Direction face = facingOf(state);
		Direction exhaust = face.getOpposite();
		Vec3 localCenter = Vec3.atCenterOf(local);
		Vec3 world = wm.toGlobalVector(localCenter, 0f);
		Vec3 exhaustLocal = new Vec3(exhaust.getStepX(), exhaust.getStepY(), exhaust.getStepZ());
		Vec3 exhaustWorld = wm.applyRotation(exhaustLocal, 0f);
		if (exhaustWorld.lengthSqr() < 1.0e-8) exhaustWorld = exhaustLocal;
		else exhaustWorld = exhaustWorld.normalize();
		Vec3 nozzle = world.add(exhaustWorld.scale(0.95));
		Vec3 vel = exhaustWorld.scale(3.6).add(wm.getDeltaMovement());
		ParticleOptions data = plumeData();
		int n = data != null ? 2 : 3;
		for (int i = 0; i < n; i++) {
			double jx = (level.random.nextDouble() - 0.5) * 0.12;
			double jy = (level.random.nextDouble() - 0.5) * 0.12;
			double jz = (level.random.nextDouble() - 0.5) * 0.12;
			if (data != null) {
				level.addParticle(data, true, nozzle.x + jx, nozzle.y + jy, nozzle.z + jz,
						vel.x, vel.y, vel.z);
			} else {
				level.addParticle(ParticleTypes.FLAME, true, nozzle.x + jx, nozzle.y + jy, nozzle.z + jz,
						vel.x * 0.35, vel.y * 0.35, vel.z * 0.35);
				level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true,
						nozzle.x + jx, nozzle.y + jy, nozzle.z + jz,
						vel.x * 0.15, vel.y * 0.15, vel.z * 0.15);
			}
		}
	}

	private static Direction facingOf(BlockState state) {
		if (state.hasProperty(DirectionalBlock.FACING)) {
			return state.getValue(DirectionalBlock.FACING);
		}
		return Direction.SOUTH;
	}

	@Nullable
	private static ParticleOptions plumeData() {
		ParticleOptions cached = plume;
		if (cached != null || tried) return cached;
		tried = true;
		try {
			Class<?> types = Class.forName("com.deltasf.createpropulsion.particles.ParticleTypes");
			Object type = types.getMethod("getPlumeType").invoke(null);
			Class<?> dataCl = Class.forName("com.deltasf.createpropulsion.particles.PlumeParticleData");
			Object data = null;
			if (type != null) {
				for (Constructor<?> ctor : dataCl.getConstructors()) {
					Class<?>[] p = ctor.getParameterTypes();
					if (p.length == 1 && p[0].isInstance(type)) {
						data = ctor.newInstance(type);
						break;
					}
				}
			}
			if (data == null) data = dataCl.getConstructor().newInstance();
			if (data instanceof ParticleOptions opt) {
				plume = opt;
				return opt;
			}
		} catch (Throwable ignored) {}
		return null;
	}
}
