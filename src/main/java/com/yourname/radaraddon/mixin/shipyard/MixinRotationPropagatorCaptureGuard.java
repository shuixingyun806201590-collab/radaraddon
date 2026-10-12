package com.yourname.radaraddon.mixin.shipyard;

import com.simibubi.create.content.kinetics.RotationPropagator;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;

/**
 * 入库拆装期间跳过 Create 动能传播（会 destroyBlock 拆掉火控/齿轮箱并掉落）。
 * Clockwork 螺旋桨 {@code onSpeedChanged} 会在传播途中 {@code detachKinetics}，
 * {@code propagateNewSource} 自环把服务端栈打爆。
 * <p>
 * 上一版在传播途中取消 {@code handleRemoved}/{@code propagateMissingSource}，
 * 并把 Create 合法的「同一块再进一次」当成环掐掉，整服传动停转。
 * 现在只取消真正的 A→…→A 环（当前块在栈里但不是栈顶），拆接照常走。
 * <p>
 * 不硬引用 radaraddon 类：Mixin 织进 Create 后目标 ClassLoader 解析会 CNF。
 */
@Mixin(value = RotationPropagator.class, remap = false)
public abstract class MixinRotationPropagatorCaptureGuard {

	@Unique
	private static Method radaraddon$enter;

	@Unique
	private static Method radaraddon$exit;

	@Unique
	private static Method radaraddon$skipCap;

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

	@Unique
	private static void radaraddon$bind() {
		if (radaraddon$enter != null) {
			return;
		}
		try {
			Class<?> c = Class.forName("com.yourname.radaraddon.compat.create.KineticPropagatorGuard", true, radar$cl());
			radaraddon$enter = c.getMethod("enterNewSource", Object.class);
			radaraddon$exit = c.getMethod("exitNewSource", Object.class);
			radaraddon$skipCap = c.getMethod("skipDuringCapture");
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static boolean radaraddon$enter(KineticBlockEntity be) {
		try {
			radaraddon$bind();
			if (radaraddon$enter == null) {
				return true;
			}
			Object v = radaraddon$enter.invoke(null, be);
			return !(v instanceof Boolean b) || b;
		} catch (Throwable t) {
			return true;
		}
	}

	@Unique
	private static void radaraddon$exit(KineticBlockEntity be) {
		try {
			radaraddon$bind();
			if (radaraddon$exit != null) {
				radaraddon$exit.invoke(null, be);
			}
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static boolean radaraddon$capture() {
		try {
			radaraddon$bind();
			if (radaraddon$skipCap == null) {
				return false;
			}
			Object v = radaraddon$skipCap.invoke(null);
			return v instanceof Boolean b && b;
		} catch (Throwable t) {
			return false;
		}
	}

	@Inject(method = "propagateNewSource", at = @At("HEAD"), cancellable = true, remap = false)
	private static void radaraddon$skipNewSource(KineticBlockEntity be, CallbackInfo ci) {
		if (!radaraddon$enter(be)) {
			ci.cancel();
		}
	}

	@Inject(method = "propagateNewSource", at = @At("RETURN"), remap = false)
	private static void radaraddon$popNewSource(KineticBlockEntity be, CallbackInfo ci) {
		radaraddon$exit(be);
	}

	@Inject(method = "propagateMissingSource", at = @At("HEAD"), cancellable = true, remap = false)
	private static void radaraddon$skipMissingSource(KineticBlockEntity be, CallbackInfo ci) {
		if (radaraddon$capture()) {
			ci.cancel();
		}
	}

	@Inject(method = "handleRemoved", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private static void radaraddon$skipRemovedDuringCapture(Level world, BlockPos pos, KineticBlockEntity be,
			CallbackInfo ci) {
		if (radaraddon$capture()) {
			ci.cancel();
		}
	}
}
