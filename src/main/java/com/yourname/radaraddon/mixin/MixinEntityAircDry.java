package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.airc.game.AircDry;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.fluids.FluidType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * AIRC-3a: an entity in a ship's dry cabin is not in the world's water, though the cabin lies under the sea.
 *
 * Forge keeps what fluid an entity is in in two fields of its own (the vanilla ones are no longer written): the heights per
 * fluid type, filled by {@code updateFluidHeightAndDoFluidPushing(Predicate)} after its caller has emptied them, and the fluid
 * type at the eyes, set by {@code updateFluidOnEyes}. So: the first is not run for a body in a dry cabin (nothing is filled:
 * not in water, not swimming, not pushed), and after the second the eyes' fluid is taken back for eyes in a dry cabin (no
 * drowning, no air bar). A cabin the sea has a way into is not dry and nothing is changed there. Side effect, known: in a dry
 * cabin the world's lava is not felt either.
 */
@Mixin(value = Entity.class, priority = 900)
public abstract class MixinEntityAircDry {
	@Shadow(remap = false)
	private FluidType forgeFluidTypeOnEyes;

	@Inject(method = "updateFluidHeightAndDoFluidPushing(Ljava/util/function/Predicate;)V", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$aircDryBody(java.util.function.Predicate<?> shouldUpdate, CallbackInfo ci) {
		try {
			if (AircDry.body((Entity) (Object) this)) ci.cancel();
		} catch (Throwable ignored) {
			// the air chambers must never break an entity's tick
		}
	}

	@Inject(method = {"updateFluidOnEyes()V", "m_20323_()V"}, at = @At("TAIL"), remap = false, require = 0)
	private void radaraddon$aircDryEyes(CallbackInfo ci) {
		try {
			if (this.forgeFluidTypeOnEyes != ForgeMod.EMPTY_TYPE.get() && AircDry.eyes((Entity) (Object) this)) this.forgeFluidTypeOnEyes = ForgeMod.EMPTY_TYPE.get();
		} catch (Throwable ignored) {
		}
	}
}
