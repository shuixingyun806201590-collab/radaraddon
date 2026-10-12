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
 * CBC {@code onClip} 有方法体，引信起爆前就能吞网。
 * {@code calculateBlockPenetration} 在父类是 abstract，不能织这里。
 * 织进 CBC 后禁止硬引用 radaraddon。
 */
@Mixin(value = AbstractCannonProjectile.class, remap = false)
public abstract class MixinAbstractCannonProjectileTorpedoNet {

	@Unique
	private static boolean radar$resolved;
	@Unique
	private static Method radar$tryCatch;

	@Inject(method = "onClip", at = @At("HEAD"), cancellable = true, remap = false)
	private void radaraddon$torpedoNetClip(
			ProjectileContext ctx, Vec3 start, Vec3 end, CallbackInfoReturnable<Boolean> cir) {
		try {
			radar$resolve();
			if (radar$tryCatch != null
					&& Boolean.TRUE.equals(radar$tryCatch.invoke(null, (Entity) (Object) this, start, end))) {
				cir.setReturnValue(true);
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
			radar$tryCatch = ops.getMethod("tryCatchClip", Entity.class, Vec3.class, Vec3.class);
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
