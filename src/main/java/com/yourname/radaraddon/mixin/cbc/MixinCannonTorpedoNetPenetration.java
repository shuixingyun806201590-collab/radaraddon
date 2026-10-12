package com.yourname.radaraddon.mixin.cbc;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;

import java.lang.reflect.Method;

/**
 * CBCMS 鱼雷自有穿甲实现会破块+起爆。没装 CBCMS 时 plugin 跳过。
 * 织进 CBCMS 后禁止硬引用 radaraddon。
 */
@Pseudo
@Mixin(targets = "com.cainiao1053.cbcmoreshells.munitions.big_cannon.AbstractCannonTorpedoProjectile", remap = false)
public abstract class MixinCannonTorpedoNetPenetration {

	@Unique
	private static boolean radar$resolved;
	@Unique
	private static Method radar$tryCatchAt;

	@Inject(method = "calculateBlockPenetration", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$torpedoNetHit(
			ProjectileContext projectileContext,
			BlockState state,
			BlockHitResult blockHitResult,
			CallbackInfoReturnable<AbstractCannonProjectile.ImpactResult> cir) {
		if (blockHitResult == null) {
			return;
		}
		try {
			radar$resolve();
			if (radar$tryCatchAt == null) {
				return;
			}
			BlockPos pos = blockHitResult.getBlockPos();
			if (Boolean.TRUE.equals(radar$tryCatchAt.invoke(null, (Entity) (Object) this, pos))) {
				cir.setReturnValue(new AbstractCannonProjectile.ImpactResult(
						AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, true));
			}
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static void radar$resolve() {
		if (radar$resolved) {
			return;
		}
		radar$resolved = true;
		try {
			Class<?> ops = Class.forName("com.yourname.radaraddon.combat.TorpedoNetOps", true, radar$cl());
			radar$tryCatchAt = ops.getMethod("tryCatchAt", Entity.class, BlockPos.class);
		} catch (Throwable ignored) {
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
}
