package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodProjectile;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * {@link LivingEntity} 覆盖了 {@code stopRiding}，只织 {@link Entity} 拦不住 {@code dismountVehicle}。
 * 顶层类。
 */
@Mixin(value = LivingEntity.class, priority = 2500)
public abstract class MixinLivingEntityLandingPodKeep {

	@Inject(
			method = {"stopRiding", "m_8127_"},
			at = @At("HEAD"),
			cancellable = true,
			remap = false,
			require = 0
	)
	private void radaraddon$keepLivingOnLandingPod(CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		Entity vehicle = self.getVehicle();
		if (!(vehicle instanceof NavalLandingPodProjectile pod)) {
			return;
		}
		if (!pod.isAlive() || !self.isAlive() || self.isRemoved()) {
			return;
		}
		if (pod.isDismountAllowed()) {
			return;
		}
		ci.cancel();
	}
}
