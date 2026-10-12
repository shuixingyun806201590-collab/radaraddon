package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 毒气弹对 TAOV AI：瞄准大幅度跑偏。多朵毒雾只刷新同一层效果，不叠更瞎。
 */
public final class AiGasBlind {

	/** 水平瞄准额外误差（度），约 400 格处偏 80 格。 */
	public static final double YAW_DEG = 12.0;
	/** 俯仰额外误差（度）。 */
	public static final double PITCH_DEG = 6.0;
	/** 炮弹出膛再加一层圆锥散布（度）。 */
	public static final float PROJECTILE_CONE_DEG = 8.0f;
	private static final int LINGER_TICKS = 40;
	private static final int WANDER_TICKS = 40;

	private static final ConcurrentHashMap<Long, Long> UNTIL = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Class<?>, AimAccess> ACCESS = new ConcurrentHashMap<>();

	private AiGasBlind() {}

	public static void mark(long shipId, long gameTime) {
		if (shipId <= 0L) {
			return;
		}
		UNTIL.put(shipId, gameTime + LINGER_TICKS);
		if (UNTIL.size() > 2048) {
			UNTIL.entrySet().removeIf(e -> gameTime > e.getValue());
		}
	}

	public static boolean isGassed(long shipId, long gameTime) {
		if (shipId <= 0L) {
			return false;
		}
		Long until = UNTIL.get(shipId);
		if (until == null) {
			return false;
		}
		if (gameTime > until) {
			UNTIL.remove(shipId, until);
			return false;
		}
		return true;
	}

	public static void perturbCannonAim(Object controller, long shipId) {
		if (controller == null || shipId <= 0L || !AiCombatMass.isTaovAi(shipId)) {
			return;
		}
		Level level;
		try {
			Method gl = controller.getClass().getMethod("getLevel");
			Object raw = gl.invoke(controller);
			if (!(raw instanceof Level lvl) || lvl.isClientSide()) {
				return;
			}
			level = lvl;
		} catch (Throwable t) {
			return;
		}
		long now = level.getGameTime();
		if (!isGassed(shipId, now) || hasNoTarget(controller)) {
			return;
		}
		AimAccess acc = ACCESS.computeIfAbsent(controller.getClass(), AiGasBlind::resolve);
		if (acc == null || acc.yaw == null || acc.pitch == null) {
			return;
		}
		try {
			double yaw = acc.yaw.getDouble(controller) + yawOffset(shipId, now);
			double pitch = acc.pitch.getDouble(controller) + pitchOffset(shipId, now);
			double down = acc.rangeDown != null ? (Double) acc.rangeDown.invoke(controller) : -15.0;
			double up = acc.rangeUp != null ? (Double) acc.rangeUp.invoke(controller) : 60.0;
			pitch = Mth.clamp(pitch, down, up);
			yaw = wrapYaw(yaw);
			acc.yaw.setDouble(controller, yaw);
			acc.pitch.setDouble(controller, pitch);
			if (acc.setYaw != null) {
				acc.setYaw.invoke(controller, yaw);
			}
			if (acc.setPitch != null) {
				acc.setPitch.invoke(controller, pitch);
			}
		} catch (Throwable ignored) {
		}
	}

	public static void scatterProjectile(Entity entity) {
		if (entity == null || entity.level().isClientSide()) {
			return;
		}
		if (!(entity instanceof AbstractCannonProjectile)) {
			return;
		}
		if (entity.getPersistentData().getBoolean("radaraddon_gas_scatter")) {
			return;
		}
		Vec3 vel = entity.getDeltaMovement();
		if (vel.lengthSqr() < 1.0e-4) {
			entity.getPersistentData().putBoolean("radaraddon_gas_scatter_wait", true);
			return;
		}
		applyScatter(entity, vel);
	}

	public static void scatterPendingTick(Entity entity) {
		if (entity == null || entity.level().isClientSide()) {
			return;
		}
		if (!entity.getPersistentData().getBoolean("radaraddon_gas_scatter_wait")) {
			return;
		}
		Vec3 vel = entity.getDeltaMovement();
		if (vel.lengthSqr() < 1.0e-4) {
			return;
		}
		entity.getPersistentData().remove("radaraddon_gas_scatter_wait");
		applyScatter(entity, vel);
	}

