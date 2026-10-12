package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.combat.MunitionAirburst;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 1.20.1 {@code isPickable} 只声明在 {@link Entity}，{@code AbstractArrow} 没有覆盖。
 * 对 AbstractArrow 注入会直接启动崩溃。
 */
@Mixin(Entity.class)
public abstract class MixinEntityMunitionPickable {

	@Inject(method = {"isPickable", "m_6087_"}, at = @At("HEAD"), cancellable = true, remap = false)
	private void radar$munitionPickable(CallbackInfoReturnable<Boolean> cir) {
		Entity self = (Entity) (Object) this;
		if (MunitionAirburst.canBeStruck(self)) {
			cir.setReturnValue(true);
		}
	}
}
