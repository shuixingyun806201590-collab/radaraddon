package com.yourname.radaraddon.mixin.taov;

import com.verr1.controlcraft.foundation.data.ShipPhysics;
import com.verr1.taov.blocks.cannon_control.CannonControllerBlockEntity;
import com.verr1.taov.mixinduck.ICannonAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountInterfaceBlockEntity;

import java.lang.reflect.Method;
import java.util.List;

/**
 * 转台没有 CBC 轴接口。tickRotation 原版会对 null setSpeed NPE。
 * 织进 taov 后不硬引用 radaraddon 游戏类。
 */
@Mixin(value = CannonControllerBlockEntity.class, remap = false)
public abstract class MixinCannonControllerTelDrive {

	@Shadow
	private List<ICannonAccess> cached;

	@Shadow
	public abstract double targetYaw();

	@Shadow
	public abstract double targetPitch();

	@Shadow
	public abstract double rotationSpeed();

	@Shadow
	public abstract double smoothAngle();

	@Unique
	private static boolean radar$navalResolved;
	@Unique
	private static Method radar$navalFn;

	@Inject(method = "tickRotation", at = @At("HEAD"), cancellable = true, remap = false)
	private void radar$nullSafeTel(CallbackInfo ci) {
		CannonControllerBlockEntity self = (CannonControllerBlockEntity) (Object) this;
		Level level = self.getLevel();
		if (level == null || level.isClientSide()) {
			return;
		}
		if (radar$scopeClaimed(level, self.getBlockPos())) {
			return;
		}
		radar$applyNaval(self);
		List<ICannonAccess> list = cached;
		if (list == null || list.isEmpty()) {
			return;
		}
		boolean anyNull = false;
		for (ICannonAccess ic : list) {
			if (ic == null || ic.taov$isRemoved() || radar$secondary(ic)) {
				continue;
			}
			if (ic.taov$getPitchInterface() == null || ic.taov$getYawInterface() == null) {
				anyNull = true;
				break;
			}
		}
		if (!anyNull) {
			return;
		}
		ci.cancel();
		for (ICannonAccess ic : list) {
			if (ic == null || ic.taov$isRemoved() || radar$secondary(ic)) {
				continue;
			}
			CannonMountInterfaceBlockEntity pitchIf = ic.taov$getPitchInterface();
			CannonMountInterfaceBlockEntity yawIf = ic.taov$getYawInterface();
			if (pitchIf == null || yawIf == null) {
				ic.taov$setYaw((float) targetYaw());
				ic.taov$setPitch((float) targetPitch());
				continue;
			}
			try {
				float yaw = ic.taov$getYaw();
				float pitch = ic.taov$getPitch();
				double selfOmegaY = 0.0;
				try {
					Object phys = self.getClass().getMethod("readSelf").invoke(self);
					if (phys instanceof ShipPhysics sp && sp.omega() != null) {
						selfOmegaY = sp.omega().y() * 180.0 / Math.PI;
					}
				} catch (Throwable ignored) {
				}
				float yawSpeed = (float) (radar$compute(targetYaw(), yaw, smoothAngle(), rotationSpeed()) - selfOmegaY);
				float pitchSpeed = (float) radar$compute(targetPitch(), pitch, smoothAngle(), rotationSpeed());
				Direction dir = ic.taov$getInitialDirection();
				boolean flag = (dir.getAxisDirection() == Direction.AxisDirection.POSITIVE)
						== (dir.getAxis() == Direction.Axis.X);
				float sgn = flag ? -1.0F : 1.0F;
				pitchIf.setSpeed(sgn * pitchSpeed);
				yawIf.setSpeed(yawSpeed);
			} catch (Throwable ignored) {
			}
		}
	}

	@Inject(method = "tickServer", at = @At("RETURN"), remap = false)
	private void radar$cicSeizeLos(CallbackInfo ci) {
		CannonControllerBlockEntity self = (CannonControllerBlockEntity) (Object) this;
		Level level = self.getLevel();
		if (level == null || level.isClientSide()) {
			return;
		}
		if (self.running()) {
			return;
		}
		if (!radar$applyNaval(self)) {
			return;
		}
		self.tickRotation();
	}

	private static boolean radar$applyNaval(CannonControllerBlockEntity self) {
		radar$resolveNaval();
		if (radar$navalFn == null) {
			return false;
		}
		try {
			Object r = radar$navalFn.invoke(null, self);
			return r instanceof Boolean b && b;
		} catch (Throwable ignored) {
			return false;
		}
	}

	private static void radar$resolveNaval() {
		if (radar$navalResolved) {
			return;
		}
		radar$navalResolved = true;
		try {
			Class<?> naval = Class.forName("com.yourname.radaraddon.navalfc.NavalFcSlewBridge", true, radar$cl());
			radar$navalFn = naval.getMethod("tryApplyTickRotation", Object.class);
		} catch (Throwable ignored) {
		}
	}

	/**
	 * Bridge methods found once (spark w3zWH1LOrx: Class.forName + getMethod + ModList on every tickRotation of every TAOV
	 * controller, 0.09 % of the server thread). Only a found method is kept: a failed lookup is tried again next call, as before.
	 */
	@Unique
	private static volatile Method radar$scopeFn;
	@Unique
	private static volatile Method radar$secondaryFn;

	private static boolean radar$scopeClaimed(Level level, BlockPos pos) {
		try {
			Method fn = radar$scopeFn;
			if (fn == null) {
				ClassLoader cl = radar$cl();
				Class<?> br = Class.forName("com.yourname.radaraddon.cannon.ScopeTaovBridge", true, cl);
				fn = br.getMethod("isControllerClaimed", Level.class, BlockPos.class);
				radar$scopeFn = fn;
			}
			Object claimed = fn.invoke(null, level, pos);
			return Boolean.TRUE.equals(claimed);
		} catch (Throwable ignored) {
			return false;
		}
	}

	@Unique
	private static ClassLoader radar$cl() {
		try {
			Object inst = net.minecraftforge.fml.ModList.get()
					.getModContainerById("radaraddon")
					.map(net.minecraftforge.fml.ModContainer::getMod)
					.orElse(null);
			if (inst != null) {
				return inst.getClass().getClassLoader();
			}
		} catch (Throwable ignored) {
		}
		return Thread.currentThread().getContextClassLoader();
	}

	private static double radar$compute(double target, double current, double smooth, double speed) {
		double err = target - current;
		while (err > 180.0) {
			err -= 360.0;
		}
		while (err < -180.0) {
			err += 360.0;
		}
		double s = Math.max(1.0e-3, smooth);
		return Mth.clamp(-speed * err / s, -speed, speed);
	}

	private static boolean radar$secondary(ICannonAccess ic) {
		if (!(ic instanceof BlockEntity be)) {
			return false;
		}
		try {
			Method fn = radar$secondaryFn;
			if (fn == null) {
				ClassLoader cl = radar$cl();
				Class<?> ops = Class.forName("com.yourname.radaraddon.ordnance.OrdinanceTelNestOps", true, cl);
				fn = ops.getMethod("isSecondaryTel", Level.class, BlockPos.class);
				radar$secondaryFn = fn;
			}
			Object v = fn.invoke(null, be.getLevel(), be.getBlockPos());
			return Boolean.TRUE.equals(v);
		} catch (Throwable ignored) {
			return false;
		}
	}
}