	private static void applyScatter(Entity entity, Vec3 vel) {
		Level level = entity.level();
		Object ship = VsPhysics.shipAt(level, BlockPos.containing(entity.position()));
		long shipId = VsPhysics.shipId(ship);
		if (shipId <= 0L) {
			ship = VS2ReflectionHelper.getShipManagingPos(level, BlockPos.containing(entity.position()));
			shipId = VsPhysics.shipId(ship);
		}
		if (shipId <= 0L || !AiCombatMass.isTaovAi(shipId) || !isGassed(shipId, level.getGameTime())) {
			return;
		}
		entity.getPersistentData().putBoolean("radaraddon_gas_scatter", true);
		double speed = vel.length();
		if (speed < 1.0e-4) {
			return;
		}
		Vec3 dir = vel.normalize();
		float yaw = (float) Math.toRadians((hashSigned(shipId, entity.getId(), 1) * 0.5 + 0.5)
				* PROJECTILE_CONE_DEG * 2.0 - PROJECTILE_CONE_DEG);
		float pitch = (float) Math.toRadians((hashSigned(shipId, entity.getId(), 2) * 0.5 + 0.5)
				* PROJECTILE_CONE_DEG - PROJECTILE_CONE_DEG * 0.5);
		Vec3 right = new Vec3(-dir.z, 0.0, dir.x);
		if (right.lengthSqr() < 1.0e-6) {
			right = new Vec3(1.0, 0.0, 0.0);
		} else {
			right = right.normalize();
		}
		Vec3 up = dir.cross(right).normalize();
		Vec3 skewed = dir.add(right.scale(Math.tan(yaw))).add(up.scale(Math.tan(pitch))).normalize().scale(speed);
		entity.setDeltaMovement(skewed);
	}

	private static boolean hasNoTarget(Object be) {
		try {
			Method m = be.getClass().getMethod("getAITarget");
			Object t = m.invoke(be);
			if (t != null) {
				Object status = t.getClass().getMethod("status").invoke(t);
				return status != null && "NO_TARGET".equals(String.valueOf(status));
			}
		} catch (Throwable ignored) {
		}
		try {
			Field f = findField(be.getClass(), "currentOrder");
			if (f != null) {
				Object order = f.get(be);
				if (order != null) {
					Object idle = order.getClass().getMethod("isIdle").invoke(order);
					return Boolean.TRUE.equals(idle);
				}
			}
		} catch (Throwable ignored) {
		}
		return false;
	}

	private static double yawOffset(long shipId, long now) {
		return lerpWander(shipId, now, 3) * YAW_DEG;
	}

	private static double pitchOffset(long shipId, long now) {
		return lerpWander(shipId, now, 7) * PITCH_DEG;
	}

	/** 同一艘船所有炮共用缓慢漂移的误差，多雾不叠大。 */
	private static double lerpWander(long shipId, long now, int salt) {
		long slot = Math.floorDiv(now, WANDER_TICKS);
		double a = hashSigned(shipId, slot, salt);
		double b = hashSigned(shipId, slot + 1L, salt);
		double t = (now - slot * (long) WANDER_TICKS) / (double) WANDER_TICKS;
		t = t * t * (3.0 - 2.0 * t);
		return a + (b - a) * t;
	}

	private static double hashSigned(long shipId, long slot, int salt) {
		long h = shipId * 0x9E3779B97F4A7C15L ^ (slot + 1L) * 0xBF58476D1CE4E5B9L ^ (long) salt * 0x94D049BB133111EBL;
		h ^= (h >>> 33);
		h *= 0xff51afd7ed558ccdL;
		h ^= (h >>> 33);
		return ((h >>> 11) / (double) (1L << 53)) * 2.0 - 1.0;
	}

	private static double wrapYaw(double yaw) {
		yaw %= 360.0;
		if (yaw < 0.0) {
			yaw += 360.0;
		}
		return yaw;
	}

	private static AimAccess resolve(Class<?> clz) {
		AimAccess a = new AimAccess();
		a.yaw = findField(clz, "currentAimYaw");
		a.pitch = findField(clz, "currentAimPitch");
		a.setYaw = findMethod(clz, "setTargetYaw", double.class);
		a.setPitch = findMethod(clz, "setTargetPitch", double.class);
		a.rangeUp = findMethod(clz, "rangeUp");
		a.rangeDown = findMethod(clz, "rangeDown");
		return a;
	}

	private static Field findField(Class<?> clz, String name) {
		Class<?> c = clz;
		while (c != null && c != Object.class) {
			try {
				Field f = c.getDeclaredField(name);
				f.setAccessible(true);
				return f;
			} catch (Throwable ignored) {
			}
			c = c.getSuperclass();
		}
		return null;
	}

	private static Method findMethod(Class<?> clz, String name, Class<?>... args) {
		Class<?> c = clz;
		while (c != null && c != Object.class) {
			try {
				Method m = c.getDeclaredMethod(name, args);
				m.setAccessible(true);
				return m;
			} catch (Throwable ignored) {
			}
			c = c.getSuperclass();
		}
		return null;
	}

	private static final class AimAccess {
		Field yaw;
		Field pitch;
		Method setYaw;
		Method setPitch;
		Method rangeUp;
		Method rangeDown;
	}
}
