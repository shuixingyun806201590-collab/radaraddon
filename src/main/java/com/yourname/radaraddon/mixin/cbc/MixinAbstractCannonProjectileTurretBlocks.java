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
 * PL-023：CBC 炮弹按方块打激活的炮塔（座圈上的 Create 构件，不是世界方块）。{@code onClip} 每段飞行都调，逐格命中由
 * {@code com.yourname.radaraddon.turret.TurretHits#tryClip} 判定，true = 炮弹到此为止（CBC 销毁）。
 * 同 {@code MixinAbstractCannonProjectileTurretArmor}：织进 CBC，禁止硬引用 radaraddon，反射一次；失败只记一次日志。
 */
@Mixin(value = AbstractCannonProjectile.class, remap = false)
public abstract class MixinAbstractCannonProjectileTurretBlocks {

	@Unique
	private static boolean radar$turretResolved;
	@Unique
	private static Method radar$turretHit;
	@Unique
	private static boolean radar$turretWarned;

	@Inject(method = "onClip", at = @At("HEAD"), cancellable = true, remap = false)
	private void radaraddon$turretBlocksClip(ProjectileContext ctx, Vec3 start, Vec3 end, CallbackInfoReturnable<Boolean> cir) {
		try {
			radar$turretResolve();
			if (radar$turretHit != null && Boolean.TRUE.equals(radar$turretHit.invoke(null, (Entity) (Object) this, ctx, start, end))) {
				cir.setReturnValue(true);
			}
		} catch (Throwable t) {
			if (!radar$turretWarned) {
				radar$turretWarned = true;
				org.slf4j.LoggerFactory.getLogger("radaraddon").warn("[turret] CBC onClip hook failed", t);
			}
		}
	}

	@Unique
	private static void radar$turretResolve() {
		if (radar$turretResolved) {
			return;
		}
		radar$turretResolved = true;
		try {
			Class<?> ops = Class.forName("com.yourname.radaraddon.turret.TurretHits", true, radar$turretCl());
			radar$turretHit = ops.getMethod("tryClip", Entity.class, Object.class, Vec3.class, Vec3.class);
		} catch (Throwable t) {
			org.slf4j.LoggerFactory.getLogger("radaraddon").warn("[turret] CBC onClip hook: TurretHits not found", t);
		}
	}

	@Unique
	private static ClassLoader radar$turretCl() {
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
