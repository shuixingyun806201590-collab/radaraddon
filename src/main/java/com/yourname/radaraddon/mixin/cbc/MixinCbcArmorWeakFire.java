package com.yourname.radaraddon.mixin.cbc;

import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.block_armor_properties.SimpleBlockArmorProperties;

/**
 * 弱火下调 CBC 方块 toughness/hardness，仅当穿透弹是本模组（巨炮等）时。
 * Variant/仿装会调到 Simple，只挂这一处避免叠乘。 CBC 原版炮弹不改装甲表。
 * <p>
 * 织进 CBC 后禁止硬引用 radaraddon（CNF）：门与倍率都走 ClassLoader 反射；桥接失败就保持 CBC 原值。
 */
@Mixin(value = SimpleBlockArmorProperties.class, remap = false)
public class MixinCbcArmorWeakFire {

	@Unique
	private static volatile boolean radar$resolved;
	@Unique
	private static volatile Method radar$inOurFx;
	@Unique
	private static volatile Method radar$scaleArmor;

	@Inject(method = "toughness(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Z)D", at = @At("RETURN"), cancellable = true, remap = false)
	private void radaraddon$weakFireToughness(
			Level level, BlockState state, BlockPos pos, boolean flag, CallbackInfoReturnable<Double> cir
	) {
		radar$apply(level, pos, cir);
	}

	@Inject(method = "hardness(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Z)D", at = @At("RETURN"), cancellable = true, remap = false)
	private void radaraddon$weakFireHardness(
			Level level, BlockState state, BlockPos pos, boolean flag, CallbackInfoReturnable<Double> cir
	) {
		radar$apply(level, pos, cir);
	}

	@Unique
	private static void radar$apply(Level level, BlockPos pos, CallbackInfoReturnable<Double> cir) {
		try {
			radar$resolve();
			Method gate = radar$inOurFx;
			Method scale = radar$scaleArmor;
			if (gate == null || scale == null) {
				return;
			}
			if (!Boolean.TRUE.equals(gate.invoke(null))) {
				return;
			}
			Object v = scale.invoke(null, level, pos, cir.getReturnValueD());
			if (v instanceof Double d && Double.isFinite(d)) {
				cir.setReturnValue(d);
			}
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static volatile long radar$retryAt;

	/** 解析失败（模组还没构造完等）不永久放弃，5 秒后再试；期间按 CBC 原值走。 */
	@Unique
	private static void radar$resolve() {
		if (radar$resolved) {
			return;
		}
		long now = System.nanoTime();
		if (now < radar$retryAt) {
			return;
		}
		radar$retryAt = now + 5_000_000_000L;
		ClassLoader cl = radar$cl();
		Method gate = null;
		Method scale = null;
		try {
			gate = Class.forName("com.yourname.radaraddon.munitions.WeaponFxGate", true, cl).getMethod("inOurFx");
			scale = Class.forName("com.yourname.radaraddon.fire.WeakFireNerf", true, cl)
					.getMethod("scaleArmor", Level.class, BlockPos.class, double.class);
		} catch (Throwable ignored) {
			gate = null;
			scale = null;
		}
		radar$inOurFx = gate;
		radar$scaleArmor = scale;
		radar$resolved = gate != null && scale != null;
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
}
