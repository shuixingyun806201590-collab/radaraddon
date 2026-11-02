package com.yourname.radaraddon.mixin.cbc;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;

import java.lang.reflect.Method;

/**
 * GV-11：CBC 炮弹打得到 AI 坦克的结构炮塔（Create 装配体，不是 VS 方块）。{@code onClip} 每段飞行都调，命中由
 * {@code com.yourname.radaraddon.ai.ground.gun.GroundTurretArmor#tryHitClip} 判定，true = 炮弹被炮塔挡下（CBC 销毁）。
 * 同 {@code MixinAbstractCannonProjectileTorpedoNet}：织进 CBC，禁止硬引用 radaraddon，反射一次。
 */
@Mixin(value = AbstractCannonProjectile.class, remap = false)
public abstract class MixinAbstractCannonProjectileTurretArmor {

	@Unique
	private static boolean radar$armorResolved;
	@Unique
	private static Method radar$armorHit;

	@Inject(method = "onClip", at = @At("HEAD"), cancellable = true, remap = false)
	private void radaraddon$turretArmorClip(ProjectileContext ctx, Vec3 start, Vec3 end, CallbackInfoReturnable<Boolean> cir) {
		try {
			radar$armorResolve();
			if (radar$armorHit != null && Boolean.TRUE.equals(radar$armorHit.invoke(null, (Entity) (Object) this, start, end))) {
				cir.setReturnValue(true);
			}
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static void radar$armorResolve() {
		if (radar$armorResolved) {
			return;
		}
		radar$armorResolved = true;
		try {
			Class<?> ops = Class.forName("com.yourname.radaraddon.ai.ground.gun.GroundTurretArmor", true, radar$armorCl());
			radar$armorHit = ops.getMethod("tryHitClip", Entity.class, Vec3.class, Vec3.class);
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static ClassLoader radar$armorCl() {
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
