package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.combat.MunitionAirburst;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A round never hits another munition from its own launcher (MunitionAirburst.sameLauncher: same launch ship, else same owner).
 * MixinEntityMunitionPickable makes armed munitions pickable so enemy rounds and shells can strike them; that also let a salvo's
 * rounds fly into each other and blow up (user 10-25 "几乎所有的弹都这样"). Server only (launch NBT is server-side); other targets
 * unchanged. Runtime name of canHitEntity is {@code m_5603_}; subclasses that override it call super.
 */
@Mixin(Projectile.class)
public abstract class MixinProjectileSameLauncher {

	@Inject(method = {"canHitEntity", "m_5603_"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$notOwnSalvo(Entity target, CallbackInfoReturnable<Boolean> cir) {
		Projectile self = (Projectile) (Object) this;
		if (target == null || self.level().isClientSide() || !MunitionAirburst.isVulnerableMunition(target)) return;
		if (MunitionAirburst.sameLauncher(self, target)) cir.setReturnValue(false);
	}
}
