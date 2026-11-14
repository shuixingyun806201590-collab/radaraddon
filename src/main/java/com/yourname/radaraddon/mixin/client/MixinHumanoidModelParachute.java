package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.client.ParachutePose;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** PC-1: the hanging pose under a parachute (ParachutePose), after vanilla's own pose. */
@Mixin(HumanoidModel.class)
public abstract class MixinHumanoidModelParachute<T extends LivingEntity> {

	// Forge 1.20.1 maps this generic override to m_6973_ in production.
	@Inject(method = {"setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",
			"m_6973_(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V"}, at = @At("TAIL"), remap = false)
	private void radaraddon$parachutePose(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw,
			float headPitch, CallbackInfo ci) {
		ParachutePose.apply((HumanoidModel<?>) (Object) this, entity, ageInTicks);
	}
}
