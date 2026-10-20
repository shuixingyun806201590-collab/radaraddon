package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.client.SeekerViewHide;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Do not draw the weapon a warhead view looks out of. Runtime names are SRG (shouldRender = m_114397_);
 * require = 0 so a mapping miss only loses the hiding, never the game. The eye is also placed ahead of the nose.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class MixinEntityRenderDispatcherSeekerHide {
	@Inject(method = "m_114397_", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$hideSeekerBody(Entity entity, Frustum frustum, double x, double y, double z,
			CallbackInfoReturnable<Boolean> cir) {
		if (SeekerViewHide.hides(entity)) cir.setReturnValue(false);
	}
}
